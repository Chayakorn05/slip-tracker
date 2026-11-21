package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountInputTest {

    @Test
    fun `plain and decimal numbers become satang`() {
        assertEquals(5000L, AmountInput.parse("50"))
        assertEquals(5050L, AmountInput.parse("50.5"))
        assertEquals(5000L, AmountInput.parse("50.00"))
        assertEquals(1L, AmountInput.parse("0.01"))
    }

    @Test
    fun `commas and surrounding spaces are allowed`() {
        assertEquals(125000L, AmountInput.parse("1,250.00"))
        assertEquals(125000L, AmountInput.parse("  1250.00 "))
        assertEquals(123456789L, AmountInput.parse("1,234,567.89"))
    }

    @Test
    fun `invalid inputs return null`() {
        assertNull(AmountInput.parse(""))
        assertNull(AmountInput.parse("abc"))
        assertNull(AmountInput.parse("0"))
        assertNull(AmountInput.parse("0.00"))
        assertNull(AmountInput.parse("-50"))
        assertNull(AmountInput.parse("12.345"))   // ทศนิยมเกิน 2 ตำแหน่ง
        assertNull(AmountInput.parse("12."))      // จุดแล้วไม่มีทศนิยม
        assertNull(AmountInput.parse("1.2.3"))
        assertNull(AmountInput.parse("12345678901234"))  // 14 หลัก เกินที่รับได้
    }

    @Test
    fun `format for input and display`() {
        assertEquals("1250.00", AmountInput.formatForInput(125000L))
        assertEquals("1,250.00", AmountInput.formatForDisplay(125000L))
        assertEquals("50.50", AmountInput.formatForInput(5050L))
        assertEquals("0.05", AmountInput.formatForInput(5L))
        assertEquals("1,234,567.89", AmountInput.formatForDisplay(123456789L))
    }

    @Test
    fun `satang sums are exact where Double drifts`() {
        // เหตุผลที่เปลี่ยนมาใช้สตางค์: บวก 0.10 บาท 10 ครั้งด้วย Double ไม่ได้ 1.00 พอดี
        var doubleSum = 0.0
        repeat(10) { doubleSum += 0.1 }
        assertNotEquals(1.0, doubleSum, 0.0)  // ได้ 0.9999999999999999

        var satangSum = 0L
        repeat(10) { satangSum += AmountInput.parse("0.10")!! }
        assertEquals(100L, satangSum)
        assertEquals("1.00", AmountInput.formatForInput(satangSum))
    }
}
