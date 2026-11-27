package com.chayakorn.sliptracker.domain

/**
 * แยก "ชื่อเดือนไทย" และ "ชื่อผู้รับ" จากข้อความ OCR ภาษาไทย (Tesseract) (C3)
 *
 * เป็นฟังก์ชันล้วน (Kotlin ล้วน) จึงทดสอบบนคอมได้ทันทีเหมือน SlipParser และ TxnTimeResolver
 *
 * บทเรียนจาก prototype Python (CONCEPT หัวข้อ 6):
 * - Tesseract มักอ่านสระ "ำ" (\u0E33) แยกเป็น "ํา" (\u0E4D\u0E32) จึงต้อง normalize ก่อนหาคำสำคัญ
 * - Tesseract ภาษาไทยมักแทรกช่องว่างระหว่างตัวอักษรหรือรอบจุด เช่น "20 พ. ย. 2569"
 */
object ThaiSlipParser {

    /**
     * ปรับข้อความภาษาไทยจาก OCR ให้เป็นรูปแบบมาตรฐาน:
     * - รวม "ํา" (นิคหิต + สระอา) เป็น "ำ"
     * - ลบอักขระความกว้างศูนย์ และยุบช่องว่างซ้ำ
     */
    fun normalize(text: String): String = text
        .replace("\u0E4D\u0E32", "\u0E33")
        .replace("\u0E32\u0E4D", "\u0E33")
        .replace(ZERO_WIDTH_REGEX, "")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    /** แปลงเลขไทย (๐-๙) เป็นเลขอารบิก (0-9) เฉพาะตอนแยกวันที่ภาษาไทย */
    private fun normalizeDigits(text: String): String = buildString(text.length) {
        for (c in text) {
            append(if (c in '๐'..'๙') ('0' + (c - '๐')) else c)
        }
    }

    // ตัวคั่นจุดในชื่อเดือนย่อ: รองรับทั้ง "." "," ช่องว่าง และสระล่างอย่าง "ุ" ที่ Tesseract บางทีอ่านติดมากับจุด (เช่น "พ.ุย.")
    private const val DOT = """\s*[.,]\s*[\u0E38\u0E39]?\s*"""
    private const val OPT_DOT = """(?:\s*[.,]\s*[\u0E38\u0E39]?)?"""

    /**
     * ชื่อเดือนไทย (เต็ม + ย่อ) เรียงจากเดือน 1 ถึง 12
     * เดือนย่อต้องมีจุดอย่างน้อย 1 จุด (เช่น พ.ย. / พ. ย. / พ.ุย. / พ.ย) เพื่อไม่ให้คำไทยทั่วไปอย่าง "พยากรณ์" ถูกจับผิด
     */
    private val THAI_MONTH_PATTERNS: List<Pair<Int, Regex>> = listOf(
        1 to Regex("""มกราคม|ม${DOT}ค$OPT_DOT|ม\s*ค$DOT"""),
        2 to Regex("""กุมภาพันธ์|ก${DOT}พ$OPT_DOT|ก\s*พ$DOT"""),
        3 to Regex("""มีนาคม|มี${DOT}ค$OPT_DOT|มึ${DOT}ค$OPT_DOT|มี\s*ค$DOT"""),
        4 to Regex("""เมษายน|เม${DOT}ย$OPT_DOT|เม\s*ย$DOT"""),
        5 to Regex("""พฤษภาคม|พ${DOT}ค$OPT_DOT|พ\s*ค$DOT"""),
        6 to Regex("""มิถุนายน|มิ${DOT}ย$OPT_DOT|มิ\s*ย$DOT"""),
        7 to Regex("""กรกฎาคม|ก${DOT}ค$OPT_DOT|ก\s*ค$DOT"""),
        8 to Regex("""สิงหาคม|ส${DOT}ค$OPT_DOT|ส\s*ค$DOT"""),
        9 to Regex("""กันยายน|ก${DOT}ย$OPT_DOT|ก\s*ย$DOT"""),
        10 to Regex("""ตุลาคม|ต${DOT}ค$OPT_DOT|ต\s*ค$DOT"""),
        11 to Regex("""พฤศจิกายน|พ${DOT}ย$OPT_DOT|พ\s*ย$DOT"""),
        12 to Regex("""ธันวาคม|ธ${DOT}ค$OPT_DOT|ธ\s*ค$DOT"""),
    )

    /** หาเลขเดือน (1–12) จากบรรทัดเดียว */
    internal fun findMonthInLine(line: String): Int? {
        val cleaned = normalize(line)
        return THAI_MONTH_PATTERNS.firstOrNull { (_, regex) -> regex.containsMatchIn(cleaned) }?.first
    }

