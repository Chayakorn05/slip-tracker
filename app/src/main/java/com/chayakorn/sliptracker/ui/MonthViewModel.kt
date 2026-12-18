package com.chayakorn.sliptracker.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.CategoryTotal
import com.chayakorn.sliptracker.data.DailyTotal
import com.chayakorn.sliptracker.data.RecurringSource
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.CategoryBudgetStatus
import com.chayakorn.sliptracker.domain.CategoryBudgets
import com.chayakorn.sliptracker.domain.ChartMath
import com.chayakorn.sliptracker.domain.ComparisonPeriod
import com.chayakorn.sliptracker.domain.DailyAverage
import com.chayakorn.sliptracker.domain.MonthComparison
import com.chayakorn.sliptracker.domain.ReceiverTotal
import com.chayakorn.sliptracker.domain.RecurringReport
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.compare
import com.chayakorn.sliptracker.domain.comparisonPeriod
import com.chayakorn.sliptracker.domain.dailyAverage as computeDailyAverage
import com.chayakorn.sliptracker.domain.isSpending
import com.chayakorn.sliptracker.domain.topReceivers as computeTopReceivers
import com.chayakorn.sliptracker.domain.todayFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** ข้อมูลส่วนการ์ดเปรียบเทียบกับเดือนก่อนในหน้าสรุปเดือน (F6) */
data class MonthComparisonUi(
    val period: ComparisonPeriod,
    val comparison: MonthComparison,
)

private data class MonthBaseData(
    val daily: List<DailyTotal>,
    val categories: List<CategoryTotal>,
    val items: List<TransactionEntity>,
    val budget: Long?,
    val catBudgets: Map<String, Long>,
)

data class MonthUiState(
    val month: YearMonth,
    val dailyTotals: List<DailyTotal>,        // จาก SQL GROUP BY วัน (เฉพาะรายจ่าย ใช้กับกราฟ)
    val categoryTotals: List<CategoryTotal>,  // จาก SQL GROUP BY หมวด (ทุกหมวด รวมโอนเข้าบัญชีตัวเอง)
    val items: List<TransactionEntity>,       // ทุกรายการของเดือน (ไว้แสดงใต้หัวข้อแต่ละวัน)
    val budgetSatang: Long? = null,           // งบต่อเดือน (C6) null = ยังไม่ได้ตั้ง
    val categoryBudgets: Map<String, Long> = emptyMap(),  // งบรายหมวด (F5)
    val comparison: MonthComparisonUi? = null,            // เปรียบเทียบกับเดือนก่อน (F6) null = เดือนอนาคต
    val dailyAverage: DailyAverage? = null,               // เฉลี่ยรายวัน (F6) null = เดือนอนาคต
    val recurring: RecurringReport? = null,               // รายจ่ายประจำ (F9) เฉพาะตอนดูเดือนปัจจุบัน
) {
    /** หมวดที่นับเป็นรายจ่าย (เรียงมากไปน้อยจาก SQL อยู่แล้ว) */
    val spendingCategories: List<CategoryTotal> get() = categoryTotals.filter { isSpending(it.category) }

    /** ยอดโอนเข้าบัญชีตัวเองของเดือน null = ไม่มี (แสดงแยก ไม่รวมในยอดใช้จ่าย) */
    val ownTransfer: CategoryTotal? get() = categoryTotals.firstOrNull { !isSpending(it.category) }

    /** ยอดใช้จ่ายของเดือน ไม่นับโอนเข้าบัญชีตัวเอง */
    val totalSatang: Long get() = spendingCategories.sumOf { it.totalSatang }
    val count: Int get() = spendingCategories.sumOf { it.count }

    /** ผู้รับที่จ่ายมากที่สุด 5 อันดับของเดือน (F6) */
    val topReceivers: List<ReceiverTotal> get() = computeTopReceivers(items)

    /**
     * หัวข้อของแต่ละวันในรายการ: ทุกวันที่มีรายการ (รวมวันที่มีแต่โอนเข้าบัญชีตัวเอง)
     * จำนวน = ทุกรายการของวัน, ยอด = เฉพาะรายจ่าย ใหม่สุดอยู่บน
     * (ไม่ใช้ dailyTotals จาก SQL เพราะตัวนั้นตัดวันที่มีแต่โอนเข้าบัญชีตัวเองทิ้งไป)
     */
    val dayGroups: List<DailyTotal>
        get() = itemsByDay
            .map { (day, list) ->
                DailyTotal(day, list.filter { isSpending(it.category) }.sumOf { it.amountSatang }, list.size)
            }
            .sortedByDescending { it.day }

    /** สถานะงบของเดือนนี้ null = ยังไม่ได้ตั้งงบ */
    val budget: BudgetStatus? get() = BudgetStatus.of(totalSatang, budgetSatang)

    /** สถานะงบรายหมวดของเดือนนี้ เรียง OVER → NEAR → UNDER (F5) */
    val categoryBudgetStatuses: List<CategoryBudgetStatus>
        get() = CategoryBudgets.statuses(
            budgets = categoryBudgets,
            spentByCategory = categoryTotals.associate { it.category to it.totalSatang },
        )

    /** ยอดรายวันครบทุกวันของเดือน (วันที่ไม่มีรายการ = 0) สำหรับกราฟแท่ง (C2) */
    val dailySeries: List<Long>
        get() = ChartMath.dailySeries(
            daysInMonth = month.lengthOfMonth(),
            totalsByDay = dailyTotals.associate { LocalDate.parse(it.day).dayOfMonth to it.totalSatang },
        )

    /**
     * จัดกลุ่มรายการตามวัน key = "2026-11-21" (ตรงกับ DailyTotal.day ที่ SQL สร้าง)
     * groupBy = แบ่ง list เป็น Map ตาม key (เหมือน GroupBy ใน LINQ) และลำดับในแต่ละกลุ่มยังเหมือนเดิม
     */
    val itemsByDay: Map<String, List<TransactionEntity>>
        get() = items.groupBy { it.txnTime.toLocalDateTime().toLocalDate().toString() }
}

