package com.chayakorn.sliptracker.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.DEFAULT_CATEGORIES
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

data class EditUiState(
    val isLoading: Boolean = true,
    val original: TransactionEntity? = null,   // ค่าเดิมในฐานข้อมูล (null = ยังโหลดไม่เสร็จ หรือไม่เจอ)
    val thumbnail: File? = null,               // รูปย่อของสลิปที่เก็บไว้ในแอป (A4) null = ไม่มี
    val notFound: Boolean = false,

    val amountText: String = "",
    val dateTime: LocalDateTime = LocalDateTime.now(),
    val receiver: String = "",
    val category: String? = null,
    val note: String = "",

    val isWorking: Boolean = false,            // กำลังบันทึก/ลบ
    val error: String? = null,
    val finishedMessage: String? = null,       // ไม่ null = เสร็จแล้ว ปิดหน้าจอได้
    val finishedByDelete: Boolean = false,     // true = จบเพราะลบ (หน้าก่อนหน้าจะแสดง Snackbar ให้เลิกทำได้)
) {
    /** ยอดเงินหน่วยสตางค์ที่แปลงจากช่องกรอก (null = ข้อความใช้ไม่ได้) */
    val amountSatang: Long? get() = AmountInput.parse(amountText)
    val canSave: Boolean get() = original != null && !isWorking && amountSatang != null
}

/**
 * ViewModel ของหน้าแก้ไข/ลบรายการ
 *
 * SavedStateHandle = กล่องเก็บค่าที่ระบบส่งมาให้ ViewModel
 * Navigation ใส่ argument ของ route (เช่น id จาก "edit/5") ไว้ในนี้ให้อัตโนมัติ
 * และค่าในนี้รอดแม้ระบบปิดแอปทิ้งตอนอยู่เบื้องหลัง (process death)
 */
