package com.chayakorn.sliptracker.domain

/**
 * หมวดพิเศษ: โอนเงินเข้าบัญชีของตัวเอง (เช่น บัญชีออม) เงินยังเป็นของเรา จึงไม่ใช่รายจ่าย
 * รายการหมวดนี้ยังบันทึกและกันซ้ำตามปกติ แต่ไม่นับในยอดใช้จ่าย กราฟ และงบ
 * ใช้หมวดแทนการเพิ่มคอลัมน์ใหม่ จึงไม่ต้องเปลี่ยนโครงสร้างฐานข้อมูล
 */
const val OWN_TRANSFER = "โอนเข้าบัญชีตัวเอง"

/** หมวดเริ่มต้นตาม CONCEPT หัวข้อ 5 (หมวดสุดท้ายไม่นับเป็นรายจ่าย) */
val DEFAULT_CATEGORIES = listOf("อาหาร", "เดินทาง", "ช้อปปิ้ง", "ที่พัก/บิล", "การเรียน", "อื่น ๆ", OWN_TRANSFER)

/** หมวดนี้นับเป็นรายจ่ายไหม (ทุกหมวด ยกเว้นโอนเข้าบัญชีตัวเอง) */
fun isSpending(category: String): Boolean = category != OWN_TRANSFER

/** ใช้เมื่อผู้ใช้ไม่ได้เลือกหมวด (ตรงกับค่าเริ่มต้นใน Entity ขั้นที่ 7) */
const val UNCATEGORIZED = "ไม่ระบุ"

/**
 * รายการหมวดเริ่มต้นทั้งหมดสำหรับเติมลงฐานข้อมูลครั้งแรกและตอน migrate (F4)
 * รวมไว้ที่เดียวเพื่อให้ AppDatabase callback และ MIGRATION_3_4 ใช้ชุดเดียวกันเสมอ
 */
object DefaultCategories {
    data class Seed(
        val name: String,
        val sortOrder: Int,
        val isSystem: Boolean,
    )

    val SYSTEM_NAMES: Set<String> = setOf(OWN_TRANSFER, UNCATEGORIZED)

    /** ลำดับมาตรฐานทั้งหมด: หมวดทั่วไป + โอนเข้าบัญชีตัวเอง + ไม่ระบุอยู่ท้ายสุด */
    val ALL_NAMES: List<String> = DEFAULT_CATEGORIES + UNCATEGORIZED

    val SEEDS: List<Seed> = ALL_NAMES.mapIndexed { index, name ->
        Seed(
            name = name,
            sortOrder = index,
            isSystem = name in SYSTEM_NAMES,
        )
    }
}

/**
 * กฎตรวจสอบชื่อหมวดหมู่ (ฟังก์ชันล้วนใน domain/ สำหรับ F4)
 */
object CategoryRules {

    const val MAX_NAME_LENGTH = 30

    /**
     * ปรับชื่อหมวดให้เป็นมาตรฐาน:
     * - รวมสระ "ำ" ที่แยกเป็น "ํา" และตัดอักขระความกว้างศูนย์
     * - ตัดช่องว่างหัว-ท้าย และยุบช่องว่างซ้ำตรงกลางเหลือช่องเดียว
     */
    fun normalizeName(raw: String): String = ThaiSlipParser.normalize(raw)

    /** หมวดนี้แก้ชื่อหรือลบได้ไหม (หมวดระบบแก้ไข/ลบไม่ได้) */
    fun canEdit(name: String): Boolean = normalizeName(name) !in DefaultCategories.SYSTEM_NAMES

    /**
     * ตรวจความถูกต้องของชื่อหมวดก่อนเพิ่มหรือแก้ชื่อ
     *
     * @param raw ข้อความที่ผู้ใช้กรอก
     * @param existing รายชื่อหมวดที่มีอยู่แล้วในระบบ
     * @param renamingFrom ชื่อเดิมกรณีแก้ชื่อ (null = เพิ่มใหม่) ถ้าแก้เป็นชื่อเดิมหลังปรับรูปแบบถือว่าผ่าน
     * @return ข้อความ error ภาษาไทย หรือ null ถ้าถูกต้อง
     */
    fun validateName(
        raw: String,
        existing: List<String>,
        renamingFrom: String? = null,
    ): String? {
        val normalized = normalizeName(raw)
        if (normalized.isEmpty()) {
            return "กรุณากรอกชื่อหมวด"
        }
        if (raw.any { it == '\t' || it == '\n' || it == '\r' }) {
            return "ชื่อหมวดห้ามมีแท็บหรือขึ้นบรรทัดใหม่"
        }
        if (normalized.length > MAX_NAME_LENGTH) {
            return "ชื่อหมวดต้องไม่เกิน $MAX_NAME_LENGTH ตัวอักษร"
        }
        if (normalized in DefaultCategories.SYSTEM_NAMES) {
            return "ไม่สามารถใช้ชื่อหมวดระบบได้"
        }

        val normalizedFrom = renamingFrom?.let(::normalizeName)
        if (normalized == normalizedFrom) {
            return null
        }

        if (existing.any { normalizeName(it) == normalized }) {
            return "มีหมวด \"$normalized\" อยู่แล้ว"
        }
        return null
    }
}
