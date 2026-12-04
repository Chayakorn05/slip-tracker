package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.chayakorn.sliptracker.domain.CategorySource
import com.chayakorn.sliptracker.domain.TimeSource
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

/** Compose UI test สำหรับฟอร์มกรอกรายการ ([TransactionFormFields]) (D2) */
class TransactionFormTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleDateTime = LocalDateTime.of(2026, 11, 27, 19, 43)

    @Test
    fun displaysBuddhistYearDateAndTimeButtons_andTimeSource() {
        composeRule.setContent {
            SlipTrackerTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TransactionFormFields(
                        amountText = "50.00",
                        amountHint = "เดาจากรูป ตรวจสอบให้ถูกต้อง",
                        dateTime = sampleDateTime,
                        timeSource = TimeSource.SLIP_TEXT_MONTH_GUESSED,
                        category = null,
                        note = "",
                        onAmountChange = {},
                        onDateChange = {},
                        onTimeChange = { _, _ -> },
                        onCategoryClick = {},
                        onNoteChange = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("27/11/2569").assertIsDisplayed()
        composeRule.onNodeWithText("19:43").assertIsDisplayed()
        composeRule.onNodeWithText("ที่มา: วันเวลาบนสลิป (เดาเดือน)").assertIsDisplayed()
    }

    @Test
    fun selectingAndUnselectingCategoryChip_updatesSelectedState() {
        composeRule.setContent {
            SlipTrackerTheme {
                // จำลอง state การเลือกหมวดเหมือน ViewModel จริง (กดซ้ำ = ยกเลิกการเลือก)
                var category by remember { mutableStateOf<String?>(null) }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TransactionFormFields(
                        amountText = "50.00",
                        amountHint = "เดาจากรูป ตรวจสอบให้ถูกต้อง",
                        dateTime = sampleDateTime,
                        timeSource = null,
                        category = category,
                        note = "",
                        onAmountChange = {},
                        onDateChange = {},
                        onTimeChange = { _, _ -> },
                        onCategoryClick = { clicked -> category = if (category == clicked) null else clicked },
                        onNoteChange = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("อาหาร").assertIsNotSelected().performClick()
        composeRule.onNodeWithText("อาหาร").assertIsSelected()

        // เปลี่ยนไปเลือกหมวดอื่น → หมวดเดิมต้องไม่ถูกเลือกแล้ว
        composeRule.onNodeWithText("เดินทาง").performClick()
        composeRule.onNodeWithText("เดินทาง").assertIsSelected()
        composeRule.onNodeWithText("อาหาร").assertIsNotSelected()

        // กดซ้ำหมวดเดิม → ยกเลิกการเลือก
        composeRule.onNodeWithText("เดินทาง").performClick()
        composeRule.onNodeWithText("เดินทาง").assertIsNotSelected()
    }

    @Test
    fun invalidAmountShowsError_andValidAmountShowsHint() {
        composeRule.setContent {
            SlipTrackerTheme {
                var amount by remember { mutableStateOf("") }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TransactionFormFields(
                        amountText = amount,
                        amountHint = "เดาจากรูป ตรวจสอบให้ถูกต้อง",
                        dateTime = sampleDateTime,
                        timeSource = null,
                        category = null,
                        note = "",
                        onAmountChange = { amount = it },
                        onDateChange = {},
                        onTimeChange = { _, _ -> },
                        onCategoryClick = {},
                        onNoteChange = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("กรุณากรอกยอดเงิน").assertIsDisplayed()

        val amountField = composeRule.onNodeWithText("ยอดเงิน (บาท)")
        amountField.performTextInput("12.345")
        composeRule.onNodeWithText("ตัวเลขไม่ถูกต้อง (มากกว่า 0 และทศนิยมไม่เกิน 2 ตำแหน่ง)").assertIsDisplayed()

        amountField.performTextClearance()
        amountField.performTextInput("50.00")
        composeRule.onNodeWithText("เดาจากรูป ตรวจสอบให้ถูกต้อง").assertIsDisplayed()
    }

    @Test
    fun displaysAndEditsReceiverField() {
        composeRule.setContent {
            SlipTrackerTheme {
                var receiver by remember { mutableStateOf("ร้านข้าวมันไก่ ป้าแดง") }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TransactionFormFields(
                        amountText = "50.00",
                        amountHint = "เดาจากรูป ตรวจสอบให้ถูกต้อง",
                        dateTime = sampleDateTime,
                        timeSource = null,
                        category = null,
                        note = "",
                        onAmountChange = {},
                        onDateChange = {},
                        onTimeChange = { _, _ -> },
                        onCategoryClick = {},
                        onNoteChange = {},
                        receiver = receiver,
                        onReceiverChange = { receiver = it },
                    )
                }
            }
        }

        composeRule.onNodeWithText("ร้านข้าวมันไก่ ป้าแดง").assertIsDisplayed()
        composeRule.onNodeWithText("ผู้รับ / ร้านค้า (ไม่บังคับ)").performTextClearance()
        composeRule.onNodeWithText("ผู้รับ / ร้านค้า (ไม่บังคับ)").performTextInput("ร้านกาแฟ")
        composeRule.onNodeWithText("ร้านกาแฟ").assertIsDisplayed()
    }

    @Test
    fun displaysCategorySourceWhenAutoSelected() {
        composeRule.setContent {
            SlipTrackerTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TransactionFormFields(
                        amountText = "50.00",
                        amountHint = "เดาจากรูป ตรวจสอบให้ถูกต้อง",
                        dateTime = sampleDateTime,
                        timeSource = null,
                        category = "อาหาร",
                        note = "",
                        onAmountChange = {},
                        onDateChange = {},
                        onTimeChange = { _, _ -> },
                        onCategoryClick = {},
                        onNoteChange = {},
                        receiver = "ร้านข้าวมันไก่ ป้าแดง",
                        categorySource = CategorySource.PREVIOUS_SLIP,
                    )
                }
            }
        }

        composeRule.onNodeWithText("อาหาร").assertIsSelected()
        composeRule.onNodeWithText("ที่มา: เลือกให้จากครั้งก่อน").assertIsDisplayed()
    }

    @Test
    fun displaysCustomCategoriesWithoutUncategorized_andShowsOrphanCategorySelected() {
        composeRule.setContent {
            SlipTrackerTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TransactionFormFields(
                        amountText = "50.00",
                        amountHint = "เดาจากรูป ตรวจสอบให้ถูกต้อง",
                        dateTime = sampleDateTime,
                        timeSource = null,
                        category = "หมวดเดิมที่ลบแล้ว",
                        note = "",
                        onAmountChange = {},
                        onDateChange = {},
                        onTimeChange = { _, _ -> },
                        onCategoryClick = {},
                        onNoteChange = {},
                        categories = listOf("อาหาร", "กาแฟ", UNCATEGORIZED),
                    )
                }
            }
        }

        composeRule.onNodeWithText("กาแฟ").assertIsDisplayed()
        composeRule.onNodeWithText(UNCATEGORIZED).assertDoesNotExist()
        composeRule.onNodeWithText("หมวดเดิมที่ลบแล้ว").assertIsDisplayed().assertIsSelected()
    }
}
