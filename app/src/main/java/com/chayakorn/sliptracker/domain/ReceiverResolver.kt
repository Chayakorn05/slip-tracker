package com.chayakorn.sliptracker.domain

import kotlin.math.abs

/**
 * ตัดสินใจเลือกว่าชื่อผู้รับบนสลิปควรใช้ข้อความภาษาไทยจาก Tesseract หรือภาษาอังกฤษจาก ML Kit
 *
 * เหตุผลจากการวัดผลบนสลิปจริง 142 ใบ:
 * - ค่าความมั่นใจของ Tesseract แยกไทย/อังกฤษไม่ออก (0.6–0.9 ทั้งคู่) แต่ความมั่นใจของ ML Kit แยกได้ชัด
 * - บางสลิป Tesseract ข้ามบรรทัดชื่อภาษาอังกฤษแล้วไปจับบรรทัดอื่นด้านล่างแทน
 *   จึงต้องค้นหาในช่วงระหว่างบรรทัดคำนำหน้า ("ไปยัง", "ถึง", "ผู้รับ") ถึงบรรทัดที่ parser ไทยเลือก
 */
object ReceiverResolver {

    enum class Source {
        THAI,
        ENGLISH,
    }

    data class ReceiverChoice(
        val text: String,
        val source: Source,
    )

    /** ผลลัพธ์พร้อมข้อมูลวินิจฉัยสำหรับ benchmark เพื่อปรับค่า threshold จากสลิปจริง */
    data class ReceiverDebug(
        val choice: ReceiverChoice?,
        val thaiReceiverText: String?,
        val thaiReceiverConf: Float?,
        val mlkitAlignedText: String?,
        val mlkitAlignedConf: Float?,
        val thaiReceiverLine: OcrLine? = null,
        val thaiReceiverLineIndex: Int? = null,
    )

    // ปรับจูนจากผล benchmark บนสลิปจริง 142 ใบ: ชื่ออังกฤษจริงได้ 0.75–0.90, ขยะจากภาษาไทยได้ 0.25–0.50
    const val ENGLISH_CONF_MIN = 0.70f
    const val GLOBAL_ENGLISH_CONF_MIN = 0.75f

    private const val ROW_EXPAND_RATIO = 0.30
    private const val SAME_ROW_OVERLAP_RATIO = 0.25
    private const val WINDOW_BOTTOM_EXPAND_RATIO = 0.50
    private const val FALLBACK_WINDOW_LINE_HEIGHTS = 3.0
    private const val MIN_ENGLISH_LETTERS = 3
    private const val MAX_DIGIT_PERCENT = 30
    private const val CODE_TOKEN_MIN_LENGTH = 6

    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val ENGLISH_NAME_REGEX = Regex("""^[A-Za-z0-9][A-Za-z0-9 .,'()_&/-]*$""")
    private val TRAILING_PARENS_REGEX = Regex("""\s*\(([^()]*)\)\s*$""")
    private val OUTER_PARENS_REGEX = Regex("""^\(([^()]*)\)$""")
    private val ENGLISH_HONORIFIC_START_REGEX = Regex("""^(?:MR|MRS|MS|MISS)\.?\s+""", RegexOption.IGNORE_CASE)

    private val KNOWN_LABEL_KEYWORDS = listOf(
        "krungthai",
        "promptpay",
        "prompt pay",
        "pay",
        "kbank",
        "k plus",
        "kplus",
        "make",
        "truemoney",
        "wallet",
        "bank",
        "scb",
        "kasikorn",
        "transfer",
        "successful",
        "government",
        "lottery",
        "office",
        // ที่อยู่ (เช่น TrueMoney พิมพ์ "Chang Wat Phayao," ไว้ท้ายสลิป) ไม่ใช่ชื่อผู้รับ
        "chang wat",
        "amphoe",
        "tambon",
        "district",
        "province",
    )

    // บรรทัดลูกศรล้วน ("<<<") มีเฉพาะสลิป TrueMoney ซึ่ง ThaiSlipParser ใช้หาผู้รับได้แน่นอนแล้ว
    private val ARROW_LINE = Regex("""^\s*[<>«»]{2,}\s*$""")

    private data class AlignedRow(
        val text: String,
        val confidence: Float?,
    )

    /** เลือกชื่อผู้รับที่ดีที่สุดระหว่างผล OCR ภาษาไทยกับ ML Kit ละติน */
    fun resolve(thaiLines: List<OcrLine>, mlkitLines: List<OcrLine>): ReceiverChoice? =
        resolveWithDebug(thaiLines, mlkitLines).choice

