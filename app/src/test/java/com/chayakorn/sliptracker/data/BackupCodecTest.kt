package com.chayakorn.sliptracker.data

import org.junit.Assert.assertEquals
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
}
