package com.chayakorn.sliptracker.domain

/**
 * ผลลัพธ์ OCR ในรูปแบบของแอปเราเอง (ไม่ใช่คลาสของ ML Kit)
 *
 * ทำไมไม่ใช้คลาสของ ML Kit ตรง ๆ?
 * - ไฟล์นี้ใช้แค่ Kotlin ล้วน ไม่มีคลาสของ Android หรือ ML Kit เลย
 * - ขั้นที่ 4 จะเขียน parseAmount() รับ List<OcrLine> แล้วทดสอบด้วย unit test บนคอม
 *   ซึ่งรันได้เร็ว ไม่ต้องเปิด emulator (คลาสของ Android อย่าง Rect ใช้ใน unit test ธรรมดาไม่ได้)
 * - สร้างข้อมูลทดสอบเองได้ง่าย เช่น OcrLine("45.00", 0, 100, 200, 172)
 */

/** ข้อความ 1 บรรทัดที่ OCR อ่านได้ พร้อมตำแหน่งในรูป (หน่วยเป็น pixel ของรูปต้นฉบับ) */
data class OcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float? = null,
) {
    /** ความสูงของบรรทัด ใช้เดาว่าตัวอักษรใหญ่แค่ไหน (ยอดเงินบนสลิปมักตัวใหญ่สุด) */
    val height: Int get() = bottom - top
}

/** กลุ่มบรรทัดที่อยู่ใกล้กัน ML Kit จัดให้เหมือน "ย่อหน้า" */
data class OcrBlock(
    val lines: List<OcrLine>,
)
