package com.chayakorn.sliptracker.ml

import android.content.Context
import android.net.Uri
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AutoImportOutcome
import com.chayakorn.sliptracker.domain.BudgetAlertFormatter
import com.chayakorn.sliptracker.domain.CategoryBudgets
import com.chayakorn.sliptracker.domain.CategorySuggester
import com.chayakorn.sliptracker.domain.CategorySuggestion
import com.chayakorn.sliptracker.domain.ImageTime
import com.chayakorn.sliptracker.domain.OcrBlock
import com.chayakorn.sliptracker.domain.OcrLine
import com.chayakorn.sliptracker.domain.OwnerNameLearner
import com.chayakorn.sliptracker.domain.ReceiverResolver
import com.chayakorn.sliptracker.domain.ResolvedTime
import com.chayakorn.sliptracker.domain.SlipKey
import com.chayakorn.sliptracker.domain.SlipParser
import com.chayakorn.sliptracker.domain.ThaiSlipParser
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.TxnTimeResolver
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pipeline กลางสำหรับอ่านและนำเข้าสลิป 1 ใบ (E1)
 *
 * ใช้ร่วมกัน 3 ที่เพื่อไม่ให้ logic ซ้ำกัน:
 * 1. Auto-save ตอนสแกนอัลบั้ม (`HomeViewModel`)
 * 2. ปุ่ม "บันทึกที่เหลือทั้งหมด" (`SlipViewModel`)
 * 3. อ่านข้อมูลสลิปขึ้นฟอร์มยืนยันรายใบ (`SlipViewModel` ผ่าน [readForConfirm])
 */
