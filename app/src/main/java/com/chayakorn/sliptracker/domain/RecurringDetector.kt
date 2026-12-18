package com.chayakorn.sliptracker.domain

import com.chayakorn.sliptracker.data.TransactionEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/**
 * รายจ่ายประจำ 1 รายการที่แอปตรวจพบจากประวัติสลิป (F9)
 * แอปใช้เพื่อแสดงให้ผู้ใช้เห็นเท่านั้น ไม่มีการสร้างรายการล่วงหน้า
 */
data class RecurringExpense(
    val name: String,
    val key: String,
    val averageSatang: Long,
    val typicalDay: Int?,
    val monthsPaid: Int,
    val lastPaid: LocalDate,
    val paidThisMonth: Boolean,
)

/**
 * รายการที่ผู้ใช้ระบุว่า "ไม่ใช่รายจ่ายประจำ" (เก็บคู่ key + ยอดเฉลี่ยเพื่อไม่ให้ซ่อนบิลอื่นของผู้รับเดียวกัน)
 */
data class HiddenRecurring(
    val key: String,
    val amountSatang: Long,
)

/**
 * ผลสรุปรายจ่ายประจำ แยกเป็นรายการที่แสดงอยู่กับรายการที่ผู้ใช้ซ่อนไว้
 */
data class RecurringReport(
    val active: List<RecurringExpense>,
    val hidden: List<RecurringExpense>,
) {
    val monthlyTotalSatang: Long get() = active.sumOf { it.averageSatang }
}

/**
 * ตรวจหารายจ่ายประจำรายเดือนจากประวัติสลิป 4–5 เดือนล่าสุด (F9)
 * เป็นโค้ด Kotlin ล้วนเพื่อทดสอบบน JVM ได้โดยตรง
 */
object RecurringDetector {

    /** จำนวนเดือนก่อนหน้าที่จะดึงมาวิเคราะห์ (รวมเดือนปัจจุบัน = 5 เดือนปฏิทิน) */
    const val WINDOW_MONTHS = 4

    /** จำนวนเดือนขั้นต่ำที่ต้องพบการจ่ายในรอบ 4 เดือน จึงจะนับเป็นรายจ่ายประจำ */
    const val MIN_MONTHS = 3

    private const val MAX_AMOUNT_DIFF_PERCENT = 110L
    private const val MAX_HIDDEN_DIFF_PERCENT = 120L
    private const val MIN_MASKED_PREFIX_LENGTH = 4
    private const val MAX_TYPICAL_DAY_SPREAD = 5
    private const val DAYS_IN_CIRCLE = 31

    /** วันเริ่มต้นของช่วงประวัติที่ต้องดึง: วันที่ 1 ของเดือน (เดือนปัจจุบัน - 4 เดือน) */
    fun firstDay(today: LocalDate): LocalDate =
        YearMonth.from(today).minusMonths(WINDOW_MONTHS.toLong()).atDay(1)

    /** ตรวจหารายจ่ายประจำทั้งหมดและแยกกลุ่ม active / hidden ตามรายการที่ผู้ใช้ซ่อนไว้ */
    fun report(
        items: List<TransactionEntity>,
        hidden: Collection<HiddenRecurring>,
        today: LocalDate,
        zone: ZoneId,
    ): RecurringReport {
        val (hiddenItems, activeItems) = detect(items, today, zone).partition { isHidden(it, hidden) }
        return RecurringReport(active = activeItems, hidden = hiddenItems)
    }

    /** ตรวจว่ารายการ [expense] ถูกซ่อนโดยอย่างน้อยหนึ่งรายการใน [hidden] หรือไม่ */
    fun isHidden(expense: RecurringExpense, hidden: Collection<HiddenRecurring>): Boolean =
        hidden.any { isHidden(expense, it) }

    /**
     * ตรวจว่ารายการ [expense] ตรงกับรายการที่ซ่อน [entry] หรือไม่:
     * ชื่อคล้ายกัน (ใช้กฎพิมพ์ผิดของ OCR โดยไม่ถือว่าบังตัวอักษร) และยอดต่างกันไม่เกิน 20%
     */
    fun isHidden(expense: RecurringExpense, entry: HiddenRecurring): Boolean {
        if (!similarKeys(expense.key, aMasked = false, entry.key, bMasked = false)) return false
        val min = minOf(expense.averageSatang, entry.amountSatang)
        val max = maxOf(expense.averageSatang, entry.amountSatang)
        return min > 0L && max * 100L <= min * MAX_HIDDEN_DIFF_PERCENT
    }

