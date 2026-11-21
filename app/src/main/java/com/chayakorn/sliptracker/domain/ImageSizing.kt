package com.chayakorn.sliptracker.domain

/**
 * คำนวณขนาดรูปย่อ (A4) เป็นฟังก์ชันล้วน จึงทดสอบบนคอมได้
 *
 * ทำไมต้องย่อ? รูปสลิปเต็มขนาดอาจใหญ่หลาย MB ถ้าเก็บทุกใบ พื้นที่จะเต็มเร็ว
 * และถ้าถอดรหัสรูปเต็มขนาดเข้าหน่วยความจำทั้งก้อน แอปอาจ OutOfMemory
 */
object ImageSizing {

    /**
     * inSampleSize ของ BitmapFactory = ถอดรหัสรูปโดยข้ามพิกเซล เช่น 2 = เอาทุก 2 พิกเซล (กว้าง/สูงเหลือครึ่ง)
     * ช่วยประหยัดหน่วยความจำตั้งแต่ตอนอ่านไฟล์ (ต่างจากการย่อทีหลังที่ต้องโหลดเต็มก่อน)
     *
     * เลือกเลขยกกำลัง 2 ที่ "ใหญ่ที่สุด" ซึ่งด้านยาวหลังข้ามพิกเซลยังไม่เล็กกว่า [maxLongEdge]
     * (ให้เหลือใหญ่กว่าเป้าหมายนิดหน่อย แล้วค่อยย่อละเอียดด้วย [targetSize] ภาพจะคมกว่า)
     */
    fun inSampleSize(width: Int, height: Int, maxLongEdge: Int): Int {
        require(width > 0 && height > 0 && maxLongEdge > 0) { "ขนาดต้องมากกว่า 0" }
        val longEdge = maxOf(width, height)
        var sample = 1
        while (longEdge / (sample * 2) >= maxLongEdge) {
            sample *= 2
        }
        return sample
    }

    /**
     * ขนาดสุดท้ายของรูปย่อ: ย่อให้ด้านยาวไม่เกิน [maxLongEdge] โดยคงสัดส่วนเดิม
     * ถ้ารูปเล็กกว่าอยู่แล้ว ไม่ขยาย (คืนขนาดเดิม)
     */
    fun targetSize(width: Int, height: Int, maxLongEdge: Int): Pair<Int, Int> {
        require(width > 0 && height > 0 && maxLongEdge > 0) { "ขนาดต้องมากกว่า 0" }
        val longEdge = maxOf(width, height)
        if (longEdge <= maxLongEdge) return width to height
        val scale = maxLongEdge.toDouble() / longEdge
        // coerceAtLeast(1) กันรูปผอมยาวมาก ๆ จนด้านสั้นกลายเป็น 0 พิกเซล
        return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
    }
}
