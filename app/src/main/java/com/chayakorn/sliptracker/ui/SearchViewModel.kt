package com.chayakorn.sliptracker.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.DefaultCategories
import com.chayakorn.sliptracker.domain.TransactionFilter
import com.chayakorn.sliptracker.domain.TransactionFilterSummary
import com.chayakorn.sliptracker.domain.TransactionQuery
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** ข้อมูลสถานะทั้งหมดของหน้าค้นหาและกรองรายการ (F2) */
data class SearchUiState(
    val isLoading: Boolean = true,
    val text: String = "",
    val selectedCategories: Set<String> = emptySet(),
    val availableCategories: List<String> = DefaultCategories.ALL_NAMES,
    val fromDate: LocalDate? = null,
    val toDate: LocalDate? = null,
    val minAmountText: String = "",
    val maxAmountText: String = "",
    val results: List<TransactionEntity> = emptyList(),
    val summary: TransactionFilterSummary = TransactionFilterSummary(0, 0L, 0L),
) {
    val minAmountInvalid: Boolean
        get() = minAmountText.isNotBlank() && AmountInput.parse(minAmountText) == null

    val maxAmountInvalid: Boolean
        get() = maxAmountText.isNotBlank() && AmountInput.parse(maxAmountText) == null

    val hasActiveFilters: Boolean
        get() = text.isNotBlank() ||
            selectedCategories.isNotEmpty() ||
            fromDate != null ||
            toDate != null ||
            minAmountText.isNotBlank() ||
            maxAmountText.isNotBlank()

    val activeFilterChipCount: Int
        get() = selectedCategories.size +
            (if (fromDate != null || toDate != null) 1 else 0) +
            (if (minAmountText.isNotBlank() || maxAmountText.isNotBlank()) 1 else 0)
}

