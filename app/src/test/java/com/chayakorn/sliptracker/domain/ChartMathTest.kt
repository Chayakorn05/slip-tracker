package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ChartMathTest {

    @Test
    fun `daily series has every day and fills missing days with zero`() {
        val series = ChartMath.dailySeries(30, mapOf(1 to 4500L, 21 to 129500L, 30 to 100L))
        assertEquals(30, series.size)
        assertEquals(4500L, series[0])
        assertEquals(0L, series[1])
        assertEquals(129500L, series[20])
        assertEquals(100L, series[29])
    }

    @Test
    fun `february and 31-day months`() {
        assertEquals(28, ChartMath.dailySeries(28, emptyMap()).size)
        assertEquals(31, ChartMath.dailySeries(31, emptyMap()).size)
        assertThrows(IllegalArgumentException::class.java) { ChartMath.dailySeries(32, emptyMap()) }
    }

    @Test
    fun `nice axis max rounds up to a clean step times a power of ten`() {
        assertEquals(10_000L, ChartMath.niceAxisMaxSatang(0))          // ว่าง → 100 บาท
        assertEquals(10_000L, ChartMath.niceAxisMaxSatang(8_500))      // 85 → 100
        assertEquals(20_000L, ChartMath.niceAxisMaxSatang(13_500))     // 135 → 200
        assertEquals(40_000L, ChartMath.niceAxisMaxSatang(32_050))     // 320.50 → 400
        assertEquals(300_000L, ChartMath.niceAxisMaxSatang(240_000))   // 2,400 → 3,000
        assertEquals(200_000L, ChartMath.niceAxisMaxSatang(129_500))   // 1,295 → 2,000
        assertEquals(100_000L, ChartMath.niceAxisMaxSatang(100_000))   // 1,000 พอดี → 1,000
        assertEquals(600_000L, ChartMath.niceAxisMaxSatang(500_001))   // 5,000.01 → 6,000
        assertEquals(1_000_000L, ChartMath.niceAxisMaxSatang(800_001)) // 8,000.01 → 10,000
    }

    @Test
    fun `axis labels are full under ten thousand and compact above`() {
        assertEquals("0", ChartMath.axisLabel(0))
        assertEquals("1,000", ChartMath.axisLabel(100_000))
        assertEquals("5,000", ChartMath.axisLabel(500_000))
        assertEquals("10K", ChartMath.axisLabel(1_000_000))
        assertEquals("25K", ChartMath.axisLabel(2_500_000))
        assertEquals("1.5M", ChartMath.axisLabel(150_000_000))
    }

    @Test
    fun `fraction is clamped and safe for zero`() {
        assertEquals(0.5f, ChartMath.fraction(50, 100), 0.0001f)
        assertEquals(0f, ChartMath.fraction(50, 0), 0.0001f)
        assertEquals(1f, ChartMath.fraction(150, 100), 0.0001f)
    }
}