    /** เหมือน [resolve] แต่คืนค่ากลางของทั้งสองฝั่งไว้ใช้ใน benchmark ปรับ threshold */
    fun resolveWithDebug(thaiLines: List<OcrLine>, mlkitLines: List<OcrLine>): ReceiverDebug {
        val primary = resolvePrimary(thaiLines, mlkitLines)
        if (primary.choice != null && primary.choice.source == Source.ENGLISH) return primary
        // สลิปที่มีบรรทัดลูกศร (TrueMoney) หาตำแหน่งผู้รับจากโครงสร้างได้แล้ว ไม่ต้องเดาจากบรรทัดอังกฤษทั้งสลิป
        // (สลิปจริงเคยได้ที่อยู่ "Chang Wat Phayao," มาแทนชื่อไทยที่ถูกอยู่แล้ว)
        if (primary.choice != null && thaiLines.any { ARROW_LINE.matches(it.text) }) return primary

        // Fallback ระดับทั้งสลิป: เมื่อ Tesseract หาคำว่า "ไปยัง" ไม่เจอหรือได้ผลไทย/null
        // ให้รับบรรทัดอังกฤษเมื่อมีผู้สมัครที่ผ่านเกณฑ์ความมั่นใจ >= 0.75 เพียงบรรทัดเดียวเท่านั้น
        val globalCandidates = mlkitLines.mapNotNull { line ->
            val conf = line.confidence ?: return@mapNotNull null
            if (conf < GLOBAL_ENGLISH_CONF_MIN) return@mapNotNull null
            val candidate = cleanEnglishCandidate(line.text) ?: return@mapNotNull null
            Triple(candidate, line.text, conf)
        }
        if (globalCandidates.size == 1) {
            val (candidate, rawText, conf) = globalCandidates.single()
            return primary.copy(
                choice = ReceiverChoice(candidate, Source.ENGLISH),
                mlkitAlignedText = primary.mlkitAlignedText ?: rawText,
                mlkitAlignedConf = primary.mlkitAlignedConf ?: conf,
            )
        }
        return primary
    }

    private fun resolvePrimary(thaiLines: List<OcrLine>, mlkitLines: List<OcrLine>): ReceiverDebug {
        val thaiTexts = thaiLines.map { it.text }
        val labelIdx = ThaiSlipParser.findReceiverLabelIndex(thaiTexts)
        val idx = ThaiSlipParser.findReceiverLineIndex(thaiTexts)
        val thai = ThaiSlipParser.parseReceiver(thaiTexts)
        val thaiLine = idx?.let { thaiLines[it] }

        if (labelIdx != null) {
            return resolveWithLabelWindow(
                thaiLines = thaiLines,
                labelIdx = labelIdx,
                thaiLine = thaiLine,
                thaiLineIdx = idx,
                thai = thai,
                mlkitLines = mlkitLines,
            )
        }

        if (thaiLine != null) {
            val aligned = alignMlkitRow(thaiLine, mlkitLines)
            val candidate = aligned?.let { cleanEnglishCandidate(it.text) }
            val useEnglish = candidate != null && hasEnoughConfidence(aligned.confidence)
            val choice = when {
                useEnglish -> ReceiverChoice(candidate, Source.ENGLISH)
                thai != null -> ReceiverChoice(thai, Source.THAI)
                else -> null
            }
            return ReceiverDebug(
                choice = choice,
                thaiReceiverText = thai,
                thaiReceiverConf = thaiLine.confidence,
                mlkitAlignedText = aligned?.text,
                mlkitAlignedConf = aligned?.confidence,
                thaiReceiverLine = thaiLine,
                thaiReceiverLineIndex = idx,
            )
        }

        // ไม่มีทั้งคำนำหน้าและบรรทัดผู้รับภาษาไทย: รับเฉพาะบรรทัดอังกฤษที่มีคำนำหน้า MR/MRS/MS/MISS เพียงบรรทัดเดียว
        val fallbackCandidates = mlkitLines.mapNotNull { line ->
            if (!hasEnoughConfidence(line.confidence)) return@mapNotNull null
            val candidate = cleanEnglishCandidate(line.text) ?: return@mapNotNull null
            candidate.takeIf { ENGLISH_HONORIFIC_START_REGEX.containsMatchIn(it) }
        }
        val choice = if (fallbackCandidates.size == 1) {
            ReceiverChoice(fallbackCandidates.single(), Source.ENGLISH)
        } else {
            null
        }
        return ReceiverDebug(
            choice = choice,
            thaiReceiverText = null,
            thaiReceiverConf = null,
            mlkitAlignedText = null,
            mlkitAlignedConf = null,
        )
    }

