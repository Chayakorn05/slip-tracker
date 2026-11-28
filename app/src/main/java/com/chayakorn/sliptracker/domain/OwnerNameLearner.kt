package com.chayakorn.sliptracker.domain

/**
 * เรียนรู้ชื่อเจ้าของบัญชีอัตโนมัติจากชื่อ "ผู้โอน" บนสลิปที่บันทึกไว้ (ไม่ต้องให้ผู้ใช้กรอกเอง)
 *
 * แนวคิด:
 * - เจ้าของเครื่องคือผู้ที่โอนเงินบ่อยที่สุดบนสลิปของตัวเอง (ทั้งโอนให้ร้านค้าและโอนเข้าบัญชีตัวเอง)
 * - รวมกลุ่มชื่อที่คล้ายกัน (ความคล้าย >= 0.75) เพื่อรวมกรณี OCR อ่านเพี้ยนเล็กน้อย เช่น "สมชาย" กับ "สมซาย"
 * - กลุ่มใหญ่ที่สุดจะเป็นชื่อเจ้าของบัญชีเมื่อมีจำนวนสลิป >= 3 ใบ และ >= 30% ของสลิปทั้งหมดที่มีชื่อผู้โอน
 */
object OwnerNameLearner {

    const val MIN_KEY_LENGTH = 2
    private const val MIN_OWNER_COUNT = 3
    private const val CLUSTER_SIMILARITY_MIN = 0.75
    private const val OWNER_MATCH_SIMILARITY_MIN = 0.80

    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val HONORIFIC_PREFIX_REGEX = Regex(
        """^(?:นางสาว|น\.?ส\.?|ด\.?ช\.?|ด\.?ญ\.?|นาย|นาง|คุณ|(?:mrs|ms|mr|miss)(?:\.|\s+|$))\s*""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * แปลงชื่อบุคคลเป็น key กลาง:
     * - รวม "ํา" -> "ำ" และยุบช่องว่าง
     * - ตัดคำนำหน้าชื่อ (นาย/นาง/นางสาว/น.ส./ด.ช./ด.ญ./คุณ/MR/MRS/MS/MISS ทั้งมีและไม่มีจุด)
     * - ลบ `*`, `.`, ช่องว่างส่วนเกิน และแปลงตัวละตินเป็นพิมพ์เล็ก
     * - คืนเฉพาะคำแรก (ชื่อจริง) เพราะนามสกุลมักถูกบังด้วย *** หรือถูก OCR ตัดทอนต่างกัน
     */
    fun nameKey(name: String): String {
        var text = ThaiSlipParser.normalize(name).lowercase()
            .trimStart('*', '.', '-', '+', ':', ',', '"', '\'', '“', '”', '‘', '’', '(', ')', ' ')

        while (true) {
            val stripped = HONORIFIC_PREFIX_REGEX.replaceFirst(text, "")
                .trimStart('*', '.', '-', '+', ':', ',', '"', '\'', '“', '”', '‘', '’', ' ')
            if (stripped == text) break
            text = stripped
        }

        val cleaned = text
            .replace("*", "")
            .replace(".", "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        if (cleaned.isEmpty()) return ""

        return cleaned.split(' ')
            .map { it.trim('-', '+', ',', ':', '"', '\'', '“', '”', '‘', '’', '(', ')') }
            .firstOrNull { token -> token.any(::isThaiOrLatinLetter) }
            .orEmpty()
    }

    /**
     * หาชุด key ของเจ้าของบัญชีจากสถิติจำนวนสลิปของแต่ละชื่อผู้โอน
     * คืน emptySet() ถ้ายังมีข้อมูลไม่พอ หรือไม่มีกลุ่มใดเด่นชัดพอ (>= 3 ใบ และ >= 30% ของทั้งหมด)
     */
    fun learnOwner(senderCounts: Map<String, Int>): Set<String> {
        val valid = senderCounts.entries
            .filter { (key, count) -> key.length >= MIN_KEY_LENGTH && count > 0 }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        if (valid.isEmpty()) return emptySet()

        val totalCount = valid.sumOf { it.value }
        if (totalCount < MIN_OWNER_COUNT) return emptySet()

        // จัดกลุ่มแบบยึดตัวที่พบบ่อยสุดเป็นแกน เพื่อไม่ให้ชื่อคนละคนที่ยาวสั้นใกล้กันไหลรวมเป็นลูกโซ่
        val assigned = BooleanArray(valid.size)
        var bestKeys: Set<String> = emptySet()
        var bestTotal = 0

        for (i in valid.indices) {
            if (assigned[i]) continue
            assigned[i] = true
            val anchor = valid[i].key
            val clusterKeys = linkedSetOf(anchor)
            var clusterTotal = valid[i].value

            for (j in (i + 1) until valid.size) {
                if (assigned[j]) continue
                if (similarity(anchor, valid[j].key) >= CLUSTER_SIMILARITY_MIN) {
                    assigned[j] = true
                    clusterKeys.add(valid[j].key)
                    clusterTotal += valid[j].value
                }
            }

            if (clusterTotal > bestTotal ||
                (clusterTotal == bestTotal && clusterKeys.size > bestKeys.size)
            ) {
                bestTotal = clusterTotal
                bestKeys = clusterKeys
            }
        }

        // ใช้จำนวนเต็มเทียบ >= 30% (bestTotal * 10 >= totalCount * 3) เพื่อเลี่ยงปัญหาทศนิยม
        val meetsCount = bestTotal >= MIN_OWNER_COUNT
        val meetsShare = bestTotal * 10 >= totalCount * 3
        return if (meetsCount && meetsShare) bestKeys else emptySet()
    }

    /** คืนชื่อหลัก (ที่พบบ่อยที่สุดในกลุ่มเจ้าของบัญชี) สำหรับแสดงบนหน้าข้อมูล, null = ยังเรียนรู้ไม่ได้ */
    fun primaryOwnerName(senderCounts: Map<String, Int>): String? {
        val ownerKeys = learnOwner(senderCounts)
        if (ownerKeys.isEmpty()) return null
        return ownerKeys.maxWithOrNull(
            compareBy<String> { senderCounts[it] ?: 0 }.thenByDescending { -it.length }.thenBy { it },
        )
    }

    /**
     * ตรวจว่าชื่อผู้รับบนสลิปตรงกับชื่อเจ้าของบัญชีที่เรียนรู้ไว้หรือไม่ (ความคล้าย >= 0.8)
     */
    fun isOwner(receiver: String?, ownerKeys: Set<String>): Boolean {
        if (receiver.isNullOrBlank() || ownerKeys.isEmpty()) return false
        val receiverKey = nameKey(receiver)
        if (receiverKey.length < MIN_KEY_LENGTH) return false
        return ownerKeys.any { ownerKey ->
            ownerKey.length >= MIN_KEY_LENGTH &&
                similarity(receiverKey, ownerKey) >= OWNER_MATCH_SIMILARITY_MIN
        }
    }

    /** แปลงข้อความ "key=count" หลายบรรทัดจาก DataStore เป็น Map */
    fun parseSenderCounts(raw: String): Map<String, Int> {
        if (raw.isBlank()) return emptyMap()
        val result = linkedMapOf<String, Int>()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val sep = trimmed.lastIndexOf('=')
            if (sep <= 0 || sep == trimmed.lastIndex) continue
            val key = trimmed.substring(0, sep).trim()
            val count = trimmed.substring(sep + 1).trim().toIntOrNull() ?: continue
            if (key.length >= MIN_KEY_LENGTH && count > 0) {
                result[key] = (result[key] ?: 0) + count
            }
        }
        return result
    }

    /** แปลง Map สถิติผู้โอนเป็นข้อความ "key=count" สำหรับเก็บใน DataStore */
    fun encodeSenderCounts(counts: Map<String, Int>): String =
        counts.entries
            .filter { (key, count) ->
                key.length >= MIN_KEY_LENGTH &&
                    count > 0 &&
                    '=' !in key && '\n' !in key && '\r' !in key
            }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .joinToString("\n") { (key, count) -> "$key=$count" }

    internal fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = maxOf(a.length, b.length)
        if (maxLen == 0) return 1.0
        return 1.0 - levenshteinDistance(a, b).toDouble() / maxLen
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    private fun isThaiOrLatinLetter(c: Char): Boolean =
        c in '\u0E00'..'\u0E7F' || c in 'a'..'z'
}
