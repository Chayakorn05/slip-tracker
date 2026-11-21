package com.chayakorn.sliptracker.domain

/**
 * สรุปผลหลังยืนยันสลิปหลายใบ (ขั้นที่ 10) เช่น "บันทึก 2 ใบ (รวม 1,295.00 บาท) · ข้าม 1 · ซ้ำ 1"
 *
 * เป็น data class ที่ "แก้ไม่ได้" การนับเพิ่มจึงคืนก้อนใหม่ (เช่น withSaved) แทนการแก้ตัวเดิม
 */
data class BatchSummary(
    val saved: Int = 0,
    val savedTotalSatang: Long = 0,
    val skipped: Int = 0,
    val duplicates: Int = 0,
) {
    fun withSaved(amountSatang: Long) = copy(saved = saved + 1, savedTotalSatang = savedTotalSatang + amountSatang)
    fun withSkipped() = copy(skipped = skipped + 1)
    fun withDuplicate() = copy(duplicates = duplicates + 1)

    /** ข้อความสรุปสำหรับแสดงที่หน้าแรก (แสดงเฉพาะส่วนที่มีจำนวนมากกว่า 0) */
    fun toMessage(): String {
        val parts = buildList {
            if (saved > 0) add("บันทึก $saved ใบ (รวม ${AmountInput.formatForDisplay(savedTotalSatang)} บาท)")
            if (skipped > 0) add("ข้าม $skipped")
            if (duplicates > 0) add("ซ้ำ $duplicates (บันทึกไว้แล้ว)")
        }
        return if (parts.isEmpty()) "ไม่ได้บันทึกสลิป" else parts.joinToString(" · ")
    }
}