/** ViewModel ของหน้าสรุปเดือน */
@HiltViewModel
class MonthViewModel @Inject constructor(
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
    private val categoryRepository: CategoryRepository,
    private val recurringSource: RecurringSource,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** เดือนที่กำลังดู: รับค่าเริ่มต้นจาก route argument "ym" (ถ้ามี) และจำไว้ใน SavedStateHandle */
    private val selectedMonth = MutableStateFlow(restoreInitialMonth())

    /** วันที่ปัจจุบัน เปลี่ยนเองเมื่อข้ามเที่ยงคืน */
    private val today: Flow<LocalDate> = todayFlow()

    /**
     * เดือนหรือวันที่เปลี่ยน → flatMapLatest สลับไปฟัง query ของเดือนใหม่และช่วงเปรียบเทียบเดือนก่อน
     * combine = รวม Flow ทุกตัวเป็น MonthUiState ก้อนเดียว
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MonthUiState?> = combine(selectedMonth, today) { month, todayDate ->
        month to todayDate
    }
        .flatMapLatest { (month, todayDate) ->
            val zone = ZoneId.systemDefault()
            val monthRange = TimeRange.ofMonth(month, zone)
            val baseFlow = combine(
                repository.observeDailyTotals(monthRange),
                repository.observeCategoryTotals(monthRange),
                repository.observeRange(monthRange),
                settings.monthlyBudgetSatang,
                categoryRepository.observeBudgets(),
            ) { daily, categories, items, budget, catBudgets ->
                MonthBaseData(daily, categories, items, budget, catBudgets)
            }

            val period = comparisonPeriod(month, todayDate)
            val comparisonFlow: Flow<MonthComparisonUi?> = if (period == null) {
                flowOf(null)
            } else {
                combine(
                    repository.observeCategoryTotals(TimeRange.ofDays(period.currentStart, period.currentEnd, zone)),
                    repository.observeCategoryTotals(TimeRange.ofDays(period.previousStart, period.previousEnd, zone)),
                ) { currentCats, previousCats ->
                    MonthComparisonUi(
                        period = period,
                        comparison = compare(
                            currentByCategory = currentCats.associate { it.category to it.totalSatang },
                            previousByCategory = previousCats.associate { it.category to it.totalSatang },
                        ),
                    )
                }
            }

            val recurringFlow: Flow<RecurringReport?> = if (month == YearMonth.from(todayDate)) {
                recurringSource.observe(flowOf(todayDate))
            } else {
                flowOf(null)
            }

            combine(baseFlow, comparisonFlow, recurringFlow) { base, comparisonUi, recurring ->
                val totalSatang = base.categories
                    .filter { isSpending(it.category) }
                    .sumOf { it.totalSatang }
                MonthUiState(
                    month = month,
                    dailyTotals = base.daily,
                    categoryTotals = base.categories,
                    items = base.items,
                    budgetSatang = base.budget,
                    categoryBudgets = base.catBudgets,
                    comparison = comparisonUi,
                    dailyAverage = computeDailyAverage(totalSatang, month, todayDate),
                    recurring = recurring,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun previousMonth() = updateMonth { it.minusMonths(1) }

    fun nextMonth() = updateMonth { it.plusMonths(1) }

    /** ตั้งงบรายเดือน (null = ลบงบ) หน้าจอจะอัปเดตเองเพราะฟัง Flow ของ DataStore อยู่ */
    fun setBudget(satang: Long?) {
        viewModelScope.launch { settings.setMonthlyBudget(satang) }
    }

    private fun updateMonth(transform: (YearMonth) -> YearMonth) {
        selectedMonth.update { current ->
            transform(current).also { savedStateHandle[KEY_SELECTED_MONTH] = it.toString() }
        }
    }

    private fun restoreInitialMonth(): YearMonth {
        val restored = savedStateHandle.get<String>(KEY_SELECTED_MONTH)?.let(::parseYearMonthOrNull)
        if (restored != null) return restored
        val fromArg = savedStateHandle.get<String>(ARG_YM)?.let(::parseYearMonthOrNull)
        return (fromArg ?: YearMonth.now()).also {
            savedStateHandle[KEY_SELECTED_MONTH] = it.toString()
        }
    }

    private fun parseYearMonthOrNull(raw: String): YearMonth? =
        runCatching { YearMonth.parse(raw) }.getOrNull()

    companion object {
        const val ARG_YM = "ym"
        private const val KEY_SELECTED_MONTH = "month_selected"
    }
}