@Singleton
class SlipImporter @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
    private val categoryRepository: CategoryRepository,
) {

    /** ผลของการนำเข้าสลิป 1 ใบแบบอัตโนมัติ */
    sealed interface ImportResult {
        data class Saved(
            val amountSatang: Long,
            val category: String,
            val categorySuggested: Boolean,
            val txnMonth: YearMonth,
        ) : ImportResult

        data object Duplicate : ImportResult

        /** อ่านยอดไม่ได้ (หรือได้ <= 0) — ห้ามบันทึก 0 บาท เก็บ Uri ไว้ให้ผู้ใช้ตรวจเอง */
        data class NoAmount(val uri: Uri) : ImportResult

        data class Failed(val message: String) : ImportResult

        fun toDomainOutcome(): AutoImportOutcome = when (this) {
            is Saved -> AutoImportOutcome.Saved(amountSatang, category, txnMonth)
            Duplicate -> AutoImportOutcome.Duplicate
            is NoAmount -> AutoImportOutcome.NoAmount
            is Failed -> AutoImportOutcome.Failed
        }
    }

    /** ข้อมูลดิบ + ค่าที่วิเคราะห์ได้สำหรับแสดงบนหน้ายืนยัน (`SlipViewModel`) */
    data class SlipReadResult(
        val slipKey: String?,
        val qrTexts: List<String>,
        val ocrBlocks: List<OcrBlock>,
        val thaiOcrLines: List<String>,
        val amountSatang: Long?,
        val resolvedTime: ResolvedTime,
        val receiver: String?,
        val sender: String? = null,
        val categorySuggestion: CategorySuggestion?,
        val readErrors: List<String>,
    )

    private data class OcrAndTimeResult(
        val ocr: Result<List<OcrBlock>>,
        val thaiOcr: Result<List<OcrLine>>,
        val imageTime: Result<ImageTime?>,
    )

    /**
     * นำเข้าสลิป 1 ใบอัตโนมัติ:
     * 1. อ่าน QR + คำนวณ slipKey (คำนวณ SHA-256 เฉพาะเมื่อไม่มี QR)
     * 2. เช็กซ้ำก่อนรัน OCR เพื่อประหยัดเวลา
     * 3. รัน ML Kit + Tesseract + อ่านเวลาไฟล์พร้อมกันแบบคู่ขนาน
     * 4. แปลงยอดเงิน, เวลา, ชื่อผู้รับ และเดาหมวด (ถ้าเดาไม่ได้ใช้ [UNCATEGORIZED])
     * 5. ย่อรูปและบันทึกลงฐานข้อมูล — ถ้ายอดอ่านไม่ได้คืน [ImportResult.NoAmount] โดยไม่บันทึกเด็ดขาด
     */
    suspend fun importSlip(
        uri: Uri,
        thaiOcrOptions: ThaiOcrOptions = ThaiOcrOptions(),
    ): ImportResult {
        return try {
            val slipKey = readSlipKey(uri)
            if (slipKey == null) {
                return ImportResult.Failed("สร้างตัวกันซ้ำไม่ได้ (ไม่มี QR และอ่านไฟล์ไม่ได้)")
            }

            if (repository.findBySlipKey(slipKey) != null) {
                return ImportResult.Duplicate
            }

            val ocrAndTime = readOcrAndTime(uri, thaiOcrOptions)
            if (ocrAndTime.ocr.isFailure) {
                val err = ocrAndTime.ocr.exceptionOrNull()
                return ImportResult.Failed(err?.message ?: err?.javaClass?.simpleName ?: "อ่าน OCR ไม่สำเร็จ")
            }

            val blocks = ocrAndTime.ocr.getOrDefault(emptyList())
            val lines = blocks.flatMap { it.lines }
            val thaiOcrLines = ocrAndTime.thaiOcr.getOrDefault(emptyList())
            val thaiLines = thaiOcrLines.map { it.text }

            val amount = SlipParser.parseAmount(lines)
            if (amount == null || amount <= 0L) {
                return ImportResult.NoAmount(uri)
            }

            val resolvedTime = TxnTimeResolver.resolve(
                lines = lines,
                imageTime = ocrAndTime.imageTime.getOrNull(),
                now = LocalDateTime.now(),
                thaiLines = thaiLines,
            )
            val sender = ThaiSlipParser.parseSender(thaiLines)
            val receiver = resolveReceiver(uri, thaiOcrLines, lines, thaiOcrOptions)
            val suggestion = suggestCategory(receiver)
            val category = suggestion?.category ?: UNCATEGORIZED

            val entity = TransactionEntity(
                slipKey = slipKey,
                txnTime = resolvedTime.dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                amountSatang = amount,
                category = category,
                receiver = receiver?.trim()?.ifEmpty { null },
                note = null,
                imageUri = uri.toString(),
            )

            when (repository.add(entity, sourceImage = uri)) {
                is TransactionRepository.AddResult.Added -> {
                    recordSenderIfPresent(sender)
                    ImportResult.Saved(
                        amountSatang = amount,
                        category = category,
                        categorySuggested = suggestion != null,
                        txnMonth = YearMonth.from(resolvedTime.dateTime),
                    )
                }
                TransactionRepository.AddResult.Duplicate -> ImportResult.Duplicate
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ImportResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * อ่านข้อมูลทั้งหมดของสลิป 1 ใบแบบคู่ขนานสำหรับหน้ายืนยัน (`SlipViewModel`)
     * รองรับ [fallbackSlipKey] กรณีฟื้นจาก process death แล้วสิทธิ์เปิดไฟล์ต้นฉบับหมดอายุ
     */
    suspend fun readForConfirm(
        uri: Uri,
        fallbackSlipKey: String? = null,
        suggestCategory: Boolean = true,
        thaiOcrOptions: ThaiOcrOptions = ThaiOcrOptions(),
    ): SlipReadResult = coroutineScope {
        val qrJob = async { attempt { QrReader.read(appContext, uri) } }
        val ocrJob = async { attempt { TextReader.read(appContext, uri) } }
        val thaiOcrJob = async { attempt { ThaiTextReader.readLines(appContext, uri, thaiOcrOptions) } }
        val timeJob = async { attempt { ImageTimeReader.read(appContext, uri) } }
        val hashJob = async {
            attempt {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use(SlipKey::sha256)
                }
            }
        }

        val qr = qrJob.await()
        val ocr = ocrJob.await()
        val thaiOcr = thaiOcrJob.await()
        val imageTime = timeJob.await()
        val hash = hashJob.await()

        val qrTexts = qr.getOrDefault(emptyList())
        val slipKey = SlipKey.of(qrTexts, hash.getOrNull()) ?: fallbackSlipKey
        val blocks = ocr.getOrDefault(emptyList())
        val lines = blocks.flatMap { it.lines }
        val thaiOcrLines = thaiOcr.getOrDefault(emptyList())
        val thaiLines = thaiOcrLines.map { it.text }

        val amount = SlipParser.parseAmount(lines)
        val resolvedTime = TxnTimeResolver.resolve(lines, imageTime.getOrNull(), LocalDateTime.now(), thaiLines)
        val sender = ThaiSlipParser.parseSender(thaiLines)
        val receiver = resolveReceiver(uri, thaiOcrLines, lines, thaiOcrOptions)
        val suggestion = if (suggestCategory) suggestCategory(receiver) else null

        val errors = listOfNotNull(
            qr.exceptionOrNull()?.let { "อ่าน QR ไม่สำเร็จ: ${it.message}" },
            ocr.exceptionOrNull()?.let { "OCR ไม่สำเร็จ: ${it.message}" },
            thaiOcr.exceptionOrNull()?.let { "OCR ภาษาไทยไม่สำเร็จ: ${it.message}" },
            imageTime.exceptionOrNull()?.let { "อ่านเวลาของไฟล์ไม่สำเร็จ: ${it.message}" },
            if (slipKey == null) "สร้างตัวกันซ้ำไม่ได้ (ไม่มี QR และอ่านไฟล์ไม่ได้) จึงบันทึกไม่ได้" else null,
        )

        SlipReadResult(
            slipKey = slipKey,
            qrTexts = qrTexts,
            ocrBlocks = blocks,
            thaiOcrLines = thaiLines,
            amountSatang = amount,
            resolvedTime = resolvedTime,
            receiver = receiver,
            sender = sender,
            categorySuggestion = suggestion,
            readErrors = errors,
        )
    }

    /**
     * เช็กงบของทุกเดือนที่มีรายจ่ายในชุดนี้ ทั้งงบรวมทั้งเดือน (C6 + E1) และงบรายหมวด (F5)
     * แสดงคำเตือนงบรวมก่อน แล้วตามด้วยคำเตือนงบรายหมวดของแต่ละเดือน (เฉพาะหมวดที่มีรายจ่ายในชุดนี้)
     * ถ้าอ่านงบหรือยอดไม่ได้ให้ข้าม เพื่อไม่ให้กระทบผลบันทึกที่สำเร็จแล้ว
     */
    suspend fun budgetAlerts(
        spendingMonths: Set<YearMonth>,
        spendingCategoriesByMonth: Map<YearMonth, Set<String>> = emptyMap(),
    ): List<String> {
        if (spendingMonths.isEmpty() && spendingCategoriesByMonth.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()

        val totalAlerts = if (spendingMonths.isNotEmpty()) {
            val budget = attempt { settings.monthlyBudgetSatang.first() }.getOrNull()
            if (budget != null && budget > 0L) {
                val spentByMonth = buildMap {
                    for (month in spendingMonths) {
                        attempt { repository.total(TimeRange.ofMonth(month, zone)) }
                            .getOrNull()
                            ?.let { put(month, it) }
                    }
                }
                BudgetAlertFormatter.format(spendingMonths, budget, spentByMonth)
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        val categoryAlerts = if (spendingCategoriesByMonth.isNotEmpty()) {
            val categoryBudgets = attempt { categoryRepository.observeBudgets().first() }.getOrNull().orEmpty()
            if (categoryBudgets.isNotEmpty()) {
                buildList {
                    for (month in spendingCategoriesByMonth.keys.sorted()) {
                        val touched = spendingCategoriesByMonth[month].orEmpty()
                        if (touched.none { it in categoryBudgets }) continue
                        val totals = attempt { repository.categoryTotals(TimeRange.ofMonth(month, zone)) }
                            .getOrNull() ?: continue
                        val spentByCategory = totals.associate { it.category to it.totalSatang }
                        addAll(CategoryBudgets.alerts(month, categoryBudgets, spentByCategory, touched))
                    }
                }
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        return totalAlerts + categoryAlerts
    }

    /**
     * กรองเฉพาะ Uri ที่ยังเปิดอ่านได้และยังไม่เคยบันทึกในฐานข้อมูล (E1)
     * ใช้ก่อนเปิดคิวตรวจเอง เพื่อตัดรูปที่ถูกลบหรือถูกบันทึกไปแล้วออก
     */
    suspend fun filterPendingReviewUris(uris: List<Uri>): List<Uri> = withContext(Dispatchers.IO) {
        val valid = mutableListOf<Uri>()
        for (uri in uris.distinct()) {
            if (!canOpenUri(uri)) continue
            val slipKey = readSlipKey(uri)
            if (slipKey == null || repository.findBySlipKey(slipKey) == null) {
                valid.add(uri)
            }
        }
        valid
    }

    private fun canOpenUri(uri: Uri): Boolean = try {
        appContext.contentResolver.openInputStream(uri)?.use { true } ?: false
    } catch (e: Exception) {
        false
    }

    private suspend fun readSlipKey(uri: Uri): String? {
        val qrTexts = attempt { QrReader.read(appContext, uri) }.getOrDefault(emptyList())
        return SlipKey.of(qrTexts, null) ?: computeSha256Key(uri)
    }

    private suspend fun resolveReceiver(
        uri: Uri,
        thaiOcrLines: List<OcrLine>,
        mlkitLines: List<OcrLine>,
        options: ThaiOcrOptions,
    ): String? {
        val debug = ReceiverResolver.resolveWithDebug(thaiOcrLines, mlkitLines)
        val choice = debug.choice ?: return null
        val lineBox = debug.thaiReceiverLine
        if (choice.source == ReceiverResolver.Source.THAI &&
            lineBox != null &&
            options.rereadReceiverLine &&
            ThaiSlipParser.shouldRereadReceiverLine(thaiOcrLines.map { it.text })
        ) {
            val rereadRaw = attempt {
                ThaiTextReader.readLineRegion(appContext, uri, lineBox)
            }.getOrNull()
            if (rereadRaw != null) {
                val isTrueMoney = ThaiSlipParser.hasArrowLine(thaiOcrLines.map { it.text })
                ThaiSlipParser.cleanReceiverLine(rereadRaw, isTrueMoney = isTrueMoney)?.let { return it }
            }
        }
        return choice.text
    }

    private suspend fun readOcrAndTime(uri: Uri, thaiOcrOptions: ThaiOcrOptions): OcrAndTimeResult = coroutineScope {
        val ocrJob = async { attempt { TextReader.read(appContext, uri) } }
        val thaiOcrJob = async { attempt { ThaiTextReader.readLines(appContext, uri, thaiOcrOptions) } }
        val timeJob = async { attempt { ImageTimeReader.read(appContext, uri) } }
        OcrAndTimeResult(
            ocr = ocrJob.await(),
            thaiOcr = thaiOcrJob.await(),
            imageTime = timeJob.await(),
        )
    }

    private suspend fun computeSha256Key(uri: Uri): String? {
        val hash = attempt {
            withContext(Dispatchers.IO) {
                appContext.contentResolver.openInputStream(uri)?.use(SlipKey::sha256)
            }
        }.getOrNull()
        return SlipKey.of(emptyList(), hash)
    }

    /** บันทึกสถิติชื่อผู้โอนหลังสลิปถูกบันทึกสำเร็จ (บันทึกเฉพาะเมื่อ parser อ่านชื่อผู้โอนได้) */
    suspend fun recordSenderIfPresent(sender: String?) {
        if (!sender.isNullOrBlank()) {
            attempt { settings.recordSender(sender) }
        }
    }

    private suspend fun suggestCategory(receiver: String?): CategorySuggestion? {
        if (receiver.isNullOrBlank()) return null
        val ownNames = attempt { settings.getOwnAccountNames() }.getOrDefault(emptyList())
        val senderCounts = attempt { settings.getSenderCounts() }.getOrDefault(emptyMap())
        val learnedOwnerKeys = OwnerNameLearner.learnOwner(senderCounts)
        val history = attempt { repository.receiverCategoryHistory() }.getOrDefault(emptyList())
        return CategorySuggester.suggest(
            receiver = receiver,
            ownAccountNames = ownNames,
            history = history,
            learnedOwnerKeys = learnedOwnerKeys,
        )
    }

    /** รันงานแล้วห่อผลเป็น Result โดยไม่กลืน CancellationException */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
}