    /**
     * เมื่อสลิปมีคำนำหน้า ("ไปยัง", "ถึง", "ผู้รับ"): ค้นหาในช่องแนวตั้งตั้งแต่ใต้ขอบบนของคำนำหน้า
     * จนถึงขอบล่างของบรรทัดผู้รับไทย + 0.5 เท่าความสูง (หรือ 3 เท่าความสูงบรรทัดถัดไปหากไม่พบบรรทัดผู้รับไทย)
     * แล้วเลือกผู้สมัครภาษาอังกฤษแถวบนสุดที่ความมั่นใจ >= [ENGLISH_CONF_MIN]
     */
    private fun resolveWithLabelWindow(
        thaiLines: List<OcrLine>,
        labelIdx: Int,
        thaiLine: OcrLine?,
        thaiLineIdx: Int?,
        thai: String?,
        mlkitLines: List<OcrLine>,
    ): ReceiverDebug {
        val labelLine = thaiLines[labelIdx]
        val windowTop = labelLine.top.toDouble()
        val windowBottom = if (thaiLine != null && thaiLine.bottom > labelLine.top) {
            thaiLine.bottom + thaiLine.height.coerceAtLeast(1) * WINDOW_BOTTOM_EXPAND_RATIO
        } else {
            val nextThree = thaiLines.drop(labelIdx + 1).take(3)
            val labelHeight = labelLine.height.coerceAtLeast(1).toDouble()
            val unitHeight = if (nextThree.isNotEmpty()) {
                maxOf(labelHeight, nextThree.map { it.height.coerceAtLeast(1) }.average())
            } else {
                labelHeight
            }
            labelLine.bottom + unitHeight * FALLBACK_WINDOW_LINE_HEIGHTS
        }

        val rowsInWindow = groupRowsInWindow(mlkitLines, windowTop, windowBottom)
        var firstCandidateRow: AlignedRow? = null
        for (row in rowsInWindow) {
            val candidate = cleanEnglishCandidate(row.text) ?: continue
            if (firstCandidateRow == null) firstCandidateRow = row
            if (hasEnoughConfidence(row.confidence)) {
                return ReceiverDebug(
                    choice = ReceiverChoice(candidate, Source.ENGLISH),
                    thaiReceiverText = thai,
                    thaiReceiverConf = thaiLine?.confidence,
                    mlkitAlignedText = row.text,
                    mlkitAlignedConf = row.confidence,
                    thaiReceiverLine = thaiLine,
                    thaiReceiverLineIndex = thaiLineIdx,
                )
            }
        }

        val debugAligned = thaiLine?.let { alignMlkitRow(it, mlkitLines) } ?: firstCandidateRow
        return ReceiverDebug(
            choice = thai?.let { ReceiverChoice(it, Source.THAI) },
            thaiReceiverText = thai,
            thaiReceiverConf = thaiLine?.confidence,
            mlkitAlignedText = debugAligned?.text,
            mlkitAlignedConf = debugAligned?.confidence,
            thaiReceiverLine = thaiLine,
            thaiReceiverLineIndex = thaiLineIdx,
        )
    }

    private fun groupRowsInWindow(
        mlkitLines: List<OcrLine>,
        windowTop: Double,
        windowBottom: Double,
    ): List<AlignedRow> {
        val inWindow = mlkitLines.filter { line ->
            val centerY = (line.top + line.bottom) / 2.0
            centerY > windowTop && centerY < windowBottom
        }.sortedBy { it.top }
        if (inWindow.isEmpty()) return emptyList()

        val groups = mutableListOf<MutableList<OcrLine>>()
        for (line in inWindow) {
            val lastGroup = groups.lastOrNull()
            val anchor = lastGroup?.first()
            if (anchor != null && isSameRow(anchor, line)) {
                lastGroup.add(line)
            } else {
                groups.add(mutableListOf(line))
            }
        }
        return groups.mapNotNull(::toAlignedRow)
    }

    /**
     * หาข้อความ ML Kit ที่อยู่ระดับแนวตั้งเดียวกับ [thaiLine] (ขยายบน/ล่าง 30% ของความสูง)
     * เลือกแถวที่ซ้อนทับแนวตั้งมากที่สุด และถ้ามีหลายก้อนบนแถวเดียวกันให้ต่อจากซ้ายไปขวา
     */
    private fun alignMlkitRow(thaiLine: OcrLine, mlkitLines: List<OcrLine>): AlignedRow? {
        val height = (thaiLine.bottom - thaiLine.top).coerceAtLeast(1)
        val pad = height * ROW_EXPAND_RATIO
        val bandTop = thaiLine.top - pad
        val bandBottom = thaiLine.bottom + pad

        val inBand = mlkitLines.filter { line ->
            val centerY = (line.top + line.bottom) / 2.0
            centerY in bandTop..bandBottom
        }
        if (inBand.isEmpty()) return null

        val thaiCenterY = (thaiLine.top + thaiLine.bottom) / 2.0
        val best = inBand.maxWithOrNull(
            compareBy<OcrLine> { verticalOverlap(it, thaiLine) }
                .thenBy { -abs((it.top + it.bottom) / 2.0 - thaiCenterY) },
        ) ?: return null

        val sameRow = inBand.filter { candidate ->
            candidate === best || isSameRow(best, candidate)
        }
        return toAlignedRow(sameRow)
    }

