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
    fun normalize(text: String): String = normalizePreservingSpaces(text)
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    private fun normalizePreservingSpaces(text: String): String = text
        .replace("\u0E4D\u0E32", "\u0E33")
        .replace("\u0E32\u0E4D", "\u0E33")
        .replace(ZERO_WIDTH_REGEX, "")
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

    // \u0E0A\u0E48\u0E2D\u0E07\u0E23\u0E30\u0E2B\u0E27\u0E48\u0E32\u0E07\u0E15\u0E31\u0E27\u0E2D\u0E31\u0E01\u0E29\u0E23\u0E02\u0E2D\u0E07\u0E40\u0E14\u0E37\u0E2D\u0E19\u0E22\u0E48\u0E2D\u0E40\u0E21\u0E37\u0E48\u0E2D\u0E08\u0E38\u0E14\u0E41\u0E23\u0E01\u0E2B\u0E32\u0E22\u0E44\u0E1B: \u0E2B\u0E25\u0E31\u0E07\u0E1B\u0E23\u0E31\u0E1A\u0E20\u0E32\u0E1E\u0E41\u0E1A\u0E1A Otsu (E2) Tesseract \u0E2D\u0E48\u0E32\u0E19 "\u0E1E.\u0E22." \u0E40\u0E1B\u0E47\u0E19 "\u0E1E\u0E38\u0E22." \u0E44\u0E14\u0E49
    // \u0E22\u0E2D\u0E21\u0E43\u0E2B\u0E49\u0E21\u0E35\u0E2A\u0E23\u0E30\u0E25\u0E48\u0E32\u0E07\u0E41\u0E17\u0E19\u0E08\u0E38\u0E14 \u0E41\u0E15\u0E48\u0E23\u0E39\u0E1B\u0E41\u0E1A\u0E1A\u0E19\u0E35\u0E49\u0E22\u0E31\u0E07\u0E1A\u0E31\u0E07\u0E04\u0E31\u0E1A\u0E08\u0E38\u0E14\u0E17\u0E49\u0E32\u0E22 ($DOT) \u0E40\u0E2A\u0E21\u0E2D \u0E04\u0E33\u0E44\u0E17\u0E22\u0E17\u0E31\u0E48\u0E27\u0E44\u0E1B\u0E08\u0E36\u0E07\u0E44\u0E21\u0E48\u0E16\u0E39\u0E01\u0E08\u0E31\u0E1A\u0E40\u0E1B\u0E47\u0E19\u0E40\u0E14\u0E37\u0E2D\u0E19
    private const val GAP = """\s*[\u0E38\u0E39]?\s*"""

    /**
     * ชื่อเดือนไทย (เต็ม + ย่อ) เรียงจากเดือน 1 ถึง 12
     * เดือนย่อต้องมีจุดอย่างน้อย 1 จุด (เช่น พ.ย. / พ. ย. / พ.ุย. / พ.ย) เพื่อไม่ให้คำไทยทั่วไปอย่าง "พยากรณ์" ถูกจับผิด
     */
    private val THAI_MONTH_PATTERNS: List<Pair<Int, Regex>> = listOf(
        1 to Regex("""มกราคม|ม${DOT}ค$OPT_DOT|ม${GAP}ค$DOT"""),
        2 to Regex("""กุมภาพันธ์|ก${DOT}พ$OPT_DOT|ก${GAP}พ$DOT"""),
        3 to Regex("""มีนาคม|มี${DOT}ค$OPT_DOT|มึ${DOT}ค$OPT_DOT|มี${GAP}ค$DOT"""),
        4 to Regex("""เมษายน|เม${DOT}ย$OPT_DOT|เม${GAP}ย$DOT"""),
        5 to Regex("""พฤษภาคม|พ${DOT}ค$OPT_DOT|พ${GAP}ค$DOT"""),
        6 to Regex("""มิถุนายน|มิ${DOT}ย$OPT_DOT|มิ${GAP}ย$DOT"""),
        7 to Regex("""กรกฎาคม|ก${DOT}ค$OPT_DOT|ก${GAP}ค$DOT"""),
        8 to Regex("""สิงหาคม|ส${DOT}ค$OPT_DOT|ส${GAP}ค$DOT"""),
        9 to Regex("""กันยายน|ก${DOT}ย$OPT_DOT|ก${GAP}ย$DOT"""),
        10 to Regex("""ตุลาคม|ต${DOT}ค$OPT_DOT|ต${GAP}ค$DOT"""),
        11 to Regex("""พฤศจิกายน|พ${DOT}ย$OPT_DOT|พ${GAP}ย$DOT"""),
        12 to Regex("""ธันวาคม|ธ${DOT}ค$OPT_DOT|ธ${GAP}ค$DOT"""),
    )

    /** ผลลัพธ์การจับเดือนไทย พร้อมข้อความดิบที่จับได้จากบรรทัดที่ normalize แล้ว (ใช้ใน benchmark E2) */
    data class ThaiMonthMatch(
        val month: Int,
        val token: String,
    )

    /** หาเลขเดือน (1–12) และข้อความเดือนที่จับได้จากบรรทัดเดียว */
    internal fun findMonthMatchInLine(line: String): ThaiMonthMatch? {
        val cleaned = normalize(line)
        for ((month, regex) in THAI_MONTH_PATTERNS) {
            val match = regex.find(cleaned)
            if (match != null) return ThaiMonthMatch(month, match.value.trim())
        }
        return null
    }

    /** หาเลขเดือน (1–12) จากบรรทัดเดียว */
    internal fun findMonthInLine(line: String): Int? = findMonthMatchInLine(line)?.month

    /**
     * หาเดือนไทย (1–12) พร้อมข้อความเดือนที่จับได้จากข้อความ OCR ภาษาไทยทั้งสลิป
     * ให้ความสำคัญกับบรรทัดที่มีตัวเลขเวลาหรือปี (เช่น 19:43 หรือ 2569) ก่อน
     * เพื่อลดโอกาสจับคำย่อที่บังเอิญโผล่ในส่วนอื่นของสลิป
     */
    fun findThaiMonthMatch(lines: List<String>): ThaiMonthMatch? {
        val normalized = lines.map { normalizeDigits(normalize(it)) }
        // รอบ 1: บรรทัดที่ดูเป็นบรรทัดวันที่/เวลา (มีตัวเลขวัน+ปี หรือมีเวลา HH:mm)
        for (line in normalized) {
            if (DATE_HINT_REGEX.containsMatchIn(line)) {
                findMonthMatchInLine(line)?.let { return it }
            }
        }
        // รอบ 2: ยอมรับเดือนที่อยู่บรรทัดอื่นได้ถ้าไม่เจอพร้อมตัวเลข (เช่น วันที่กับเวลาถูกตัดคนละบรรทัด)
        for (line in normalized) {
            findMonthMatchInLine(line)?.let { return it }
        }
        return null
    }

    /**
     * หาเดือนไทย (1–12) จากข้อความ OCR ภาษาไทยทั้งสลิป
     * ให้ความสำคัญกับบรรทัดที่มีตัวเลขเวลาหรือปี (เช่น 19:43 หรือ 2569) ก่อน
     * เพื่อลดโอกาสจับคำย่อที่บังเอิญโผล่ในส่วนอื่นของสลิป
     */
    fun findThaiMonth(lines: List<String>): Int? = findThaiMonthMatch(lines)?.month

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

    private data class IndexedLine(
        val originalIndex: Int,
        val text: String,
    )

    private data class LabelMatch(
        val labelIndex: Int,
        val receiverIndex: Int,
    )

    /**
     * หาตำแหน่งบรรทัดใน [lines] ที่เป็นชื่อ "ผู้โอน" (null = หาไม่เจอ)
     *
     * กติกาตามรูปแบบสลิปจริง:
     * - TrueMoney (มีลูกศร <<<): บรรทัดชื่อแรกก่อนลูกศร (มักลงท้ายด้วย *** หรือมีคำว่า ผู้โอน/ชื่อ)
     * - กรุงไทย / สลิปที่มีคำว่า "จาก" (รวมกรณีมีขยะไอคอนข้างหน้า): ชื่อผู้โอนอยู่หลังคำว่า "จาก" หรือบรรทัดถัดไป
     * - K PLUS / MAKE: บรรทัดชื่อแรกก่อนส่วนผู้รับที่ขึ้นต้นด้วยคำนำหน้า (นาย/นาง/นางสาว/น.ส./MR/MS...)
     */
    fun findSenderLineIndex(lines: List<String>): Int? {
        val indexed = toIndexedLines(lines)
        if (indexed.isEmpty()) return null

        val arrowPos = findArrowLinePos(indexed)
        if (arrowPos != -1) {
            return findSenderBeforeArrowLine(lines, indexed, arrowPos)
        }

        // ค้นหาเฉพาะส่วนบนก่อนคำนำหน้าผู้รับ ("ไปยัง", "ถึง", "ผู้รับ") เพื่อไม่เผลอหยิบชื่อผู้รับมาเป็นผู้โอน
        val searchLimit = findFirstReceiverLabelPos(indexed) ?: indexed.size
        findSenderAfterFromLabel(indexed, searchLimit)?.let { return it }

        for (i in 0 until searchLimit) {
            val text = indexed[i].text
            if (isSenderSearchStopSection(text)) break
            val candidate = cleanSenderCandidate(text) ?: continue
            if (HONORIFIC_START_REGEX.containsMatchIn(candidate)) {
                return indexed[i].originalIndex
            }
        }
        return null
    }

    /**
     * ดึงชื่อ "ผู้โอน" จากข้อความ OCR ภาษาไทย (null = หาไม่เจอ)
     * ใช้เรียนรู้ชื่อเจ้าของบัญชีอัตโนมัติจากประวัติสลิป
     */
    fun parseSender(lines: List<String>): String? {
        val idx = findSenderLineIndex(lines) ?: return null
        val rawLine = lines[idx]
        if (hasArrowLine(lines)) {
            return cleanTrueMoneyNameCandidate(rawLine)
        }
        val line = normalize(rawLine)
        val parsedFrom = matchFromLabel(line)
        if (parsedFrom != null && !isPlausibleNameBeforeLabel(parsedFrom.first)) {
            cleanSenderCandidate(parsedFrom.second)?.let { return it }
        }
        return cleanSenderCandidate(line)
    }

    /**
     * หาตำแหน่งบรรทัดคำนำหน้าผู้รับ ("ไปยัง", "ถึง", "ผู้รับ", ฯลฯ) ที่สลิปใช้ (null = สลิปแบบไม่มีคำนำหน้า เช่น K PLUS)
     * ใช้ร่วมกับ [ReceiverResolver] เพื่อกำหนดขอบเขตบนของการค้นหาชื่อผู้รับภาษาอังกฤษจาก ML Kit
     */
    /**
     * ควรอ่านบรรทัดชื่อผู้รับซ้ำแบบตัดเฉพาะบรรทัดไหม (F1)
     * วัดกับสลิปจริง: ช่วยมากกับสลิปที่ไม่มีป้าย "ไปยัง" (K PLUS, MAKE) แต่ทำให้ Krungthai ที่มีป้ายแย่ลง
     * จึงอ่านซ้ำเฉพาะเมื่อหาป้ายผู้รับไม่เจอ
     */
    fun shouldRereadReceiverLine(lines: List<String>): Boolean = findReceiverLabelIndex(lines) == null

    fun findReceiverLabelIndex(lines: List<String>): Int? {
        val indexed = toIndexedLines(lines)
        if (indexed.isEmpty()) return null
        val senderIdx = findSenderLineIndex(lines)

        findAfterReceiverLabelMatch(indexed, excludedIndex = senderIdx)?.let { return it.labelIndex }
        for (line in indexed) {
            val parsedLabel = matchReceiverLabel(line.text) ?: continue
            if (!isPlausibleNameBeforeLabel(parsedLabel.first)) return line.originalIndex
        }
        return null
    }

    /**
     * หาตำแหน่งบรรทัดใน [lines] ที่ [parseReceiver] ใช้ดึงชื่อผู้รับ (null = หาไม่เจอ)
     * คง index ดั้งเดิมของ [lines] ไว้แม้มีบรรทัดว่างแทรกอยู่ เพื่อใช้อ้างอิงกรอบพิกัดของบรรทัดเดียวกันได้
     *
     * จะไม่คืนบรรทัดของผู้โอน ([findSenderLineIndex]) เด็ดขาด (ถ้าตรงกันให้ข้ามไปหาบรรทัดถัดไป
     * หรือคืน null เพื่อเปิดทางให้ [ReceiverResolver] ไปดึงชื่อภาษาอังกฤษจาก ML Kit แทน)
     */
    fun findReceiverLineIndex(lines: List<String>): Int? {
        val indexed = toIndexedLines(lines)
        if (indexed.isEmpty()) return null
        val senderIdx = findSenderLineIndex(lines)

        // เส้นลูกศร (เช่น <<<) พบเฉพาะบนสลิป TrueMoney: ข้อมูลผู้โอนอยู่ด้านบนทั้งหมดจึงต้องค้นต่อจากบรรทัดนี้เท่านั้น
        val arrowPos = findArrowLinePos(indexed)
        if (arrowPos != -1) {
            return findAfterArrowLine(lines, indexed, arrowPos, excludedIndex = senderIdx)
        }

        findAfterReceiverLabelMatch(indexed, excludedIndex = senderIdx)?.let { return it.receiverIndex }
        findAfterSenderAccount(indexed, excludedIndex = senderIdx)?.let { return it }
        findAfterSenderBank(indexed, excludedIndex = senderIdx)?.let { return it }
        return null
    }

    private fun toIndexedLines(lines: List<String>): List<IndexedLine> =
        lines.mapIndexed { index, raw -> IndexedLine(index, normalize(raw)) }
            .filter { it.text.isNotEmpty() }

    fun hasArrowLine(lines: List<String>): Boolean =
        lines.any { ARROW_LINE_REGEX.matches(normalize(it)) }

    /**
     * ทำความสะอาดบรรทัดชื่อผู้รับที่เลือกไว้แล้ว:
     * ตัดคำนำหน้า (เช่น "ไปยัง"), ขยะหน้าคำนำหน้าชื่อ, อัญประกาศ/ดอกจันท้าย,
     * และคืน null หากเป็นชื่อธนาคาร เลขบัญชี หรือขยะ OCR
     */
    fun cleanReceiverLine(text: String, isTrueMoney: Boolean = false): String? {
        if (isTrueMoney) {
            return cleanTrueMoneyNameCandidate(text, ::cleanReceiverCandidate)
        }
        val line = normalize(text)
        val parsedLabel = matchReceiverLabel(line)
        if (parsedLabel != null && !isPlausibleNameBeforeLabel(parsedLabel.first)) {
            cleanReceiverCandidate(parsedLabel.second)?.let { return it }
        }
        return cleanReceiverCandidate(line)
    }

    /**
     * เดาชื่อผู้รับ / ร้านค้า จากข้อความ OCR ภาษาไทย (null = หาไม่เจอ)
     *
     * สลิปไทยมี 2 รูปแบบหลัก:
     * 1. มีคำนำหน้าชัดเจน เช่น "ไปยัง", "ถึง", "ผู้รับ", "เข้าบัญชี", "ชำระให้"
     *    (รวมกรณีมีขยะไอคอนอยู่หน้าคำนำหน้า เช่น "ฮฮฮ'  ไปยัง")
     *    → เอาข้อความหลังคำนำหน้า หรือบรรทัดถัดไปที่ไม่ใช่ชื่อธนาคาร/เลขบัญชี
     * 2. ไม่มีคำว่า "ไปยัง" (ใช้ลูกศรลงแทน เช่น K PLUS และบางแบบของกรุงไทย)
     *    → หาเลขบัญชีที่ถูกบังของผู้โอน (เช่น XXX-X-XX123-4 หรือ %%%-%-%99-%)
     *      หรือบรรทัดชื่อ+ธนาคารของผู้โอน แล้วเอาบรรทัดชื่อผู้รับถัดลงมา
     */
    fun parseReceiver(lines: List<String>): String? {
        val idx = findReceiverLineIndex(lines) ?: return null
        return cleanReceiverLine(lines[idx], isTrueMoney = hasArrowLine(lines))
    }

    private fun findArrowLinePos(lines: List<IndexedLine>): Int =
        lines.indexOfFirst { ARROW_LINE_REGEX.matches(it.text) }

    private fun findFirstReceiverLabelPos(indexed: List<IndexedLine>): Int? {
        for (i in indexed.indices) {
            val parsed = matchReceiverLabel(indexed[i].text) ?: continue
            if (!isPlausibleNameBeforeLabel(parsed.first)) return i
        }
        return null
    }

    private fun findSenderBeforeArrowLine(
        rawLines: List<String>,
        indexed: List<IndexedLine>,
        arrowPos: Int,
    ): Int? {
        for (i in 0 until arrowPos) {
            val line = indexed[i]
            val candidate = cleanTrueMoneyNameCandidate(rawLines[line.originalIndex], ::cleanSenderCandidate) ?: continue
            if (candidate.endsWith("*") ||
                TRUE_MONEY_SENDER_LABEL_REGEX.containsMatchIn(line.text) ||
                HONORIFIC_START_REGEX.containsMatchIn(candidate)
            ) {
                return line.originalIndex
            }
        }
        return null
    }

    private fun findSenderAfterFromLabel(indexed: List<IndexedLine>, searchLimit: Int): Int? {
        for (i in 0 until searchLimit) {
            val parsedFrom = matchFromLabel(indexed[i].text) ?: continue
            val (before, after) = parsedFrom
            if (isPlausibleNameBeforeLabel(before)) continue

            if (cleanSenderCandidate(after) != null) {
                return indexed[i].originalIndex
            }
            for (j in (i + 1)..minOf(i + 3, searchLimit - 1)) {
                val candidateLine = indexed[j]
                if (isStopSection(candidateLine.text) || matchReceiverLabel(candidateLine.text) != null) break
                if (cleanSenderCandidate(candidateLine.text) != null) {
                    return candidateLine.originalIndex
                }
            }
        }
        return null
    }

    private fun findAfterArrowLine(
        rawLines: List<String>,
        indexed: List<IndexedLine>,
        arrowPos: Int,
        excludedIndex: Int? = null,
    ): Int? {
        for (j in (arrowPos + 1)..indexed.lastIndex) {
            val line = indexed[j]
            if (isStopSection(line.text)) break
            if (line.originalIndex == excludedIndex) continue
            if (cleanTrueMoneyNameCandidate(rawLines[line.originalIndex], ::cleanReceiverCandidate) != null) {
                return line.originalIndex
            }
        }
        return null
    }

    /**
     * ทำความสะอาดบรรทัดชื่อของ TrueMoney:
     * ต้องตัดคำนำหน้าที่ตามด้วยช่องว่าง >= 2 ตัว หรืออัญประกาศ (” " “) ก่อนเรียก [normalize]
     * เพราะ [normalize] จะยุบช่องว่างซ้ำเหลือช่องเดียวทำให้แยกคำนำหน้ากับชื่อไม่ออก
     */
    private fun cleanTrueMoneyNameCandidate(
        raw: String,
        cleanCandidate: (String) -> String? = ::cleanReceiverCandidate,
    ): String? {
        val preserved = normalizePreservingSpaces(raw)
            .trimStart(':', '-', '•', '>', '<', '·', '|', ' ')
        if (preserved.isEmpty() || isTrueMoneyAccountLine(preserved)) return null

        val withoutLabel = TRUE_MONEY_LEADING_LABEL_REGEX.replaceFirst(preserved, "")
        val withoutQuotes = withoutLabel.replace(TRUE_MONEY_QUOTE_REGEX, "")
        val normalized = normalize(withoutQuotes)
        if (isTrueMoneyAccountLine(normalized)) return null
        return cleanCandidate(normalized)
    }

    private fun isTrueMoneyAccountLine(line: String): Boolean =
        isMaskedAccountLine(line) ||
            isBankOrChannelLine(line) ||
            ACCOUNT_LABEL_LINE_REGEX.containsMatchIn(line)

    private fun findAfterReceiverLabelMatch(lines: List<IndexedLine>, excludedIndex: Int? = null): LabelMatch? {
        for (i in lines.indices) {
            val parsedLabel = matchReceiverLabel(lines[i].text) ?: continue
            val (before, after) = parsedLabel
            if (isPlausibleNameBeforeLabel(before)) continue

            // กรณีชื่อผู้รับอยู่บรรทัดเดียวกับคำนำหน้า เช่น "ไปยัง นาย สมชาย ใจดี"
            if (lines[i].originalIndex != excludedIndex && cleanReceiverCandidate(after) != null) {
                return LabelMatch(labelIndex = lines[i].originalIndex, receiverIndex = lines[i].originalIndex)
            }

            // กรณีชื่อผู้รับอยู่บรรทัดถัดไป (ข้ามชื่อธนาคารหรือเลขบัญชีได้หลายบรรทัด)
            for (j in (i + 1)..minOf(i + 4, lines.lastIndex)) {
                val candidateLine = lines[j]
                if (isStopSection(candidateLine.text)) break
                if (candidateLine.originalIndex == excludedIndex) continue
                if (cleanReceiverCandidate(candidateLine.text) != null) {
                    return LabelMatch(labelIndex = lines[i].originalIndex, receiverIndex = candidateLine.originalIndex)
                }
            }
        }
        return null
    }

    private fun findAfterSenderAccount(lines: List<IndexedLine>, excludedIndex: Int? = null): Int? {
        // เลขบัญชีที่ถูกบังตัวแรก (เช่น XXX-X-XX123-4 หรือ %%%-%-%99-%) มักเป็นของผู้โอน
        val senderAccountIndex = lines.indexOfFirst { isMaskedAccountLine(it.text) }
        if (senderAccountIndex == -1) return null

        for (j in (senderAccountIndex + 1)..minOf(senderAccountIndex + 5, lines.lastIndex)) {
            val line = lines[j]
            if (isStopSection(line.text)) break
            if (line.originalIndex == excludedIndex) continue
            if (cleanReceiverCandidate(line.text) != null) return line.originalIndex
        }
        return null
    }

    /**
     * Fallback สำหรับ K PLUS เมื่อ OCR อ่านเลขบัญชีที่ถูกบังไม่ได้เลย:
     * หาชื่อผู้โอนที่มีบรรทัดธนาคารตามหลัง แล้วเอาบรรทัดชื่อถัดไปเป็นชื่อผู้รับ (ไม่คืนชื่อผู้โอนเด็ดขาด)
     */
    private fun findAfterSenderBank(lines: List<IndexedLine>, excludedIndex: Int? = null): Int? {
        var senderBankIndex = -1
        for (i in lines.indices) {
            if (isStopSection(lines[i].text)) break
            if (cleanReceiverCandidate(lines[i].text) != null) {
                val hasBankAfter = ((i + 1)..minOf(i + 2, lines.lastIndex))
                    .any { isBankOrChannelLine(lines[it].text) }
                if (hasBankAfter) {
                    senderBankIndex = ((i + 1)..minOf(i + 2, lines.lastIndex))
                        .first { isBankOrChannelLine(lines[it].text) }
                    break
                }
            }
        }
        if (senderBankIndex == -1) return null

        for (j in (senderBankIndex + 1)..minOf(senderBankIndex + 5, lines.lastIndex)) {
            val line = lines[j]
            if (isStopSection(line.text)) break
            if (line.originalIndex == excludedIndex) continue
            if (cleanReceiverCandidate(line.text) != null) return line.originalIndex
        }
        return null
    }

    private fun matchFromLabel(line: String): Pair<String, String>? {
        FROM_END_LABEL_REGEX.find(line)?.let { m ->
            return m.groupValues[1] to ""
        }
        FROM_INLINE_LABEL_REGEX.find(line)?.let { m ->
            return m.groupValues[1] to m.groupValues[3]
        }
        return null
    }

    private fun matchReceiverLabel(line: String): Pair<String, String>? {
        RECEIVER_LABEL_REGEX.find(line)?.let { m ->
            return m.groupValues[1] to m.groupValues[3]
        }
        END_RECEIVER_LABEL_REGEX.find(line)?.let { m ->
            return m.groupValues[1] to ""
        }
        TO_LABEL_REGEX.find(line)?.let { m ->
            return m.groupValues[1] to m.groupValues[2]
        }
        MERCHANT_LABEL_REGEX.find(line)?.let { m ->
            return m.groupValues[1] to m.groupValues[2]
        }
        return null
    }

    private fun isPlausibleNameBeforeLabel(rawBefore: String): Boolean {
        val before = rawBefore.trim()
        if (before.isEmpty()) return false
        // ขยะไอคอนหน้าคำว่า "ไปยัง" มักสั้นและมีสัญลักษณ์หรือตัวเลขปน เช่น "ฮฮฮ'", "ฮฮฮ9", "| 6]"
        if (before.any { !isThaiOrLatinLetter(it) && !it.isWhitespace() && it != '.' }) return false
        val words = before.split(' ').filter { it.isNotEmpty() }
        val startsWithKnownPrefix = HONORIFIC_START_REGEX.containsMatchIn(before) ||
            BUSINESS_PREFIXES.any { before.startsWith(it, ignoreCase = true) }
        return startsWithKnownPrefix || words.size >= 2
    }

    private fun isStopSection(line: String): Boolean =
        STOP_SECTION_KEYWORDS.any { line.contains(it, ignoreCase = true) }

    // สำหรับสลิปแบบไม่มีคำว่า "จาก" ห้ามหยุดที่ "รหัสอ้างอิง"/"เลขที่รายการ" เพราะกรุงไทยวางไว้ด้านบนเหนือชื่อผู้โอน
    private fun isSenderSearchStopSection(line: String): Boolean =
        SENDER_STOP_SECTION_KEYWORDS.any { line.contains(it, ignoreCase = true) }

    private fun containsForbiddenLabelWord(text: String): Boolean =
        FORBIDDEN_RECEIVER_KEYWORDS.any { text.contains(it, ignoreCase = true) }

    internal fun isMaskedAccountLine(line: String): Boolean {
        if (MASKED_ACCOUNT_REGEX.containsMatchIn(line)) return true
        val nonSpace = line.filter { !it.isWhitespace() }
        if (nonSpace.length < 4) return false
        val thaiConsonants = nonSpace.count { it in '\u0E01'..'\u0E2E' }
        if (thaiConsonants >= 3) return false
        val accountChars = nonSpace.count {
            it in '0'..'9' || it in '๐'..'๙' ||
                it == 'x' || it == 'X' || it == '%' || it == '#' || it == '*' ||
                it == '-' || it == '(' || it == ')' || it == '<' || it == '>'
        }
        return accountChars >= 4 && accountChars * 10 >= nonSpace.length * 7
    }

    private fun isBankOrChannelLine(raw: String): Boolean {
        val cleaned = raw.trim()
            .trimStart('[', '(', '{', ':', '-', '•', '>', '<', '·', '|', '"', '\'', ' ')
            .trimEnd(']', ')', '}', ':', '-', '•', '>', '<', '·', '|', '"', '\'', ' ')
        if (cleaned.isEmpty()) return false

        val compact = cleaned.replace(" ", "")
        if (BANK_ONLY_NAMES.any { compact.equals(it, ignoreCase = true) }) return true

        val afterPrefixDot = BANK_PREFIX_DOT_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.replace(" ", "")
        if (afterPrefixDot != null) {
            if (cleaned.startsWith("ธ.") || cleaned.startsWith("ธ ")) return true
            if (BANK_ONLY_NAMES.any { afterPrefixDot.equals(it, ignoreCase = true) }) return true
        }
        return false
    }

    /**
     * ทำความสะอาดและกรองบรรทัดเบื้องต้นร่วมกันสำหรับทั้งชื่อผู้โอนและชื่อผู้รับ
     */
    private fun cleanCandidateBase(raw: String): String? {
        var cleaned = raw.trim()
            .trimStart(':', '-', '•', '>', '<', '·', '|', '"', '\'', '“', '”', '‘', '’', ' ')
            .trim()
        cleaned = stripTrailingGarbage(cleaned)
        cleaned = stripLeadingHonorificGarbage(cleaned)
        cleaned = stripTrailingGarbage(cleaned).trim()

        if (cleaned.length < 3) return null
        if (isMaskedAccountLine(cleaned)) return null
        if (isBankOrChannelLine(cleaned)) return null
        if (isStopSection(cleaned)) return null
        if (containsForbiddenLabelWord(cleaned)) return null
        if (matchReceiverLabel(cleaned) != null) return null
        if (MONEY_LINE_REGEX.containsMatchIn(cleaned)) return null
        if (DATE_HINT_REGEX.containsMatchIn(cleaned) && findMonthInLine(cleaned) != null) return null
        return cleaned
    }

    /**
     * กรองและทำความสะอาดบรรทัดที่อาจเป็นชื่อผู้รับ (คืน null ถ้าเป็นข้อมูลอื่น เช่น เลขบัญชี ชื่อธนาคารเดี่ยว ๆ หรือขยะ OCR)
     */
    private fun cleanReceiverCandidate(raw: String): String? {
        val cleaned = cleanCandidateBase(raw) ?: return null

        // ต้องมีตัวอักษรไทยอย่างน้อย 3 ตัว (กันไอคอน/ขยะ OCR/ตัวเลขล้วน ๆ)
        val thaiLetterCount = cleaned.count { it in '\u0E01'..'\u0E2E' }
        if (thaiLetterCount < 3) return null

        return cleaned
    }

    private fun cleanSenderCandidate(raw: String): String? {
        val cleaned = cleanCandidateBase(raw) ?: return null
        if (matchFromLabel(cleaned) != null) return null
        if (STATUS_LINE_KEYWORDS.any { cleaned.contains(it, ignoreCase = true) }) return null

        val thaiLetterCount = cleaned.count { it in '\u0E01'..'\u0E2E' }
        val latinLetterCount = cleaned.count { it in 'A'..'Z' || it in 'a'..'z' }
        val hasEnglishHonorific = thaiLetterCount == 0 &&
            HONORIFIC_START_REGEX.containsMatchIn(cleaned) &&
            latinLetterCount >= 3
        if (thaiLetterCount < 3 && !hasEnglishHonorific) return null

        return cleaned
    }

    internal fun stripLeadingHonorificGarbage(text: String): String {
        val match = HONORIFIC_NOISE_PREFIX_REGEX.find(text) ?: return text
        val prefix = match.groupValues[1]
        val lastChar = prefix.lastOrNull() ?: return text
        // ถ้าไม่มีตัวคั่นก่อนคำนำหน้า (เช่น "ร้านทนาย") ห้ามตัดเพราะเป็นส่วนหนึ่งของคำ
        if (!lastChar.isWhitespace() && isThaiOrLatinLetter(lastChar)) return text

        val trimmedPrefix = prefix.trim()
        if (HONORIFIC_START_REGEX.containsMatchIn(trimmedPrefix)) return text
        if (BUSINESS_PREFIXES.any { trimmedPrefix.startsWith(it, ignoreCase = true) }) return text

        val looksLikeNoise = trimmedPrefix.length <= 8 ||
            trimmedPrefix.any { !isThaiOrLatinLetter(it) && !it.isWhitespace() }
        return if (looksLikeNoise) text.substring(match.range.first + prefix.length) else text
    }

    private fun stripTrailingGarbage(text: String): String {
        var result = text
        while (true) {
            val next = result
                .trimEnd(':', ';', '|', '•', '·', '<', '>', '"', '\'', '“', '”', '‘', '’', ' ')
                .replace(TRAILING_SPACED_OR_QUOTED_STARS_REGEX, "")
            if (next == result) break
            result = next
        }
        return result
    }

    private fun isThaiOrLatinLetter(c: Char): Boolean =
        c in '\u0E00'..'\u0E7F' || c in 'A'..'Z' || c in 'a'..'z'

    private val ZERO_WIDTH_REGEX = Regex("[\u200B\u200C\u200D\uFEFF]")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val DATE_HINT_REGEX = Regex("""(?<![0-9])[0-9]{1,2}:[0-9]{2}(?![0-9])|(?<![0-9])(?:25|20)[0-9]{2}(?![0-9])""")

    private val THAI_FULL_DATE_REGEX = Regex(
        """(?<![0-9])([0-9]{1,2})\s*([^\d\n]{2,14}?)\s*([0-9]{4}|[0-9]{2})\s*[-,]?\s*([0-9]{1,2}):([0-9]{2})(?![0-9])""",
    )

    // จับคำนำหน้าผู้รับแม้มีขยะไอคอนด้านซ้าย (เช่น "ฮฮฮ'  ไปยัง", "ฮฮฮ9  ไปยัง", "| 6]  ไปยัง")
    private val RECEIVER_LABEL_REGEX = Regex(
        """^(.*?(?:^|[\s\p{P}\p{S}0-9]))(ไปยัง|ผู้รับเงิน|ผู้รับ|เข้าบัญชี|ชำระให้|จ่ายให้)(?:\s*:?\s*(.*))$""",
    )
    private val END_RECEIVER_LABEL_REGEX = Regex(
        """^(.{0,8}?)(ไปยัง|ผู้รับเงิน|ผู้รับ)\s*:?\s*$""",
    )
    private val TO_LABEL_REGEX = Regex(
        """^(.*?(?:^|[\s\p{P}\p{S}0-9]))ถึง(?:\s*:?\s*$|\s*:?\s+(.*))$""",
    )
    private val MERCHANT_LABEL_REGEX = Regex(
        """^([^\u0E00-\u0E7F]{0,12})ร้านค้า(?:\s*:?\s*$|\s*:\s*(.*))$""",
    )
    private val FROM_END_LABEL_REGEX = Regex(
        """^(.*?(?:^|[\s\p{P}\p{S}0-9]))(จาก|ผู้โอน)\s*:?\s*$""",
    )
    private val FROM_INLINE_LABEL_REGEX = Regex(
        """^(.*?(?:^|[\s\p{P}\p{S}0-9]))(จาก|ผู้โอน)(?:\s*:?\s+(.*))$""",
    )

    private val HONORIFIC_NOISE_PREFIX_REGEX = Regex(
        """^(.+?)(นางสาว|นาง|นาย|น\.ส\.|ด\.ช\.|ด\.ญ\.|(?:Mrs|Ms|Mr)\.(?=\s|[\u0E00-\u0E7FA-Za-z])|(?:Mrs|Ms|Mr|Miss)(?=\s))(?=\s|[\u0E00-\u0E7FA-Za-z])""",
        RegexOption.IGNORE_CASE,
    )
    private val HONORIFIC_START_REGEX = Regex(
        """^(?:นางสาว|นาง|นาย|น\.ส\.|ด\.ช\.|ด\.ญ\.|(?:Mrs|Ms|Mr)\.(?=\s|[\u0E00-\u0E7FA-Za-z]|$)|(?:Mrs|Ms|Mr|Miss)(?=\s|$))""",
        RegexOption.IGNORE_CASE,
    )
    private val BUSINESS_PREFIXES = listOf("ร้าน", "บจก", "หจก", "บริษัท")
    private val TRAILING_SPACED_OR_QUOTED_STARS_REGEX = Regex("""(?:\s+|(?<=["'“”‘’]))\*+$""")
    private val BANK_PREFIX_DOT_REGEX = Regex("""^[^\s.]{1,4}\.\s*(.+)$""")
    private val ARROW_LINE_REGEX = Regex("""^\s*[<>«»]{2,}\s*$""")
    private val TRUE_MONEY_LEADING_LABEL_REGEX = Regex("""^[^\s"“”]+(?:\s{2,}|\s*["“”]+)\s*""")
    private val TRUE_MONEY_SENDER_LABEL_REGEX = Regex("""^(?:ผู้โอน|ผู้ส่ง|ชื่อ)(?:\s{2,}|\s*["“”:]|\s+)""")
    private val TRUE_MONEY_QUOTE_REGEX = Regex("""["“”]""")
    private val ACCOUNT_LABEL_LINE_REGEX = Regex("""^บัญชี\S*\s+[0-9๐-๙*#%xX-]""")

    // เลขบัญชีหรือพร้อมเพย์ที่ถูกบัง เช่น XXX-X-XX123-4, xxx-x-x1234-x, ***-*-1234-*
    // รวมถึง "%%%-%-%%123-4", "%#%#-%-%%99-9", "%*%-%-%%99-9" เพราะโมเดล tha.traineddata มักอ่านตัว X เป็น %/#/*
    // ต้องมี "-" หรือตัวเลขปนด้วย เพื่อไม่ให้จับ "***" ท้ายชื่อที่ถูกบังนามสกุล เช่น "นาย สมชาย ใ***"
    private val MASKED_ACCOUNT_REGEX = Regex("""(?i)(?:[x*%#]{2,}|[x*%#]-)[x*%#0-9-]*[-0-9][x*%#0-9-]*""")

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

    private val SENDER_STOP_SECTION_KEYWORDS = listOf(
        "จำนวนเงิน",
        "จำนวน",
        "ค่าธรรมเนียม",
        "วันที่ทำรายการ",
        "บันทึกช่วยจำ",
        "สแกนตรวจสอบ",
        "ตรวจสอบสลิป",
    )

    private val STATUS_LINE_KEYWORDS = listOf(
        "โอนเงินสำเร็จ",
        "จ่ายบิลสำเร็จ",
        "ทำรายการสำเร็จ",
        "รายการสำเร็จ",
    )

    private val FORBIDDEN_RECEIVER_KEYWORDS = listOf(
        "จาก",
        "ไปยัง",
        "บาท",
        "จำนวน",
        "ค่าธรรมเนียม",
        "รหัสอ้างอิง",
        "เลขที่รายการ",
        "วันที่",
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
        "ทหารไทยธนชาต",
        "ธนาคารทหารไทยธนชาต",
        "ธ.ก.ส.",
        "ธกส",
        "ธอส.",
        "ธนาคารอาคารสงเคราะห์",
        "ยูโอบี",
        "ธนาคารยูโอบี",
        "ซีไอเอ็มบี",
        "ธนาคารซีไอเอ็มบี",
        "เกียรตินาคิน",
        "เกียรตินาคินภัทร",
        "ทิสโก้",
        "ธนาคารทิสโก้",
        "แลนด์แอนด์เฮ้าส์",
        "ทรูมันนี่",
        "ทรูมันนี่วอลเล็ท",
        "ทรูมันนี่วอลเล็ต",
        "วอลเล็ท",
        "วอลเล็ต",
        "บัญชีทรูมันนี่",
        "TrueMoney",
        "เป๋าตัง",
        "PaoTang",
        "พร้อมเพย์",
        "PromptPay",
        "Krungthai",
        "KBank",
        "KPLUS",
        "SCB",
        "BBL",
        "BAY",
        "TTB",
        "GSB",
        "BAAC",
        "GHB",
        "UOB",
        "CIMB",
        "KKP",
        "TISCO",
        "LHB",
    )
}
