package com.chayakorn.sliptracker.domain

import com.chayakorn.sliptracker.data.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthComparisonTest {

    private fun tx(
        id: Long,
        amountSatang: Long,
        receiver: String?,
        category: String = "อาหาร",
    ) = TransactionEntity(
        id = id,
        slipKey = "slip:$id",
        txnTime = 1_000L + id,
        amountSatang = amountSatang,
        category = category,
        receiver = receiver,
    )

    // ----- comparisonPeriod -----

    @Test
    fun `comparisonPeriod returns null for future month`() {
        val today = LocalDate.of(2026, 11, 28)
        assertNull(comparisonPeriod(YearMonth.of(2026, 12), today))
        assertNull(comparisonPeriod(YearMonth.of(2027, 1), today))
    }

    @Test
    fun `comparisonPeriod for current month uses 1 to today and caps previous month length`() {
        // 28 พ.ย. เทียบ 1-28 พ.ย. กับ 1-28 ต.ค.
        val nov = comparisonPeriod(YearMonth.of(2026, 11), LocalDate.of(2026, 11, 28))!!
        assertEquals(LocalDate.of(2026, 11, 1), nov.currentStart)
        assertEquals(LocalDate.of(2026, 11, 28), nov.currentEnd)
        assertEquals(LocalDate.of(2026, 10, 1), nov.previousStart)
        assertEquals(LocalDate.of(2026, 10, 28), nov.previousEnd)
        assertTrue(nov.isPartial)
        assertEquals("1–28 พ.ย. 2569 เทียบกับ 1–28 ต.ค. 2569", nov.label)

        // 30 เม.ย. เทียบ 1-30 เม.ย. กับ 1-30 มี.ค. (ไม่ใช่ 31 มี.ค.)
        val apr = comparisonPeriod(YearMonth.of(2026, 4), LocalDate.of(2026, 4, 30))!!
        assertEquals(LocalDate.of(2026, 4, 1), apr.currentStart)
        assertEquals(LocalDate.of(2026, 4, 30), apr.currentEnd)
        assertEquals(LocalDate.of(2026, 3, 1), apr.previousStart)
        assertEquals(LocalDate.of(2026, 3, 30), apr.previousEnd)
        assertTrue(apr.isPartial)
    }

    @Test
    fun `comparisonPeriod handles 31 March against 28-day and 29-day February`() {
        // ปีปกติ 2026: 31 มี.ค. → ก.พ. มีแค่ 28 วัน
        val nonLeap = comparisonPeriod(YearMonth.of(2026, 3), LocalDate.of(2026, 3, 31))!!
        assertEquals(LocalDate.of(2026, 3, 1), nonLeap.currentStart)
        assertEquals(LocalDate.of(2026, 3, 31), nonLeap.currentEnd)
        assertEquals(LocalDate.of(2026, 2, 1), nonLeap.previousStart)
        assertEquals(LocalDate.of(2026, 2, 28), nonLeap.previousEnd)
        assertTrue(nonLeap.isPartial)

        // ปีอธิกสุรทิน 2024: 31 มี.ค. → ก.พ. มี 29 วัน
        val leap = comparisonPeriod(YearMonth.of(2024, 3), LocalDate.of(2024, 3, 31))!!
        assertEquals(LocalDate.of(2024, 2, 1), leap.previousStart)
        assertEquals(LocalDate.of(2024, 2, 29), leap.previousEnd)
        assertTrue(leap.isPartial)
    }

    @Test
    fun `comparisonPeriod for past month uses full months and sets isPartial false`() {
        val period = comparisonPeriod(YearMonth.of(2026, 3), LocalDate.of(2026, 5, 10))!!
        assertEquals(LocalDate.of(2026, 3, 1), period.currentStart)
        assertEquals(LocalDate.of(2026, 3, 31), period.currentEnd)
        assertEquals(LocalDate.of(2026, 2, 1), period.previousStart)
        assertEquals(LocalDate.of(2026, 2, 28), period.previousEnd)
        assertFalse(period.isPartial)
        assertEquals("1–31 มี.ค. 2569 เทียบกับ 1–28 ก.พ. 2569", period.label)
    }

    @Test
    fun `comparisonPeriod handles January vs December across years`() {
        val partial = comparisonPeriod(YearMonth.of(2026, 1), LocalDate.of(2026, 1, 15))!!
        assertEquals(LocalDate.of(2026, 1, 1), partial.currentStart)
        assertEquals(LocalDate.of(2026, 1, 15), partial.currentEnd)
        assertEquals(LocalDate.of(2025, 12, 1), partial.previousStart)
        assertEquals(LocalDate.of(2025, 12, 15), partial.previousEnd)
        assertTrue(partial.isPartial)
        assertEquals("1–15 ม.ค. 2569 เทียบกับ 1–15 ธ.ค. 2568", partial.label)

        val full = comparisonPeriod(YearMonth.of(2026, 1), LocalDate.of(2026, 2, 1))!!
        assertEquals(LocalDate.of(2026, 1, 31), full.currentEnd)
        assertEquals(LocalDate.of(2025, 12, 31), full.previousEnd)
        assertFalse(full.isPartial)
    }

    // ----- compare -----

    @Test
    fun `compare handles previous month with no data`() {
        val result = compare(
            currentByCategory = mapOf("อาหาร" to 50_000L, "เดินทาง" to 20_000L),
            previousByCategory = emptyMap(),
        )
        assertEquals(70_000L, result.currentTotal)
        assertEquals(0L, result.previousTotal)
        assertEquals(70_000L, result.diffSatang)
        assertNull(result.percentChange)
        assertEquals(CategoryIncrease("อาหาร", 50_000L), result.topIncrease)
    }

    @Test
    fun `compare excludes OWN_TRANSFER from totals, percent, and topIncrease`() {
        val result = compare(
            currentByCategory = mapOf(
                "อาหาร" to 150_000L,
                OWN_TRANSFER to 1_000_000L,
            ),
            previousByCategory = mapOf(
                "อาหาร" to 100_000L,
                OWN_TRANSFER to 200_000L,
            ),
        )
        assertEquals(150_000L, result.currentTotal)
        assertEquals(100_000L, result.previousTotal)
        assertEquals(50_000L, result.diffSatang)
        assertEquals(50, result.percentChange)
        assertEquals(CategoryIncrease("อาหาร", 50_000L), result.topIncrease)

        // เดือนก่อนมีแต่โอนเข้าบัญชีตัวเอง → previousTotal = 0 และ percentChange = null
        val prevOnlyOwnTransfer = compare(
            currentByCategory = mapOf("อาหาร" to 30_000L),
            previousByCategory = mapOf(OWN_TRANSFER to 500_000L),
        )
        assertEquals(0L, prevOnlyOwnTransfer.previousTotal)
        assertNull(prevOnlyOwnTransfer.percentChange)
    }

    @Test
    fun `compare returns topIncrease null when nothing increased and breaks ties ascending`() {
        val decreased = compare(
            currentByCategory = mapOf("อาหาร" to 80_000L, "เดินทาง" to 50_000L),
            previousByCategory = mapOf("อาหาร" to 100_000L, "เดินทาง" to 50_000L),
        )
        assertEquals(-20_000L, decreased.diffSatang)
        assertEquals(-13, decreased.percentChange) // -20,000 / 150,000 = -13.33% → -13
        assertNull(decreased.topIncrease)

        // เท่ากันที่ +10,000 สตางค์ระหว่าง "อาหาร" กับ "กาแฟ" → ชื่อ "กาแฟ" มาก่อน
        val tied = compare(
            currentByCategory = mapOf("อาหาร" to 30_000L, "กาแฟ" to 10_000L),
            previousByCategory = mapOf("อาหาร" to 20_000L),
        )
        assertEquals(CategoryIncrease("กาแฟ", 10_000L), tied.topIncrease)
    }

    @Test
    fun `compare rounds percentChange half up for positive and negative values`() {
        // +12.5% → +13
        assertEquals(13, compare(mapOf("อาหาร" to 225L), mapOf("อาหาร" to 200L)).percentChange)
        // -12.5% → -13
        assertEquals(-13, compare(mapOf("อาหาร" to 175L), mapOf("อาหาร" to 200L)).percentChange)
        // +0.5% → +1
        assertEquals(1, compare(mapOf("อาหาร" to 201L), mapOf("อาหาร" to 200L)).percentChange)
        // -0.5% → -1
        assertEquals(-1, compare(mapOf("อาหาร" to 199L), mapOf("อาหาร" to 200L)).percentChange)
        // +0.49% → 0
        assertEquals(0, compare(mapOf("อาหาร" to 202L), mapOf("อาหาร" to 201L)).percentChange)
        // เท่าเดิม → 0
        assertEquals(0, compare(mapOf("อาหาร" to 100L), mapOf("อาหาร" to 100L)).percentChange)
    }

    // ----- dailyAverage & yearMonthlyAverage -----

    @Test
    fun `dailyAverage uses elapsed days for current month, full length for past, null for future`() {
        val today = LocalDate.of(2026, 3, 10)
        // เดือนปัจจุบัน: หารด้วย 10 วัน
        assertEquals(DailyAverage(averageSatang = 12_500L, days = 10), dailyAverage(125_000L, YearMonth.of(2026, 3), today))
        // เดือนที่ผ่านมาแล้ว (ก.พ. 2024 ปีอธิกสุรทิน): หารด้วย 29 วัน
        assertEquals(DailyAverage(averageSatang = 10_000L, days = 29), dailyAverage(290_000L, YearMonth.of(2024, 2), today))
        // เดือนอนาคต: null
        assertNull(dailyAverage(50_000L, YearMonth.of(2026, 4), today))
    }

    @Test
    fun `dailyAverage rounds half up`() {
        val today2 = LocalDate.of(2026, 11, 2)
        assertEquals(DailyAverage(averageSatang = 51L, days = 2), dailyAverage(101L, YearMonth.of(2026, 11), today2))
        assertEquals(DailyAverage(averageSatang = 50L, days = 2), dailyAverage(100L, YearMonth.of(2026, 11), today2))

        val today3 = LocalDate.of(2026, 11, 3)
        assertEquals(DailyAverage(averageSatang = 33L, days = 3), dailyAverage(100L, YearMonth.of(2026, 11), today3))
        assertEquals(DailyAverage(averageSatang = 67L, days = 3), dailyAverage(200L, YearMonth.of(2026, 11), today3))
    }

    @Test
    fun `yearMonthlyAverage uses elapsed months for current year, 12 for past year, null for future`() {
        val today = LocalDate.of(2026, 11, 28)
        assertEquals(YearMonthlyAverage(averageSatang = 10_000L, elapsedMonths = 11), yearMonthlyAverage(110_000L, 2026, today))
        assertEquals(YearMonthlyAverage(averageSatang = 10_000L, elapsedMonths = 12), yearMonthlyAverage(120_000L, 2025, today))
        assertNull(yearMonthlyAverage(50_000L, 2027, today))
    }

    // ----- topReceivers -----

    @Test
    fun `topReceivers normalizes names, picks most frequent spelling with first-seen tiebreak, excludes non-spending and blank`() {
        val items = listOf(
            // กลุ่มเดียวกัน (นาย/ช่องว่าง/ตัวบัง ***): "นาย สมชาย ใจดี" ปรากฏ 2 ครั้ง vs "สมชาย   ใจดี" 1 ครั้ง → ชนะด้วยตัวแรก
            tx(1, 10_000L, "นาย สมชาย ใจดี"),
            tx(2, 15_000L, "สมชาย   ใจดี"),
            tx(3, 5_000L, "นาย สมชาย ใจดี"),
            // กลุ่มที่ความถี่เท่ากัน 1 vs 1 ("ร้าน  ป้าแดง" มาก่อน)
            tx(4, 20_000L, "ร้าน  ป้าแดง"),
            tx(5, 10_000L, "ร้าน ป้าแดง"),
            // ชื่อที่ถูกบัง *** (normalizeKey ของ "นาย ชยากร ใ***" และ "ชยากร ใ***" ตรงกัน)
            tx(6, 25_000L, "ชยากร ใ***"),
            tx(7, 5_000L, "นาย ชยากร ใ***"),
            // ต้องถูกข้าม: โอนเข้าบัญชีตัวเอง และ ชื่อผู้รับว่าง/null
            tx(8, 999_999L, "บัญชีออม", category = OWN_TRANSFER),
            tx(9, 888_888L, "   "),
            tx(10, 777_777L, null),
        )

        val result = topReceivers(items)
        assertEquals(
            listOf(
                ReceiverTotal("ชยากร ใ***", 30_000L, 2),
                ReceiverTotal("นาย สมชาย ใจดี", 30_000L, 3),
                ReceiverTotal("ร้าน  ป้าแดง", 30_000L, 2),
            ),
            result,
        )
    }

    @Test
    fun `topReceivers sorts by total desc then name asc and respects limit 5`() {
        val items = listOf(
            tx(1, 10_000L, "ร้าน เอ"),
            tx(2, 20_000L, "ร้าน บี"),
            tx(3, 30_000L, "ร้าน ซี"),
            tx(4, 40_000L, "ร้าน ดี"),
            tx(5, 50_000L, "ร้าน อี"),
            tx(6, 60_000L, "ร้าน เอฟ"),
            tx(7, 40_000L, "ร้าน ก"), // ยอดเท่ากับ "ร้าน ดี" (40,000) แต่ชื่อ "ร้าน ก" มาก่อน
        )

        val result = topReceivers(items)
        assertEquals(5, result.size)
        assertEquals(
            listOf(
                ReceiverTotal("ร้าน เอฟ", 60_000L, 1),
                ReceiverTotal("ร้าน อี", 50_000L, 1),
                ReceiverTotal("ร้าน ก", 40_000L, 1),
                ReceiverTotal("ร้าน ดี", 40_000L, 1),
                ReceiverTotal("ร้าน ซี", 30_000L, 1),
            ),
            result,
        )
    }
}
