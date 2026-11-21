package com.chayakorn.sliptracker.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.SlipTrackerApp
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.BatchSummary
import com.chayakorn.sliptracker.domain.ImageTime
import com.chayakorn.sliptracker.domain.OcrBlock
import com.chayakorn.sliptracker.domain.SlipKey
import com.chayakorn.sliptracker.domain.SlipParser
import com.chayakorn.sliptracker.domain.TimeSource
import com.chayakorn.sliptracker.domain.TxnTimeResolver
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import com.chayakorn.sliptracker.ml.ImageTimeReader
import com.chayakorn.sliptracker.ml.QrReader
import com.chayakorn.sliptracker.ml.TextReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
    val category: String? = null,
    val note: String = "",

    // ผลการอ่านดิบ (แสดงในส่วน "ข้อมูลที่อ่านได้" เพื่อตรวจสอบ)
    val qrTexts: List<String> = emptyList(),
    val ocrBlocks: List<OcrBlock> = emptyList(),
    val readErrors: List<String> = emptyList(),

    // จบงานแล้ว (บันทึก/ข้าม/กลับ) → หน้าจอนี้ควรปิด และส่ง message กลับไปให้หน้าแรกแสดง
    val finished: Boolean = false,
    val message: String? = null,
) {
    val amount: Double? get() = AmountInput.parse(amountText)

    /** ยังมีใบถัดไปในคิวไหม (ใช้เปลี่ยนข้อความปุ่ม) */
    val hasNext: Boolean get() = queuePosition < queueSize

    val canSave: Boolean
        get() = !isProcessing && !isSaving && alreadySaved == null &&
            slipKey != null && amount != null && dateTime != null
}

/**
 * ViewModel = "สมอง" ของหน้าจอ เก็บ state และทำงานที่ไม่เกี่ยวกับการวาด
 * - รอดตอนหมุนจอ, งานใน viewModelScope ถูกยกเลิกเองเมื่อปิดหน้าจอจริง
 * - AndroidViewModel = เข้าถึง Application ได้ (ML Kit ต้องใช้ Context, และฐานข้อมูลอยู่ใน SlipTrackerApp)
 */
class SlipViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: TransactionRepository =
        (application as SlipTrackerApp).transactionRepository

    private val _uiState = MutableStateFlow(SlipUiState())
    val uiState: StateFlow<SlipUiState> = _uiState.asStateFlow()

    private var processJob: Job? = null

    // ----- คิวสลิป -----
    // เก็บเป็นตัวแปรธรรมดาใน ViewModel ได้ เพราะหน้าจอไม่ต้องวาดจากค่าพวกนี้โดยตรง
    // (หน้าจอเห็นแค่ queuePosition / queueSize ใน SlipUiState) และ ViewModel รอดตอนหมุนจออยู่แล้ว
    private var queue: List<Uri> = emptyList()
    private var currentIndex = 0
    private var summary = BatchSummary()

    /**
     * ผู้ใช้เลือกรูปมา 1 ใบหรือหลายใบ: เริ่มคิวใหม่ แล้วเปิดใบแรก
     * distinct() = ตัดรูปที่ซ้ำกันใน list ออก
     */
    fun onImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        queue = uris.distinct()
        currentIndex = 0
        summary = BatchSummary()
        processCurrent()
    }

    /** ไปใบถัดไป ถ้าหมดคิวแล้วให้จบงานพร้อมข้อความสรุป */
    private fun goToNext() {
        currentIndex++
        if (currentIndex < queue.size) {
            processCurrent()
        } else {
            _uiState.value = SlipUiState(finished = true, message = summary.toMessage())
        }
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
            val context = getApplication<Application>()

            val qrJob = async { attempt { QrReader.read(context, uri) } }
            val ocrJob = async { attempt { TextReader.read(context, uri) } }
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
            val imageTime: Result<ImageTime?> = timeJob.await()
            val hash = hashJob.await()

            // กันซ้ำ: สร้าง key แล้วถามฐานข้อมูลว่าเคยบันทึกหรือยัง
            val qrTexts = qr.getOrDefault(emptyList())
            val slipKey = SlipKey.of(qrTexts, hash.getOrNull())
            val alreadySaved = slipKey?.let { repository.findBySlipKey(it) }

            val blocks = ocr.getOrDefault(emptyList())
            val lines = blocks.flatMap { it.lines }
            val amount = SlipParser.parseAmount(lines)
            val time = TxnTimeResolver.resolve(lines, imageTime.getOrNull(), LocalDateTime.now())

            val errors = listOfNotNull(
                qr.exceptionOrNull()?.let { "อ่าน QR ไม่สำเร็จ: ${it.message}" },
                ocr.exceptionOrNull()?.let { "OCR ไม่สำเร็จ: ${it.message}" },
                imageTime.exceptionOrNull()?.let { "อ่านเวลาของไฟล์ไม่สำเร็จ: ${it.message}" },
                if (slipKey == null) "สร้างตัวกันซ้ำไม่ได้ (ไม่มี QR และอ่านไฟล์ไม่ได้) จึงบันทึกไม่ได้" else null,
            )

            _uiState.update {
                it.copy(
                    isProcessing = false,
                    slipKey = slipKey,
                    alreadySaved = alreadySaved,
                    amountText = amount?.let(AmountInput::formatForInput).orEmpty(),
                    dateTime = time.dateTime,
                    timeSource = time.source,
                    qrTexts = qrTexts,
                    ocrBlocks = blocks,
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

    fun onCategoryClick(category: String) = _uiState.update {
        it.copy(category = if (it.category == category) null else category)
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
        val amount = state.amount ?: return
        val dateTime = state.dateTime ?: return
        val slipKey = state.slipKey ?: return

        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            val entity = TransactionEntity(
                slipKey = slipKey,
                // LocalDateTime (ไม่มี time zone) → epoch millis โดยถือว่าเป็นเวลาท้องถิ่นของเครื่อง
                txnTime = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                amount = amount,
                category = state.category ?: UNCATEGORIZED,
                note = state.note.trim().ifEmpty { null },
                imageUri = state.imageUri?.toString(),
            )

            summary = try {
                when (repository.add(entity)) {
                    is TransactionRepository.AddResult.Added -> summary.withSaved(amount)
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
}

val DISPLAY_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** epoch millis → LocalDateTime ตามเวลาท้องถิ่นของเครื่อง (ใช้แสดงรายการที่บันทึกแล้ว) */
fun Long.toLocalDateTime(): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
