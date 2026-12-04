package com.chayakorn.sliptracker.domain

import com.chayakorn.sliptracker.data.TransactionEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/**
 * ช่วงวันที่แบบรวมปลายทั้งสองด้านสำหรับเปรียบเทียบเดือนที่กำลังดูกับเดือนก่อนหน้า (F6)
 */
data class ComparisonPeriod(
    val currentStart: LocalDate,
    val currentEnd: LocalDate,
    val previousStart: LocalDate,
    val previousEnd: LocalDate,
    val isPartial: Boolean,
    val label: String,
)

/**
 * หมวดรายจ่ายที่มียอดเพิ่มขึ้นมากที่สุดเมื่อเทียบกับเดือนก่อน
 */
data class CategoryIncrease(
    val category: String,
    val increaseSatang: Long,
)

/**
 * ผลเปรียบเทียบยอดใช้จ่ายรวมและหมวดที่เพิ่มขึ้นมากที่สุด (ไม่นับหมวดโอนเข้าบัญชีตัวเอง)
 *
 * @property percentChange เปอร์เซ็นต์การเปลี่ยนแปลงเทียบกับเดือนก่อน (ปัดครึ่งขึ้นแบบ HALF_UP) หรือ `null` เมื่อเดือนก่อนเป็น 0
 */
data class MonthComparison(
    val currentTotal: Long,
    val previousTotal: Long,
    val diffSatang: Long,
    val percentChange: Int?,
    val topIncrease: CategoryIncrease?,
)

/**
 * ค่าเฉลี่ยรายจ่ายต่อวันของเดือน (หน่วยสตางค์)
 */
data class DailyAverage(
    val averageSatang: Long,
    val days: Int,
)

/**
 * ยอดรวมและจำนวนรายการของผู้รับ 1 ราย (รวมกลุ่มหลัง normalize ชื่อแล้ว)
 */
data class ReceiverTotal(
    val name: String,
    val totalSatang: Long,
    val count: Int,
)

/**
 * ค่าเฉลี่ยรายจ่ายต่อเดือนของ 1 ปี (นับเฉพาะเดือนที่ผ่านไปแล้วรวมเดือนปัจจุบัน)
 */
data class YearMonthlyAverage(
    val averageSatang: Long,
    val elapsedMonths: Int,
)

/**
 * คำนวณช่วงวันที่เปรียบเทียบระหว่าง [month] กับเดือนก่อนหน้า ณ วันที่ [today]
 *
 * - เดือนอนาคต: คืน `null`
 * - เดือนปัจจุบัน: เทียบวันที่ 1..[today].dayOfMonth กับวันที่ 1..min(today.dayOfMonth, ความยาวเดือนก่อน) (`isPartial = true`)
 * - เดือนที่ผ่านมาแล้ว: เทียบทั้งเดือนกับทั้งเดือนก่อน (`isPartial = false`)
 */
fun comparisonPeriod(month: YearMonth, today: LocalDate): ComparisonPeriod? {
    val currentMonth = YearMonth.from(today)
    if (month.isAfter(currentMonth)) return null

    val previousMonth = month.minusMonths(1)
    val isPartial = month == currentMonth

    val currentStart = month.atDay(1)
    val currentEnd = if (isPartial) today else month.atEndOfMonth()

    val previousStart = previousMonth.atDay(1)
    val previousEnd = if (isPartial) {
        previousMonth.atDay(minOf(today.dayOfMonth, previousMonth.lengthOfMonth()))
    } else {
        previousMonth.atEndOfMonth()
    }

    val label = "${ThaiDateFormat.shortDayRange(currentStart, currentEnd)} เทียบกับ " +
        ThaiDateFormat.shortDayRange(previousStart, previousEnd)

    return ComparisonPeriod(
        currentStart = currentStart,
        currentEnd = currentEnd,
        previousStart = previousStart,
        previousEnd = previousEnd,
        isPartial = isPartial,
        label = label,
    )
}

/**
 * เปรียบเทียบยอดใช้จ่ายตามหมวดระหว่างเดือนนี้ ([currentByCategory]) กับเดือนก่อน ([previousByCategory])
 * ตัดหมวดที่ไม่ใช่รายจ่าย ([OWN_TRANSFER]) ออกทั้งหมดก่อนคำนวณ
 */
