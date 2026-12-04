package com.chayakorn.sliptracker.ui

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.AutoImportSummary
import com.chayakorn.sliptracker.domain.BatchSummary
import com.chayakorn.sliptracker.domain.CategorySource
import com.chayakorn.sliptracker.domain.DEFAULT_CATEGORIES
import com.chayakorn.sliptracker.domain.OcrBlock
import com.chayakorn.sliptracker.domain.TimeSource
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import com.chayakorn.sliptracker.domain.isSpending
import com.chayakorn.sliptracker.ml.SlipImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    val isBatchImporting: Boolean = false,
    val batchStatusMessage: String? = null,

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
    val parsedSender: String? = null,
    val readErrors: List<String> = emptyList(),

    // จบงานแล้ว (บันทึก/ข้าม/กลับ) → หน้าจอนี้ควรปิด และส่ง message กลับไปให้หน้าแรกแสดง
    val finished: Boolean = false,
    val message: String? = null,
) {
    /** ยอดเงินหน่วยสตางค์ที่แปลงจากช่องกรอก (null = ข้อความใช้ไม่ได้) */
    val amountSatang: Long? get() = AmountInput.parse(amountText)

    /** ยังมีใบถัดไปในคิวไหม (ใช้เปลี่ยนข้อความปุ่ม และแสดงปุ่ม "บันทึกที่เหลือทั้งหมด") */
    val hasNext: Boolean get() = queuePosition < queueSize

    val canSave: Boolean
        get() = !isProcessing && !isSaving && !isBatchImporting && alreadySaved == null &&
            slipKey != null && amountSatang != null && dateTime != null
}

/** ค่าในฟอร์มที่ผู้ใช้แก้ไว้ เก็บไว้เติมกลับหลังแอปถูกระบบปิดทิ้ง */
private data class SlipDraft(
    val slipKey: String?,
    val amountText: String,
    val dateTime: LocalDateTime?,
    val timeSource: TimeSource?,
    val receiver: String,
    val parsedSender: String?,
    val category: String?,
    val categorySource: CategorySource?,
    val note: String,
)

/**
 * ViewModel = "สมอง" ของหน้าจอ เก็บ state และทำงานที่ไม่เกี่ยวกับการวาด
 * - รอดตอนหมุนจอ, งานใน viewModelScope ถูกยกเลิกเองเมื่อปิดหน้าจอจริง
 * - @HiltViewModel (D1) = Hilt ฉีด Repository, SlipImporter และ SavedStateHandle ให้
 */