    /** เข้ารหัส [HiddenRecurring] 1 รายการเป็นบรรทัด `key<TAB>satang` (null ถ้าข้อมูลไม่ถูกต้อง) */
    fun encodeHidden(entry: HiddenRecurring): String? {
        val key = entry.key.trim()
        if (key.isEmpty() || '\t' in key || '\n' in key || '\r' in key || entry.amountSatang <= 0L) {
            return null
        }
        return "$key\t${entry.amountSatang}"
    }

    /** ถอดรหัส 1 บรรทัด `key<TAB>satang` เป็น [HiddenRecurring] (null ถ้าบรรทัดผิดรูปแบบ) */
    fun decodeHidden(line: String): HiddenRecurring? {
        val cleaned = line.trimEnd('\r')
        if (cleaned.isBlank() || '\n' in cleaned || '\r' in cleaned) return null
        val parts = cleaned.split('\t')
        if (parts.size != 2) return null
        val key = parts[0].trim()
        val satang = parts[1].trim().toLongOrNull() ?: return null
        if (key.isEmpty() || satang <= 0L) return null
        return HiddenRecurring(key = key, amountSatang = satang)
    }

    /** ตรวจหารายจ่ายประจำจากรายการทั้งหมดในช่วงประวัติ เรียงตามยอดเฉลี่ยมากไปน้อยแล้วตามชื่อ */
    fun detect(
        items: List<TransactionEntity>,
        today: LocalDate,
        zone: ZoneId,
    ): List<RecurringExpense> {
        val startDate = firstDay(today)
        val currentMonth = YearMonth.from(today)
        val recentSpanStart = currentMonth.minusMonths(3)
        val priorSpanStart = currentMonth.minusMonths(4)
        val priorSpanEnd = currentMonth.minusMonths(1)

        val payments = items.asSequence()
            .filter { isSpending(it.category) && it.amountSatang > 0L }
            .mapNotNull { tx ->
                val rawReceiver = tx.receiver?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val date = Instant.ofEpochMilli(tx.txnTime).atZone(zone).toLocalDate()
                if (date.isBefore(startDate) || date.isAfter(today)) return@mapNotNull null
                val key = CategorySuggester.normalizeKey(rawReceiver)
                    .ifEmpty { ThaiSlipParser.normalize(rawReceiver).lowercase() }
                Payment(
                    id = tx.id,
                    txnTime = tx.txnTime,
                    amountSatang = tx.amountSatang,
                    rawReceiver = rawReceiver,
                    key = key,
                    isMasked = '*' in rawReceiver,
                    date = date,
                    yearMonth = YearMonth.from(date),
                )
            }
            .sortedWith(compareBy<Payment> { it.txnTime }.thenBy { it.id })
            .toList()

        // จัดกลุ่มตามชื่อผู้รับ: รวมเข้ากลุ่มแรกที่มีชื่อคล้ายกัน (กันชื่อบัง *** หรือ OCR เพี้ยนเล็กน้อย)
        val groups = ArrayList<ReceiverGroup>()
        for (payment in payments) {
            val target = groups.firstOrNull { group ->
                similarKeys(group.comparisonKey, group.comparisonMasked, payment.key, payment.isMasked)
            }
            if (target != null) {
                target.add(payment)
            } else {
                groups.add(ReceiverGroup(payment))
            }
        }

        val results = ArrayList<RecurringExpense>()
        for (group in groups) {
            // กันร้านทั่วไปที่ซื้อบ่อยเกินเดือนละ 2 ครั้ง (เช่น ร้านสะดวกซื้อหรือร้านกาแฟประจำ)
            val monthsInGroup = group.payments.map { it.yearMonth }.distinct().size
            if (group.payments.size > 2 * monthsInGroup) continue

            val reportedKey = mostFrequent(group.keyCounts)
            val reportedName = mostFrequent(group.spellingCounts)

            val remaining = group.payments
                .sortedWith(compareBy<Payment> { it.amountSatang }.thenBy { it.txnTime }.thenBy { it.id })
                .toMutableList()

            // ผู้รับ 1 รายอาจมีหลายบิล (เช่น ค่าเช่า + ค่าน้ำ) จึงแบ่งช่วงยอดที่ต่างกันไม่เกิน 10% ทีละช่วง
            while (remaining.size >= MIN_MONTHS) {
                val best = findBestWindow(remaining) ?: break
                val window = remaining.subList(best.start, best.end + 1).toList()

                val recentMonths = window.asSequence()
                    .map { it.yearMonth }
                    .filter { !it.isBefore(recentSpanStart) && !it.isAfter(currentMonth) }
                    .distinct()
                    .count()
                val priorMonths = window.asSequence()
                    .map { it.yearMonth }
                    .filter { !it.isBefore(priorSpanStart) && !it.isAfter(priorSpanEnd) }
                    .distinct()
                    .count()

                // ยอมรับช่วง [current-4..current-1] ด้วยเพื่อไม่ให้บิลที่ขาด 1 เดือนหายไปในวันที่ 1 ก่อนจ่ายเดือนนี้
                // แต่ต้องจ่ายล่าสุดไม่เก่ากว่าเดือนก่อน: ขาดทั้งเดือนก่อนและเดือนนี้ = น่าจะเลิกจ่ายแล้ว ไม่ควรรวมในยอดต่อเดือน
                // และตรวจ payments <= distinctMonths + 1 เพื่อกันมื้ออาหารราคาคงที่ที่ซื้อหลายครั้งต่อเดือน
                val qualifies = (recentMonths >= MIN_MONTHS || priorMonths >= MIN_MONTHS) &&
                    window.any { !it.yearMonth.isBefore(priorSpanEnd) } &&
                    window.size <= best.distinctMonths + 1

                if (qualifies) {
                    val avgSatang = roundHalfUpDivide(window.sumOf { it.amountSatang }, window.size.toLong())
                    results.add(
                        RecurringExpense(
                            name = reportedName,
                            key = reportedKey,
                            averageSatang = avgSatang,
                            typicalDay = computeTypicalDay(window.map { it.date.dayOfMonth }),
                            monthsPaid = best.distinctMonths,
                            lastPaid = window.maxOf { it.date },
                            paidThisMonth = window.any { it.yearMonth == currentMonth },
                        ),
                    )
                }

                // ลบรายการในช่วงที่เลือกออกเสมอเพื่อไม่ให้วนซ้ำไม่รู้จบ
                remaining.subList(best.start, best.end + 1).clear()
            }
        }

        return results.sortedWith(
            compareByDescending<RecurringExpense> { it.averageSatang }
                .thenBy { it.name },
        )
    }

