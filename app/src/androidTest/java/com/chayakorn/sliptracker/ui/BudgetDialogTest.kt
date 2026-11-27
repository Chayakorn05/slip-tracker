package com.chayakorn.sliptracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Compose UI test สำหรับกล่องตั้งงบประมาณรายเดือน ([BudgetDialog]) (D2) */
class BudgetDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun invalidInputDisablesSaveAndShowsError() {
        composeRule.setContent {
            SlipTrackerTheme {
                BudgetDialog(currentSatang = null, onSave = {}, onDismiss = {})
            }
        }

        // ยังไม่กรอก → ปุ่มบันทึกกดไม่ได้ และไม่มีปุ่มลบงบ
        composeRule.onNodeWithText("บันทึก").assertIsNotEnabled()
        composeRule.onNodeWithText("ลบงบ").assertDoesNotExist()

        // กรอกตัวเลขผิด (0 หรือตัวอักษร) → ขึ้นข้อความเตือนและปุ่มบันทึกยังกดไม่ได้
        val input = composeRule.onNode(hasSetTextAction())
        input.performTextInput("0")
        composeRule.onNodeWithText("ใส่ตัวเลขมากกว่า 0 ทศนิยมไม่เกิน 2 ตำแหน่ง").assertIsDisplayed()
        composeRule.onNodeWithText("บันทึก").assertIsNotEnabled()

        input.performTextClearance()
        input.performTextInput("abc")
        composeRule.onNodeWithText("ใส่ตัวเลขมากกว่า 0 ทศนิยมไม่เกิน 2 ตำแหน่ง").assertIsDisplayed()
        composeRule.onNodeWithText("บันทึก").assertIsNotEnabled()
    }

    @Test
    fun validInputEnablesSaveAndReturnsSatang() {
        var savedSatang: Long? = -1L

        composeRule.setContent {
            SlipTrackerTheme {
                BudgetDialog(
                    currentSatang = null,
                    onSave = { savedSatang = it },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("7500.50")
        composeRule.onNodeWithText("บันทึก").assertIsEnabled().performClick()

        assertEquals(750_050L, savedSatang)
    }

    @Test
    fun existingBudgetPrefillsFieldAndAllowsDelete() {
        var deleteCalled = false
        var savedValue: Long? = 123L

        composeRule.setContent {
            SlipTrackerTheme {
                BudgetDialog(
                    currentSatang = 1_000_000L,
                    onSave = {
                        deleteCalled = true
                        savedValue = it
                    },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("10000.00").assertIsDisplayed()
        composeRule.onNodeWithText("ลบงบ").assertIsDisplayed().performClick()

        assertTrue(deleteCalled)
        assertEquals(null, savedValue)
    }
}
