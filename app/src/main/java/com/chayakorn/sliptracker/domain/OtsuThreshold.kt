package com.chayakorn.sliptracker.domain

/**
 * คำนวณค่าขีดแบ่ง (threshold) อัตโนมัติด้วยวิธี Otsu จาก histogram ความสว่าง 256 ระดับ (0..255) (E2)
 *
 * ใช้แยกตัวอักษรเข้มออกจากพื้นหลังสลิปก่อนส่งเข้า Tesseract
 * แยกเป็นฟังก์ชันล้วน (pure function) เพื่อให้รัน JVM unit test ได้ทันทีโดยไม่ต้องพึ่ง Android Bitmap
 */
object OtsuThreshold {

    private const val HISTOGRAM_SIZE = 256
    private const val DEFAULT_THRESHOLD = 128

    /**
     * คืนค่า threshold ในช่วง 0..255 ที่ให้ความแปรปรวนระหว่างกลุ่ม (between-class variance) สูงที่สุด
     * หากภาพมีสีเดียวทั้งภาพหรือไม่มีพิกเซลเลย จะคืนค่าเริ่มต้น 128
     */
    fun compute(histogram: IntArray): Int {
        require(histogram.size == HISTOGRAM_SIZE) {
            "histogram ต้องมี 256 ช่อง (ได้ ${histogram.size})"
        }

        var totalPixels = 0L
        var weightedSumAll = 0.0
        for (level in 0 until HISTOGRAM_SIZE) {
            val count = histogram[level].toLong()
            require(count >= 0L) { "จำนวนพิกเซลต้องไม่ติดลบ (ช่อง $level = $count)" }
            totalPixels += count
            weightedSumAll += level.toDouble() * count
        }
        if (totalPixels <= 0L) return DEFAULT_THRESHOLD

        var weightBackground = 0L
        var sumBackground = 0.0
        var maxVariance = -1.0
        var bestStart = DEFAULT_THRESHOLD
        var bestEnd = DEFAULT_THRESHOLD

        for (t in 0 until HISTOGRAM_SIZE) {
            val count = histogram[t].toLong()
            weightBackground += count
            if (weightBackground == 0L) continue

            val weightForeground = totalPixels - weightBackground
            if (weightForeground == 0L) break

            sumBackground += t.toDouble() * count
            val meanBackground = sumBackground / weightBackground
            val meanForeground = (weightedSumAll - sumBackground) / weightForeground
            val diff = meanBackground - meanForeground
            val betweenClassVariance =
                weightBackground.toDouble() * weightForeground.toDouble() * diff * diff

            if (betweenClassVariance > maxVariance) {
                maxVariance = betweenClassVariance
                bestStart = t
                bestEnd = t
            } else if (betweenClassVariance == maxVariance) {
                bestEnd = t
            }
        }

        return if (maxVariance < 0.0) DEFAULT_THRESHOLD else (bestStart + bestEnd) / 2
    }
}
