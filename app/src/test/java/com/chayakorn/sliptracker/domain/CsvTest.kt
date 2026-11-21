package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CsvTest {

    @Test
    fun `plain fields are not quoted`() {
        assertEquals("a,b,,1250.00", Csv.formatRow(listOf("a", "b", null, "1250.00")))
    }

    @Test
    fun `comma quote and newline are quoted and escaped`() {
        assertEquals("\"ข้าว, ไข่\"", Csv.escape("ข้าว, ไข่"))
        assertEquals("\"พูดว่า \"\"สวัสดี\"\"\"", Csv.escape("พูดว่า \"สวัสดี\""))
        assertEquals("\"บรรทัด1\nบรรทัด2\"", Csv.escape("บรรทัด1\nบรรทัด2"))
    }

    @Test
    fun `parse simple rows with trailing newline`() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "")), Csv.parse("a,b\nc,\n"))
    }

    @Test
    fun `parse Windows line endings`() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), Csv.parse("a,b\r\nc,d\r\n"))
    }

    @Test
    fun `parse quoted fields with comma, quote and newline`() {
        val text = "\"ข้าว, ไข่\",\"พูดว่า \"\"สวัสดี\"\"\",\"บรรทัด1\nบรรทัด2\"\n"
        assertEquals(listOf(listOf("ข้าว, ไข่", "พูดว่า \"สวัสดี\"", "บรรทัด1\nบรรทัด2")), Csv.parse(text))
    }

    @Test
    fun `format then parse returns the same values`() {
        val values = listOf("qr:0038,TEST", "\"", "", "หมายเหตุ\r\nยาว ๆ", "1,250.00")
        assertEquals(listOf(values), Csv.parse(Csv.formatRow(values) + "\n"))
    }

    @Test
    fun `last row without newline is kept`() {
        assertEquals(listOf(listOf("a"), listOf("b", "c")), Csv.parse("a\nb,c"))
    }

    @Test
    fun `unclosed quote is an error`() {
        assertThrows(IllegalArgumentException::class.java) { Csv.parse("\"abc,def\n") }
    }
}
