package com.chayakorn.sliptracker.data

import com.chayakorn.sliptracker.domain.RecurringDetector
import com.chayakorn.sliptracker.domain.RecurringReport
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.todayFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * แหล่งข้อมูลรายจ่ายประจำ (F9): ฟังประวัติสลิป 4–5 เดือนล่าสุดร่วมกับรายการที่ผู้ใช้ซ่อนไว้
 * คำนวณบน Dispatchers.Default เพราะต้องจัดกลุ่มผู้รับและเทียบระยะห่างตัวอักษร
 */
@Singleton
class RecurringSource @Inject constructor(
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(today: Flow<LocalDate> = todayFlow()): Flow<RecurringReport> =
        today
            .distinctUntilChanged()
            .flatMapLatest { date ->
                val zone = ZoneId.systemDefault()
                val range = TimeRange.ofDays(RecurringDetector.firstDay(date), date, zone)
                combine(
                    repository.observeRange(range),
                    settings.hiddenRecurring,
                ) { items, hidden ->
                    RecurringDetector.report(items, hidden, date, zone)
                }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
}
