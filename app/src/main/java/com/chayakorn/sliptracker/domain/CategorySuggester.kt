package com.chayakorn.sliptracker.domain

/** แหล่งที่มาของหมวดที่แอปเลือกไว้ให้ล่วงหน้าในหน้ายืนยัน (C4) */
enum class CategorySource(val label: String) {
    OWN_ACCOUNT("ตรงกับชื่อบัญชีตัวเอง"),
    LEARNED_OWNER("ชื่อผู้รับตรงกับชื่อคุณ (แอปเรียนรู้จากสลิป)"),
    PREVIOUS_SLIP("เลือกให้จากครั้งก่อน"),
}

/** ผลการจัดหมวดอัตโนมัติ (ผู้ใช้เห็นและเปลี่ยนได้เสมอในหน้ายืนยัน) */
data class CategorySuggestion(
    val category: String,
    val source: CategorySource,
)

/** คู่ (ผู้รับ, หมวด) จากประวัติรายการที่เคยบันทึก (ใช้กับ Room query โดยตรง) */
data class ReceiverCategory(
    val receiver: String,
    val category: String,
)

/**
 * จัดหมวดอัตโนมัติจากชื่อผู้รับ โดยจำจากการเลือกของผู้ใช้เอง ไม่ใช้ AI และไม่ต่อเน็ต (C4)
 *
 * ลำดับความสำคัญ:
 * 1. ชื่อผู้รับตรงกับ "ชื่อบัญชีของตัวเอง" ที่ผู้ใช้ตั้งไว้ → เลือก [OWN_TRANSFER] ("โอนเข้าบัญชีตัวเอง")
 * 2. เคยบันทึกผู้รับคนนี้ไว้แล้ว → เลือกหมวดล่าสุดของผู้รับคนนั้น
 * 3. ไม่เคยมี → คืน null (ให้ผู้ใช้เลือกเอง)
 */
object CategorySuggester {

    /**
     * แปลงชื่อผู้รับเป็น key กลางเพื่อเทียบกันได้แม้เขียนต่างกันเล็กน้อย:
     * - normalize ภาษาไทย (รวม "ํา" → "ำ")
     * - ตัดคำนำหน้าชื่อ (นาย, นาง, นางสาว, น.ส., ด.ช., ด.ญ., คุณ, Mr., Mrs., Ms., Miss)
     * - ตัดช่องว่าง จุด ขีด ดอกจัน (เช่น ชื่อที่ธนาคารบังท้ายด้วย ***) และแปลงอังกฤษเป็นตัวพิมพ์เล็ก
     */
    fun normalizeKey(name: String): String {
        var text = ThaiSlipParser.normalize(name).lowercase()
        // ตัดคำนำหน้าซ้ำได้เผื่อมีมากกว่า 1 คำ เช่น "คุณ นาย ..."
        while (true) {
            val stripped = TITLE_PREFIX_REGEX.replaceFirst(text, "").trimStart()
            if (stripped == text) break
            text = stripped
        }
        return KEY_NOISE_REGEX.replace(text, "")
    }

    /**
     * แปลงข้อความชื่อบัญชีตัวเองที่ผู้ใช้กรอก (คั่นด้วยขึ้นบรรทัดใหม่หรือลูกน้ำ) เป็นรายการชื่อที่สะอาด
     */
    fun parseOwnAccountNames(raw: String): List<String> =
        raw.split('\n', ',')
            .map { ThaiSlipParser.normalize(it) }
            .filter { it.isNotEmpty() }
            .distinct()

    /**
     * เดาหมวดให้สลิป 1 ใบ (null = ไม่แน่ใจ ให้ผู้ใช้เลือกเอง)
     *
     * @param receiver ชื่อผู้รับที่ OCR อ่านได้
     * @param ownAccountNames รายชื่อบัญชีของตัวเองที่ผู้ใช้ตั้งไว้
     * @param history ประวัติ (ผู้รับ → หมวด) เรียงจากล่าสุดไปเก่าสุด
     * @param learnedOwnerKeys ชุดชื่อเจ้าของบัญชีที่แอปเรียนรู้จากผู้โอนบนสลิป
     */
    fun suggest(
        receiver: String?,
        ownAccountNames: List<String>,
        history: List<ReceiverCategory>,
        learnedOwnerKeys: Set<String> = emptySet(),
    ): CategorySuggestion? {
        if (receiver.isNullOrBlank()) return null
        val receiverKey = normalizeKey(receiver)
        if (receiverKey.length < MIN_KEY_LENGTH) return null

        // 1. ตรวจชื่อบัญชีตัวเองที่ผู้ใช้ตั้งไว้ก่อน (แม้เคยเผลอบันทึกเป็นหมวดอื่นมาก่อน)
        if (ownAccountNames.any { matchesOwnAccount(receiver, receiverKey, it) }) {
            return CategorySuggestion(OWN_TRANSFER, CategorySource.OWN_ACCOUNT)
        }

        // 2. ตรวจชื่อเจ้าของบัญชีที่แอปเรียนรู้จากผู้โอนบนสลิป (ก่อนประวัติผู้รับ)
        if (OwnerNameLearner.isOwner(receiver, learnedOwnerKeys)) {
            return CategorySuggestion(OWN_TRANSFER, CategorySource.LEARNED_OWNER)
        }

        // 3. หาจากประวัติรายการล่าสุดของผู้รับคนเดียวกัน (ข้ามรายการที่ "ไม่ระบุ")
        val matched = history.firstOrNull { entry ->
            entry.category != UNCATEGORIZED && normalizeKey(entry.receiver) == receiverKey
        }
        return matched?.let { CategorySuggestion(it.category, CategorySource.PREVIOUS_SLIP) }
    }

    /**
     * ตรวจว่าชื่อผู้รับตรงกับชื่อบัญชีตัวเองหรือไม่:
     * - ตรงกันทั้งชื่อ (หลังตัดคำนำหน้าและช่องว่าง)
     * - ชื่อผู้รับขึ้นต้นด้วยชื่อที่ผู้ใช้ตั้ง (เช่น ตั้งชื่อจริง "ชยากร" แต่สลิปขึ้น "นาย ชยากร ใจดี")
     * - หรือสลิปบังนามสกุลด้วย * (เช่น "นาย ชยากร ใ***") และชื่อเต็มที่ผู้ใช้ตั้งขึ้นต้นด้วยส่วนที่ไม่ถูกบัง
     */
    private fun matchesOwnAccount(rawReceiver: String, receiverKey: String, ownName: String): Boolean {
        val ownKey = normalizeKey(ownName)
        if (ownKey.length < MIN_KEY_LENGTH) return false
        if (receiverKey == ownKey) return true
        if (ownKey.length >= MIN_PREFIX_LENGTH && receiverKey.startsWith(ownKey)) return true
        if ('*' in rawReceiver && receiverKey.length >= MIN_PREFIX_LENGTH && ownKey.startsWith(receiverKey)) {
            return true
        }
        return false
    }

    private const val MIN_KEY_LENGTH = 2
    private const val MIN_PREFIX_LENGTH = 3

    private val TITLE_PREFIX_REGEX = Regex(
        """^(?:นางสาว|น\.ส\.|นาย|นาง|ด\.ช\.|ด\.ญ\.|คุณ|mrs\.?|ms\.?|mr\.?|miss)\s*""",
        RegexOption.IGNORE_CASE,
    )

    private val KEY_NOISE_REGEX = Regex("""[\s.\-_*•·:,'"()]+""")
}
