package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

class CategoryBudgetsTest {

    private val nov = YearMonth.of(2026, 11)

    @Test
    fun `statuses filter positive budgets, skip system categories, and default missing spend to zero`() {
        val budgets = mapOf(
            "อาหาร" to 300_000L,
            "เดินทาง" to 0L,
            "กาแฟ" to -50_000L,
            "ช้อปปิ้ง" to 200_000L,
            OWN_TRANSFER to 500_000L,
            UNCATEGORIZED to 100_000L,
        )
        val spent = mapOf(
            "อาหาร" to 150_000L,
            OWN_TRANSFER to 400_000L,
            UNCATEGORIZED to 90_000L,
        )

        val result = CategoryBudgets.statuses(budgets, spent)

        assertEquals(
            listOf(
                CategoryBudgetStatus("อาหาร", BudgetStatus(150_000L, 300_000L)),
                CategoryBudgetStatus("ช้อปปิ้ง", BudgetStatus(0L, 200_000L)),
            ),
            result,
        )
    }

    @Test
    fun `statuses order OVER then NEAR then UNDER, within each by percentUsed desc then name`() {
        val budgets = mapOf(
            "ค่าห้อง" to 1_000_000L, // 50% -> UNDER
            "ของขวัญ" to 100_000L,   // 50% -> UNDER (มาก่อน "ค่าห้อง" ตามชื่อ)
            "เดินทาง" to 100_000L,   // 80% -> NEAR
            "กาแฟ" to 100_000L,      // 95% -> NEAR
            "อาหาร" to 100_000L,     // 120% -> OVER
            "ช้อปปิ้ง" to 100_000L,  // 150% -> OVER
        )
        val spent = mapOf(
            "ค่าห้อง" to 500_000L,
            "ของขวัญ" to 50_000L,
            "เดินทาง" to 80_000L,
            "กาแฟ" to 95_000L,
            "อาหาร" to 120_000L,
            "ช้อปปิ้ง" to 150_000L,
        )

        val result = CategoryBudgets.statuses(budgets, spent)

        assertEquals(
            listOf("ช้อปปิ้ง", "อาหาร", "กาแฟ", "เดินทาง", "ของขวัญ", "ค่าห้อง"),
            result.map { it.category },
        )
    }

    @Test
    fun `sumExceedsTotal returns excess satang only when total is set and sum exceeds it`() {
        val budgets = mapOf(
            "อาหาร" to 300_000L,
            "เดินทาง" to 250_000L,
            OWN_TRANSFER to 1_000_000L,
            UNCATEGORIZED to 1_000_000L,
            "กาแฟ" to -100L,
        )

        // ยังไม่ตั้งงบรวม (null หรือ <= 0) → null
        assertNull(CategoryBudgets.sumExceedsTotal(budgets, null))
        assertNull(CategoryBudgets.sumExceedsTotal(budgets, 0L))

        // ผลรวมเท่ากับงบรวมหรือน้อยกว่า → null
        assertNull(CategoryBudgets.sumExceedsTotal(budgets, 600_000L))
        assertNull(CategoryBudgets.sumExceedsTotal(budgets, 550_000L))

        // ผลรวม (550,000) เกินงบรวม (500,000) อยู่ 50,000 สตางค์
        assertEquals(50_000L, CategoryBudgets.sumExceedsTotal(budgets, 500_000L))
    }

    @Test
    fun `alerts emit only for touched categories and respect 80 percent boundary and over budget`() {
        val budgets = mapOf(
            "อาหาร" to 1_000_000L,
            "เดินทาง" to 1_000_000L,
            "กาแฟ" to 100_000L,
            "ช้อปปิ้ง" to 100_000L,
            OWN_TRANSFER to 100_000L,
        )
        val spent = mapOf(
            "อาหาร" to 850_000L,     // 85% (NEAR) + touched → เตือน
            "เดินทาง" to 799_999L,   // 79.9% (UNDER) + touched → ไม่เตือน
            "กาแฟ" to 125_000L,      // 125% (OVER) + touched → เตือน
            "ช้อปปิ้ง" to 950_000L,  // 950% (OVER) แต่ไม่ได้แตะในชุดนี้ → ห้ามเตือน
            OWN_TRANSFER to 200_000L,
        )

        val alerts = CategoryBudgets.alerts(
            month = nov,
            budgets = budgets,
            spentByCategory = spent,
            touchedCategories = setOf("อาหาร", "เดินทาง", "กาแฟ", OWN_TRANSFER),
        )

        assertEquals(
            listOf(
                "พฤศจิกายน 2569 หมวด \"กาแฟ\" เกินงบแล้ว 250.00 บาท (งบ 1,000.00 บาท)",
                "พฤศจิกายน 2569 หมวด \"อาหาร\" ใช้ไปแล้ว 85% ของงบ (เหลือ 1,500.00 บาท)",
            ),
            alerts,
        )
    }

    @Test
    fun `alerts check exact 80 percent threshold`() {
        val budgets = mapOf("อาหาร" to 1_000_000L)
        assertEquals(
            emptyList<String>(),
            CategoryBudgets.alerts(
                month = nov,
                budgets = budgets,
                spentByCategory = mapOf("อาหาร" to 799_999L),
                touchedCategories = setOf("อาหาร"),
            ),
        )
        assertEquals(
            listOf("พฤศจิกายน 2569 หมวด \"อาหาร\" ใช้ไปแล้ว 80% ของงบ (เหลือ 2,000.00 บาท)"),
            CategoryBudgets.alerts(
                month = nov,
                budgets = budgets,
                spentByCategory = mapOf("อาหาร" to 800_000L),
                touchedCategories = setOf("อาหาร"),
            ),
        )
    }
}
