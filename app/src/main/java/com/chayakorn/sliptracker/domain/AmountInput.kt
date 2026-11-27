package com.chayakorn.sliptracker.domain

import java.util.Locale

/**
 * แปลงยอดเงินระหว่าง "ข้อความ" กับ "จำนวนสตางค์" (Long)
 *
 * ทำไมเก็บเป็นสตางค์ ไม่ใช้ Double? (B3)
 * Double เก็บทศนิยมฐาน 2 จึงแทน 0.1 ได้ไม่ตรงเป๊ะ เช่น 0.1 + 0.2 = 0.30000000000000004
 * พอรวมยอดหลายรายการ ค่าจะคลาดทีละนิด ส่วน Long เป็นจำนวนเต็ม บวกกี่ครั้งก็ตรงเสมอ
 * จึงเก็บ 50.50 บาท เป็น 5050 สตางค์ แล้วค่อยแปลงเป็น "50.50" ตอนแสดงผล
 *
 * แปลงจากข้อความตรง ๆ โดยไม่ผ่าน Double เลย จะได้ไม่มีโอกาสคลาด
 */
object AmountInput {

    // ตัวเลข มีลูกน้ำได้ ทศนิยมได้ไม่เกิน 2 ตำแหน่ง เช่น 50 / 50.5 / 1,250.00
    private val VALID = Regex("""[0-9][0-9,]*(\.[0-9]{1,2})?""")

    /** จำกัดหลักของบาทกัน Long ล้น (13 หลัก = หลักล้านล้าน เกินพอสำหรับรายจ่ายส่วนตัว) */
    private const val MAX_BAHT_DIGITS = 13

    /**
     * ข้อความ → สตางค์ เช่น "1,250.5" → 125050
     * null = ใช้เป็นยอดเงินไม่ได้ (ว่าง, ติดลบ, เป็นศูนย์, ทศนิยมเกิน 2 ตำแหน่ง ฯลฯ)
     */
    fun parse(text: String): Long? {
        val trimmed = text.trim()
        if (!VALID.matches(trimmed)) return null

        val plain = trimmed.replace(",", "")
        val bahtPart = plain.substringBefore('.')
        val satangPart = plain.substringAfter('.', missingDelimiterValue = "")
        if (bahtPart.length > MAX_BAHT_DIGITS) return null

        // "5" หลังจุด หมายถึง 50 สตางค์ จึงเติม 0 ให้ครบ 2 หลัก
        val satang = bahtPart.toLong() * 100 + satangPart.padEnd(2, '0').toLong()
        return if (satang > 0) satang else null
    }

    /**
     * สตางค์ → ข้อความสำหรับช่องกรอก เช่น 125000 → "1250.00" (ไม่ใส่ลูกน้ำ แก้ไขง่ายกว่า)
     * ระบุ Locale.US เพราะบางภาษาใช้ "," เป็นจุดทศนิยม ผลจะได้เหมือนกันทุกเครื่อง
     */
    fun formatForInput(satang: Long): String =
        String.format(Locale.US, "%d.%02d", satang / 100, satang % 100)

    /** สตางค์ → ข้อความสำหรับแสดงผล เช่น 125000 → "1,250.00" */
    fun formatForDisplay(satang: Long): String =
        String.format(Locale.US, "%,d.%02d", satang / 100, satang % 100)
}

/**
 * หมวดพิเศษ: โอนเงินเข้าบัญชีของตัวเอง (เช่น บัญชีออม) เงินยังเป็นของเรา จึงไม่ใช่รายจ่าย
 * รายการหมวดนี้ยังบันทึกและกันซ้ำตามปกติ แต่ไม่นับในยอดใช้จ่าย กราฟ และงบ
 * ใช้หมวดแทนการเพิ่มคอลัมน์ใหม่ จึงไม่ต้องเปลี่ยนโครงสร้างฐานข้อมูล (ไม่ต้องทำ migration)
 */
const val OWN_TRANSFER = "โอนเข้าบัญชีตัวเอง"

/** หมวดเริ่มต้นตาม CONCEPT หัวข้อ 5 (หมวดสุดท้ายไม่นับเป็นรายจ่าย) */
val DEFAULT_CATEGORIES = listOf("อาหาร", "เดินทาง", "ช้อปปิ้ง", "ที่พัก/บิล", "การเรียน", "อื่น ๆ", OWN_TRANSFER)

/** หมวดนี้นับเป็นรายจ่ายไหม (ทุกหมวด ยกเว้นโอนเข้าบัญชีตัวเอง) */
fun isSpending(category: String): Boolean = category != OWN_TRANSFER

/** ใช้เมื่อผู้ใช้ไม่ได้เลือกหมวด (ตรงกับค่าเริ่มต้นใน Entity ขั้นที่ 7) */
const val UNCATEGORIZED = "ไม่ระบุ"
