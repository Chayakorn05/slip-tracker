package com.chayakorn.sliptracker.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.YearMonthlyAverage
import com.chayakorn.sliptracker.domain.yearMonthlyAverage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** ยอดใช้จ่ายของ 1 เดือนในหน้าสรุปรายปี (F6) */
data class YearMonthSummary(
    val yearMonth: YearMonth,
    val totalSatang: Long,
    val count: Int,
)

/** ข้อมูลทั้งหมดของหน้าสรุปรายปี (F6) */
data class YearUiState(
    val year: Int,
    val months: List<YearMonthSummary>,
    val monthlyAverage: YearMonthlyAverage? = null,
) {
    val totalSatang: Long get() = months.sumOf { it.totalSatang }
    val totalCount: Int get() = months.sumOf { it.count }
    val monthlySeries: List<Long> get() = months.map { it.totalSatang }
}

/** ViewModel ของหน้าสรุปรายปี (F6) */
@HiltViewModel
class YearViewModel @Inject constructor(
    private val repository: TransactionRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val selectedYear = MutableStateFlow(restoreInitialYear())

    /** วันที่ปัจจุบันที่ขอบ ViewModel เพื่อคำนวณจำนวนเดือนที่ผ่านไปแล้วของปี */
    private val today: Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now())
            delay(30_000)
        }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<YearUiState?> = combine(selectedYear, today) { year, todayDate ->
        year to todayDate
    }
        .flatMapLatest { (year, todayDate) ->
            val range = TimeRange.ofYear(year, ZoneId.systemDefault())
            repository.observeMonthlyTotals(range).map { monthlyTotals ->
                val byMonth = monthlyTotals.associateBy { it.month }
                val months = (1..12).map { monthNumber ->
                    val ym = YearMonth.of(year, monthNumber)
                    val entry = byMonth[ym.toString()]
                    YearMonthSummary(
                        yearMonth = ym,
                        totalSatang = entry?.totalSatang ?: 0L,
                        count = entry?.count ?: 0,
                    )
                }
                val totalSatang = months.sumOf { it.totalSatang }
                YearUiState(
                    year = year,
                    months = months,
                    monthlyAverage = yearMonthlyAverage(totalSatang, year, todayDate),
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun previousYear() = updateYear { it - 1 }

    fun nextYear() = updateYear { it + 1 }

    private fun updateYear(transform: (Int) -> Int) {
        selectedYear.update { current ->
            transform(current).also { savedStateHandle[KEY_SELECTED_YEAR] = it }
        }
    }

    private fun restoreInitialYear(): Int {
        val restored = savedStateHandle.get<Int>(KEY_SELECTED_YEAR)
        if (restored != null) return restored
        val fromArg = savedStateHandle.get<Int>(ARG_YEAR)
        return (fromArg ?: LocalDate.now().year).also {
            savedStateHandle[KEY_SELECTED_YEAR] = it
        }
    }

    companion object {
        const val ARG_YEAR = "year"
        private const val KEY_SELECTED_YEAR = "year_selected"
    }
}
