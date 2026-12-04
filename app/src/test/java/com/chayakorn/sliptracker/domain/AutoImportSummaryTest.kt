package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class AutoImportSummaryTest {

    private val oct = YearMonth.of(2026, 10)
    private val nov = YearMonth.of(2026, 11)

    @Test
    fun `counts suggested category vs uncategorized separately`() {
        val summary = AutoImportSummary()
            .record(AutoImportOutcome.Saved(amountSatang = 5000L, category = "อาหาร", txnMonth = nov))
            .record(AutoImportOutcome.Saved(amountSatang = 12000L, category = UNCATEGORIZED, txnMonth = nov))
            .record(AutoImportOutcome.Saved(amountSatang = 3500L, category = UNCATEGORIZED, txnMonth = nov))

        assertEquals(3, summary.saved)
        assertEquals(20500L, summary.savedTotalSatang)
        assertEquals(2, summary.uncategorized)
        assertEquals(
            "บันทึกแล้ว 3 ใบ · รอเลือกหมวด 2 ใบ · ซ้ำ 0 ใบ · อ่านยอดไม่ได้ 0 ใบ",
            summary.toMessage(),
        )
    }

    @Test
    fun `duplicates and no-amount outcomes do not increment saved count or total`() {
        val summary = AutoImportSummary()
            .record(AutoImportOutcome.Duplicate)
            .record(AutoImportOutcome.NoAmount)
            .record(AutoImportOutcome.NoAmount)
            .record(AutoImportOutcome.Saved(amountSatang = 4500L, category = "อาหาร", txnMonth = nov))

        assertEquals(1, summary.saved)
        assertEquals(4500L, summary.savedTotalSatang)
        assertEquals(1, summary.duplicates)
        assertEquals(2, summary.noAmount)
        assertEquals(
            "บันทึกแล้ว 1 ใบ · รอเลือกหมวด 0 ใบ · ซ้ำ 1 ใบ · อ่านยอดไม่ได้ 2 ใบ",
            summary.toMessage(),
        )
    }

    @Test
    fun `initial skipped duplicates from album scanner are included in summary`() {
        val summary = AutoImportSummary()
            .record(AutoImportOutcome.Duplicate)
            .record(AutoImportOutcome.Saved(amountSatang = 10000L, category = "เดินทาง", txnMonth = nov))

        assertEquals(
            "บันทึกแล้ว 1 ใบ · รอเลือกหมวด 0 ใบ · ซ้ำ 4 ใบ · อ่านยอดไม่ได้ 0 ใบ",
            summary.toMessage(initialSkippedDuplicates = 3),
        )
    }

    @Test
    fun `budget alert months exclude own transfers`() {
        val summary = AutoImportSummary()
            // ต.ค. มีแต่โอนเข้าบัญชีตัวเอง — ห้ามเอา ต.ค. ไปเตือนงบ
            .record(AutoImportOutcome.Saved(amountSatang = 500_000L, category = OWN_TRANSFER, txnMonth = oct))
            // พ.ย. มีรายจ่ายหมวดอาหาร — ต้องเช็กงบ พ.ย.
            .record(AutoImportOutcome.Saved(amountSatang = 100_000L, category = "อาหาร", txnMonth = nov))

        assertFalse(oct in summary.spendingMonths)
        assertTrue(nov in summary.spendingMonths)

        val alerts = BudgetAlertFormatter.format(
            spendingMonths = summary.spendingMonths,
            budgetSatang = 1_000_000L,
            spentByMonth = mapOf(
                oct to 950_000L, // ต่อให้ยอด ต.ค. ถึงเกณฑ์ 95% ก็ต้องไม่เตือนเพราะชุดนี้ไม่มีรายจ่ายใน ต.ค.
                nov to 850_000L, // 85% ของงบ → เตือนเฉพาะ พ.ย.
            ),
        )

        assertEquals(
            listOf("พฤศจิกายน 2569 ใช้ไปแล้ว 85% ของงบ (เหลือ 1,500.00 บาท)"),
            alerts,
        )
    }

    @Test
    fun `summary text includes failed count when failures occurred`() {
        val summary = AutoImportSummary()
            .record(AutoImportOutcome.Saved(amountSatang = 5000L, category = "อาหาร", txnMonth = nov))
            .record(AutoImportOutcome.NoAmount)
            .record(AutoImportOutcome.Failed)

        assertEquals(
            "บันทึกแล้ว 1 ใบ · รอเลือกหมวด 0 ใบ · ซ้ำ 0 ใบ · อ่านยอดไม่ได้ 1 ใบ · อ่านไม่สำเร็จ 1 ใบ",
            summary.toMessage(),
        )
    }

    @Test
    fun `summary text includes remaining cap hint when album scan hit limit`() {
        val summary = AutoImportSummary(remainingCapCount = 15, hasMoreCandidates = false)
            .record(AutoImportOutcome.Saved(amountSatang = 5000L, category = UNCATEGORIZED, txnMonth = nov))

        assertEquals(
            "บันทึกแล้ว 1 ใบ · รอเลือกหมวด 1 ใบ · ซ้ำ 0 ใบ · อ่านยอดไม่ได้ 0 ใบ\n" +
                "ยังมีสลิปเหลืออีก 15 ใบ กด \"หาสลิปในอัลบั้ม\" อีกครั้งเพื่อทำต่อ",
            summary.toMessage(),
        )
    }

    @Test
    fun `spendingCategoriesByMonth tracks spending categories and excludes own transfer and uncategorized`() {
        val dec = YearMonth.of(2026, 12)
        val summary = AutoImportSummary()
            .record(AutoImportOutcome.Saved(amountSatang = 50_000L, category = OWN_TRANSFER, txnMonth = oct))
            .record(AutoImportOutcome.Saved(amountSatang = 12_000L, category = UNCATEGORIZED, txnMonth = nov))
            .record(AutoImportOutcome.Saved(amountSatang = 8_000L, category = "อาหาร", txnMonth = dec))
            .record(AutoImportOutcome.Saved(amountSatang = 4_000L, category = "กาแฟ", txnMonth = dec))
            .record(AutoImportOutcome.Saved(amountSatang = 2_000L, category = "อาหาร", txnMonth = dec))
            .record(AutoImportOutcome.Duplicate)
            .record(AutoImportOutcome.NoAmount)
            .record(AutoImportOutcome.Failed)

        // ต.ค. มีแต่โอนเข้าบัญชีตัวเอง → ไม่อยู่ทั้ง spendingMonths และ spendingCategoriesByMonth
        assertFalse(oct in summary.spendingMonths)
        // พ.ย. มีแต่ "ไม่ระบุ" → อยู่ใน spendingMonths (เพื่อเช็กงบรวม) แต่ไม่อยู่ใน spendingCategoriesByMonth
        assertTrue(nov in summary.spendingMonths)
        assertEquals(null, summary.spendingCategoriesByMonth[nov])
        // ธ.ค. มีหมวดอาหารและกาแฟ
        assertEquals(setOf(nov, dec), summary.spendingMonths)
        assertEquals(mapOf(dec to setOf("อาหาร", "กาแฟ")), summary.spendingCategoriesByMonth)
    }
}
