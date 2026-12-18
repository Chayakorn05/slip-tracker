package com.chayakorn.sliptracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.chayakorn.sliptracker.domain.RecurringExpense
import com.chayakorn.sliptracker.domain.RecurringReport
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * Compose UI test สำหรับหน้ารายจ่ายประจำ ([RecurringContent]) (F9)
 */
class RecurringContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val rent = RecurringExpense(
        name = "หอพักสุขใจ",
        key = "หอพักสุขใจ",
        averageSatang = 550_000L,
        typicalDay = 1,
        monthsPaid = 4,
        lastPaid = LocalDate.of(2026, 11, 1),
        paidThisMonth = true,
    )

    private val internet = RecurringExpense(
        name = "เน็ตบ้าน Fiber",
        key = "เน็ตบ้านfiber",
        averageSatang = 64_000L,
        typicalDay = null,
        monthsPaid = 3,
        lastPaid = LocalDate.of(2026, 10, 22),
        paidThisMonth = false,
    )

    private val hiddenCafe = RecurringExpense(
        name = "ร้านกาแฟมุมตึก",
        key = "ร้านกาแฟมุมตึก",
        averageSatang = 6_500L,
        typicalDay = 15,
        monthsPaid = 3,
        lastPaid = LocalDate.of(2026, 11, 14),
        paidThisMonth = true,
    )

    @Test
    fun displaysActiveListTotalAndDetails() {
        composeRule.setContent {
            SlipTrackerTheme {
                RecurringContent(
                    state = RecurringReport(active = listOf(rent, internet), hidden = emptyList()),
                    onBack = {},
                    onHide = {},
                    onUnhide = {},
                )
            }
        }

        composeRule.onNodeWithText("รายจ่ายประจำ").assertIsDisplayed()
        composeRule.onNodeWithText("รวมต่อเดือนประมาณ").assertIsDisplayed()
        composeRule.onNodeWithText("6,140.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("2 รายการ").assertIsDisplayed()

        composeRule.onNodeWithText("หอพักสุขใจ").assertIsDisplayed()
        composeRule.onNodeWithText("5,500.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("มักจ่ายราววันที่ 1 · พบ 4 เดือน").assertIsDisplayed()
        composeRule.onNodeWithText("เดือนนี้มีสลิปแล้ว").assertIsDisplayed()

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("เน็ตบ้าน Fiber"))
        composeRule.onNodeWithText("เน็ตบ้าน Fiber").assertIsDisplayed()
        composeRule.onNodeWithText("640.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("วันจ่ายไม่แน่นอน · พบ 3 เดือน").assertIsDisplayed()
        composeRule.onNodeWithText("เดือนนี้ยังไม่มีสลิป (ล่าสุด 22/10/2569)").assertIsDisplayed()
    }

    @Test
    fun tappingHideButton_callsOnHideWithMatchingExpense() {
        var hiddenExpense: RecurringExpense? = null

        composeRule.setContent {
            SlipTrackerTheme {
                RecurringContent(
                    state = RecurringReport(active = listOf(rent, internet), hidden = emptyList()),
                    onBack = {},
                    onHide = { hiddenExpense = it },
                    onUnhide = {},
                )
            }
        }

        composeRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasContentDescription("เน็ตบ้าน Fiber ไม่ใช่รายจ่ายประจำ"))
        composeRule
            .onNodeWithContentDescription("เน็ตบ้าน Fiber ไม่ใช่รายจ่ายประจำ")
            .performClick()

        assertEquals(internet, hiddenExpense)
    }

    @Test
    fun tappingUnhideButton_callsOnUnhideWithHiddenExpense() {
        var unhiddenExpense: RecurringExpense? = null

        composeRule.setContent {
            SlipTrackerTheme {
                RecurringContent(
                    state = RecurringReport(active = listOf(rent), hidden = listOf(hiddenCafe)),
                    onBack = {},
                    onHide = {},
                    onUnhide = { unhiddenExpense = it },
                )
            }
        }

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("ซ่อนไว้ (1)"))
        composeRule.onNodeWithText("ซ่อนไว้ (1)").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("นำกลับมา"))
        composeRule.onNodeWithText("นำกลับมา").performClick()

        assertEquals(hiddenCafe, unhiddenExpense)
    }

    @Test
    fun emptyActiveState_displaysEmptyMessageAndFooter() {
        composeRule.setContent {
            SlipTrackerTheme {
                RecurringContent(
                    state = RecurringReport(active = emptyList(), hidden = emptyList()),
                    onBack = {},
                    onHide = {},
                    onUnhide = {},
                )
            }
        }

        composeRule.onNodeWithText("ยังไม่พบรายจ่ายประจำ").assertIsDisplayed()
        composeRule.onNodeWithText("ต้องมีสลิปของผู้รับเดิมอย่างน้อย 3 เดือน").assertIsDisplayed()
        composeRule
            .onNodeWithText(
                "แอปเดาจากสลิป 4–5 เดือนล่าสุด: จ่ายผู้รับเดิมอย่างน้อย 3 เดือน ยอดต่างกันไม่เกิน 10% ไม่มีการสร้างรายการให้ล่วงหน้า",
            )
            .assertIsDisplayed()
    }
}
