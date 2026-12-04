package com.chayakorn.sliptracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.CategoryTotal
import com.chayakorn.sliptracker.data.DailyTotal
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.CategoryBudgetStatus
import com.chayakorn.sliptracker.domain.CategoryBudgets
import com.chayakorn.sliptracker.domain.ChartMath
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.isSpending
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class MonthUiState(
    val month: YearMonth,
    val dailyTotals: List<DailyTotal>,        // จาก SQL GROUP BY วัน (เฉพาะรายจ่าย ใช้กับกราฟ)
    val categoryTotals: List<CategoryTotal>,  // จาก SQL GROUP BY หมวด (ทุกหมวด รวมโอนเข้าบัญชีตัวเอง)
    val items: List<TransactionEntity>,       // ทุกรายการของเดือน (ไว้แสดงใต้หัวข้อแต่ละวัน)
    val budgetSatang: Long? = null,           // งบต่อเดือน (C6) null = ยังไม่ได้ตั้ง
    val categoryBudgets: Map<String, Long> = emptyMap(),  // งบรายหมวด (F5)
) {
    /** หมวดที่นับเป็นรายจ่าย (เรียงมากไปน้อยจาก SQL อยู่แล้ว) */
    val spendingCategories: List<CategoryTotal> get() = categoryTotals.filter { isSpending(it.category) }

    /** ยอดโอนเข้าบัญชีตัวเองของเดือน null = ไม่มี (แสดงแยก ไม่รวมในยอดใช้จ่าย) */
    val ownTransfer: CategoryTotal? get() = categoryTotals.firstOrNull { !isSpending(it.category) }

    /** ยอดใช้จ่ายของเดือน ไม่นับโอนเข้าบัญชีตัวเอง */
    val totalSatang: Long get() = spendingCategories.sumOf { it.totalSatang }
    val count: Int get() = spendingCategories.sumOf { it.count }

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

    /**
     * จัดกลุ่มรายการตามวัน key = "2026-11-21" (ตรงกับ DailyTotal.day ที่ SQL สร้าง)
     * groupBy = แบ่ง list เป็น Map ตาม key (เหมือน GroupBy ใน LINQ) และลำดับในแต่ละกลุ่มยังเหมือนเดิม
     */
    /** ยอดรายวันครบทุกวันของเดือน (วันที่ไม่มีรายการ = 0) สำหรับกราฟแท่ง (C2) */
    val dailySeries: List<Long>
        get() = ChartMath.dailySeries(
            daysInMonth = month.lengthOfMonth(),
            totalsByDay = dailyTotals.associate { LocalDate.parse(it.day).dayOfMonth to it.totalSatang },
        )

    val itemsByDay: Map<String, List<TransactionEntity>>
        get() = items.groupBy { it.txnTime.toLocalDateTime().toLocalDate().toString() }
}

/** ViewModel ของหน้าสรุปเดือน */
@HiltViewModel
class MonthViewModel @Inject constructor(
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    /** เดือนที่กำลังดู เริ่มที่เดือนปัจจุบัน (อยู่ใน ViewModel จึงไม่หายตอนหมุนจอ) */
    private val selectedMonth = MutableStateFlow(YearMonth.now())

    /**
     * เดือนเปลี่ยน → flatMapLatest สลับไปฟัง query ของเดือนใหม่
     * combine = รวม Flow 5 ตัวเป็นตัวเดียว ทุกครั้งที่ตัวไหนส่งค่าใหม่ จะได้ MonthUiState ก้อนใหม่
     * (query จาก Room และค่าตั้งค่างบ แก้/ลบรายการหรือแก้งบแล้วทุกส่วนบนจออัปเดตพร้อมกัน)
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MonthUiState?> = selectedMonth
        .flatMapLatest { month ->
            val range = TimeRange.ofMonth(month, ZoneId.systemDefault())
            combine(
                repository.observeDailyTotals(range),
                repository.observeCategoryTotals(range),
                repository.observeRange(range),
                settings.monthlyBudgetSatang,
                categoryRepository.observeBudgets(),
            ) { daily, categories, items, budget, catBudgets ->
                MonthUiState(month, daily, categories, items, budget, catBudgets)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun previousMonth() = selectedMonth.update { it.minusMonths(1) }

    fun nextMonth() = selectedMonth.update { it.plusMonths(1) }

    /** ตั้งงบรายเดือน (null = ลบงบ) หน้าจอจะอัปเดตเองเพราะฟัง Flow ของ DataStore อยู่ */
    fun setBudget(satang: Long?) {
        viewModelScope.launch { settings.setMonthlyBudget(satang) }
    }
}
