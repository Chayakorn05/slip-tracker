package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class TimeRangeTest {

    private val bangkok = ZoneId.of("Asia/Bangkok")  // UTC+7 ตลอดปี
    private val hourMs = 60 * 60 * 1000L
    private val dayMs = 24 * hourMs

    @Test
    fun `Bangkok day starts at 17,00 UTC of the previous day`() {
        val range = TimeRange.ofDay(LocalDate.of(2026, 11, 21), bangkok)
        assertEquals(Instant.parse("2026-11-20T17:00:00Z").toEpochMilli(), range.start)
        assertEquals(Instant.parse("2026-11-21T17:00:00Z").toEpochMilli(), range.endExclusive)
    }

    @Test
    fun `next day starts exactly where today ends`() {
        val today = TimeRange.ofDay(LocalDate.of(2026, 11, 21), bangkok)
        val tomorrow = TimeRange.ofDay(LocalDate.of(2026, 11, 22), bangkok)
        assertEquals(today.endExclusive, tomorrow.start)
    }

    @Test
    fun `daylight saving day in Berlin is 23 hours long`() {
        // 29 มี.ค. 2026 ยุโรปเลื่อนนาฬิกาเร็วขึ้น 1 ชั่วโมง วันนั้นจึงมีแค่ 23 ชั่วโมง
        val range = TimeRange.ofDay(LocalDate.of(2026, 3, 29), ZoneId.of("Europe/Berlin"))
        assertEquals(23 * hourMs, range.endExclusive - range.start)
    }

    @Test
    fun `November has 30 days and starts at day 1 midnight`() {
        val range = TimeRange.ofMonth(YearMonth.of(2026, 11), bangkok)
        assertEquals(TimeRange.ofDay(LocalDate.of(2026, 11, 1), bangkok).start, range.start)
        assertEquals(30 * dayMs, range.endExclusive - range.start)
    }

    @Test
    fun `December range ends at 1 January of next year`() {
        val range = TimeRange.ofMonth(YearMonth.of(2026, 12), bangkok)
        assertEquals(TimeRange.ofDay(LocalDate.of(2027, 1, 1), bangkok).start, range.endExclusive)
    }

    @Test
    fun `February in a leap year has 29 days`() {
        val range = TimeRange.ofMonth(YearMonth.of(2028, 2), bangkok)
        assertEquals(29 * dayMs, range.endExclusive - range.start)
    }

    @Test
    fun `ofDays covers inclusive start through end of endInclusive`() {
        val range = TimeRange.ofDays(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28), bangkok)
        assertEquals(TimeRange.ofDay(LocalDate.of(2026, 11, 1), bangkok).start, range.start)
        assertEquals(TimeRange.ofDay(LocalDate.of(2026, 11, 28), bangkok).endExclusive, range.endExclusive)
        assertEquals(28 * dayMs, range.endExclusive - range.start)

        // วันเดียวต้องเท่ากับ ofDay
        val singleDay = LocalDate.of(2026, 11, 15)
        assertEquals(TimeRange.ofDay(singleDay, bangkok), TimeRange.ofDays(singleDay, singleDay, bangkok))
    }

    @Test
    fun `ofYear covers 1 Jan through 1 Jan next year`() {
        val range = TimeRange.ofYear(2026, bangkok)
        assertEquals(TimeRange.ofDay(LocalDate.of(2026, 1, 1), bangkok).start, range.start)
        assertEquals(TimeRange.ofDay(LocalDate.of(2027, 1, 1), bangkok).start, range.endExclusive)
    }
}