    /**
     * หาเดือนไทย (1–12) จากข้อความ OCR ภาษาไทยทั้งสลิป
     * ให้ความสำคัญกับบรรทัดที่มีตัวเลขเวลาหรือปี (เช่น 19:43 หรือ 2569) ก่อน
     * เพื่อลดโอกาสจับคำย่อที่บังเอิญโผล่ในส่วนอื่นของสลิป
     */
    fun findThaiMonth(lines: List<String>): Int? {
        val normalized = lines.map { normalizeDigits(normalize(it)) }
        // รอบ 1: บรรทัดที่ดูเป็นบรรทัดวันที่/เวลา (มีตัวเลขวัน+ปี หรือมีเวลา HH:mm)
        for (line in normalized) {
            if (DATE_HINT_REGEX.containsMatchIn(line)) {
                findMonthInLine(line)?.let { return it }
            }
        }
        // รอบ 2: ยอมรับเดือนที่อยู่บรรทัดอื่นได้ถ้าไม่เจอพร้อมตัวเลข (เช่น วันที่กับเวลาถูกตัดคนละบรรทัด)
        for (line in normalized) {
            findMonthInLine(line)?.let { return it }
        }
        return null
    }

    /**
     * หาวันเวลาเต็มจากข้อความ OCR ภาษาไทยโดยตรง เช่น "20 พ.ย. 2569 - 19:43" หรือ "1 ม.ค. 69 02:15 น."
     * ใช้เมื่อ ML Kit ละตินอ่านบรรทัดวันที่ไม่ได้เลย
     */
    fun findThaiSlipDate(lines: List<String>): TxnTimeResolver.SlipDate? {
        for (rawLine in lines) {
            val line = normalizeDigits(normalize(rawLine))
            val match = THAI_FULL_DATE_REGEX.find(line) ?: continue
            val (day, monthPart, year, hour, minute) = match.destructured
            val month = findMonthInLine(monthPart) ?: continue
            val date = TxnTimeResolver.SlipDate(
                day = day.toInt(),
                month = month,
                year = TxnTimeResolver.toGregorianYear(year),
                hour = hour.toInt(),
                minute = minute.toInt(),
            )
            if (date.day in 1..31 && date.hour in 0..23 && date.minute in 0..59) return date
        }
        return null
    }

    /**
     * เดาชื่อผู้รับ / ร้านค้า จากข้อความ OCR ภาษาไทย (null = หาไม่เจอ)
     *
     * สลิปไทยมี 2 รูปแบบหลัก:
     * 1. มีคำนำหน้าชัดเจน เช่น "ไปยัง", "ถึง", "ผู้รับ", "เข้าบัญชี", "ชำระให้"
     *    → เอาข้อความหลังคำนำหน้า หรือบรรทัดถัดไปที่ไม่ใช่ชื่อธนาคาร/เลขบัญชี
     * 2. ไม่มีคำว่า "ไปยัง" (ใช้ลูกศรลงแทน เช่น K PLUS และบางแบบของกรุงไทย)
     *    → หาเลขบัญชีที่ถูกบังตัวแรก (เช่น XXX-X-XX123-4 ซึ่งเป็นของผู้โอน)
     *    แล้วเอาบรรทัดชื่อแรกที่อยู่ถัดลงมา (ก่อนจะถึงส่วนจำนวนเงิน/เลขอ้างอิง)
     */
    fun parseReceiver(lines: List<String>): String? {
        val cleaned = lines.map(::normalize).filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return null

        findAfterReceiverLabel(cleaned)?.let { return it }
        findAfterSenderAccount(cleaned)?.let { return it }
        return null
    }

    private fun findAfterReceiverLabel(lines: List<String>): String? {
        for (i in lines.indices) {
            val match = RECEIVER_LABEL_REGEX.find(lines[i]) ?: continue
            // กรณีชื่อผู้รับอยู่บรรทัดเดียวกับคำนำหน้า เช่น "ไปยัง นาย สมชาย ใจดี"
            val inline = cleanReceiverCandidate(lines[i].substring(match.range.last + 1))
            if (inline != null) return inline

            // กรณีชื่อผู้รับอยู่บรรทัดถัดไป (ข้ามชื่อธนาคารหรือเลขบัญชีได้ไม่เกิน 2 บรรทัด)
            for (j in (i + 1)..minOf(i + 3, lines.lastIndex)) {
                if (isStopSection(lines[j])) break
                val candidate = cleanReceiverCandidate(lines[j])
                if (candidate != null) return candidate
            }
        }
        return null
    }

    private fun findAfterSenderAccount(lines: List<String>): String? {
        // เลขบัญชีที่ถูกบังตัวแรก (เช่น XXX-X-XX123-4 หรือ xxx-x-x1234-x) มักเป็นของผู้โอน
        val senderAccountIndex = lines.indexOfFirst { MASKED_ACCOUNT_REGEX.containsMatchIn(it) }
        if (senderAccountIndex == -1) return null

        for (j in (senderAccountIndex + 1)..minOf(senderAccountIndex + 4, lines.lastIndex)) {
            val line = lines[j]
            if (isStopSection(line)) break
            val candidate = cleanReceiverCandidate(line)
            if (candidate != null) return candidate
        }
        return null
    }

