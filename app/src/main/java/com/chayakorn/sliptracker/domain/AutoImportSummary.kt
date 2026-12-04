package com.chayakorn.sliptracker.domain

import java.time.YearMonth

/**
 * ผลลัพธ์ระดับ domain ของการนำเข้าสลิป 1 ใบแบบอัตโนมัติ (E1)
 *
 * แยกเป็นคลาส Kotlin ล้วนใน domain/ (ไม่พึ่ง Android Uri/Context)
 * เพื่อทดสอบ logic การนับผลสรุปและเดือนที่ต้องเช็กงบบน JVM ได้ทันที
 */
sealed interface AutoImportOutcome {
    data class Saved(
        val amountSatang: Long,
        val category: String,
        val txnMonth: YearMonth,
    ) : AutoImportOutcome

    data object Duplicate : AutoImportOutcome

    data object NoAmount : AutoImportOutcome

    data object Failed : AutoImportOutcome
}

/**
 * สรุปผลการนำเข้าสลิปอัตโนมัติทั้งชุด (E1)
 *
 * - นับแยกสลิปที่บันทึกแล้ว, สลิปที่ยังเป็น [UNCATEGORIZED] ("รอเลือกหมวด"), ซ้ำ, และอ่านยอดไม่ได้
 * - เก็บเฉพาะเดือนที่มีรายการ "รายจ่าย" ([isSpending] == true) เพื่อเตือนงบตอนจบ
 *   รายการ "โอนเข้าบัญชีตัวเอง" จะไม่ถูกใส่ใน [spendingMonths] จึงไม่กระตุ้นการเตือนงบ
 * - เก็บเฉพาะหมวดรายจ่ายจริงแยกตามเดือนใน [spendingCategoriesByMonth] (ไม่รวม [OWN_TRANSFER] และ [UNCATEGORIZED])
 *   สำหรับเตือนงบรายหมวด (F5)
 */
data class AutoImportSummary(
    val saved: Int = 0,
    val savedTotalSatang: Long = 0L,
    val uncategorized: Int = 0,
    val duplicates: Int = 0,
    val noAmount: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
    val spendingMonths: Set<YearMonth> = emptySet(),
    val spendingCategoriesByMonth: Map<YearMonth, Set<String>> = emptyMap(),
    val remainingCapCount: Int = 0,
    val hasMoreCandidates: Boolean = false,
) {
    fun withSaved(amountSatang: Long, category: String, txnMonth: YearMonth): AutoImportSummary {
        val updatedCategoriesByMonth = if (isSpending(category) && category != UNCATEGORIZED) {
            val existing = spendingCategoriesByMonth[txnMonth].orEmpty()
            spendingCategoriesByMonth + (txnMonth to (existing + category))
        } else {
            spendingCategoriesByMonth
        }
        return copy(
            saved = saved + 1,
            savedTotalSatang = savedTotalSatang + amountSatang,
            uncategorized = uncategorized + if (category == UNCATEGORIZED) 1 else 0,
            spendingMonths = if (isSpending(category)) spendingMonths + txnMonth else spendingMonths,
            spendingCategoriesByMonth = updatedCategoriesByMonth,
        )
    }

    fun withDuplicate(): AutoImportSummary = copy(duplicates = duplicates + 1)

    fun withNoAmount(): AutoImportSummary = copy(noAmount = noAmount + 1)

    fun withFailed(): AutoImportSummary = copy(failed = failed + 1)

    fun withSkipped(): AutoImportSummary = copy(skipped = skipped + 1)

    fun record(outcome: AutoImportOutcome): AutoImportSummary = when (outcome) {
        is AutoImportOutcome.Saved -> withSaved(outcome.amountSatang, outcome.category, outcome.txnMonth)
        AutoImportOutcome.Duplicate -> withDuplicate()
        AutoImportOutcome.NoAmount -> withNoAmount()
        AutoImportOutcome.Failed -> withFailed()
    }

    /**
     * ข้อความสรุปผลหลังนำเข้าอัตโนมัติ (E1)
     *
     * @param initialSkippedDuplicates จำนวนใบซ้ำที่ถูกข้ามตั้งแต่ขั้นสแกนอัลบั้มก่อนนำเข้า
     */
    fun toMessage(initialSkippedDuplicates: Int = 0): String {
        val totalDuplicates = duplicates + initialSkippedDuplicates
        val mainParts = buildList {
            add("บันทึกแล้ว $saved ใบ")
            add("รอเลือกหมวด $uncategorized ใบ")
            add("ซ้ำ $totalDuplicates ใบ")
            add("อ่านยอดไม่ได้ $noAmount ใบ")
            if (skipped > 0) add("ข้าม $skipped ใบ")
            if (failed > 0) add("อ่านไม่สำเร็จ $failed ใบ")
        }.joinToString(" · ")

        val capLine = when {
            remainingCapCount > 0 && hasMoreCandidates ->
                "ยังมีสลิปที่ยังไม่ได้ตรวจอีกอย่างน้อย $remainingCapCount ใบ กด \"หาสลิปในอัลบั้ม\" อีกครั้งเพื่อทำต่อ"
            remainingCapCount > 0 ->
                "ยังมีสลิปเหลืออีก $remainingCapCount ใบ กด \"หาสลิปในอัลบั้ม\" อีกครั้งเพื่อทำต่อ"
            hasMoreCandidates ->
                "ยังมีรูปในอัลบั้มเพิ่มเติม กด \"หาสลิปในอัลบั้ม\" อีกครั้งเพื่อตรวจต่อ"
            else -> null
        }

        return if (capLine != null) "$mainParts\n$capLine" else mainParts
    }
}

/**
 * สร้างข้อความเตือนงบประมาณเฉพาะเดือนที่มีรายจ่ายจริง (C6 + E1)
 * แยกเป็นฟังก์ชันล้วนเพื่อให้ unit test ตรวจได้ว่าเดือนที่มีแต่โอนเข้าบัญชีตัวเองจะไม่ถูกเตือน
 */
object BudgetAlertFormatter {

    fun format(
        spendingMonths: Set<YearMonth>,
        budgetSatang: Long?,
        spentByMonth: Map<YearMonth, Long>,
    ): List<String> {
        if (spendingMonths.isEmpty()) return emptyList()
        val budget = budgetSatang?.takeIf { it > 0 } ?: return emptyList()
        return spendingMonths.sorted().mapNotNull { month ->
            val spent = spentByMonth[month] ?: 0L
            BudgetStatus.of(spent, budget)?.alertMessage(ThaiDateFormat.monthYear(month))
        }
    }
}
