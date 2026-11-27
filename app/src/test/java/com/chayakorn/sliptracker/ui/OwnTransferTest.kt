package com.chayakorn.sliptracker.ui

import com.chayakorn.sliptracker.data.CategoryTotal
import com.chayakorn.sliptracker.data.DailyTotal
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.DEFAULT_CATEGORIES
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.isSpending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** โอนเข้าบัญชีตัวเองต้องไม่ถูกนับเป็นรายจ่าย แต่ยังเห็นในรายการ */
class OwnTransferTest {

    private fun millis(day: Int, hour: Int) =
        LocalDateTime.of(2026, 11, day, hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun tx(id: Long, amountSatang: Long, category: String, day: Int, hour: Int) =
        TransactionEntity(id = id, slipKey = "k$id", txnTime = millis(day, hour), amountSatang = amountSatang, category = category)

    @Test
    fun `only own transfer is not spending and it can be picked`() {
        assertFalse(isSpending(OWN_TRANSFER))
        assertTrue(isSpending("อาหาร"))
        assertTrue(isSpending("ไม่ระบุ"))
        assertTrue(OWN_TRANSFER in DEFAULT_CATEGORIES)
    }

    @Test
    fun `today total leaves out own transfers but shows them separately`() {
        val today = TodayUiState(
            date = LocalDate.of(2026, 11, 21),
            items = listOf(
                tx(1, 4500, "อาหาร", 21, 12),
                tx(2, 500000, OWN_TRANSFER, 21, 18),
                tx(3, 6000, "เดินทาง", 21, 19),
            ),
        )
        assertEquals(10500L, today.totalSatang)
        assertEquals(2, today.spendingCount)
        assertEquals(500000L, today.ownTransferSatang)
    }

    @Test
    fun `month total and categories leave out own transfers`() {
        val state = MonthUiState(
            month = YearMonth.of(2026, 11),
            dailyTotals = listOf(DailyTotal("2026-11-21", 4500, 1)),
            categoryTotals = listOf(
                CategoryTotal(OWN_TRANSFER, 600000, 2),
                CategoryTotal("อาหาร", 4500, 1),
            ),
            items = listOf(
                tx(3, 100000, OWN_TRANSFER, 22, 9),
                tx(2, 500000, OWN_TRANSFER, 21, 18),
                tx(1, 4500, "อาหาร", 21, 12),
            ),
            budgetSatang = 10000,
        )
        assertEquals(4500L, state.totalSatang)
        assertEquals(1, state.count)
        assertEquals(listOf(CategoryTotal("อาหาร", 4500, 1)), state.spendingCategories)
        assertEquals(CategoryTotal(OWN_TRANSFER, 600000, 2), state.ownTransfer)
        assertEquals(4500L, state.budget!!.spentSatang)  // งบใช้ยอดเฉพาะรายจ่าย
    }

    @Test
    fun `day list keeps a day that has only own transfers`() {
        val state = MonthUiState(
            month = YearMonth.of(2026, 11),
            dailyTotals = listOf(DailyTotal("2026-11-21", 4500, 1)),
            categoryTotals = emptyList(),
            items = listOf(
                tx(3, 100000, OWN_TRANSFER, 22, 9),
                tx(2, 500000, OWN_TRANSFER, 21, 18),
                tx(1, 4500, "อาหาร", 21, 12),
            ),
        )
        assertEquals(
            listOf(
                DailyTotal("2026-11-22", totalSatang = 0, count = 1),     // มีแต่โอน: ยอดใช้จ่าย 0 แต่ยังเห็นรายการ
                DailyTotal("2026-11-21", totalSatang = 4500, count = 2),
            ),
            state.dayGroups,
        )
        assertNull(state.ownTransfer)  // categoryTotals ว่าง
    }
}