    private fun isSameRow(a: OcrLine, b: OcrLine): Boolean {
        val minHeight = minOf(a.height, b.height).coerceAtLeast(1)
        return verticalOverlap(a, b) >= minHeight * SAME_ROW_OVERLAP_RATIO
    }

    private fun toAlignedRow(lines: List<OcrLine>): AlignedRow? {
        val sorted = lines.sortedBy { it.left }
        val joinedText = sorted
            .map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (joinedText.isEmpty()) return null

        val confs = sorted.mapNotNull { it.confidence }
        val avgConf = if (confs.isNotEmpty()) confs.average().toFloat() else null
        return AlignedRow(joinedText, avgConf)
    }

    private fun verticalOverlap(a: OcrLine, b: OcrLine): Int =
        (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0)

    private fun hasEnoughConfidence(confidence: Float?): Boolean =
        confidence != null && confidence >= ENGLISH_CONF_MIN

    private fun cleanEnglishCandidate(raw: String): String? {
        var cleaned = trimEdgeNoise(raw)
        cleaned = stripTrailingNonAsciiParens(cleaned)
        cleaned = unwrapOuterParens(cleaned)
        cleaned = trimEdgeNoise(cleaned)
        cleaned = ThaiSlipParser.stripLeadingHonorificGarbage(cleaned)
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        cleaned = stripLeadingSingleCharNoise(cleaned)
        cleaned = trimEdgeNoise(cleaned)
        if (!ENGLISH_NAME_REGEX.matches(cleaned)) return null

        val letterCount = cleaned.count { it in 'A'..'Z' || it in 'a'..'z' }
        if (letterCount < MIN_ENGLISH_LETTERS) return null

        val nonSpaceCount = cleaned.count { !it.isWhitespace() }
        val digitCount = cleaned.count { it in '0'..'9' }
        if (digitCount * 100 > nonSpaceCount * MAX_DIGIT_PERCENT) return null

        val tokens = cleaned.split(MULTI_SPACE_REGEX).filter { it.isNotEmpty() }
        val hasAlphanumericCodeToken = tokens.any { token ->
            token.length >= CODE_TOKEN_MIN_LENGTH &&
                token.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                token.any { it in '0'..'9' }
        }
        if (hasAlphanumericCodeToken) return null

        val hasUnderscoreOrHyphen = cleaned.any { it == '_' || it == '-' }
        if (tokens.size < 2 && !hasUnderscoreOrHyphen) return null

        if (isKnownLabel(cleaned)) return null
        if (ThaiSlipParser.isMaskedAccountLine(cleaned)) return null
        return cleaned
    }

    /** ถอดวงเล็บคู่ที่ครอบข้อความ ASCII ทั้งก้อน (เช่น "(K-SHOP)" → "K-SHOP") */
    private fun unwrapOuterParens(text: String): String {
        var current = text
        while (true) {
            val match = OUTER_PARENS_REGEX.matchEntire(current) ?: break
            val inside = match.groupValues[1].trim()
            if (inside.isEmpty() || inside.any { it.code > 127 }) break
            current = inside
        }
        return current
    }

    private fun trimEdgeNoise(text: String): String = text.trim()
        .trimStart(':', '-', '•', '>', '<', '·', '|', '"', '\'', '“', '”', '‘', '’', ' ')
        .trimEnd(':', ';', '|', '•', '·', '<', '>', '"', '\'', '“', '”', '‘', '’', ' ')
        .trim()

    /** ตัดวงเล็บท้ายที่มีอักษรไม่ใช่ ASCII (ขยะภาษาไทยที่ ML Kit อ่านเพี้ยน เช่น "(âaờÜaaa)") */
    private fun stripTrailingNonAsciiParens(text: String): String {
        var current = text
        while (true) {
            val match = TRAILING_PARENS_REGEX.find(current) ?: break
            val inside = match.groupValues[1]
            if (inside.any { it.code > 127 }) {
                current = current.substring(0, match.range.first).trim()
            } else {
                break
            }
        }
        return current
    }

    /** ตัดตัวอักษรขยะเดี่ยวหน้าชื่อ (เช่น "a MR SOMCHAI" → "MR SOMCHAI") แต่เก็บอักษรย่อที่มีจุด (เช่น "J. SOMCHAI") */
    private fun stripLeadingSingleCharNoise(text: String): String {
        val firstSpace = text.indexOf(' ')
        if (firstSpace == 1 && text[0] != '.') {
            return text.substring(2).trimStart()
        }
        return text
    }

    private fun isKnownLabel(text: String): Boolean =
        KNOWN_LABEL_KEYWORDS.any { text.contains(it, ignoreCase = true) }
}
