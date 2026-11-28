package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OtsuThresholdTest {

    @Test
    fun `bimodal histogram picks threshold between dark text and light background`() {
        val histogram = IntArray(256)
        histogram[30] = 200   // ตัวอักษรสีเข้ม
        histogram[220] = 800  // พื้นหลังสลิปสีสว่าง

        val threshold = OtsuThreshold.compute(histogram)

        assertTrue("threshold ($threshold) ควรอยู่ระหว่าง 30 กับ 219", threshold in 30 until 220)
        assertEquals(124, threshold)
    }

    @Test
    fun `bimodal clusters with noise separate the two peaks cleanly`() {
        val histogram = IntArray(256)
        for (i in 15..35) histogram[i] = 20
        for (i in 205..235) histogram[i] = 80

        val threshold = OtsuThreshold.compute(histogram)

        assertTrue("threshold ($threshold) ควรแยกกลุ่มมืด (<=35) ออกจากกลุ่มสว่าง (>=205)", threshold in 35 until 205)
    }

    @Test
    fun `empty or uniform histogram returns default threshold 128`() {
        assertEquals(128, OtsuThreshold.compute(IntArray(256)))

        val allWhite = IntArray(256).apply { this[255] = 1000 }
        assertEquals(128, OtsuThreshold.compute(allWhite))

        val allBlack = IntArray(256).apply { this[0] = 500 }
        assertEquals(128, OtsuThreshold.compute(allBlack))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects histogram whose size is not 256`() {
        OtsuThreshold.compute(IntArray(128))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects negative pixel counts`() {
        val histogram = IntArray(256).apply { this[10] = -1 }
        OtsuThreshold.compute(histogram)
    }
}
