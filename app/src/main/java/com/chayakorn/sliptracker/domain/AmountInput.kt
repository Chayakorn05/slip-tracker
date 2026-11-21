package com.chayakorn.sliptracker.domain

import java.util.Locale

/**
 * แปลงยอดเงินระหว่าง "ข้อความในช่องกรอก" กับ "ตัวเลข"
 * แยกจาก UI เพื่อทดสอบได้ว่าผู้ใช้พิมพ์แบบไหนแล้วรับได้/ไม่ได้
 */
object AmountInput {

    // ตัวเลข มีลูกน้ำได้ ทศนิยมได้ไม่เกิน 2 ตำแหน่ง เช่น 50 / 50.5 / 1,250.00
    private val VALID = Regex("""[0-9][0-9,]*(\.[0-9]{1,2})?""")

    /** null = ข้อความนี้ใช้เป็นยอดเงินไม่ได้ (ว่าง, ติดลบ, เป็นศูนย์, ทศนิยมเกิน 2 ตำแหน่ง ฯลฯ) */
    fun parse(text: String): Double? {
        val trimmed = text.trim()
        if (!VALID.matches(trimmed)) return null
        val value = trimmed.replace(",", "").toDoubleOrNull() ?: return null
        return if (value > 0.0) value else null
    }

    /**
     * ตัวเลขสำหรับใส่ในช่องกรอก เช่น 1250.0 → "1250.00" (ไม่ใส่ลูกน้ำ แก้ไขง่ายกว่า)
     * ระบุ Locale.US เพราะบางภาษาใช้ "," เป็นจุดทศนิยม ผลจะได้เหมือนกันทุกเครื่อง
     */
    fun formatForInput(value: Double): String = String.format(Locale.US, "%.2f", value)

    /** ตัวเลขสำหรับแสดงผล เช่น 1250.0 → "1,250.00" */
    fun formatForDisplay(value: Double): String = String.format(Locale.US, "%,.2f", value)
}

/** หมวดเริ่มต้นตาม CONCEPT หัวข้อ 5 */
val DEFAULT_CATEGORIES = listOf("อาหาร", "เดินทาง", "ช้อปปิ้ง", "ที่พัก/บิล", "การเรียน", "อื่น ๆ")

/** ใช้เมื่อผู้ใช้ไม่ได้เลือกหมวด (ตรงกับค่าเริ่มต้นใน Entity ขั้นที่ 7) */
const val UNCATEGORIZED = "ไม่ระบุ"
