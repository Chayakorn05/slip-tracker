package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BudgetStatusTest {

    private val budget = 1_000_000L  // 10,000.00 บาท

    @Test
    fun `no budget means no status`() {
        assertNull(BudgetStatus.of(500_000, null))
        assertNull(BudgetStatus.of(500_000, 0))
        assertNull(BudgetStatus.of(500_000, -100))
        assertThrows(IllegalArgumentException::class.java) { BudgetStatus(500_000, 0) }
    }

    @Test
    fun `level changes at 80 percent and when spending goes past the budget`() {
        assertEquals(BudgetLevel.UNDER, BudgetStatus(0, budget).level)
        assertEquals(BudgetLevel.UNDER, BudgetStatus(799_999, budget).level)  // 79.99% ยังไม่เตือน
        assertEquals(BudgetLevel.NEAR, BudgetStatus(800_000, budget).level)   // 80% พอดี
        assertEquals(BudgetLevel.NEAR, BudgetStatus(1_000_000, budget).level) // ใช้ครบงบพอดี ยังไม่เกิน
        assertEquals(BudgetLevel.OVER, BudgetStatus(1_000_001, budget).level) // เกิน 1 สตางค์
    }

    @Test
    fun `percent is rounded down and remaining can be negative`() {
        assertEquals(79L, BudgetStatus(799_999, budget).percentUsed)
        assertEquals(150L, BudgetStatus(1_500_000, budget).percentUsed)
        assertEquals(200_000L, BudgetStatus(800_000, budget).remainingSatang)
        assertEquals(-230_000L, BudgetStatus(1_230_000, budget).remainingSatang)
    }

    @Test
    fun `bar fraction is clamped to full when over budget`() {
        assertEquals(0.5f, BudgetStatus(500_000, budget).fraction, 0.0001f)
        assertEquals(1f, BudgetStatus(3_000_000, budget).fraction, 0.0001f)
    }

    @Test
    fun `alert messages`() {
        assertNull(BudgetStatus(500_000, budget).alertMessage("พฤศจิกายน 2026"))
        assertEquals(
            "พฤศจิกายน 2026 ใช้ไปแล้ว 85% ของงบ (เหลือ 1,500.00 บาท)",
            BudgetStatus(850_000, budget).alertMessage("พฤศจิกายน 2026"),
        )
        assertEquals(
            "พฤศจิกายน 2026 เกินงบแล้ว 2,300.50 บาท (งบ 10,000.00 บาท)",
            BudgetStatus(1_230_050, budget).alertMessage("พฤศจิกายน 2026"),
        )
    }

    @Test
    fun `large amounts do not overflow`() {
        // 13 หลักของบาท = ยอดสูงสุดที่ AmountInput รับได้
        val huge = 9_999_999_999_999_99L
        assertEquals(100L, BudgetStatus(huge, huge).percentUsed)
    }
}
