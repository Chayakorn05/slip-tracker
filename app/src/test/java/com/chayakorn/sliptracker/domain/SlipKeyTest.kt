package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class SlipKeyTest {

    // ค่ามาตรฐานจากเอกสาร SHA-256 (FIPS 180-2): SHA-256("abc")
    private val sha256OfAbc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    private fun sha256(text: String) = SlipKey.sha256(ByteArrayInputStream(text.toByteArray()))

    @Test
    fun `QR wins over file hash`() {
        val key = SlipKey.of(listOf("0038000600000101030060217TEST"), sha256("abc"))
        assertEquals("qr:0038000600000101030060217TEST", key)
    }

    @Test
    fun `blank QR is skipped and first real QR is used`() {
        assertEquals("qr:SECOND", SlipKey.of(listOf("  ", " SECOND "), null))
    }

    @Test
    fun `no QR - uses sha256 in lowercase hex`() {
        assertEquals("sha256:$sha256OfAbc", SlipKey.of(emptyList(), sha256("abc")))
    }

    @Test
    fun `no QR and no hash - null`() {
        assertNull(SlipKey.of(emptyList(), null))
    }

    @Test
    fun `sha256 of data larger than the 8 KB buffer`() {
        // ข้อมูล 20,000 byte ต้องอ่านหลายรอบ ผลต้องเท่ากับการ hash ทีเดียว
        val data = ByteArray(20_000) { (it % 251).toByte() }
        val expected = java.security.MessageDigest.getInstance("SHA-256").digest(data)
        assertEquals(expected.toList(), SlipKey.sha256(ByteArrayInputStream(data)).toList())
    }
}