    private fun findBestWindow(sorted: List<Payment>): AmountWindow? {
        // จับขอบตามกลุ่มยอดที่เท่ากัน เพื่อไม่ให้แบ่งยอดเท่ากันออกเป็นหน้าต่างย่อยแล้วหลุดเงื่อนไขจำนวนครั้ง/เดือน
        val bucketStarts = ArrayList<Int>()
        val bucketEnds = ArrayList<Int>()
        var idx = 0
        while (idx < sorted.size) {
            val start = idx
            val amount = sorted[idx].amountSatang
            while (idx + 1 < sorted.size && sorted[idx + 1].amountSatang == amount) {
                idx++
            }
            bucketStarts.add(start)
            bucketEnds.add(idx)
            idx++
        }

        var best: AmountWindow? = null
        for (bStart in bucketStarts.indices) {
            val start = bucketStarts[bStart]
            val minAmount = sorted[start].amountSatang
            val months = HashSet<YearMonth>()
            for (bEnd in bStart until bucketEnds.size) {
                val end = bucketEnds[bEnd]
                val maxAmount = sorted[end].amountSatang
                if (maxAmount * 100L > minAmount * MAX_AMOUNT_DIFF_PERCENT) break

                val bucketStart = bucketStarts[bEnd]
                for (k in bucketStart..end) {
                    months.add(sorted[k].yearMonth)
                }

                val distinctMonths = months.size
                if (distinctMonths < MIN_MONTHS) continue

                val spread = maxAmount - minAmount
                val candidate = AmountWindow(
                    start = start,
                    end = end,
                    distinctMonths = distinctMonths,
                    spread = spread,
                    minAmount = minAmount,
                )
                if (best == null || candidate.isBetterThan(best)) {
                    best = candidate
                }
            }
        }
        return best
    }

