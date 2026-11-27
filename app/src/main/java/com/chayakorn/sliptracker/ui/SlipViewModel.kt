package com.chayakorn.sliptracker.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.BatchSummary
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.CategorySource
import com.chayakorn.sliptracker.domain.CategorySuggester
import com.chayakorn.sliptracker.domain.ImageTime
import com.chayakorn.sliptracker.domain.OcrBlock
import com.chayakorn.sliptracker.domain.SlipKey
import com.chayakorn.sliptracker.domain.SlipParser
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.domain.ThaiSlipParser
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.TimeSource
import com.chayakorn.sliptracker.domain.TxnTimeResolver
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import com.chayakorn.sliptracker.domain.isSpending
import com.chayakorn.sliptracker.ml.ImageTimeReader
import com.chayakorn.sliptracker.ml.QrReader
import com.chayakorn.sliptracker.ml.TextReader
import com.chayakorn.sliptracker.ml.ThaiTextReader
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/**
 * ข้อมูลทั้งหมดที่หน้าจอต้องใช้ รวมไว้ในก้อนเดียว (เรียกว่า UI state)
 *
 * เป็น data class ที่ "แก้ไม่ได้" (ทุกฟิลด์เป็น val) ถ้าจะเปลี่ยนค่า ต้องสร้างก้อนใหม่ด้วย copy()
 */
data class SlipUiState(
    val imageUri: Uri? = null,
    val isProcessing: Boolean = false,
    val isSaving: Boolean = false,

    // คิวสลิป (ขั้นที่ 10): กำลังดูใบที่ queuePosition จากทั้งหมด queueSize ใบ
    val queuePosition: Int = 0,
    val queueSize: Int = 0,

    // ตัวกันบันทึกซ้ำ
    val slipKey: String? = null,
    val alreadySaved: TransactionEntity? = null,  // ไม่ null = สลิปนี้เคยบันทึกแล้ว

    // ฟอร์มที่ผู้ใช้แก้ได้
    val amountText: String = "",
    val dateTime: LocalDateTime? = null,
    val timeSource: TimeSource? = null,
    val receiver: String = "",
    val category: String? = null,
    val categorySource: CategorySource? = null,  // C4: บอกที่มาถ้าแอปเลือกหมวดล่วงหน้าให้
    val note: String = "",

    // ผลการอ่านดิบ (แสดงในส่วน "ข้อมูลที่อ่านได้" เพื่อตรวจสอบ)
    val qrTexts: List<String> = emptyList(),
    val ocrBlocks: List<OcrBlock> = emptyList(),
    val thaiOcrLines: List<String> = emptyList(),
    val readErrors: List<String> = emptyList(),

    // จบงานแล้ว (บันทึก/ข้าม/กลับ) → หน้าจอนี้ควรปิด และส่ง message กลับไปให้หน้าแรกแสดง
    val finished: Boolean = false,
    val message: String? = null,
) {
    /** ยอดเงินหน่วยสตางค์ที่แปลงจากช่องกรอก (null = ข้อความใช้ไม่ได้) */
    val amountSatang: Long? get() = AmountInput.parse(amountText)

    /** ยังมีใบถัดไปในคิวไหม (ใช้เปลี่ยนข้อความปุ่ม) */
    val hasNext: Boolean get() = queuePosition < queueSize

    val canSave: Boolean
        get() = !isProcessing && !isSaving && alreadySaved == null &&
            slipKey != null && amountSatang != null && dateTime != null
}

/** ค่าในฟอร์มที่ผู้ใช้แก้ไว้ เก็บไว้เติมกลับหลังแอปถูกระบบปิดทิ้ง */
private data class SlipDraft(
    val slipKey: String?,
    val amountText: String,
    val dateTime: LocalDateTime?,
    val timeSource: TimeSource?,
    val receiver: String,
    val category: String?,
    val categorySource: CategorySource?,
    val note: String,
)

