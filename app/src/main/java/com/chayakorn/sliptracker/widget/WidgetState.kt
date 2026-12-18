package com.chayakorn.sliptracker.widget

import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.BudgetLevel
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.todayFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** สิ่งที่ widget ต้องแสดง (F8) */
sealed interface WidgetState {

    /** เปิดล็อกแอป (F7) อยู่: ไม่มีตัวเลขใด ๆ ในสถานะนี้เลย จึงไม่มีทางเผลอแสดงยอด */
    data object Hidden : WidgetState

    /**
     * @param todaySatang ยอดใช้จ่ายวันนี้ (ไม่นับโอนเข้าบัญชีตัวเอง เหมือนหน้าแรก)
     * @param budget งบของเดือนนี้ null = ยังไม่ได้ตั้งงบ
     */
    data class Visible(val todaySatang: Long, val budget: BudgetStatus?) : WidgetState
}

/** ข้อมูลของ widget: ฟังฐานข้อมูลและค่าตั้งค่าชุดเดียวกับหน้าแรก ยอดจึงตรงกันเสมอ */
@Singleton
class WidgetStateSource @Inject constructor(
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(today: Flow<LocalDate> = todayFlow()): Flow<WidgetState> =
        combine(settings.appLockEnabled, today) { locked, date -> locked to date }
            .distinctUntilChanged()
            .flatMapLatest { (locked, date) ->
                if (locked) {
                    flowOf(WidgetState.Hidden)  // ไม่อ่านยอดเงินจากฐานข้อมูลเลย
                } else {
                    val zone = ZoneId.systemDefault()
                    combine(
                        repository.observeTotal(TimeRange.ofDay(date, zone)),
                        repository.observeTotal(TimeRange.ofMonth(YearMonth.from(date), zone)),
                        settings.monthlyBudgetSatang,
                    ) { todaySatang, monthSatang, budget ->
                        WidgetState.Visible(todaySatang, BudgetStatus.of(monthSatang, budget))
                    }
                }
            }
            .distinctUntilChanged()
}

/** บรรทัดใต้แถบงบ บอกสถานะเป็นคำเสมอ ไม่ใช้สีอย่างเดียว (ข้อความสั้นกว่าหน้าแรก เพราะ widget แคบ) */
internal fun budgetCaption(budget: BudgetStatus): String = when (budget.level) {
    BudgetLevel.UNDER -> "เหลือ ${AmountInput.formatForDisplay(budget.remainingSatang)}"
    BudgetLevel.NEAR -> "ใกล้หมด เหลือ ${AmountInput.formatForDisplay(budget.remainingSatang)}"
    BudgetLevel.OVER -> "เกินงบ ${AmountInput.formatForDisplay(-budget.remainingSatang)}"
}

/** เวลาเที่ยงคืนครั้งถัดไป (epoch millis) ใช้ตั้งเวลาอัปเดต widget เมื่อขึ้นวันใหม่ */
internal fun nextMidnightMillis(nowMillis: Long, zone: ZoneId): Long {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    return TimeRange.ofDay(today, zone).endExclusive
}