fun compare(
    currentByCategory: Map<String, Long>,
    previousByCategory: Map<String, Long>,
): MonthComparison {
    val currentSpending = currentByCategory.filterKeys(::isSpending)
    val previousSpending = previousByCategory.filterKeys(::isSpending)

    val currentTotal = currentSpending.values.sum()
    val previousTotal = previousSpending.values.sum()
    val diffSatang = currentTotal - previousTotal

    val percentChange = if (previousTotal == 0L) {
        null
    } else {
        BigDecimal.valueOf(diffSatang)
            .multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(previousTotal), 0, RoundingMode.HALF_UP)
            .toInt()
    }

    val topIncrease = (currentSpending.keys + previousSpending.keys)
        .asSequence()
        .map { category ->
            val increase = (currentSpending[category] ?: 0L) - (previousSpending[category] ?: 0L)
            CategoryIncrease(category = category, increaseSatang = increase)
        }
        .filter { it.increaseSatang > 0L }
        .sortedWith(
            compareByDescending<CategoryIncrease> { it.increaseSatang }
                .thenBy { it.category },
        )
        .firstOrNull()

    return MonthComparison(
        currentTotal = currentTotal,
        previousTotal = previousTotal,
        diffSatang = diffSatang,
        percentChange = percentChange,
        topIncrease = topIncrease,
    )
}

/**
 * คำนวณค่าเฉลี่ยรายจ่ายต่อวัน (ปัดครึ่งขึ้นแบบ HALF_UP)
 *
 * - เดือนอนาคต: คืน `null`
 * - เดือนปัจจุบัน: หารด้วย [today].dayOfMonth
 * - เดือนที่ผ่านมาแล้ว: หารด้วยจำนวนวันทั้งหมดของ [month]
 */
fun dailyAverage(totalSatang: Long, month: YearMonth, today: LocalDate): DailyAverage? {
    val currentMonth = YearMonth.from(today)
    if (month.isAfter(currentMonth)) return null

    val days = if (month == currentMonth) today.dayOfMonth else month.lengthOfMonth()
    val averageSatang = roundHalfUpDivide(totalSatang, days.toLong())
    return DailyAverage(averageSatang = averageSatang, days = days)
}

/**
 * คำนวณค่าเฉลี่ยรายจ่ายต่อเดือนของปี [year] (ปัดครึ่งขึ้นแบบ HALF_UP)
 *
 * - ปีอนาคต: คืน `null`
 * - ปีปัจจุบัน: หารด้วยเดือนปัจจุบัน ([today].monthValue)
 * - ปีที่ผ่านมาแล้ว: หารด้วย 12 เดือน
 */
fun yearMonthlyAverage(totalSatang: Long, year: Int, today: LocalDate): YearMonthlyAverage? {
    val elapsedMonths = when {
        year > today.year -> return null
        year == today.year -> today.monthValue
        else -> 12
    }
    val averageSatang = roundHalfUpDivide(totalSatang, elapsedMonths.toLong())
    return YearMonthlyAverage(averageSatang = averageSatang, elapsedMonths = elapsedMonths)
}

/**
 * จัดอันดับผู้รับที่จ่ายมากที่สุดของเดือน (เฉพาะรายการรายจ่ายที่มีชื่อผู้รับไม่ว่าง)
 * รวมกลุ่มด้วย [CategorySuggester.normalizeKey] และเลือกตัวสะกดที่พบบ่อยที่สุด (ถ้าเท่ากันเลือกชื่อที่เจอก่อน)
 * เรียงตามยอดรวมมากไปน้อย แล้วตามชื่อผู้รับจากน้อยไปมาก
 */
fun topReceivers(items: List<TransactionEntity>, limit: Int = 5): List<ReceiverTotal> {
    if (limit <= 0) return emptyList()

    val groups = LinkedHashMap<String, ReceiverGroup>()
    for (tx in items) {
        if (!isSpending(tx.category)) continue
        val rawReceiver = tx.receiver?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val key = CategorySuggester.normalizeKey(rawReceiver)
            .ifEmpty { ThaiSlipParser.normalize(rawReceiver).lowercase() }
        val group = groups.getOrPut(key) { ReceiverGroup() }
        group.totalSatang += tx.amountSatang
        group.count += 1
        group.spellingCounts[rawReceiver] = (group.spellingCounts[rawReceiver] ?: 0) + 1
    }

    return groups.values
        .map { group ->
            ReceiverTotal(
                name = mostFrequentSpelling(group.spellingCounts),
                totalSatang = group.totalSatang,
                count = group.count,
            )
        }
        .sortedWith(
            compareByDescending<ReceiverTotal> { it.totalSatang }
                .thenBy { it.name },
        )
        .take(limit)
}

private class ReceiverGroup {
    var totalSatang: Long = 0L
    var count: Int = 0
    val spellingCounts = LinkedHashMap<String, Int>()
}

private fun mostFrequentSpelling(spellingCounts: Map<String, Int>): String {
    var bestName = ""
    var bestFreq = -1
    for ((spelling, freq) in spellingCounts) {
        if (freq > bestFreq) {
            bestFreq = freq
            bestName = spelling
        }
    }
    return bestName
}

private fun roundHalfUpDivide(dividend: Long, divisor: Long): Long =
    BigDecimal.valueOf(dividend)
        .divide(BigDecimal.valueOf(divisor), 0, RoundingMode.HALF_UP)
        .toLong()
