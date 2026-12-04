package com.chayakorn.sliptracker.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Compose UI test สำหรับหน้าจัดการหมวด ([CategoryContent]) (F4)
 */
class CategoryContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun systemCategoryShowsSystemLabelAndNoRenameOrDeleteButtons_andUncategorizedHasNoMoveButtons() {
        val items = listOf(
            CategoryItemUi("อาหาร", isSystem = false, transactionCount = 5),
            CategoryItemUi(OWN_TRANSFER, isSystem = true, transactionCount = 2),
            CategoryItemUi(UNCATEGORIZED, isSystem = true, transactionCount = 1),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                CategoryContent(
                    state = CategoryUiState(isLoading = false, items = items),
                    onBack = {},
                    onAddCategory = {},
                    onRenameCategory = { _, _ -> },
                    onDeleteCategory = { _, _ -> },
                    onMoveUp = {},
                    onMoveDown = {},
                )
            }
        }

        composeRule.onAllNodesWithText("หมวดระบบ").assertCountEquals(2)
        composeRule.onNodeWithText("5 รายการ").assertIsDisplayed()
        composeRule.onAllNodesWithText("ลบ").assertCountEquals(1)
        composeRule.onAllNodesWithText("แก้ชื่อ").assertCountEquals(1)

        composeRule.onNodeWithContentDescription("ลบหมวด $OWN_TRANSFER").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("แก้ชื่อหมวด $OWN_TRANSFER").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("ลบหมวด $UNCATEGORIZED").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("แก้ชื่อหมวด $UNCATEGORIZED").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("ย้าย $UNCATEGORIZED ขึ้น").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("ย้าย $UNCATEGORIZED ลง").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("ย้าย อาหาร ขึ้น").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("ย้าย $OWN_TRANSFER ลง").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun tappingDeleteOnCategoryWithRows_opensMoveDialogWithUncategorizedDefault() {
        var deletedPair: Pair<String, String>? = null
        val items = listOf(
            CategoryItemUi("อาหาร", isSystem = false, transactionCount = 2),
            CategoryItemUi("กาแฟ", isSystem = false, transactionCount = 3),
            CategoryItemUi(UNCATEGORIZED, isSystem = true, transactionCount = 0),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                CategoryContent(
                    state = CategoryUiState(isLoading = false, items = items),
                    onBack = {},
                    onAddCategory = {},
                    onRenameCategory = { _, _ -> },
                    onDeleteCategory = { name, moveTo -> deletedPair = name to moveTo },
                    onMoveUp = {},
                    onMoveDown = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("ลบหมวด กาแฟ").performClick()

        composeRule.onNodeWithText("มี 3 รายการในหมวดนี้ จะย้ายไปหมวดไหน?").assertIsDisplayed()
        composeRule.onNodeWithText("รายการทั้งหมดจะถูกย้ายไปยังหมวดที่เลือก (ไม่ได้ถูกลบ)").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("ย้ายไปหมวด $UNCATEGORIZED").assertIsSelected()

        composeRule.onNodeWithContentDescription("ย้ายไปหมวด อาหาร").performClick()
        composeRule.onNodeWithText("ย้ายและลบ").performClick()

        assertEquals("กาแฟ" to "อาหาร", deletedPair)
    }

    @Test
    fun tappingDeleteOnEmptyCategory_opensSimpleConfirmDialog() {
        var deletedPair: Pair<String, String>? = null
        val items = listOf(
            CategoryItemUi("กาแฟ", isSystem = false, transactionCount = 0),
            CategoryItemUi(UNCATEGORIZED, isSystem = true, transactionCount = 0),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                CategoryContent(
                    state = CategoryUiState(isLoading = false, items = items),
                    onBack = {},
                    onAddCategory = {},
                    onRenameCategory = { _, _ -> },
                    onDeleteCategory = { name, moveTo -> deletedPair = name to moveTo },
                    onMoveUp = {},
                    onMoveDown = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("ลบหมวด กาแฟ").performClick()

        composeRule.onNodeWithText("หมวดนี้ยังไม่มีรายการ สามารถลบได้ทันที").assertIsDisplayed()
        composeRule.onNodeWithText("จะย้ายไปหมวดไหน?", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("ย้ายและลบ").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("ยืนยันลบหมวด กาแฟ").performClick()
        assertEquals("กาแฟ" to UNCATEGORIZED, deletedPair)
    }

    @Test
    fun addDialog_disablesSaveForEmptyOrDuplicateName_andEnablesForValidName() {
        var addedName: String? = null
        val items = listOf(
            CategoryItemUi("อาหาร", isSystem = false, transactionCount = 1),
            CategoryItemUi(UNCATEGORIZED, isSystem = true, transactionCount = 0),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                CategoryContent(
                    state = CategoryUiState(isLoading = false, items = items),
                    onBack = {},
                    onAddCategory = { addedName = it },
                    onRenameCategory = { _, _ -> },
                    onDeleteCategory = { _, _ -> },
                    onMoveUp = {},
                    onMoveDown = {},
                )
            }
        }

        composeRule.onNodeWithText("เพิ่มหมวด").performClick()
        composeRule.onNodeWithText("บันทึก").assertIsNotEnabled()

        val input = composeRule.onNode(hasSetTextAction())
        input.performTextInput("   ")
        composeRule.onNodeWithText("กรุณากรอกชื่อหมวด").assertIsDisplayed()
        composeRule.onNodeWithText("บันทึก").assertIsNotEnabled()

        input.performTextClearance()
        input.performTextInput("อาหาร")
        composeRule.onNodeWithText("มีหมวด \"อาหาร\" อยู่แล้ว").assertIsDisplayed()
        composeRule.onNodeWithText("บันทึก").assertIsNotEnabled()

        input.performTextClearance()
        input.performTextInput("ของขวัญ")
        composeRule.onNodeWithText("บันทึก").assertIsEnabled().performClick()

        assertEquals("ของขวัญ", addedName)
    }

    @Test
    fun renameDialog_validatesAndCallsOnRenameCategory() {
        var renamed: Pair<String, String>? = null
        val items = listOf(
            CategoryItemUi("อาหาร", isSystem = false, transactionCount = 1),
            CategoryItemUi("เดินทาง", isSystem = false, transactionCount = 2),
            CategoryItemUi(UNCATEGORIZED, isSystem = true, transactionCount = 0),
        )

        composeRule.setContent {
            SlipTrackerTheme {
                CategoryContent(
                    state = CategoryUiState(isLoading = false, items = items),
                    onBack = {},
                    onAddCategory = {},
                    onRenameCategory = { old, new -> renamed = old to new },
                    onDeleteCategory = { _, _ -> },
                    onMoveUp = {},
                    onMoveDown = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("แก้ชื่อหมวด อาหาร").performClick()
        composeRule.onNodeWithText("บันทึก").assertIsEnabled()

        val input = composeRule.onNode(hasSetTextAction())
        input.performTextClearance()
        input.performTextInput("เดินทาง")
        composeRule.onNodeWithText("มีหมวด \"เดินทาง\" อยู่แล้ว").assertIsDisplayed()
        composeRule.onNodeWithText("บันทึก").assertIsNotEnabled()

        input.performTextClearance()
        input.performTextInput("ของกิน")
        composeRule.onNodeWithText("บันทึก").assertIsEnabled().performClick()

        assertEquals("อาหาร" to "ของกิน", renamed)
    }
}
