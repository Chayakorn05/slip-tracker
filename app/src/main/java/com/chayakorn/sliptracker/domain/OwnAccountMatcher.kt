package com.chayakorn.sliptracker.domain

/**
 * จับคู่เลขบัญชี / เบอร์พร้อมเพย์ที่ถูกบังบนสลิปกับเลขบัญชีของตัวเอง (10 หลัก)
 *
 * ใช้ผลจาก ML Kit เพราะอ่านเลขบัญชีที่ถูกบัง (เช่น `XXX-X-X1234-X`, `XXX-XXX-1234`, `XXX-X-XX123-4`)
 * ได้แม่นกว่าชื่อบัญชีภาษาไทยที่ OCR มักอ่านเพี้ยน
 *
 * เหตุผลที่ต้องมีเลขบัญชีที่ถูกบังอย่างน้อย 2 ชุดบนสลิป:
 * สลิปที่มีชุดเดียวแทบทั้งหมดเป็นสลิปจ่ายบิล/ร้านค้า ซึ่งเลขเดียวที่เห็นคือ "บัญชีผู้โอน (ตัวผู้ใช้เอง)"
 * จึงห้ามตีความว่าเป็นการโอนเข้าบัญชีตัวเอง
 */
object OwnAccountMatcher {

    /** แปลงข้อความเลขบัญชีที่ผู้ใช้กรอก (คั่นด้วยขึ้นบรรทัดใหม่หรือลูกน้ำ) เป็นเลข 10 หลักล้วน */
    fun parseOwnAccountNumbers(raw: String): List<String> =
        raw.split('\n', ',')
            .map { entry -> entry.filter { it in '0'..'9' } }
            .filter { it.length == ACCOUNT_LENGTH }
            .distinct()

    /**
     * ค้นหาเลขบัญชีที่ถูกบังทั้งหมดในบรรทัด ML Kit เรียงตามตำแหน่งบนลงล่าง (`top`)
     * คืนค่าที่ปรับรูปเป็น 10 ตัวอักษร `[0-9X]` แล้ว (ตัด `-`, แปลง `x`/`*`/`%`/`#` เป็น `X`)
     */
    fun maskedAccounts(lines: List<OcrLine>): List<String> =
        lines.sortedBy { it.top }
            .flatMap { line ->
                MASKED_TOKEN_REGEX.findAll(line.text).mapNotNull { match ->
                    normalizeMask(match.value)
                }.toList()
            }

    /**
     * คืนเลขบัญชีที่ถูกบังของ "ผู้รับ" (ตัวสุดท้ายเมื่อพบบนสลิปตั้งแต่ 2 ชุดขึ้นไป)
     * คืน null ถ้าพบ 0 หรือ 1 ชุด (เช่น จ่ายบิล/ร้านค้าที่มีเฉพาะเลขบัญชีผู้โอน)
     */
    fun receiverMask(lines: List<OcrLine>): String? {
        val masks = maskedAccounts(lines)
        return if (masks.size >= 2) masks.last() else null
    }

    /**
     * ตรวจว่า [mask] ตรงกับเลขบัญชี 10 หลัก [account] หรือไม่
     * ต้องมีตัวเลขที่มองเห็นได้อย่างน้อย 3 หลัก เพื่อไม่ให้บังเอิญชนเมื่อสลิปบังเกือบหมด
     */
    fun matches(mask: String, account: String): Boolean {
        if (account.length != ACCOUNT_LENGTH || !account.all { it in '0'..'9' }) return false
        val normalized = normalizeMaskOrPattern(mask) ?: return false
        if (normalized.count { it in '0'..'9' } < MIN_VISIBLE_DIGITS) return false

        for (i in 0 until ACCOUNT_LENGTH) {
            val ch = normalized[i]
            if (ch in '0'..'9' && ch != account[i]) return false
        }
        return true
    }

    /** คืน true เมื่อเลขบัญชีผู้รับบนสลิปตรงกับเลขบัญชีตัวเองข้อใดข้อหนึ่ง */
    fun isOwnAccountTransfer(lines: List<OcrLine>, ownAccounts: List<String>): Boolean {
        if (ownAccounts.isEmpty()) return false
        val receiver = receiverMask(lines) ?: return false
        return ownAccounts.any { matches(receiver, it) }
    }

    /**
     * ปรับรูปตัวเลขที่ถูกบังจาก OCR ให้เป็น 10 ตัวอักษร `[0-9X]`
     * ต้องมีทั้งตัวเลขอย่างน้อย 1 ตัว และอักขระบังอย่างน้อย 1 ตัว
     */
    private fun normalizeMask(raw: String): String? {
        val normalized = normalizeMaskOrPattern(raw) ?: return null
        val hasDigit = normalized.any { it in '0'..'9' }
        val hasMask = normalized.any { it == 'X' }
        return if (hasDigit && hasMask) normalized else null
    }

    private fun normalizeMaskOrPattern(raw: String): String? {
        val compact = raw.trim().replace("-", "")
        if (compact.length != ACCOUNT_LENGTH) return null
        return buildString(ACCOUNT_LENGTH) {
            for (c in compact) {
                when (c) {
                    in '0'..'9' -> append(c)
                    'X', 'x', '*', '%', '#' -> append('X')
                    else -> return null
                }
            }
        }
    }

    private const val ACCOUNT_LENGTH = 10
    private const val MIN_VISIBLE_DIGITS = 3

    // จับเฉพาะกลุ่มอักขระบัญชีที่อยู่แยกเป็นคำ เพื่อไม่ให้ตัดบางส่วนของรหัสอ้างอิงยาว ๆ มาใช้
    private val MASKED_TOKEN_REGEX = Regex("""(?<![0-9A-Za-z*%#-])[0-9xX*%#-]+(?![0-9A-Za-z*%#-])""")
}
