package com.chayakorn.sliptracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.SlipTrackerApp
import com.chayakorn.sliptracker.data.CategoryTotal
import com.chayakorn.sliptracker.data.DailyTotal
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.ChartMath
import com.chayakorn.sliptracker.domain.TimeRange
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

data class MonthUiState(
    val month: YearMonth,
    val dailyTotals: List<DailyTotal>,        // จาก SQL GROUP BY วัน
    val categoryTotals: List<CategoryTotal>,  // จาก SQL GROUP BY หมวด
    val items: List<TransactionEntity>,       // ทุกรายการของเดือน (ไว้แสดงใต้หัวข้อแต่ละวัน)
    val budgetSatang: Long? = null,           // งบต่อเดือน (C6) null = ยังไม่ได้ตั้ง
) {
    val totalSatang: Long get() = categoryTotals.sumOf { it.totalSatang }
    val count: Int get() = categoryTotals.sumOf { it.count }

    /** สถานะงบของเดือนนี้ null = ยังไม่ได้ตั้งงบ */
    val budget: BudgetStatus? get() = BudgetStatus.of(totalSatang, budgetSatang)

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
class MonthViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as SlipTrackerApp).transactionRepository
    private val settings = (application as SlipTrackerApp).settingsRepository

    /** เดือนที่กำลังดู เริ่มที่เดือนปัจจุบัน (อยู่ใน ViewModel จึงไม่หายตอนหมุนจอ) */
    private val selectedMonth = MutableStateFlow(YearMonth.now())

    /**
     * เดือนเปลี่ยน → flatMapLatest สลับไปฟัง query ของเดือนใหม่
     * combine = รวม Flow 3 ตัวเป็นตัวเดียว ทุกครั้งที่ตัวไหนส่งค่าใหม่ จะได้ MonthUiState ก้อนใหม่
     * (ทั้ง 3 query มาจากตารางเดียวกัน แก้/ลบรายการแล้วทุกส่วนบนจออัปเดตพร้อมกัน)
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
            ) { daily, categories, items, budget ->
                MonthUiState(month, daily, categories, items, budget)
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
