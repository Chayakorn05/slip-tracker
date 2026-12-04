package com.chayakorn.sliptracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.domain.CategoryRules
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** ข้อมูล 1 หมวดสำหรับแสดงในหน้าจัดการหมวด (F4) */
data class CategoryItemUi(
    val name: String,
    val isSystem: Boolean,
    val transactionCount: Int,
) {
    val isUncategorized: Boolean get() = name == UNCATEGORIZED
    val canEdit: Boolean get() = !isSystem && CategoryRules.canEdit(name)
}

/** สถานะทั้งหมดของหน้าจัดการหมวด */
data class CategoryUiState(
    val isLoading: Boolean = true,
    val items: List<CategoryItemUi> = emptyList(),
    val errorMessage: String? = null,
)

/**
 * ViewModel ของหน้า "จัดการหมวด" (F4):
 * รวมรายชื่อหมวดจากตาราง `categories` กับจำนวนรายการในแต่ละหมวด แล้วส่งงานแก้ไขกลับไปที่ [CategoryRepository]
 */
@HiltViewModel
class CategoryViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CategoryUiState> = combine(
        categoryRepository.observeCategories(),
        categoryRepository.observeCounts(),
        _errorMessage,
    ) { categories, counts, error ->
        CategoryUiState(
            isLoading = false,
            items = categories.map { entity ->
                CategoryItemUi(
                    name = entity.name,
                    isSystem = entity.isSystem,
                    transactionCount = counts[entity.name] ?: 0,
                )
            },
            errorMessage = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CategoryUiState(isLoading = true),
    )

    fun addCategory(rawName: String) = runAction {
        categoryRepository.add(rawName)
    }

    fun renameCategory(oldName: String, rawNewName: String) = runAction {
        categoryRepository.rename(oldName, rawNewName)
    }

    fun deleteCategory(name: String, moveTo: String) = runAction {
        categoryRepository.delete(name, moveTo)
    }

    fun moveUp(name: String) = runAction {
        categoryRepository.moveUp(name)
    }

    fun moveDown(name: String) = runAction {
        categoryRepository.moveDown(name)
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    private fun runAction(block: suspend () -> Unit) {
        _errorMessage.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorMessage.value = e.message ?: "ทำรายการไม่สำเร็จ"
            }
        }
    }
}
