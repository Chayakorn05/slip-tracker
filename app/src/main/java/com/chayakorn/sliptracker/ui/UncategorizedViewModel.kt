package com.chayakorn.sliptracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.DEFAULT_CATEGORIES
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel ของหน้ารายการ "รอเลือกหมวด" (E1)
 *
 * แสดงเฉพาะรายการที่ category == "ไม่ระบุ" เรียงจากใหม่สุดไปเก่าสุด
 * เมื่อผู้ใช้เลือกหมวดให้รายการไหน Room จะ emit รายการใหม่โดยตัดรายการนั้นออกให้ทันที
 */
@HiltViewModel
class UncategorizedViewModel @Inject constructor(
    private val repository: TransactionRepository,
    categoryRepository: CategoryRepository,
) : ViewModel() {

    val categories: StateFlow<List<String>> = categoryRepository.observeCategoryNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_CATEGORIES)

    val items: StateFlow<List<TransactionEntity>?> = repository.observeUncategorized()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** อัปเดตหมวดของรายการทันที (1 แตะจาก bottom sheet) */
    fun selectCategory(transaction: TransactionEntity, category: String) {
        viewModelScope.launch {
            try {
                repository.update(transaction.copy(category = category))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // ถ้าอัปเดตไม่สำเร็จ รายการจะยังอยู่ในรายการตามข้อมูลจริงจากฐานข้อมูล
            }
        }
    }
}
