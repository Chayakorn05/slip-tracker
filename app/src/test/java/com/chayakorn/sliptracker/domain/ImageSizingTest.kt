package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ImageSizingTest {

    @Test
    fun `typical phone screenshot is sampled by 2 then scaled to 1280`() {
        // สลิปที่เซฟจากแอปธนาคารมักเท่าขนาดจอ เช่น 1080 x 2400
        assertEquals(1, ImageSizing.inSampleSize(1080, 2400, 1280))  // 2400/2 = 1200 < 1280 จึงข้ามไม่ได้
        assertEquals(576 to 1280, ImageSizing.targetSize(1080, 2400, 1280))
    }

    @Test
    fun `very large image uses the biggest power of two that stays above target`() {
        // 4000/2 = 2000, 4000/4 = 1000 < 1280 → เลือก 2
        assertEquals(2, ImageSizing.inSampleSize(3000, 4000, 1280))
        // 8000/4 = 2000, 8000/8 = 1000 < 1280 → เลือก 4
        assertEquals(4, ImageSizing.inSampleSize(8000, 6000, 1280))
    }

    @Test
    fun `small image is never enlarged`() {
        assertEquals(1, ImageSizing.inSampleSize(720, 1280, 1280))
        assertEquals(720 to 1280, ImageSizing.targetSize(720, 1280, 1280))
        assertEquals(300 to 200, ImageSizing.targetSize(300, 200, 1280))
    }

    @Test
    fun `landscape keeps aspect ratio`() {
        assertEquals(1280 to 720, ImageSizing.targetSize(1920, 1080, 1280))
    }

    @Test
    fun `extremely thin image keeps at least 1 pixel`() {
        assertEquals(1 to 1280, ImageSizing.targetSize(1, 5000, 1280))
    }

    @Test
    fun `zero size is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { ImageSizing.targetSize(0, 100, 1280) }
        assertThrows(IllegalArgumentException::class.java) { ImageSizing.inSampleSize(100, 100, 0) }
    }
}