@HiltViewModel
class SlipViewModel @Inject constructor(
    private val repository: TransactionRepository,
    categoryRepository: CategoryRepository,
    private val slipImporter: SlipImporter,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    val categories: StateFlow<List<String>> = categoryRepository.observeCategoryNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_CATEGORIES)

    private val _uiState = MutableStateFlow(SlipUiState())
    val uiState: StateFlow<SlipUiState> = _uiState.asStateFlow()

    private var processJob: Job? = null

    // ----- คิวสลิป -----
    // ใช้งานผ่านตัวแปรธรรมดา และ "สำเนา" ลง SavedStateHandle ทุกครั้งที่เปลี่ยน (ดู saveProgress)
    private var queue: List<Uri> = emptyList()
    private var currentIndex = 0
    private var summary = BatchSummary()
    private var autoSummary = AutoImportSummary()
    private var usedAutoImport = false
    private var batchBanner: String? = null

    /** เดือนของสลิปรายจ่ายที่บันทึกในชุดนี้ ไว้เช็กงบตอนจบ (C6) */
    private var savedMonths: Set<YearMonth> = emptySet()

    /** หมวดรายจ่ายที่บันทึกในชุดนี้แยกตามเดือน ไว้เช็กงบรายหมวดตอนจบ (F5) */
    private var savedCategoriesByMonth: Map<YearMonth, Set<String>> = emptyMap()

    /** ฟอร์มที่กู้คืนมา รอเติมกลับหลังอ่านสลิปใบปัจจุบันเสร็จ (null = ไม่มี) */
    private var pendingDraft: SlipDraft? = null

    init {
        restoreProgress()

        // ทุกครั้งที่ state เปลี่ยน ให้สำเนาค่าในฟอร์มลง SavedStateHandle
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
        autoSummary = AutoImportSummary()
        usedAutoImport = false
        batchBanner = null
        savedMonths = emptySet()
        savedCategoriesByMonth = emptyMap()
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
            finishWithSummary()
        }
    }

    private fun finishWithSummary() {
        clearSavedState()  // จบคิวแล้ว ไม่ต้องกู้คืนอะไรอีก
        val months = if (usedAutoImport) autoSummary.spendingMonths else savedMonths
        val categoriesByMonth = if (usedAutoImport) autoSummary.spendingCategoriesByMonth else savedCategoriesByMonth
        val summaryLine = if (usedAutoImport) autoSummary.toMessage() else summary.toMessage()
        viewModelScope.launch {
            // ต่อข้อความเตือนงบ (ถ้ามี) ไว้บรรทัดถัดจากข้อความสรุป
            val message = (listOf(summaryLine) + slipImporter.budgetAlerts(months, categoriesByMonth)).joinToString("\n")
            _uiState.value = SlipUiState(finished = true, message = message)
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
        savedState[KEY_SUM_CATEGORIES_BY_MONTH] = encodeCategoriesByMonth(savedCategoriesByMonth)
        savedState[KEY_USED_AUTO_IMPORT] = usedAutoImport
        savedState[KEY_AUTO_SAVED] = autoSummary.saved
        savedState[KEY_AUTO_TOTAL] = autoSummary.savedTotalSatang
        savedState[KEY_AUTO_UNCATEGORIZED] = autoSummary.uncategorized
        savedState[KEY_AUTO_DUPLICATES] = autoSummary.duplicates
        savedState[KEY_AUTO_NO_AMOUNT] = autoSummary.noAmount
        savedState[KEY_AUTO_FAILED] = autoSummary.failed
        savedState[KEY_AUTO_SKIPPED] = autoSummary.skipped
        savedState[KEY_AUTO_MONTHS] = ArrayList(autoSummary.spendingMonths.map { it.toString() })
        savedState[KEY_AUTO_CATEGORIES_BY_MONTH] = encodeCategoriesByMonth(autoSummary.spendingCategoriesByMonth)
        savedState[KEY_BATCH_BANNER] = batchBanner
    }

    /** สำเนาค่าในฟอร์มของใบปัจจุบัน (ข้ามตอนยังไม่มีรูป หรือกำลังอ่านสลิป เพราะฟอร์มยังว่าง) */
    private fun saveDraft(state: SlipUiState) {
        if (state.imageUri == null || state.isProcessing || state.isBatchImporting) return
        savedState[KEY_DRAFT_INDEX] = currentIndex  // ฟอร์มนี้เป็นของใบที่เท่าไร
        savedState[KEY_DRAFT_SLIP_KEY] = state.slipKey
        savedState[KEY_DRAFT_AMOUNT] = state.amountText
        savedState[KEY_DRAFT_DATE_TIME] = state.dateTime?.toString()  // ISO เช่น "2026-11-20T19:43"
        savedState[KEY_DRAFT_TIME_SOURCE] = state.timeSource?.name
        savedState[KEY_DRAFT_RECEIVER] = state.receiver
        savedState[KEY_DRAFT_SENDER] = state.parsedSender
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
        savedCategoriesByMonth = decodeCategoriesByMonth(savedState.get<ArrayList<String>>(KEY_SUM_CATEGORIES_BY_MONTH))
        usedAutoImport = savedState[KEY_USED_AUTO_IMPORT] ?: false
        autoSummary = AutoImportSummary(
            saved = savedState[KEY_AUTO_SAVED] ?: 0,
            savedTotalSatang = savedState[KEY_AUTO_TOTAL] ?: 0L,
            uncategorized = savedState[KEY_AUTO_UNCATEGORIZED] ?: 0,
            duplicates = savedState[KEY_AUTO_DUPLICATES] ?: 0,
            noAmount = savedState[KEY_AUTO_NO_AMOUNT] ?: 0,
            failed = savedState[KEY_AUTO_FAILED] ?: 0,
            skipped = savedState[KEY_AUTO_SKIPPED] ?: 0,
            spendingMonths = savedState.get<ArrayList<String>>(KEY_AUTO_MONTHS).orEmpty().map(YearMonth::parse).toSet(),
            spendingCategoriesByMonth = decodeCategoriesByMonth(savedState.get<ArrayList<String>>(KEY_AUTO_CATEGORIES_BY_MONTH)),
        )
        batchBanner = savedState[KEY_BATCH_BANNER]

        // ฟอร์มที่เก็บไว้ต้องเป็นของใบเดียวกันเท่านั้น
        if (savedState.get<Int>(KEY_DRAFT_INDEX) == index) {
            pendingDraft = SlipDraft(
                slipKey = savedState[KEY_DRAFT_SLIP_KEY],
                amountText = savedState[KEY_DRAFT_AMOUNT] ?: "",
                dateTime = savedState.get<String>(KEY_DRAFT_DATE_TIME)?.let(LocalDateTime::parse),
                timeSource = savedState.get<String>(KEY_DRAFT_TIME_SOURCE)?.let(TimeSource::valueOf),
                receiver = savedState[KEY_DRAFT_RECEIVER] ?: "",
                parsedSender = savedState[KEY_DRAFT_SENDER],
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

    /** อ่านสลิปใบปัจจุบันในคิวผ่าน [SlipImporter.readForConfirm] (ใช้โค้ดอ่านร่วมกัน) */
    private fun processCurrent() {
        val uri = queue[currentIndex]
        processJob?.cancel()
        _uiState.value = SlipUiState(
            imageUri = uri,
            isProcessing = true,
            batchStatusMessage = batchBanner,
            queuePosition = currentIndex + 1,
            queueSize = queue.size,
        )

        processJob = viewModelScope.launch {
            // ฟอร์มที่กู้คืนมาจาก process death (ถ้ามี) ใช้ครั้งเดียวแล้วทิ้ง
            val draft = pendingDraft
            pendingDraft = null

            val read = slipImporter.readForConfirm(
                uri = uri,
                fallbackSlipKey = draft?.slipKey,
                suggestCategory = draft == null,
            )
            val alreadySaved = read.slipKey?.let { repository.findBySlipKey(it) }

            // ถ้ามีฟอร์มที่ผู้ใช้แก้ไว้ ใช้ค่านั้นแทนค่าที่แอปเดา
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    slipKey = read.slipKey,
                    alreadySaved = alreadySaved,
                    amountText = draft?.amountText ?: read.amountSatang?.let(AmountInput::formatForInput).orEmpty(),
                    dateTime = draft?.dateTime ?: read.resolvedTime.dateTime,
                    timeSource = draft?.timeSource ?: read.resolvedTime.source,
                    receiver = draft?.receiver ?: read.receiver.orEmpty(),
                    parsedSender = if (draft != null) draft.parsedSender else read.sender,
                    category = if (draft != null) draft.category else read.categorySuggestion?.category,
                    categorySource = if (draft != null) draft.categorySource else read.categorySuggestion?.source,
                    note = draft?.note.orEmpty(),
                    qrTexts = read.qrTexts,
                    ocrBlocks = read.ocrBlocks,
                    thaiOcrLines = read.thaiOcrLines,
                    readErrors = read.readErrors,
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
        if (queue.isEmpty() || _uiState.value.isBatchImporting) return
        processJob?.cancel()
        if (_uiState.value.alreadySaved != null) {
            summary = summary.withDuplicate()
            autoSummary = autoSummary.withDuplicate()
        } else {
            summary = summary.withSkipped()
            autoSummary = autoSummary.withSkipped()
        }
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
                txnTime = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                amountSatang = amount,
                category = state.category ?: UNCATEGORIZED,
                receiver = state.receiver.trim().ifEmpty { null },
                note = state.note.trim().ifEmpty { null },
                imageUri = state.imageUri?.toString(),
            )

            try {
                when (repository.add(entity, sourceImage = state.imageUri)) {
                    is TransactionRepository.AddResult.Added -> {
                        slipImporter.recordSenderIfPresent(state.parsedSender)
                        val month = YearMonth.from(dateTime)
                        if (isSpending(entity.category)) {
                            savedMonths = savedMonths + month
                            if (entity.category != UNCATEGORIZED) {
                                val existing = savedCategoriesByMonth[month].orEmpty()
                                savedCategoriesByMonth = savedCategoriesByMonth + (month to (existing + entity.category))
                            }
                        }
                        summary = summary.withSaved(amount)
                        autoSummary = autoSummary.withSaved(amount, entity.category, month)
                    }
                    TransactionRepository.AddResult.Duplicate -> {
                        summary = summary.withDuplicate()
                        autoSummary = autoSummary.withDuplicate()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, readErrors = it.readErrors + "บันทึกไม่สำเร็จ: ${e.message}") }
                return@launch
            }

            goToNext()
        }
    }

    /**
     * บันทึกที่เหลือทั้งหมด (E1):
     * 1. ถ้าใบปัจจุบันฟอร์มถูกต้อง → บันทึกตามค่าในฟอร์ม (ถ้าเคยบันทึกแล้วนับเป็นซ้ำ)
     *    ถ้าใบปัจจุบันยอดยังไม่ถูกต้อง → เก็บไว้ในรายการที่ต้องตรวจเอง (ห้ามบันทึก 0 บาท)
     * 2. นำเข้าใบที่เหลือทั้งหมดในคิวด้วย [SlipImporter.importSlip]
     * 3. ใบที่อ่านยอดไม่ได้ให้อยู่ในคิวเพื่อให้ผู้ใช้ตรวจเองต่อ; ถ้าไม่มีใบค้างให้จบงานพร้อมสรุปผล
     */
    fun onSaveAllRemaining() {
        val state = _uiState.value
        if (state.isProcessing || state.isSaving || state.isBatchImporting || !state.hasNext) return
        val currentUri = state.imageUri ?: return
        val remainingUris = queue.drop(currentIndex + 1)

        _uiState.update {
            it.copy(
                isBatchImporting = true,
                batchStatusMessage = "กำลังบันทึกสลิป...",
            )
        }

        viewModelScope.launch {
            val manualReviewUris = mutableListOf<Uri>()

            // 1. จัดการใบปัจจุบัน
            val amount = state.amountSatang
            val dateTime = state.dateTime
            val slipKey = state.slipKey
            if (state.alreadySaved != null) {
                autoSummary = autoSummary.withDuplicate()
            } else if (state.canSave && amount != null && dateTime != null && slipKey != null) {
                val entity = TransactionEntity(
                    slipKey = slipKey,
                    txnTime = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    amountSatang = amount,
                    category = state.category ?: UNCATEGORIZED,
                    receiver = state.receiver.trim().ifEmpty { null },
                    note = state.note.trim().ifEmpty { null },
                    imageUri = currentUri.toString(),
                )
                try {
                    when (repository.add(entity, sourceImage = currentUri)) {
                        is TransactionRepository.AddResult.Added -> {
                            slipImporter.recordSenderIfPresent(state.parsedSender)
                            autoSummary = autoSummary.withSaved(amount, entity.category, YearMonth.from(dateTime))
                        }
                        TransactionRepository.AddResult.Duplicate -> {
                            autoSummary = autoSummary.withDuplicate()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            isBatchImporting = false,
                            batchStatusMessage = batchBanner,
                            readErrors = it.readErrors + "บันทึกไม่สำเร็จ: ${e.message}",
                        )
                    }
                    return@launch
                }
            } else {
                // ฟอร์มยังไม่สมบูรณ์ (เช่น ยังไม่มีจำนวนเงิน): เก็บไว้ให้ผู้ใช้ตรวจเอง
                manualReviewUris.add(currentUri)
            }

            // 2. นำเข้าใบที่เหลือด้วย SlipImporter
            for ((idx, uri) in remainingUris.withIndex()) {
                val step = idx + 1
                _uiState.update {
                    it.copy(batchStatusMessage = "กำลังอ่านและบันทึก $step/${remainingUris.size}…")
                }
                val result = slipImporter.importSlip(uri)
                if (result is SlipImporter.ImportResult.NoAmount) {
                    manualReviewUris.add(result.uri)
                } else {
                    autoSummary = autoSummary.record(result.toDomainOutcome())
                }
            }

            usedAutoImport = true

            // 3. ถ้ามีใบอ่านยอดไม่ได้ ให้ค้างไว้ในคิวเพื่อให้ตรวจเองต่อ; ถ้าไม่มี ให้จบงานทันที
            if (manualReviewUris.isEmpty()) {
                finishWithSummary()
            } else {
                queue = manualReviewUris
                currentIndex = 0
                pendingDraft = null
                batchBanner = buildString {
                    append("บันทึกแล้ว ${autoSummary.saved} ใบ")
                    if (autoSummary.uncategorized > 0) append(" · รอเลือกหมวด ${autoSummary.uncategorized} ใบ")
                    if (autoSummary.duplicates > 0) append(" · ซ้ำ ${autoSummary.duplicates} ใบ")
                    append(" · เหลือ ${manualReviewUris.size} ใบที่อ่านยอดไม่ได้ให้ตรวจสอบ")
                }
                saveProgress()
                processCurrent()
            }
        }
    }

    private fun encodeCategoriesByMonth(map: Map<YearMonth, Set<String>>): ArrayList<String> =
        ArrayList(map.flatMap { (month, cats) -> cats.map { "$month\t$it" } })

    private fun decodeCategoriesByMonth(entries: List<String>?): Map<YearMonth, Set<String>> {
        if (entries.isNullOrEmpty()) return emptyMap()
        val result = mutableMapOf<YearMonth, MutableSet<String>>()
        for (entry in entries) {
            val tab = entry.indexOf('\t')
            if (tab <= 0) continue
            val month = runCatching { YearMonth.parse(entry.substring(0, tab)) }.getOrNull() ?: continue
            val category = entry.substring(tab + 1)
            if (category.isNotEmpty()) {
                result.getOrPut(month) { mutableSetOf() }.add(category)
            }
        }
        return result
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
        const val KEY_SUM_CATEGORIES_BY_MONTH = "sum_categories_by_month"
        const val KEY_USED_AUTO_IMPORT = "used_auto_import"
        const val KEY_AUTO_SAVED = "auto_saved"
        const val KEY_AUTO_TOTAL = "auto_total"
        const val KEY_AUTO_UNCATEGORIZED = "auto_uncategorized"
        const val KEY_AUTO_DUPLICATES = "auto_duplicates"
        const val KEY_AUTO_NO_AMOUNT = "auto_no_amount"
        const val KEY_AUTO_FAILED = "auto_failed"
        const val KEY_AUTO_SKIPPED = "auto_skipped"
        const val KEY_AUTO_MONTHS = "auto_months"
        const val KEY_AUTO_CATEGORIES_BY_MONTH = "auto_categories_by_month"
        const val KEY_BATCH_BANNER = "batch_banner"
        const val KEY_DRAFT_INDEX = "draft_index"
        const val KEY_DRAFT_SLIP_KEY = "draft_slip_key"
        const val KEY_DRAFT_AMOUNT = "draft_amount"
        const val KEY_DRAFT_DATE_TIME = "draft_date_time"
        const val KEY_DRAFT_TIME_SOURCE = "draft_time_source"
        const val KEY_DRAFT_RECEIVER = "draft_receiver"
        const val KEY_DRAFT_SENDER = "draft_sender"
        const val KEY_DRAFT_CATEGORY = "draft_category"
        const val KEY_DRAFT_CATEGORY_SOURCE = "draft_category_source"
        const val KEY_DRAFT_NOTE = "draft_note"
    }
}

/** epoch millis → LocalDateTime ตามเวลาท้องถิ่นของเครื่อง (ใช้แสดงรายการที่บันทึกแล้ว) */
fun Long.toLocalDateTime(): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