/**
 * ViewModel = "สมอง" ของหน้าจอ เก็บ state และทำงานที่ไม่เกี่ยวกับการวาด
 * - รอดตอนหมุนจอ, งานใน viewModelScope ถูกยกเลิกเองเมื่อปิดหน้าจอจริง
 * - @HiltViewModel (D1) = Hilt ฉีด Repository, Settings, SavedStateHandle และ @ApplicationContext ให้
 *
 * SavedStateHandle (A5): ViewModel รอดตอนหมุนจอ แต่ "ไม่รอด" ถ้าระบบปิดแอปทิ้งตอนอยู่เบื้องหลัง
 * (process death เช่น เปิดกล้องหรือเกมแล้วหน่วยความจำไม่พอ) ค่าที่ใส่ใน SavedStateHandle
 * ระบบจะเก็บลงดิสก์ให้ และส่งคืนมาตอนผู้ใช้กลับมาที่แอป
 * ข้อจำกัด: เก็บได้เฉพาะข้อมูลเล็ก ๆ ที่แปลงเป็น Bundle ได้ (ตัวเลข, String, Uri, ArrayList ฯลฯ)
 */
@HiltViewModel
class SlipViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SlipUiState())
    val uiState: StateFlow<SlipUiState> = _uiState.asStateFlow()

    private var processJob: Job? = null

    // ----- คิวสลิป -----
    // ใช้งานผ่านตัวแปรธรรมดา และ "สำเนา" ลง SavedStateHandle ทุกครั้งที่เปลี่ยน (ดู saveProgress)
    private var queue: List<Uri> = emptyList()
    private var currentIndex = 0
    private var summary = BatchSummary()

    /** เดือนของสลิปรายจ่ายที่บันทึกในชุดนี้ ไว้เช็กงบตอนจบ (C6) */
    private var savedMonths: Set<YearMonth> = emptySet()

    /** ฟอร์มที่กู้คืนมา รอเติมกลับหลังอ่านสลิปใบปัจจุบันเสร็จ (null = ไม่มี) */
    private var pendingDraft: SlipDraft? = null

    init {
        restoreProgress()

        // ทุกครั้งที่ state เปลี่ยน ให้สำเนาค่าในฟอร์มลง SavedStateHandle
        // (collect = ฟัง Flow ไปเรื่อย ๆ จนกว่า ViewModel จะถูกล้าง)
        viewModelScope.launch {
            _uiState.collect { saveDraft(it) }
        }
    }

    /**
     * ผู้ใช้เลือกรูปมา 1 ใบหรือหลายใบ: เริ่มคิวใหม่ แล้วเปิดใบแรก
     * distinct() = ตัดรูปที่ซ้ำกันใน list ออก
     */
    fun onImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        queue = uris.distinct()
        currentIndex = 0
        summary = BatchSummary()
        savedMonths = emptySet()
        pendingDraft = null
        saveProgress()
        processCurrent()
    }

    /** ไปใบถัดไป ถ้าหมดคิวแล้วให้จบงานพร้อมข้อความสรุป */
    private fun goToNext() {
        currentIndex++
        if (currentIndex < queue.size) {
            saveProgress()
            processCurrent()
        } else {
            clearSavedState()  // จบคิวแล้ว ไม่ต้องกู้คืนอะไรอีก
            val months = savedMonths
            viewModelScope.launch {
                // ต่อข้อความเตือนงบ (ถ้ามี) ไว้บรรทัดถัดจากข้อความสรุป
                val message = (listOf(summary.toMessage()) + budgetAlerts(months)).joinToString("\n")
                _uiState.value = SlipUiState(finished = true, message = message)
            }
        }
    }

    /**
     * เช็กงบของทุกเดือนที่เพิ่งบันทึกสลิปไป (C6) คืนข้อความเตือนของเดือนที่ใช้ถึง 80% หรือเกินงบ
     * เช็กตอนจบทั้งชุด ไม่ใช่ทีละใบ จะได้ไม่เตือนซ้ำหลายรอบระหว่างบันทึกหลายใบ
     * ถ้าอ่านงบหรือยอดไม่ได้ ไม่ต้องเตือน (การบันทึกสำเร็จไปแล้ว ไม่ควรล้มเพราะเรื่องนี้)
     */
    private suspend fun budgetAlerts(months: Set<YearMonth>): List<String> {
        if (months.isEmpty()) return emptyList()
        val budget = attempt { settings.monthlyBudgetSatang.first() }.getOrNull() ?: return emptyList()
        return months.sorted().mapNotNull { month ->
            attempt {
                val spent = repository.total(TimeRange.ofMonth(month, ZoneId.systemDefault()))
                BudgetStatus.of(spent, budget)?.alertMessage(ThaiDateFormat.monthYear(month))
            }.getOrNull()
        }
    }

    // ----- บันทึก / กู้คืน (SavedStateHandle) -----

    /** สำเนาคิว ตำแหน่ง และผลสรุปที่นับไว้ */
    private fun saveProgress() {
        savedState[KEY_QUEUE] = ArrayList(queue)  // ต้องเป็น ArrayList ถึงจะใส่ Bundle ได้
        savedState[KEY_INDEX] = currentIndex
        savedState[KEY_SUM_SAVED] = summary.saved
        savedState[KEY_SUM_TOTAL] = summary.savedTotalSatang
        savedState[KEY_SUM_SKIPPED] = summary.skipped
        savedState[KEY_SUM_DUPLICATES] = summary.duplicates
        savedState[KEY_SUM_MONTHS] = ArrayList(savedMonths.map { it.toString() })  // เช่น "2026-11"
    }

    /** สำเนาค่าในฟอร์มของใบปัจจุบัน (ข้ามตอนยังไม่มีรูป หรือกำลังอ่านสลิป เพราะฟอร์มยังว่าง) */
    private fun saveDraft(state: SlipUiState) {
        if (state.imageUri == null || state.isProcessing) return
        savedState[KEY_DRAFT_INDEX] = currentIndex  // ฟอร์มนี้เป็นของใบที่เท่าไร
        savedState[KEY_DRAFT_SLIP_KEY] = state.slipKey
        savedState[KEY_DRAFT_AMOUNT] = state.amountText
        savedState[KEY_DRAFT_DATE_TIME] = state.dateTime?.toString()  // ISO เช่น "2026-11-20T19:43"
        savedState[KEY_DRAFT_TIME_SOURCE] = state.timeSource?.name
        savedState[KEY_DRAFT_RECEIVER] = state.receiver
        savedState[KEY_DRAFT_CATEGORY] = state.category
        savedState[KEY_DRAFT_CATEGORY_SOURCE] = state.categorySource?.name
        savedState[KEY_DRAFT_NOTE] = state.note
    }

    /** ตอนสร้าง ViewModel: ถ้ามีคิวค้างอยู่ (แปลว่าแอปเพิ่งถูกปิดทิ้ง) ให้ทำต่อจากเดิม */
    private fun restoreProgress() {
        val savedQueue: ArrayList<Uri> = savedState[KEY_QUEUE] ?: return
        val index: Int = savedState[KEY_INDEX] ?: return
        if (index !in savedQueue.indices) return

        queue = savedQueue
        currentIndex = index
        summary = BatchSummary(
            saved = savedState[KEY_SUM_SAVED] ?: 0,
            savedTotalSatang = savedState[KEY_SUM_TOTAL] ?: 0L,
            skipped = savedState[KEY_SUM_SKIPPED] ?: 0,
            duplicates = savedState[KEY_SUM_DUPLICATES] ?: 0,
        )
        savedMonths = savedState.get<ArrayList<String>>(KEY_SUM_MONTHS).orEmpty().map(YearMonth::parse).toSet()
        // ฟอร์มที่เก็บไว้ต้องเป็นของใบเดียวกันเท่านั้น
        if (savedState.get<Int>(KEY_DRAFT_INDEX) == index) {
            pendingDraft = SlipDraft(
                slipKey = savedState[KEY_DRAFT_SLIP_KEY],
                amountText = savedState[KEY_DRAFT_AMOUNT] ?: "",
                dateTime = savedState.get<String>(KEY_DRAFT_DATE_TIME)?.let(LocalDateTime::parse),
                timeSource = savedState.get<String>(KEY_DRAFT_TIME_SOURCE)?.let(TimeSource::valueOf),
                receiver = savedState[KEY_DRAFT_RECEIVER] ?: "",
                category = savedState[KEY_DRAFT_CATEGORY],
                categorySource = savedState.get<String>(KEY_DRAFT_CATEGORY_SOURCE)?.let(CategorySource::valueOf),
                note = savedState[KEY_DRAFT_NOTE] ?: "",
            )
        }
        processCurrent()
    }

    private fun clearSavedState() {
        savedState.keys().forEach { savedState.remove<Any>(it) }
    }

    /** อ่านสลิปใบปัจจุบันในคิว: ล้างฟอร์ม แล้วอ่าน QR, OCR, เวลาไฟล์, hash ของไฟล์ พร้อมกัน */
    private fun processCurrent() {
        val uri = queue[currentIndex]
        processJob?.cancel()
        _uiState.value = SlipUiState(
            imageUri = uri,
            isProcessing = true,
            queuePosition = currentIndex + 1,
            queueSize = queue.size,
        )

        processJob = viewModelScope.launch {
            val context = appContext

            val qrJob = async { attempt { QrReader.read(context, uri) } }
            val ocrJob = async { attempt { TextReader.read(context, uri) } }
            val thaiOcrJob = async { attempt { ThaiTextReader.read(context, uri) } }
            val timeJob = async { attempt { ImageTimeReader.read(context, uri) } }
            val hashJob = async {
                attempt {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use(SlipKey::sha256)
                    }
                }
            }

            val qr = qrJob.await()
            val ocr = ocrJob.await()
            val thaiOcr = thaiOcrJob.await()
            val imageTime: Result<ImageTime?> = timeJob.await()
            val hash = hashJob.await()

            // ฟอร์มที่กู้คืนมาจาก process death (ถ้ามี) ใช้ครั้งเดียวแล้วทิ้ง
            val draft = pendingDraft
            pendingDraft = null

            // กันซ้ำ: สร้าง key แล้วถามฐานข้อมูลว่าเคยบันทึกหรือยัง
            // ถ้าอ่านไฟล์ไม่ได้แล้ว (สิทธิ์ของ Photo Picker อาจหมดหลังแอปถูกปิด) ใช้ key ที่เคยคำนวณไว้แทน
            val qrTexts = qr.getOrDefault(emptyList())
            val slipKey = SlipKey.of(qrTexts, hash.getOrNull()) ?: draft?.slipKey
            val alreadySaved = slipKey?.let { repository.findBySlipKey(it) }

            val blocks = ocr.getOrDefault(emptyList())
            val lines = blocks.flatMap { it.lines }
            val thaiLines = thaiOcr.getOrDefault(emptyList())
            val amount = SlipParser.parseAmount(lines)
            val time = TxnTimeResolver.resolve(lines, imageTime.getOrNull(), LocalDateTime.now(), thaiLines)
            val receiver = ThaiSlipParser.parseReceiver(thaiLines)
            // C4: จัดหมวดอัตโนมัติจากชื่อบัญชีตัวเองและประวัติผู้รับ (ถ้าดึงข้อมูลไม่ได้ก็ข้าม ไม่ให้กระทบการบันทึก)
            val suggestion = if (draft == null && !receiver.isNullOrBlank()) {
                val ownNames = attempt { settings.getOwnAccountNames() }.getOrDefault(emptyList())
                val history = attempt { repository.receiverCategoryHistory() }.getOrDefault(emptyList())
                CategorySuggester.suggest(receiver, ownNames, history)
            } else {
                null
            }

            val errors = listOfNotNull(
                qr.exceptionOrNull()?.let { "อ่าน QR ไม่สำเร็จ: ${it.message}" },
                ocr.exceptionOrNull()?.let { "OCR ไม่สำเร็จ: ${it.message}" },
                thaiOcr.exceptionOrNull()?.let { "OCR ภาษาไทยไม่สำเร็จ: ${it.message}" },
                imageTime.exceptionOrNull()?.let { "อ่านเวลาของไฟล์ไม่สำเร็จ: ${it.message}" },
                if (slipKey == null) "สร้างตัวกันซ้ำไม่ได้ (ไม่มี QR และอ่านไฟล์ไม่ได้) จึงบันทึกไม่ได้" else null,
            )

            // ถ้ามีฟอร์มที่ผู้ใช้แก้ไว้ ใช้ค่านั้นแทนค่าที่แอปเดา
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    slipKey = slipKey,
                    alreadySaved = alreadySaved,
                    amountText = draft?.amountText ?: amount?.let(AmountInput::formatForInput).orEmpty(),
                    dateTime = draft?.dateTime ?: time.dateTime,
                    timeSource = draft?.timeSource ?: time.source,
                    receiver = draft?.receiver ?: receiver.orEmpty(),
                    category = if (draft != null) draft.category else suggestion?.category,
                    categorySource = if (draft != null) draft.categorySource else suggestion?.source,
                    note = draft?.note.orEmpty(),
                    qrTexts = qrTexts,
                    ocrBlocks = blocks,
                    thaiOcrLines = thaiLines,
                    readErrors = errors,
                )
            }
        }
    }

    // ----- เหตุการณ์จากฟอร์ม -----

    fun onAmountChange(text: String) = _uiState.update { it.copy(amountText = text) }

    fun onDateChange(date: LocalDate) = _uiState.update { state ->
        val old = state.dateTime ?: LocalDateTime.now()
        state.copy(dateTime = date.atTime(old.toLocalTime()), timeSource = TimeSource.MANUAL)
    }

    fun onTimeChange(hour: Int, minute: Int) = _uiState.update { state ->
        val old = state.dateTime ?: LocalDateTime.now()
        state.copy(dateTime = old.withHour(hour).withMinute(minute), timeSource = TimeSource.MANUAL)
    }

    fun onReceiverChange(text: String) = _uiState.update { it.copy(receiver = text) }

    fun onCategoryClick(category: String) = _uiState.update {
        it.copy(
            category = if (it.category == category) null else category,
            categorySource = null,  // ผู้ใช้เลือกเองแล้ว ล้างป้าย "เลือกให้จากครั้งก่อน"
        )
    }

    fun onNoteChange(text: String) = _uiState.update { it.copy(note = text) }

    /** ข้ามใบนี้ (หรือกด "ถัดไป" ที่สลิปซ้ำ) แล้วไปใบถัดไป */
    fun onSkip() {
        if (queue.isEmpty()) return
        processJob?.cancel()
        summary = if (_uiState.value.alreadySaved != null) summary.withDuplicate() else summary.withSkipped()
        goToNext()
    }

    /** บันทึกลงฐานข้อมูล */
    fun onSave() {
        val state = _uiState.value
        if (!state.canSave) return  // กันกดตอนข้อมูลยังไม่ครบ หรือกดซ้ำตอนกำลังบันทึก
        val amount = state.amountSatang ?: return
        val dateTime = state.dateTime ?: return
        val slipKey = state.slipKey ?: return

        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            val entity = TransactionEntity(
                slipKey = slipKey,
                // LocalDateTime (ไม่มี time zone) → epoch millis โดยถือว่าเป็นเวลาท้องถิ่นของเครื่อง
                txnTime = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                amountSatang = amount,
                category = state.category ?: UNCATEGORIZED,
                receiver = state.receiver.trim().ifEmpty { null },
                note = state.note.trim().ifEmpty { null },
                imageUri = state.imageUri?.toString(),
            )

            summary = try {
                // ส่งรูปสลิปไปด้วย Repository จะทำรูปย่อเก็บไว้ในแอป (A4)
                when (repository.add(entity, sourceImage = state.imageUri)) {
                    is TransactionRepository.AddResult.Added -> {
                        // โอนเข้าบัญชีตัวเองไม่กระทบงบ จึงไม่ต้องเช็กงบของเดือนนั้นเพราะสลิปใบนี้
                        if (isSpending(entity.category)) savedMonths = savedMonths + YearMonth.from(dateTime)
                        summary.withSaved(amount)
                    }
                    TransactionRepository.AddResult.Duplicate -> summary.withDuplicate()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // บันทึกไม่สำเร็จ: คงฟอร์มไว้ให้ลองใหม่
                _uiState.update { it.copy(isSaving = false, readErrors = it.readErrors + "บันทึกไม่สำเร็จ: ${e.message}") }
                return@launch
            }

            goToNext()
        }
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

    /** ชื่อ key ใน SavedStateHandle (private const = ค่าคงที่ใช้ได้เฉพาะในคลาสนี้) */
    private companion object {
        const val KEY_QUEUE = "queue"
        const val KEY_INDEX = "index"
        const val KEY_SUM_SAVED = "sum_saved"
        const val KEY_SUM_TOTAL = "sum_total"
        const val KEY_SUM_SKIPPED = "sum_skipped"
        const val KEY_SUM_DUPLICATES = "sum_duplicates"
        const val KEY_SUM_MONTHS = "sum_months"
        const val KEY_DRAFT_INDEX = "draft_index"
        const val KEY_DRAFT_SLIP_KEY = "draft_slip_key"
        const val KEY_DRAFT_AMOUNT = "draft_amount"
        const val KEY_DRAFT_DATE_TIME = "draft_date_time"
        const val KEY_DRAFT_TIME_SOURCE = "draft_time_source"
        const val KEY_DRAFT_RECEIVER = "draft_receiver"
        const val KEY_DRAFT_CATEGORY = "draft_category"
        const val KEY_DRAFT_CATEGORY_SOURCE = "draft_category_source"
        const val KEY_DRAFT_NOTE = "draft_note"
    }
}

/** epoch millis → LocalDateTime ตามเวลาท้องถิ่นของเครื่อง (ใช้แสดงรายการที่บันทึกแล้ว) */
fun Long.toLocalDateTime(): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
