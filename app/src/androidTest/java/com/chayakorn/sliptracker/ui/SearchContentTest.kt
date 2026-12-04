package com.chayakorn.sliptracker.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.TransactionFilter
import com.chayakorn.sliptracker.domain.TransactionQuery
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Compose UI test สำหรับหน้าค้นหา ([SearchContent]) (F2)
 *
 * ขับด้วยข้อมูลจำลองและ [TransactionFilter] โดยตรง ไม่ต้องต่อ ViewModel หรือ Room
 */
class SearchContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone: ZoneId = ZoneId.systemDefault()

    private fun millis(day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(2026, 11, day, hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    private fun sampleItems(): List<TransactionEntity> = listOf(
        TransactionEntity(
            id = 1,
            slipKey = "s1",
            txnTime = millis(27, 13, 20),
            amountSatang = 12_000L,
            category = "อาหาร",
            receiver = "นาย สมชาย ใจดี",
            note = "ข้าวกลางวัน",
        ),
        TransactionEntity(
            id = 2,
            slipKey = "s2",
            txnTime = millis(26, 9, 15),
            amountSatang = 6_500L,
            category = "อาหาร",
            receiver = "ร้านกาแฟตัวอย่าง",
            note = "อเมริกาโน่",
        ),
        TransactionEntity(
            id = 3,
            slipKey = "s3",
            txnTime = millis(25, 18, 0),
            amountSatang = 50_000L,
            category = OWN_TRANSFER,
            receiver = "สมชาย ใจดี",
            note = "โอนเก็บออม",
        ),
    )

    @Test
    fun typingTextFiltersResults_andUpdatesSummaryWithSeparateOwnTransfer() {
        val fakeItems = sampleItems()

        composeRule.setContent {
            SlipTrackerTheme {
                var text by remember { mutableStateOf("") }
                val filtered = TransactionFilter.apply(fakeItems, TransactionQuery(text = text), zone)
                SearchContent(
                    state = SearchUiState(
                        isLoading = false,
                        text = text,
                        results = filtered,
                        summary = TransactionFilter.summarize(filtered),
                    ),
                    onBack = {},
                    onTextChange = { text = it },
                    onCategoryToggle = {},
                    onFromDateChange = {},
                    onToDateChange = {},
                    onMinAmountChange = {},
                    onMaxAmountChange = {},
                    onClearFilters = { text = "" },
                    onTransactionClick = {},
                )
            }
        }

        composeRule
            .onNodeWithText("พบ 3 รายการ · รายจ่าย 185.00 บาท · โอนเข้าบัญชีตัวเอง 500.00 บาท")
            .assertIsDisplayed()

        composeRule.onNodeWithText("ค้นหาผู้รับหรือหมายเหตุ").performTextInput("สมชาย")

        composeRule
            .onNodeWithText("พบ 2 รายการ · รายจ่าย 120.00 บาท · โอนเข้าบัญชีตัวเอง 500.00 บาท")
            .assertIsDisplayed()
        composeRule.onNodeWithText("นาย สมชาย ใจดี · ข้าวกลางวัน").assertIsDisplayed()
        composeRule.onNodeWithText("ร้านกาแฟตัวอย่าง · อเมริกาโน่").assertDoesNotExist()
    }

    @Test
    fun showsEmptyState_whenNoTransactionMatches() {
        val fakeItems = sampleItems()

        composeRule.setContent {
            SlipTrackerTheme {
                var text by remember { mutableStateOf("") }
                val filtered = TransactionFilter.apply(fakeItems, TransactionQuery(text = text), zone)
                SearchContent(
                    state = SearchUiState(
                        isLoading = false,
                        text = text,
                        results = filtered,
                        summary = TransactionFilter.summarize(filtered),
                    ),
                    onBack = {},
                    onTextChange = { text = it },
                    onCategoryToggle = {},
                    onFromDateChange = {},
                    onToDateChange = {},
                    onMinAmountChange = {},
                    onMaxAmountChange = {},
                    onClearFilters = { text = "" },
                    onTransactionClick = {},
                )
            }
        }

        composeRule.onNodeWithText("ค้นหาผู้รับหรือหมายเหตุ").performTextInput("ไม่มีผู้รับชื่อนี้")

        composeRule.onNodeWithText("พบ 0 รายการ · รายจ่าย 0.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("ไม่พบรายการที่ตรงกับเงื่อนไข").assertIsDisplayed()
    }

    @Test
    fun categoryAndAmountFilters_andBuddhistDates_andRowClickWork() {
        val fakeItems = sampleItems()
        var clickedId: Long? = null

        composeRule.setContent {
            SlipTrackerTheme {
                var categories by remember { mutableStateOf(emptySet<String>()) }
                var minAmount by remember { mutableStateOf("") }
                val fromDate = LocalDate.of(2026, 11, 1)
                val toDate = LocalDate.of(2026, 11, 30)
                val query = TransactionQuery(
                    categories = categories,
                    from = fromDate,
                    to = toDate,
                    minSatang = AmountInput.parse(minAmount),
                )
                val filtered = TransactionFilter.apply(fakeItems, query, zone)
                SearchContent(
                    state = SearchUiState(
                        isLoading = false,
                        selectedCategories = categories,
                        fromDate = fromDate,
                        toDate = toDate,
                        minAmountText = minAmount,
                        results = filtered,
                        summary = TransactionFilter.summarize(filtered),
                    ),
                    onBack = {},
                    onTextChange = {},
                    onCategoryToggle = { cat ->
                        categories = if (cat in categories) categories - cat else categories + cat
                    },
                    onFromDateChange = {},
                    onToDateChange = {},
                    onMinAmountChange = { minAmount = it },
                    onMaxAmountChange = {},
                    onClearFilters = {
                        categories = emptySet()
                        minAmount = ""
                    },
                    onTransactionClick = { clickedId = it },
                )
            }
        }

        // วันที่ช่วงเดือนแสดงเป็น พ.ศ.
        composeRule.onNodeWithText("01/11/2569").assertIsDisplayed()
        composeRule.onNodeWithText("30/11/2569").assertIsDisplayed()

        // เลือกหมวด "อาหาร" → ตัดโอนเข้าบัญชีตัวเองออก
        composeRule.onAllNodesWithText("อาหาร").onFirst().performClick()
        composeRule.onNodeWithText("พบ 2 รายการ · รายจ่าย 185.00 บาท").assertIsDisplayed()

        // กรอกยอดขั้นต่ำ 100 บาท → เหลือเฉพาะรายการ 120.00 บาท และแตะเปิดหน้าแก้ไขได้
        composeRule.onNodeWithText("ยอดขั้นต่ำ (บาท)").performTextInput("100")
        composeRule.onNodeWithText("พบ 1 รายการ · รายจ่าย 120.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("นาย สมชาย ใจดี · ข้าวกลางวัน").performClick()

        assertEquals(1L, clickedId)
    }
}
