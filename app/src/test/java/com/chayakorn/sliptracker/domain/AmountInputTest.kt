package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountInputTest {

    private fun assertParsed(expected: Double, text: String) =
        assertEquals(expected, AmountInput.parse(text)!!, 0.001)

    @Test
    fun `plain and decimal numbers`() {
        assertParsed(50.0, "50")
        assertParsed(50.5, "50.5")
        assertParsed(50.0, "50.00")
    }

    @Test
    fun `commas and surrounding spaces are allowed`() {
        assertParsed(1250.0, "1,250.00")
        assertParsed(1250.0, "  1250.00 ")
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
    }

    @Test
    fun `format for input and display`() {
        assertEquals("1250.00", AmountInput.formatForInput(1250.0))
        assertEquals("1,250.00", AmountInput.formatForDisplay(1250.0))
        assertEquals("50.50", AmountInput.formatForInput(50.5))
    }
}
