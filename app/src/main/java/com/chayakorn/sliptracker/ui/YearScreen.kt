package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.domain.YearMonthlyAverage
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import java.time.YearMonth

/** หน้าสรุปรายปี (F6): ยอดรวมทั้งปี, ค่าเฉลี่ยรายเดือน, กราฟแท่ง 12 เดือน, และรายการรายเดือน */
@Composable
fun YearScreen(
    onBack: () -> Unit,
    onMonthClick: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: YearViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    YearContent(
        state = state,
        onBack = onBack,
        onPreviousYear = viewModel::previousYear,
        onNextYear = viewModel::nextYear,
        onMonthClick = onMonthClick,
        modifier = modifier,
    )
}

/**
 * เนื้อหาของหน้าสรุปรายปี (ส่วนวาดล้วน): แยกออกจาก ViewModel เพื่อทำ Compose UI test ได้โดยตรง
 */
@Composable
fun YearContent(
    state: YearUiState?,
    onBack: () -> Unit,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    onMonthClick: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        ScreenHeader(
            title = "สรุปรายปี",
            onBack = onBack,
            modifier = Modifier.padding(top = 8.dp),
        )

        if (state == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        // ----- เลือกปี (สไตล์เดียวกับแถวสลับเดือนใน MonthScreen) -----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onPreviousYear) { Text("‹ ก่อนหน้า") }
            Text(
                text = ThaiDateFormat.yearBuddhist(state.year),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onNextYear) { Text("ถัดไป ›") }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "year-total") {
                YearTotalCard(
                    totalSatang = state.totalSatang,
                    count = state.totalCount,
                    monthlyAverage = state.monthlyAverage,
                )
            }

            item(key = "chart-title") {
                Text(
                    "ใช้จ่ายรายเดือน",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
            }
            item(key = "chart") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    MonthlySpendingChart(
                        series = state.monthlySeries,
                        year = state.year,
                        onMonthClick = onMonthClick,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            item(key = "months-title") {
                Text(
                    "รายเดือน",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
            }
            items(state.months, key = { it.yearMonth.monthValue }) { entry ->
                YearMonthRow(entry = entry, onClick = { onMonthClick(entry.yearMonth) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun YearTotalCard(
    totalSatang: Long,
    count: Int,
    monthlyAverage: YearMonthlyAverage?,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("ใช้ไปทั้งปี", style = MaterialTheme.typography.titleSmall)
            Text(
                "${AmountInput.formatForDisplay(totalSatang)} บาท",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            if (monthlyAverage != null) {
                Text(
                    "เฉลี่ยเดือนละ ${AmountInput.formatForDisplay(monthlyAverage.averageSatang)} บาท (${monthlyAverage.elapsedMonths} เดือน)",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text("$count รายการ", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun YearMonthRow(
    entry: YearMonthSummary,
    onClick: () -> Unit,
) {
    val hasSpending = entry.totalSatang > 0L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = ThaiDateFormat.monthName(entry.yearMonth.monthValue),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = "${entry.count} รายการ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = AmountInput.formatForDisplay(entry.totalSatang),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (hasSpending) FontWeight.SemiBold else FontWeight.Normal,
            color = if (hasSpending) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
    }
}

@Preview(showBackground = true, heightDp = 760)
@Composable
private fun YearContentPreview() {
    val months = (1..12).map { m ->
        val total = when (m) {
            10 -> 850_000L
            11 -> 910_250L
            else -> m * 50_000L
        }
        YearMonthSummary(YearMonth.of(2026, m), total, count = m + 2)
    }
    SlipTrackerTheme {
        YearContent(
            state = YearUiState(
                year = 2026,
                months = months,
                monthlyAverage = YearMonthlyAverage(averageSatang = 520_000L, elapsedMonths = 11),
            ),
            onBack = {},
            onPreviousYear = {},
            onNextYear = {},
            onMonthClick = {},
        )
    }
}
