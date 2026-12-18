package com.chayakorn.sliptracker.data

import com.chayakorn.sliptracker.domain.HiddenRecurring
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class BackupCodecTest {

    private val bangkok = ZoneId.of("Asia/Bangkok")

    private fun millis(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(bangkok).toInstant().toEpochMilli()

    private val sample = listOf(
        TransactionEntity(
            id = 7, slipKey = "qr:0038000600000101030060217DEMO", txnTime = millis(2026, 11, 22, 0, 9),
            amountSatang = 13500, category = "เดินทาง", note = null, imageUri = "content://picker/1",
            createdAt = 111, thumbnailFile = "abc.jpg",
        ),
        TransactionEntity(
            id = 8, slipKey = "sha256:ff00", txnTime = millis(2026, 11, 21, 13, 20),
            amountSatang = 4550, category = "อาหาร", receiver = "ร้าน, ป้า \"แดง\"",
            note = "ข้าวมันไก่\nพิเศษ", createdAt = 222, thumbnailFile = null,
        ),
    )

    @Test
    fun `backup round trip keeps every field except id and imageUri`() {
        val restored = BackupCodec.decodeBackup(BackupCodec.encodeBackup(sample))
        // id ให้ฐานข้อมูลสร้างใหม่ และ imageUri ไม่ได้สำรอง (ใช้ข้ามเครื่องไม่ได้)
        assertEquals(sample.map { it.copy(id = 0, imageUri = null) }, restored)
    }

    @Test
    fun `wrong header is rejected`() {
        val ex = assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.decodeBackup("วันที่,เวลา,ยอดเงิน\n2026-11-22,00:09,135.00\n")
        }
        assertTrue(ex.message!!.contains("หัวตาราง"))
    }

    @Test
    fun `bad number reports the row`() {
        val csv = BackupCodec.encodeBackup(sample).replace("13500", "abc")
        val ex = assertThrows(IllegalArgumentException::class.java) { BackupCodec.decodeBackup(csv) }
        assertTrue(ex.message!!.contains("แถวที่ 2"))
    }

    @Test
    fun `export is human readable with BOM for Excel`() {
        val lines = BackupCodec.encodeExport(sample, bangkok).lines()
        assertEquals("﻿วันที่,เวลา,ยอดเงิน (บาท),หมวด,หมายเหตุ", lines[0])
        assertEquals("2026-11-22,00:09,135.00,เดินทาง,", lines[1])
        // หมายเหตุมีขึ้นบรรทัดใหม่ จึงถูกครอบด้วย "..." และต่อไปบรรทัดถัดไป
        assertEquals("2026-11-21,13:20,45.50,อาหาร,\"ข้าวมันไก่", lines[2])
        assertEquals("พิเศษ\"", lines[3])
    }

    @Test
    fun `empty list gives header only`() {
        assertEquals(emptyList<TransactionEntity>(), BackupCodec.decodeBackup(BackupCodec.encodeBackup(emptyList())))
    }

    @Test
    fun `manifest round trip preserves monthly budget`() {
        val text = BackupCodec.encodeManifest(count = 3, monthlyBudgetSatang = 700_000L)
        assertTrue(text.contains("monthlyBudgetSatang=700000"))

        val manifest = BackupCodec.decodeManifest(text)
        assertEquals(BackupCodec.FORMAT_VERSION, manifest.format)
        assertEquals(3, manifest.count)
        assertEquals(700_000L, manifest.monthlyBudgetSatang)
    }

    @Test
    fun `manifest omits budget line when unset and decodes old manifest without budget`() {
        val encoded = BackupCodec.encodeManifest(count = 2, monthlyBudgetSatang = null)
        assertFalse(encoded.contains("monthlyBudgetSatang"))

        // จำลองไฟล์สำรองรุ่นเก่าก่อน C6.1 ที่ยังไม่มีบรรทัด monthlyBudgetSatang
        val legacyManifest = "app=Slip Tracker\nformat=1\ncount=2\n"
        val decoded = BackupCodec.decodeManifest(legacyManifest)
        assertEquals(1, decoded.format)
        assertEquals(2, decoded.count)
        assertNull(decoded.monthlyBudgetSatang)
    }

    @Test
    fun `manifest ignores non-positive or malformed budget and unknown keys`() {
        val text = "app=Slip Tracker\r\nformat=1\r\ncount=1\r\nmonthlyBudgetSatang=0\r\nfutureKey=hello\r\n"
        val decoded = BackupCodec.decodeManifest(text)
        assertNull(decoded.monthlyBudgetSatang)

        val badBudget = "app=Slip Tracker\nformat=1\nmonthlyBudgetSatang=not-a-number\n"
        assertNull(BackupCodec.decodeManifest(badBudget).monthlyBudgetSatang)
    }

    @Test
    fun `manifest rejects missing or unsupported format`() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.decodeManifest("app=Other App\n")
        }
        val ex = assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.decodeManifest("app=Slip Tracker\nformat=99\n")
        }
        assertTrue(ex.message!!.contains("99"))
    }

    @Test
    fun `categories round trip keeps Thai names in order and ignores blanks or duplicates`() {
        val encoded = BackupCodec.encodeCategories(listOf("อาหาร", "กาแฟ", "โอนเข้าบัญชีตัวเอง", "ไม่ระบุ"))
        assertEquals("อาหาร\nกาแฟ\nโอนเข้าบัญชีตัวเอง\nไม่ระบุ\n", encoded)

        val decoded = BackupCodec.decodeCategories("\uFEFFอาหาร\r\n\r\n กาแฟ \nอาหาร\nโอนเข้าบัญชีตัวเอง\nไม่ระบุ\n")
        assertEquals(listOf("อาหาร", "กาแฟ", "โอนเข้าบัญชีตัวเอง", "ไม่ระบุ"), decoded)
    }

    @Test
    fun `category budgets round trip preserves valid budgets and skips invalid or system entries`() {
        val encoded = BackupCodec.encodeCategoryBudgets(
            mapOf(
                "อาหาร" to 300_000L,
                "กาแฟ" to 150_050L,
                "ศูนย์" to 0L,
                "ติดลบ" to -100L,
                "มี\tแท็บ" to 50_000L,
                "ขึ้น\nบรรทัด" to 50_000L,
                OWN_TRANSFER to 500_000L,
                UNCATEGORIZED to 100_000L,
            ),
        )
        assertEquals("อาหาร\t300000\nกาแฟ\t150050\n", encoded)
        assertEquals(
            mapOf("อาหาร" to 300_000L, "กาแฟ" to 150_050L),
            BackupCodec.decodeCategoryBudgets(encoded),
        )
    }

    @Test
    fun `decodeCategoryBudgets handles BOM, CRLF, and ignores malformed or system lines`() {
        val raw = "\uFEFF" +
            "อาหาร\t300000\r\n" +
            "\r\n" +
            "ไม่มีแท็บ\n" +
            "มีแท็บเกิน\t100\t200\n" +
            "\t100000\n" +
            "เดินทาง\tabc\n" +
            "เดินทาง\t100.50\n" +
            "เดินทาง\t0\n" +
            "เดินทาง\t-500\n" +
            "$OWN_TRANSFER\t400000\n" +
            "$UNCATEGORIZED\t100000\n" +
            " กาแฟ \t 120000 \n"

        assertEquals(
            mapOf("อาหาร" to 300_000L, "กาแฟ" to 120_000L),
            BackupCodec.decodeCategoryBudgets(raw),
        )
    }

    @Test
    fun `hidden recurring round trip preserves valid entries and skips invalid entries`() {
        val encoded = BackupCodec.encodeHiddenRecurring(
            listOf(
                HiddenRecurring("หอพักสุขใจ", 25_000L),
                HiddenRecurring("streambox", 41_900L),
                HiddenRecurring("", 10_000L),
                HiddenRecurring("bad\tkey", 10_000L),
                HiddenRecurring("zero", 0L),
                HiddenRecurring("negative", -100L),
            ),
        )
        assertEquals("streambox\t41900\nหอพักสุขใจ\t25000\n", encoded)
        assertEquals(
            setOf(
                HiddenRecurring("streambox", 41_900L),
                HiddenRecurring("หอพักสุขใจ", 25_000L),
            ),
            BackupCodec.decodeHiddenRecurring(encoded),
        )
    }

    @Test
    fun `decodeHiddenRecurring handles BOM, CRLF, and ignores malformed lines`() {
        val raw = "\uFEFF" +
            "หอพักสุขใจ\t25000\r\n" +
            "\r\n" +
            "ไม่มีแท็บ\n" +
            "แท็บเกิน\t100\t200\n" +
            "\t10000\n" +
            "streambox\tabc\n" +
            "streambox\t0\n" +
            "streambox\t-50\n" +
            " streambox \t 41900 \n"

        assertEquals(
            setOf(
                HiddenRecurring("หอพักสุขใจ", 25_000L),
                HiddenRecurring("streambox", 41_900L),
            ),
            BackupCodec.decodeHiddenRecurring(raw),
        )
    }
}
