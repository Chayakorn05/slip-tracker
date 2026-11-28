package com.chayakorn.sliptracker.domain

/**
 * ตัดสินใจว่าต้องคัดลอกไฟล์โมเดล OCR จาก assets ลงเครื่องใหม่หรือไม่ (E2)
 *
 * เหตุผล: เดิมเช็กแค่ไฟล์มีอยู่และขนาด > 0 ทำให้เครื่องที่เคยติดตั้งโมเดลเก่า (เช่น tessdata_fast)
 * ไม่ได้รับโมเดลใหม่ (เช่น tessdata_best) เมื่ออัปเดตแอป จึงต้องเทียบขนาดกับไฟล์ใน assets ด้วย
 */
object ModelFileCheck {

    /**
     * คืน true เมื่อต้องคัดลอกใหม่:
     * - ยังไม่มีไฟล์เดิม (`existingSize == null`)
     * - ไฟล์เดิมว่างหรือไม่สมบูรณ์ (`existingSize <= 0`)
     * - ขนาดไฟล์เดิมไม่ตรงกับขนาดใน assets (`existingSize != assetSize`)
     */
    fun needsCopy(existingSize: Long?, assetSize: Long): Boolean {
        if (existingSize == null || existingSize <= 0L) return true
        return existingSize != assetSize
    }
}
