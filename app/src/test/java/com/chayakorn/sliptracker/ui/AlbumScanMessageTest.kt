package com.chayakorn.sliptracker.ui

import com.chayakorn.sliptracker.ml.AlbumScanResult
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumScanMessageTest {

    @Test
    fun `reports skipped duplicates when all found slips are already saved`() {
        val msg = formatEmptyScanMessage(
            AlbumScanResult(newSlips = emptyList(), skippedDuplicates = 3, scannedCount = 3, wasFirstScan = false),
        )
        assertEquals("ไม่พบสลิปใหม่ในอัลบั้มธนาคาร (ข้าม 3 ใบที่บันทึกแล้ว)", msg)
    }

    @Test
    fun `reports 30-day window on first scan with no slips`() {
        val msg = formatEmptyScanMessage(
            AlbumScanResult(newSlips = emptyList(), skippedDuplicates = 0, scannedCount = 0, wasFirstScan = true),
        )
        assertEquals("ไม่พบสลิปใหม่ในอัลบั้มธนาคารช่วง 30 วันที่ผ่านมา", msg)
    }

    @Test
    fun `reports since-last-scan message on subsequent empty scan`() {
        val msg = formatEmptyScanMessage(
            AlbumScanResult(newSlips = emptyList(), skippedDuplicates = 0, scannedCount = 0, wasFirstScan = false),
        )
        assertEquals("ไม่พบสลิปใหม่ในอัลบั้มธนาคารตั้งแต่สแกนล่าสุด", msg)
    }
}
