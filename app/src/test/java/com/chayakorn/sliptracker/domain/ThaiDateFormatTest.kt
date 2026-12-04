package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

class ThaiDateFormatTest {

    @Test
    fun `formats date with Buddhist Era year and leading zeros`() {
        assertEquals("27/11/2569", ThaiDateFormat.date(LocalDate.of(2026, 11, 27)))
        assertEquals("01/01/2569", ThaiDateFormat.date(LocalDate.of(2026, 1, 1)))
    }

    @Test
    fun `formats time as 24-hour HH mm`() {
        assertEquals("00:05", ThaiDateFormat.time(LocalTime.of(0, 5)))
        assertEquals("19:43", ThaiDateFormat.time(LocalTime.of(19, 43)))
    }

    @Test
    fun `formats dateTime with Buddhist Era year`() {
        assertEquals(
            "20/11/2569 19:43",
            ThaiDateFormat.dateTime(LocalDateTime.of(2026, 11, 20, 19, 43)),
        )
    }

    @Test
    fun `formats all 12 months in Thai with Buddhist Era year`() {
        val expected = listOf(
            "มกราคม 2569",
            "กุมภาพันธ์ 2569",
            "มีนาคม 2569",
            "เมษายน 2569",
            "พฤษภาคม 2569",
            "มิถุนายน 2569",
            "กรกฎาคม 2569",
            "สิงหาคม 2569",
            "กันยายน 2569",
            "ตุลาคม 2569",
            "พฤศจิกายน 2569",
            "ธันวาคม 2569",
        )
        val actual = (1..12).map { month -> ThaiDateFormat.monthYear(YearMonth.of(2026, month)) }
        assertEquals(expected, actual)
    }

    @Test
    fun `handles leap day and year rollover`() {
        assertEquals("29/02/2567", ThaiDateFormat.date(LocalDate.of(2024, 2, 29)))
        assertEquals("มกราคม 2570", ThaiDateFormat.monthYear(YearMonth.of(2027, 1)))
    }

    @Test
    fun `formats short Thai months, ranges, and Buddhist year title`() {
        assertEquals("ม.ค.", ThaiDateFormat.shortMonthName(1))
        assertEquals("ธ.ค.", ThaiDateFormat.shortMonthName(12))
        assertEquals("พ.ย. 2569", ThaiDateFormat.shortMonthYear(YearMonth.of(2026, 11)))
        assertEquals("ปี 2569", ThaiDateFormat.yearBuddhist(2026))
        assertEquals(
            "1–28 พ.ย. 2569",
            ThaiDateFormat.shortDayRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 28)),
        )
        assertEquals(
            "1 พ.ย. 2569",
            ThaiDateFormat.shortDayRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 1)),
        )
    }
}