/** ค่าเงื่อนไขดิบที่ผู้ใช้กรอก/เลือก เก็บลง SavedStateHandle เพื่อรอดตอนหมุนจอและ process death */
private data class SearchFilterInput(
    val text: String = "",
    val categories: Set<String> = emptySet(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val minAmountText: String = "",
    val maxAmountText: String = "",
)

/**
 * ViewModel ของหน้าค้นหาและกรองรายการ (F2)
 *
 * ดึงรายการทั้งหมดจาก [TransactionRepository.observeAll] แล้วกรองในชั้น Kotlin ด้วย [TransactionFilter]
 * เพื่อให้ normalize ชื่อผู้รับและหมายเหตุเหมือนกับ [com.chayakorn.sliptracker.domain.CategorySuggester]
 * และเก็บค่าเงื่อนไขใน [SavedStateHandle] เพื่อให้รอดเมื่อหมุนจอหรือระบบปิดแอปเบื้องหลัง
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    repository: TransactionRepository,
    categoryRepository: CategoryRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _filter = MutableStateFlow(restoreInitialFilter())

    val uiState: StateFlow<SearchUiState> = combine(
        repository.observeAll(),
        categoryRepository.observeCategoryNames(),
        _filter,
    ) { allItems, liveCategories, filter ->
        val query = TransactionQuery(
            text = filter.text,
            categories = filter.categories,
            from = filter.from,
            to = filter.to,
            minSatang = AmountInput.parse(filter.minAmountText),
            maxSatang = AmountInput.parse(filter.maxAmountText),
        )
        val filtered = TransactionFilter.apply(allItems, query, ZoneId.systemDefault())
        SearchUiState(
            isLoading = false,
            text = filter.text,
            selectedCategories = filter.categories,
            availableCategories = liveCategories,
            fromDate = filter.from,
            toDate = filter.to,
            minAmountText = filter.minAmountText,
            maxAmountText = filter.maxAmountText,
            results = filtered,
            summary = TransactionFilter.summarize(filtered),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = _filter.value.let { initial ->
            SearchUiState(
                isLoading = true,
                text = initial.text,
                selectedCategories = initial.categories,
                fromDate = initial.from,
                toDate = initial.to,
                minAmountText = initial.minAmountText,
                maxAmountText = initial.maxAmountText,
            )
        },
    )

    fun onTextChange(text: String) = updateFilter { it.copy(text = text) }

    fun onCategoryToggle(category: String) = updateFilter { current ->
        val updated = if (category in current.categories) {
            current.categories - category
        } else {
            current.categories + category
        }
        current.copy(categories = updated)
    }

    fun onFromDateChange(date: LocalDate?) = updateFilter { it.copy(from = date) }

    fun onToDateChange(date: LocalDate?) = updateFilter { it.copy(to = date) }

    fun onMinAmountChange(text: String) = updateFilter { it.copy(minAmountText = text) }

    fun onMaxAmountChange(text: String) = updateFilter { it.copy(maxAmountText = text) }

    fun clearFilters() = updateFilter { SearchFilterInput() }

    private fun updateFilter(transform: (SearchFilterInput) -> SearchFilterInput) {
        val updated = transform(_filter.value)
        _filter.value = updated
        // บันทึกลง SavedStateHandle ทันทีที่เปลี่ยน เพื่อไม่ให้หายแม้ถูกปิด process ทันที
        savedStateHandle[KEY_INITIALIZED] = true
        savedStateHandle[KEY_TEXT] = updated.text
        savedStateHandle[KEY_CATEGORIES] = ArrayList(updated.categories)
        savedStateHandle[KEY_FROM] = updated.from?.toString()
        savedStateHandle[KEY_TO] = updated.to?.toString()
        savedStateHandle[KEY_MIN_AMOUNT] = updated.minAmountText
        savedStateHandle[KEY_MAX_AMOUNT] = updated.maxAmountText
    }

    private fun restoreInitialFilter(): SearchFilterInput {
        val initialized = savedStateHandle.get<Boolean>(KEY_INITIALIZED) == true
        if (initialized) {
            return SearchFilterInput(
                text = savedStateHandle.get<String>(KEY_TEXT).orEmpty(),
                categories = savedStateHandle.get<ArrayList<String>>(KEY_CATEGORIES)?.toSet().orEmpty(),
                from = savedStateHandle.get<String>(KEY_FROM)?.let(::parseDateOrNull),
                to = savedStateHandle.get<String>(KEY_TO)?.let(::parseDateOrNull),
                minAmountText = savedStateHandle.get<String>(KEY_MIN_AMOUNT).orEmpty(),
                maxAmountText = savedStateHandle.get<String>(KEY_MAX_AMOUNT).orEmpty(),
            )
        }
        // เปิดครั้งแรก (เช่น มาจากหน้าสรุปเดือนที่ส่งช่วงวันเริ่มต้นมา): ใช้ค่า argument แล้วจำสถานะไว้
        // เผื่อผู้ใช้ล้างวันที่แล้วหมุนจอ จะได้ไม่ถูกค่า argument เดิมเขียนทับกลับมา
        val argFrom = savedStateHandle.get<String>(ARG_FROM)?.let(::parseDateOrNull)
        val argTo = savedStateHandle.get<String>(ARG_TO)?.let(::parseDateOrNull)
        return SearchFilterInput(from = argFrom, to = argTo).also { initial ->
            savedStateHandle[KEY_INITIALIZED] = true
            savedStateHandle[KEY_FROM] = initial.from?.toString()
            savedStateHandle[KEY_TO] = initial.to?.toString()
        }
    }

    private fun parseDateOrNull(raw: String): LocalDate? =
        runCatching { LocalDate.parse(raw) }.getOrNull()

    companion object {
        const val ARG_FROM = "from"
        const val ARG_TO = "to"

        private const val KEY_INITIALIZED = "search_initialized"
        private const val KEY_TEXT = "search_text"
        private const val KEY_CATEGORIES = "search_categories"
        private const val KEY_FROM = "search_from"
        private const val KEY_TO = "search_to"
        private const val KEY_MIN_AMOUNT = "search_min_amount"
        private const val KEY_MAX_AMOUNT = "search_max_amount"
    }
}
