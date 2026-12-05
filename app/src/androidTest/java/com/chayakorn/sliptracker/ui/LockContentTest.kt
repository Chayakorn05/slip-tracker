package com.chayakorn.sliptracker.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Compose UI test สำหรับหน้าล็อกแอป ([LockContent]) (F7)
 */
class LockContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysAppNameLockMessageAndUnlockButton() {
        composeRule.setContent {
            SlipTrackerTheme {
                LockContent(onUnlockClick = {})
            }
        }

        composeRule.onNodeWithText("Slip Tracker").assertIsDisplayed()
        composeRule.onNodeWithText("แอปล็อกอยู่").assertIsDisplayed()
        composeRule
            .onNodeWithText("ยืนยันตัวตนด้วยลายนิ้วมือหรือรหัสหน้าจอของเครื่องเพื่อดูข้อมูล")
            .assertIsDisplayed()
        composeRule.onNodeWithText("ปลดล็อก").assertIsDisplayed()
    }

    @Test
    fun clickingUnlockButton_invokesCallback() {
        var unlocked = false

        composeRule.setContent {
            SlipTrackerTheme {
                LockContent(onUnlockClick = { unlocked = true })
            }
        }

        composeRule.onNodeWithText("ปลดล็อก").performClick()

        assertTrue(unlocked)
    }
}