    private fun similarKeys(aKey: String, aMasked: Boolean, bKey: String, bMasked: Boolean): Boolean {
        if (aKey == bKey) return true
        if (aMasked && aKey.length >= MIN_MASKED_PREFIX_LENGTH && bKey.startsWith(aKey)) return true
        if (bMasked && bKey.length >= MIN_MASKED_PREFIX_LENGTH && aKey.startsWith(bKey)) return true

        val minLen = minOf(aKey.length, bKey.length)
        val maxDist = when {
            minLen >= 12 -> 2
            minLen >= 6 -> 1
            else -> return false
        }
        if (abs(aKey.length - bKey.length) > maxDist) return false
        // เลขที่อยู่ในชื่อต้องตรงกันเป๊ะ เพื่อไม่ให้สาขาหรือห้องต่างเลข (เช่น shop123 กับ shop124) ถูกยุบรวมกัน
        if (digitsOf(aKey) != digitsOf(bKey)) return false
        return levenshtein(aKey, bKey) <= maxDist
    }

    private fun digitsOf(text: String): String = buildString {
        for (ch in text) {
            if (ch.isDigit()) append(ch)
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    prev[j] + 1,
                    curr[j - 1] + 1,
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    /**
     * หาวันจ่ายประจำจากวงกลม 31 วัน เพื่อให้วันปลายเดือน/ต้นเดือน (เช่น 30, 31, 1, 2) อยู่ใกล้กัน
     * ถ้าห่างจากวันตัวแทนมากสุดเกิน 5 วัน ถือว่าวันจ่ายไม่แน่นอน (คืน null)
     */
    private fun computeTypicalDay(days: List<Int>): Int? {
        if (days.isEmpty()) return null
        val candidates = days.distinct().sorted()
        var bestDay = candidates.first()
        var bestSum = Int.MAX_VALUE
        for (candidate in candidates) {
            val sum = days.sumOf { circularDayDistance(candidate, it) }
            if (sum < bestSum) {
                bestSum = sum
                bestDay = candidate
            }
        }
        val maxDistance = days.maxOf { circularDayDistance(bestDay, it) }
        return if (maxDistance > MAX_TYPICAL_DAY_SPREAD) null else bestDay
    }

    private fun circularDayDistance(a: Int, b: Int): Int {
        val diff = abs(a - b)
        return minOf(diff, DAYS_IN_CIRCLE - diff)
    }

    private fun mostFrequent(counts: Map<String, Int>): String {
        var best = ""
        var bestFreq = -1
        for ((value, freq) in counts) {
            if (freq > bestFreq) {
                bestFreq = freq
                best = value
            }
        }
        return best
    }

    private fun roundHalfUpDivide(dividend: Long, divisor: Long): Long =
        BigDecimal.valueOf(dividend)
            .divide(BigDecimal.valueOf(divisor), 0, RoundingMode.HALF_UP)
            .toLong()

    private data class Payment(
        val id: Long,
        val txnTime: Long,
        val amountSatang: Long,
        val rawReceiver: String,
        val key: String,
        val isMasked: Boolean,
        val date: LocalDate,
        val yearMonth: YearMonth,
    )

    private class ReceiverGroup(first: Payment) {
        val comparisonKey: String = first.key
        val comparisonMasked: Boolean = first.isMasked
        val payments = ArrayList<Payment>()
        val keyCounts = LinkedHashMap<String, Int>()
        val spellingCounts = LinkedHashMap<String, Int>()

        init {
            add(first)
        }

        fun add(payment: Payment) {
            payments.add(payment)
            keyCounts[payment.key] = (keyCounts[payment.key] ?: 0) + 1
            spellingCounts[payment.rawReceiver] = (spellingCounts[payment.rawReceiver] ?: 0) + 1
        }
    }

    private data class AmountWindow(
        val start: Int,
        val end: Int,
        val distinctMonths: Int,
        val spread: Long,
        val minAmount: Long,
    ) {
        fun isBetterThan(other: AmountWindow): Boolean = when {
            distinctMonths != other.distinctMonths -> distinctMonths > other.distinctMonths
            spread != other.spread -> spread < other.spread
            else -> minAmount < other.minAmount
        }
    }
}
