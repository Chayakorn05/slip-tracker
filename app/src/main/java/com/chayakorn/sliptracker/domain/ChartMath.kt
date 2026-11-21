package com.chayakorn.sliptracker.domain

import java.util.Locale

/**
 * คำนวณข้อมูลสำหรับกราฟ (C2) แยกจากโค้ดวาดเพื่อทดสอบบนคอมได้
 * ทุกค่าเงินเป็นสตางค์ (Long) เหมือนส่วนอื่นของแอป
 */
object ChartMath {

    /**
     * ยอดรายวันของทั้งเดือน เรียงวันที่ 1 ถึงวันสุดท้าย (index 0 = วันที่ 1)
     * วันที่ไม่มีรายการได้ 0 กราฟจะได้มีช่องครบทุกวัน ไม่ใช่แค่วันที่มีข้อมูล
     *
     * @param totalsByDay วันที่ (1–31) → ยอดของวันนั้น
     */
    fun dailySeries(daysInMonth: Int, totalsByDay: Map<Int, Long>): List<Long> {
        require(daysInMonth in 28..31) { "จำนวนวันในเดือนต้องอยู่ระหว่าง 28–31" }
        return (1..daysInMonth).map { day -> totalsByDay[day] ?: 0L }
    }

    /**
     * ค่าสูงสุดของแกน Y ที่เป็นเลข "กลม" (1, 2, 3, 4, 5, 6, 8 × 10ⁿ บาท) และไม่น้อยกว่าค่าจริง
     * เช่น 2,400 บาท → 3,000 / 1,295 → 2,000 / 85 → 100 / 0 → 100 (กราฟว่างก็ยังมีแกน)
     * ทุกตัวเลือกแบ่งครึ่งได้เลขกลม (เส้นกลาง 1,500 / 1,000 / 50) และมีหลายขั้น แท่งจึงสูงเต็มพื้นที่มากขึ้น
     * (ถ้าใช้แค่ 1, 2, 5 ยอด 2,400 จะได้แกนถึง 5,000 แท่งสูงไม่ถึงครึ่ง)
     */
    fun niceAxisMaxSatang(maxSatang: Long): Long {
        val maxBaht = (maxSatang + 99) / 100  // ปัดขึ้นเป็นบาท
        if (maxBaht <= 100) return 100 * 100L
        var magnitude = 1L
        while (magnitude * 10 <= maxBaht) magnitude *= 10
        val step = listOf(1L, 2L, 3L, 4L, 5L, 6L, 8L, 10L).first { it * magnitude >= maxBaht }
        return step * magnitude * 100
    }

    /**
     * ป้ายแกน Y แบบสั้น (หน่วยบาท ไม่มีทศนิยม):
     * ต่ำกว่า 10,000 เขียนเต็ม "2,000" / ตั้งแต่ 10,000 ใช้ K "20K" / ตั้งแต่ล้าน ใช้ M "1.5M"
     */
    fun axisLabel(satang: Long): String {
        val baht = satang / 100
        return when {
            baht >= 1_000_000 -> trimZero(baht / 1_000_000.0) + "M"
            baht >= 10_000 -> trimZero(baht / 1_000.0) + "K"
            else -> String.format(Locale.US, "%,d", baht)
        }
    }

    /** 1.0 → "1", 1.5 → "1.5" */
    private fun trimZero(value: Double): String =
        String.format(Locale.US, "%.1f", value).removeSuffix(".0")

    /** สัดส่วน 0.0–1.0 ของ part ต่อ whole (whole = 0 → 0) ใช้กำหนดความยาวแท่ง */
    fun fraction(part: Long, whole: Long): Float =
        if (whole <= 0) 0f else (part.toDouble() / whole).toFloat().coerceIn(0f, 1f)
}
