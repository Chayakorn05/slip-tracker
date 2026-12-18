package com.chayakorn.sliptracker.widget

import com.chayakorn.sliptracker.domain.BudgetStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WidgetStateTest {

    private val bangkok = ZoneId.of("Asia/Bangkok")

    private fun millis(text: String, zone: ZoneId = bangkok) =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `next midnight is the start of tomorrow`() {
        assertEquals(millis("2026-12-19T00:00:00"), nextMidnightMillis(millis("2026-12-18T15:30:00"), bangkok))
        assertEquals(millis("2027-01-01T00:00:00"), nextMidnightMillis(millis("2026-12-31T23:59:59"), bangkok))
    }

    @Test
    fun `exactly at midnight schedules the following night, not now`() {
        assertEquals(millis("2026-12-20T00:00:00"), nextMidnightMillis(millis("2026-12-19T00:00:00"), bangkok))
    }

    @Test
    fun `next midnight follows the day length when clocks change`() {
        // นิวยอร์ก 1 พ.ย. 2026 ยาว 25 ชั่วโมง (หมดช่วงเวลาฤดูร้อน)
        val newYork = ZoneId.of("America/New_York")
        val start = millis("2026-11-01T00:00:00", newYork)
        assertEquals(start + 25 * 60 * 60 * 1000L, nextMidnightMillis(start, newYork))
    }

    @Test
    fun `budget caption says the status in words`() {
        assertEquals("เหลือ 500.00", budgetCaption(BudgetStatus(50_000L, 100_000L)))
        assertEquals("ใกล้หมด เหลือ 200.00", budgetCaption(BudgetStatus(80_000L, 100_000L)))
        assertEquals("ใกล้หมด เหลือ 0.00", budgetCaption(BudgetStatus(100_000L, 100_000L)))
        assertEquals("เกินงบ 1,250.50", budgetCaption(BudgetStatus(225_050L, 100_000L)))
    }
}
