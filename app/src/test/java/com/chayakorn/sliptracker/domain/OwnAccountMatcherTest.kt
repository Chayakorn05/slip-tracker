package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnAccountMatcherTest {

    private fun line(text: String, top: Int) =
        OcrLine(text = text, left = 0, top = top, right = 400, bottom = top + 30)

    @Test
    fun `kplus two masks where receiver matches own account returns true`() {
        val lines = listOf(
            line("XXX-X-X9999-X", top = 200),
            line("XXX-X-X1234-X", top = 400),
        )
        assertTrue(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("0123412345")))
    }

    @Test
    fun `only one mask such as bill payment returns false even if it matches`() {
        val lines = listOf(
            line("XXX-X-X1234-X", top = 200),
            line("50.00", top = 500),
        )
        assertNull(OwnAccountMatcher.receiverMask(lines))
        assertFalse(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("0123412345")))
    }

    @Test
    fun `promptpay phone mask matches own 10-digit phone number`() {
        val lines = listOf(
            line("XXX-X-X9999-X", top = 200),
            line("XXX-XXX-5678", top = 400),
        )
        assertTrue(OwnAccountMatcher.matches("XXX-XXX-5678", "0812345678"))
        assertTrue(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("0812345678")))
    }

    @Test
    fun `krungthai mask matches own account`() {
        val lines = listOf(
            line("XXX-X-XX999-9", top = 200),
            line("XXX-X-XX123-4", top = 400),
        )
        assertEquals(listOf("XXXXXX9999", "XXXXXX1234"), OwnAccountMatcher.maskedAccounts(lines))
        assertTrue(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("9876541234")))
    }

    @Test
    fun `mismatched digit returns false`() {
        val lines = listOf(
            line("XXX-X-X9999-X", top = 200),
            line("XXX-X-X1234-X", top = 400),
        )
        assertFalse(OwnAccountMatcher.matches("XXX-X-X1234-X", "0123412395"))
        assertFalse(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("0123412395")))
    }

    @Test
    fun `supports asterisk percent hash and lowercase x mask characters`() {
        assertTrue(OwnAccountMatcher.matches("***-*-*1234-*", "0123412345"))
        assertTrue(OwnAccountMatcher.matches("%%%-%-%1234-%", "0123412345"))
        assertTrue(OwnAccountMatcher.matches("###-#-#1234-#", "0123412345"))
        assertTrue(OwnAccountMatcher.matches("xxx-x-x1234-x", "0123412345"))

        val lines = listOf(
            line("%%%-%-%%999-9", top = 100),
            line("***-*-*1234-x", top = 300),
        )
        assertTrue(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("0123412345")))
    }

    @Test
    fun `fewer than 3 visible digits returns false`() {
        assertFalse(OwnAccountMatcher.matches("XXX-X-XX12-X", "0123451234"))
        val lines = listOf(
            line("XXX-X-X9999-X", top = 200),
            line("XXX-X-XX12-X", top = 400),
        )
        assertFalse(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("0123451234")))
    }

    @Test
    fun `sorts lines by top and ignores non-10-char or unmasked numbers`() {
        val lines = listOf(
            // ผู้รับอยู่ล่างสุดตาม top แม้มาก่อนใน list
            line("XXX-XXX-5678", top = 500),
            line("1234567890", top = 100),        // ไม่มีตัวบัง
            line("XXX-X-XXXXX-X", top = 150),     // ไม่มีตัวเลข
            line("XXX-XXXXXXXX-9999", top = 250), // ยาว 15 ตัว ไม่ใช่ 10
            line("XXX-X-X1111-X", top = 300),     // ผู้โอน
        )
        assertEquals(listOf("XXXXX1111X", "XXXXXX5678"), OwnAccountMatcher.maskedAccounts(lines))
        assertEquals("XXXXXX5678", OwnAccountMatcher.receiverMask(lines))
        assertTrue(OwnAccountMatcher.isOwnAccountTransfer(lines, listOf("0812345678")))
    }

    @Test
    fun `parses own account numbers keeping only 10-digit entries`() {
        val parsed = OwnAccountMatcher.parseOwnAccountNumbers(
            "081-234-5678\n 1234567890 , 12345\n0812345678\nabc-9876543210",
        )
        assertEquals(listOf("0812345678", "1234567890", "9876543210"), parsed)
    }
}