    private fun isStopSection(line: String): Boolean =
        STOP_SECTION_KEYWORDS.any { line.contains(it, ignoreCase = true) }

    /**
     * กรองและทำความสะอาดบรรทัดที่อาจเป็นชื่อผู้รับ (คืน null ถ้าเป็นข้อมูลอื่น เช่น เลขบัญชี ชื่อธนาคารเดี่ยว ๆ หรือยอดเงิน)
     */
    private fun cleanReceiverCandidate(raw: String): String? {
        val trimmed = raw.trim().trimStart(':', '-', '•', '>', '·', ' ').trimEnd(':', ' ')
        if (trimmed.length < 2) return null
        if (MASKED_ACCOUNT_REGEX.containsMatchIn(trimmed)) return null
        if (isStopSection(trimmed)) return null
        if (MONEY_LINE_REGEX.containsMatchIn(trimmed)) return null
        if (DATE_HINT_REGEX.containsMatchIn(trimmed) && findMonthInLine(trimmed) != null) return null

        // ข้ามบรรทัดที่เป็นชื่อธนาคารหรือระบบชำระเงินอย่างเดียว (เช่น "กรุงไทย", "ธนาคารกสิกรไทย", "พร้อมเพย์")
        val compact = trimmed.replace(" ", "")
        if (BANK_ONLY_NAMES.any { compact.equals(it, ignoreCase = true) }) return null

        // ต้องมีตัวอักษรไทยหรืออังกฤษอย่างน้อย 2 ตัว (กันไอคอน/ขีด/เลขล้วน ๆ)
        val letterCount = trimmed.count { it in '\u0E01'..'\u0E2E' || it in 'A'..'Z' || it in 'a'..'z' }
        if (letterCount < 2) return null

        return trimmed
    }

    private val ZERO_WIDTH_REGEX = Regex("[\u200B\u200C\u200D\uFEFF]")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val DATE_HINT_REGEX = Regex("""(?<![0-9])[0-9]{1,2}:[0-9]{2}(?![0-9])|(?<![0-9])(?:25|20)[0-9]{2}(?![0-9])""")

    private val THAI_FULL_DATE_REGEX = Regex(
        """(?<![0-9])([0-9]{1,2})\s*([^\d\n]{2,14}?)\s*([0-9]{4}|[0-9]{2})\s*[-,]?\s*([0-9]{1,2}):([0-9]{2})(?![0-9])""",
    )

    // ยอมให้มีขยะจากไอคอนด้านซ้ายของคำว่า "ไปยัง" (เช่น "| 6]  ไปยัง" ที่เจอในสลิปกรุงไทยจริง)
    // แต่ไม่จับคำว่า "ไปยัง" ที่อยู่กลางประโยคภาษาไทย
    private val RECEIVER_LABEL_REGEX = Regex(
        """^[^\u0E00-\u0E7F]{0,12}(?:ไปยัง|ถึง|ผู้รับ(?:เงิน)?|เข้าบัญชี|ชำระให้|จ่ายให้|ร้านค้า)(?:\s*:?\s*|$)""",
    )

    // เลขบัญชีหรือพร้อมเพย์ที่ถูกบัง เช่น XXX-X-XX123-4, xxx-x-x1234-x, ***-*-1234-*
    // รวมถึง "%%%-%-%%123-4" เพราะโมเดล tha.traineddata มักอ่านตัว X เป็น %
    private val MASKED_ACCOUNT_REGEX = Regex("""(?i)(?:x{2,}|\*{2,}|%{2,})[\s-]*[x*%0-9-]+""")

    private val MONEY_LINE_REGEX = Regex("""[0-9][0-9,]*\.[0-9]{2}\s*(?:บาท|THB)?$""", RegexOption.IGNORE_CASE)

    private val STOP_SECTION_KEYWORDS = listOf(
        "จำนวนเงิน",
        "จำนวน",
        "ค่าธรรมเนียม",
        "วันที่ทำรายการ",
        "เลขที่รายการ",
        "รหัสอ้างอิง",
        "บันทึกช่วยจำ",
        "สแกนตรวจสอบ",
        "ตรวจสอบสลิป",
    )

    private val BANK_ONLY_NAMES = listOf(
        "กรุงไทย",
        "ธนาคารกรุงไทย",
        "กสิกรไทย",
        "ธนาคารกสิกรไทย",
        "ไทยพาณิชย์",
        "ธนาคารไทยพาณิชย์",
        "กรุงเทพ",
        "ธนาคารกรุงเทพ",
        "กรุงศรี",
        "ธนาคารกรุงศรี",
        "ธนาคารกรุงศรีอยุธยา",
        "ออมสิน",
        "ธนาคารออมสิน",
        "ทีทีบี",
        "ธนาคารทหารไทยธนชาต",
        "ธ.ก.ส.",
        "พร้อมเพย์",
        "PromptPay",
        "Krungthai",
        "KBank",
        "SCB",
        "BBL",
        "TTB",
    )
}
