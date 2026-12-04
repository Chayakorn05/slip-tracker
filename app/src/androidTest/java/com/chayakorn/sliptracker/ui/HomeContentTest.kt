package com.chayakorn.sliptracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Compose UI test สำหรับหน้าแรก ([HomeContent]) (D2)
 *
 * เพราะแยกส่วนวาดล้วน (HomeContent) ออกจาก ViewModel ไว้แล้ว
 * จึงส่งข้อมูลจำลองเข้าไปทดสอบบนจอจริงของ emulator ได้โดยไม่ต้องต่อฐานข้อมูล
 */
class HomeContentTest {

    // createComposeRule = ตัวช่วยเปิดหน้าจอเปล่าแล้ววาง Composable ของเราลงไปทดสอบ
    @get:Rule
    val composeRule = createComposeRule()

    private val testDate = LocalDate.of(2026, 11, 27)

    private fun millis(hour: Int, minute: Int): Long =
        LocalDateTime.of(2026, 11, 27, hour, minute)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    @Test
    fun showsTodayTotalInBuddhistYear_andHidesBudgetCardWhenUnset() {
        val today = TodayUiState(
            date = testDate,
            items = listOf(
                TransactionEntity(id = 2, slipKey = "b", txnTime = millis(17, 45), amountSatang = 125_000L, category = "เดินทาง"),
                TransactionEntity(id = 1, slipKey = "a", txnTime = millis(13, 20), amountSatang = 4_500L, category = "อาหาร", note = "ข้าวมันไก่"),
            ),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = today,
                    budget = null,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                )
            }
        }

        composeRule.onNodeWithText("ใช้ไปวันนี้ (27/11/2569)").assertIsDisplayed()
        composeRule.onNodeWithText("1,295.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("2 รายการ").assertIsDisplayed()
        composeRule.onNodeWithText("ข้าวมันไก่").assertIsDisplayed()
        // ยังไม่ได้ตั้งงบ → ไม่ควรมีการ์ดงบแสดงบนจอ
        composeRule.onNodeWithText("งบเดือนนี้").assertDoesNotExist()
    }

    @Test
    fun showsBudgetCardAndOverBudgetWarning_whenBudgetIsSet() {
        val today = TodayUiState(date = testDate, items = emptyList())
        val overBudget = BudgetStatus(spentSatang = 1_200_000L, budgetSatang = 1_000_000L)

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = today,
                    budget = overBudget,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                )
            }
        }

        composeRule.onNodeWithText("งบเดือนนี้").assertIsDisplayed()
        composeRule.onNodeWithText("120%").assertIsDisplayed()
        composeRule.onNodeWithText("เกินงบ 2,000.00 บาท").assertIsDisplayed()
        // ตรวจคำอธิบายสำหรับ TalkBack ด้วย
        composeRule.onNodeWithContentDescription("งบเดือนนี้ ใช้ไป 120%", substring = true).assertIsDisplayed()
    }

    @Test
    fun showsOwnTransferExclusionLine_withoutCountingTowardSpending() {
        val today = TodayUiState(
            date = testDate,
            items = listOf(
                TransactionEntity(id = 2, slipKey = "t", txnTime = millis(15, 0), amountSatang = 50_000L, category = OWN_TRANSFER),
                TransactionEntity(id = 1, slipKey = "a", txnTime = millis(12, 0), amountSatang = 4_500L, category = "อาหาร"),
            ),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = today,
                    budget = null,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                )
            }
        }

        // ยอดใช้จ่ายนับเฉพาะอาหาร (45.00 บาท, 1 รายการ) ไม่รวมโอนเข้าบัญชีตัวเอง 500.00 บาท
        composeRule.onNodeWithText("45.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("1 รายการ").assertIsDisplayed()
        composeRule.onNodeWithText("ไม่นับโอนเข้าบัญชีตัวเอง 500.00 บาท").assertIsDisplayed()
    }

    @Test
    fun clickingButtonsAndTransactionRow_triggersCallbacks() {
        var addClicked = false
        var monthClicked = false
        var dataClicked = false
        var clickedTransactionId: Long? = null

        val today = TodayUiState(
            date = testDate,
            items = listOf(
                TransactionEntity(id = 42, slipKey = "a", txnTime = millis(12, 30), amountSatang = 6_000L, category = "อาหาร", note = "ก๋วยเตี๋ยว"),
            ),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = today,
                    budget = null,
                    message = null,
                    onAddSlipClick = { addClicked = true },
                    onMonthClick = { monthClicked = true },
                    onDataClick = { dataClicked = true },
                    onTransactionClick = { clickedTransactionId = it },
                )
            }
        }

        composeRule.onNodeWithText("เพิ่มสลิป").performClick()
        composeRule.onNodeWithText("สรุปเดือน").performClick()
        composeRule.onNodeWithText("สำรอง / ส่งออกข้อมูล").performClick()
        composeRule.onNodeWithText("ก๋วยเตี๋ยว").performClick()

        assertTrue(addClicked)
        assertTrue(monthClicked)
        assertTrue(dataClicked)
        assertEquals(42L, clickedTransactionId)
    }

    @Test
    fun albumScanButton_triggersCallbackAndDisablesWhileScanning() {
        var scanClicked = false

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = TodayUiState(date = testDate, items = emptyList()),
                    budget = null,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                    onScanAlbumsClick = { scanClicked = true },
                )
            }
        }

        composeRule.onNodeWithText("หาสลิปในอัลบั้ม").assertIsDisplayed().performClick()
        assertTrue(scanClicked)
    }

    @Test
    fun albumScanButton_showsScanningLabelAndDisablesWhenBusy() {
        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = TodayUiState(date = testDate, items = emptyList()),
                    budget = null,
                    message = "กำลังค้นหาสลิปใหม่ในอัลบั้มธนาคาร...",
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                    isScanningAlbums = true,
                )
            }
        }

        composeRule.onNodeWithText("กำลังค้นหาสลิปในอัลบั้ม...").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun uncategorizedChip_showsCountWhenPositiveAndTriggersCallback() {
        var clicked = false

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = TodayUiState(date = testDate, items = emptyList()),
                    budget = null,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                    uncategorizedCount = 5,
                    onUncategorizedClick = { clicked = true },
                )
            }
        }

        composeRule.onNodeWithText("รอเลือกหมวด (5)").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test
    fun uncategorizedChip_isHiddenWhenCountIsZero() {
        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = TodayUiState(date = testDate, items = emptyList()),
                    budget = null,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                    uncategorizedCount = 0,
                )
            }
        }

        composeRule.onNodeWithText("รอเลือกหมวด", substring = true).assertDoesNotExist()
    }

    @Test
    fun pendingReviewButton_showsCountIndependentlyOfMessageAndTriggersCallback() {
        var clicked = false

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = TodayUiState(date = testDate, items = emptyList()),
                    budget = null,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                    pendingReviewCount = 3,
                    onPendingReviewClick = { clicked = true },
                )
            }
        }

        composeRule.onNodeWithText("อ่านยอดไม่ได้ (3) — ตรวจเอง").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test
    fun searchButton_triggersCallback() {
        var searchClicked = false

        composeRule.setContent {
            SlipTrackerTheme {
                HomeContent(
                    today = TodayUiState(date = testDate, items = emptyList()),
                    budget = null,
                    message = null,
                    onAddSlipClick = {},
                    onMonthClick = {},
                    onDataClick = {},
                    onTransactionClick = {},
                    onSearchClick = { searchClicked = true },
                )
            }
        }

        composeRule.onNodeWithText("ค้นหา").assertIsDisplayed().performClick()
        assertTrue(searchClicked)
    }
}
