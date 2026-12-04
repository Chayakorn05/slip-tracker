package com.chayakorn.sliptracker.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.chayakorn.sliptracker.domain.YearMonthlyAverage
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.YearMonth

/**
 * Compose UI test สำหรับหน้าสรุปรายปี ([YearContent]) (F6)
 */
class YearContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleState(
        year: Int = 2026,
        monthlyAverage: YearMonthlyAverage? = YearMonthlyAverage(averageSatang = 50_000L, elapsedMonths = 11),
    ): YearUiState {
        val months = (1..12).map { monthNumber ->
            val (total, count) = when (monthNumber) {
                1 -> 100_000L to 4
                3 -> 250_000L to 6
                12 -> 200_000L to 5
                else -> 0L to 0
            }
            YearMonthSummary(YearMonth.of(year, monthNumber), total, count)
        }
        return YearUiState(
            year = year,
            months = months,
            monthlyAverage = monthlyAverage,
        )
    }

    @Test
    fun displaysYearHeaderTotalAverageAndNavigationButtons() {
        var prevClicked = false
        var nextClicked = false

        composeRule.setContent {
            SlipTrackerTheme {
                YearContent(
                    state = sampleState(),
                    onBack = {},
                    onPreviousYear = { prevClicked = true },
                    onNextYear = { nextClicked = true },
                    onMonthClick = {},
                )
            }
        }

        composeRule.onNodeWithText("สรุปรายปี").assertIsDisplayed()
        composeRule.onNodeWithText("ปี 2569").assertIsDisplayed()
        composeRule.onNodeWithText("5,500.00 บาท").assertIsDisplayed()
        composeRule.onNodeWithText("เฉลี่ยเดือนละ 500.00 บาท (11 เดือน)").assertIsDisplayed()
        composeRule.onNodeWithText("15 รายการ").assertIsDisplayed()

        composeRule.onNodeWithText("‹ ก่อนหน้า").performClick()
        composeRule.onNodeWithText("ถัดไป ›").performClick()

        assertTrue(prevClicked)
        assertTrue(nextClicked)
    }

    @Test
    fun tappingMonthRow_navigatesToClickedYearMonth() {
        var clickedMonth: YearMonth? = null

        composeRule.setContent {
            SlipTrackerTheme {
                YearContent(
                    state = sampleState(year = 2026),
                    onBack = {},
                    onPreviousYear = {},
                    onNextYear = {},
                    onMonthClick = { clickedMonth = it },
                )
            }
        }

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("มีนาคม"))
        composeRule.onNodeWithText("มีนาคม").performClick()
        assertEquals(YearMonth.of(2026, 3), clickedMonth)

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("ธันวาคม"))
        composeRule.onNodeWithText("ธันวาคม").performClick()
        assertEquals(YearMonth.of(2026, 12), clickedMonth)
    }

    @Test
    fun tappingMonthlyChartBar_navigatesToCorrespondingYearMonth() {
        var clickedMonth: YearMonth? = null

        composeRule.setContent {
            SlipTrackerTheme {
                YearContent(
                    state = sampleState(year = 2026),
                    onBack = {},
                    onPreviousYear = {},
                    onNextYear = {},
                    onMonthClick = { clickedMonth = it },
                )
            }
        }

        composeRule
            .onNodeWithContentDescription("กราฟยอดใช้จ่ายรายเดือน เดือนที่ใช้มากที่สุดคือ มี.ค. 2569 2,500.00 บาท")
            .assertIsDisplayed()
            .performTouchInput {
                // แตะช่องขวาสุดของกราฟ (เดือนธันวาคม = ช่องที่ 12)
                click(Offset(right * 0.97f, centerY))
            }

        assertEquals(YearMonth.of(2026, 12), clickedMonth)
    }
}
