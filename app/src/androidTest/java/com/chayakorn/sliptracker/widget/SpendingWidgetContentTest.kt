package com.chayakorn.sliptracker.widget

import androidx.compose.ui.unit.DpSize
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.platform.app.InstrumentationRegistry
import com.chayakorn.sliptracker.domain.BudgetStatus
import org.junit.Test

/** หน้าตาของ widget (F8) ในแต่ละสถานะและขนาด */
class SpendingWidgetContentTest {

    private val withBudget = WidgetState.Visible(todaySatang = 25_000L, budget = BudgetStatus(85_000L, 100_000L))

    private fun check(
        state: WidgetState,
        size: DpSize,
        shown: List<String>,
        notShown: List<String> = emptyList(),
    ) = runGlanceAppWidgetUnitTest {
        setContext(InstrumentationRegistry.getInstrumentation().targetContext)
        setAppWidgetSize(size)
        provideComposable { SpendingWidgetContent(state) }
        shown.forEach { onNode(hasText(it)).assertExists() }
        notShown.forEach { onNode(hasText(it)).assertDoesNotExist() }
    }

    @Test
    fun regular_showsTodayAndBudget() =
        check(withBudget, SpendingWidget.REGULAR, shown = listOf("250.00", "งบเดือนนี้ 85%", "ใกล้หมด เหลือ 150.00"))

    @Test
    fun compact_showsOnlyToday() =
        check(withBudget, SpendingWidget.COMPACT, shown = listOf("250.00"), notShown = listOf("งบเดือนนี้"))

    @Test
    fun noBudget_hidesBudgetSection() = check(
        WidgetState.Visible(todaySatang = 0L, budget = null),
        SpendingWidget.REGULAR,
        shown = listOf("0.00"),
        notShown = listOf("งบเดือนนี้"),
    )

    @Test
    fun locked_hidesEveryAmount() = check(
        WidgetState.Hidden,
        SpendingWidget.REGULAR,
        shown = listOf(HIDDEN_AMOUNT, "แตะเพื่อเปิดแอป"),
        notShown = listOf(".00", "งบเดือนนี้"),
    )
}