@HiltViewModel
class EditViewModel @Inject constructor(
    private val repository: TransactionRepository,
    categoryRepository: CategoryRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val categories: StateFlow<List<String>> = categoryRepository.observeCategoryNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_CATEGORIES)

    // checkNotNull = ถ้าไม่มี id แปลว่าเรียกหน้านี้ผิดวิธี ให้ crash พร้อมข้อความชัด ๆ ดีกว่าทำงานผิดเงียบ ๆ
    private val id: Long = checkNotNull(savedStateHandle[ARG_ID]) { "EditViewModel ต้องมี argument \"$ARG_ID\"" }

    private val _uiState = MutableStateFlow(EditUiState())
    val uiState: StateFlow<EditUiState> = _uiState.asStateFlow()

    /** init = รันตอนสร้าง ViewModel (เหมือน constructor body ใน C#): โหลดรายการจากฐานข้อมูล */
    init {
        viewModelScope.launch {
            val tx = repository.findById(id)
            _uiState.value = if (tx == null) {
                EditUiState(isLoading = false, notFound = true)
            } else {
                // ถ้าเคยแก้ค้างไว้ก่อนแอปถูกระบบปิดทิ้ง ใช้ค่าที่แก้ไว้ แทนค่าในฐานข้อมูล
                val hasDraft = savedStateHandle.get<Boolean>(KEY_HAS_DRAFT) == true
                EditUiState(
                    isLoading = false,
                    original = tx,
                    thumbnail = repository.thumbnailOf(tx),
                    amountText = if (hasDraft) savedStateHandle[KEY_AMOUNT] ?: "" else AmountInput.formatForInput(tx.amountSatang),
                    dateTime = savedStateHandle.get<String>(KEY_DATE_TIME)?.takeIf { hasDraft }?.let(LocalDateTime::parse)
                        ?: tx.txnTime.toLocalDateTime(),
                    receiver = if (hasDraft) savedStateHandle[KEY_RECEIVER] ?: "" else tx.receiver.orEmpty(),
                    // "ไม่ระบุ" ไม่มีชิปให้เลือก จึงแปลงเป็น null (ไม่มีชิปไหนถูกเลือก)
                    category = if (hasDraft) savedStateHandle[KEY_CATEGORY] else tx.category.takeIf { it != UNCATEGORIZED },
                    note = if (hasDraft) savedStateHandle[KEY_NOTE] ?: "" else tx.note.orEmpty(),
                )
            }

            // หลังโหลดเสร็จ: สำเนาค่าในฟอร์มลง SavedStateHandle ทุกครั้งที่ผู้ใช้แก้
            _uiState.collect { state ->
                if (state.original == null || state.finishedMessage != null) return@collect
                savedStateHandle[KEY_HAS_DRAFT] = true
                savedStateHandle[KEY_AMOUNT] = state.amountText
                savedStateHandle[KEY_DATE_TIME] = state.dateTime.toString()
                savedStateHandle[KEY_RECEIVER] = state.receiver
                savedStateHandle[KEY_CATEGORY] = state.category
                savedStateHandle[KEY_NOTE] = state.note
            }
        }
    }

    fun onAmountChange(text: String) = _uiState.update { it.copy(amountText = text) }

    fun onDateChange(date: LocalDate) = _uiState.update { it.copy(dateTime = date.atTime(it.dateTime.toLocalTime())) }

    fun onTimeChange(hour: Int, minute: Int) =
        _uiState.update { it.copy(dateTime = it.dateTime.withHour(hour).withMinute(minute)) }

    fun onReceiverChange(text: String) = _uiState.update { it.copy(receiver = text) }

    fun onCategoryClick(category: String) =
        _uiState.update { it.copy(category = if (it.category == category) null else category) }

    fun onNoteChange(text: String) = _uiState.update { it.copy(note = text) }

    fun onSave() {
        val state = _uiState.value
        if (!state.canSave) return
        val original = state.original ?: return
        val amount = state.amountSatang ?: return

        // copy() = สร้างก้อนใหม่จากของเดิม เปลี่ยนเฉพาะฟิลด์ที่แก้ (id, slipKey, imageUri ฯลฯ คงเดิม)
        val updated = original.copy(
            amountSatang = amount,
            txnTime = state.dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            category = state.category ?: UNCATEGORIZED,
            receiver = state.receiver.trim().ifEmpty { null },
            note = state.note.trim().ifEmpty { null },
        )
        runWork(successMessage = "แก้ไขแล้ว: ${AmountInput.formatForDisplay(amount)} บาท") {
            repository.update(updated)
        }
    }

    fun onDelete() {
        val original = _uiState.value.original ?: return
        runWork(successMessage = "ลบรายการ ${AmountInput.formatForDisplay(original.amountSatang)} บาท แล้ว", isDelete = true) {
            repository.delete(original)
        }
    }

    /** ทำงานกับฐานข้อมูล แล้วตั้ง finishedMessage ถ้าสำเร็จ หรือ error ถ้าไม่สำเร็จ */
    private fun runWork(successMessage: String, isDelete: Boolean = false, work: suspend () -> Boolean) {
        _uiState.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            val ok = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            _uiState.update {
                if (ok) it.copy(isWorking = false, finishedMessage = successMessage, finishedByDelete = isDelete)
                else it.copy(isWorking = false, error = "ทำรายการไม่สำเร็จ (อาจถูกลบไปแล้ว)")
            }
        }
    }

    companion object {
        const val ARG_ID = "id"

        // key ของฟอร์มที่แก้ค้างไว้ใน SavedStateHandle
        private const val KEY_HAS_DRAFT = "draft"
        private const val KEY_AMOUNT = "draft_amount"
        private const val KEY_DATE_TIME = "draft_date_time"
        private const val KEY_RECEIVER = "draft_receiver"
        private const val KEY_CATEGORY = "draft_category"
        private const val KEY_NOTE = "draft_note"
    }
}
