package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.RecurringExpense
import com.chayakorn.sliptracker.domain.RecurringReport
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import java.time.LocalDate

private const val RECURRING_FOOTER_TEXT =
    "แอปเดาจากสลิป 4–5 เดือนล่าสุด: จ่ายผู้รับเดิมอย่างน้อย 3 เดือน ยอดต่างกันไม่เกิน 10% ไม่มีการสร้างรายการให้ล่วงหน้า"

/** หน้ารายจ่ายประจำ (F9): แสดงรายจ่ายประจำที่ตรวจพบและรายการที่ผู้ใช้ซ่อนไว้ */
@Composable
fun RecurringScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecurringViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    RecurringContent(
        state = state,
        onBack = onBack,
        onHide = viewModel::hide,
        onUnhide = viewModel::unhide,
        modifier = modifier,
    )
}

/**
 * เนื้อหาของหน้ารายจ่ายประจำ (ส่วนวาดล้วน): แยกออกจาก ViewModel เพื่อทำ Compose UI test ได้โดยตรง
 */
@Composable
fun RecurringContent(
    state: RecurringReport?,
    onBack: () -> Unit,
    onHide: (RecurringExpense) -> Unit,
    onUnhide: (RecurringExpense) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        ScreenHeader(
            title = "รายจ่ายประจำ",
            onBack = onBack,
            modifier = Modifier.padding(top = 8.dp),
        )

        if (state == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.active.isEmpty()) {
                item(key = "recurring-empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("ยังไม่พบรายจ่ายประจำ", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "ต้องมีสลิปของผู้รับเดิมอย่างน้อย 3 เดือน",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item(key = "recurring-total") {
                    RecurringTotalCard(
                        totalSatang = state.monthlyTotalSatang,
                        count = state.active.size,
                    )
                }
                itemsIndexed(
                    items = state.active,
                    // ใช้ key + average + index เพื่อให้ไม่ซ้ำแม้ผู้รับเดียวกันจะมีหลายบิล
                    key = { index, item -> "active-${item.key}-${item.averageSatang}-$index" },
                ) { _, item ->
                    ActiveRecurringCard(
                        item = item,
                        onHide = { onHide(item) },
                    )
                }
            }

            if (state.hidden.isNotEmpty()) {
                item(key = "hidden-title") {
                    Text(
                        text = "ซ่อนไว้ (${state.hidden.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                itemsIndexed(
                    items = state.hidden,
                    key = { index, item -> "hidden-${item.key}-${item.averageSatang}-$index" },
                ) { _, item ->
                    HiddenRecurringRow(
                        item = item,
                        onUnhide = { onUnhide(item) },
                    )
                    HorizontalDivider()
                }
            }

            item(key = "recurring-footer") {
                Text(
                    text = RECURRING_FOOTER_TEXT,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun RecurringTotalCard(
    totalSatang: Long,
    count: Int,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("รวมต่อเดือนประมาณ", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "${AmountInput.formatForDisplay(totalSatang)} บาท",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text("$count รายการ", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ActiveRecurringCard(
    item: RecurringExpense,
    onHide: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${AmountInput.formatForDisplay(item.averageSatang)} บาท",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            val dayLabel = item.typicalDay?.let { "มักจ่ายราววันที่ $it" } ?: "วันจ่ายไม่แน่นอน"
            Text(
                text = "$dayLabel · พบ ${item.monthsPaid} เดือน",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val statusText = if (item.paidThisMonth) {
                "เดือนนี้มีสลิปแล้ว"
            } else {
                "เดือนนี้ยังไม่มีสลิป (ล่าสุด ${ThaiDateFormat.date(item.lastPaid)})"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.paidThisMonth) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )

            TextButton(
                onClick = onHide,
                modifier = Modifier
                    .align(Alignment.End)
                    // ใส่ชื่อรายการใน contentDescription เพื่อให้ TalkBack แยกปุ่มของแต่ละบิลได้
                    .semantics { contentDescription = "${item.name} ไม่ใช่รายจ่ายประจำ" },
            ) {
                Text("ไม่ใช่รายจ่ายประจำ")
            }
        }
    }
}

@Composable
private fun HiddenRecurringRow(
    item: RecurringExpense,
    onUnhide: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "${AmountInput.formatForDisplay(item.averageSatang)} บาท",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onUnhide,
            modifier = Modifier.semantics { contentDescription = "นำ ${item.name} กลับมา" },
        ) {
            Text("นำกลับมา")
        }
    }
}

@Preview(showBackground = true, heightDp = 760)
@Composable
private fun RecurringContentPreview() {
    SlipTrackerTheme {
        RecurringContent(
            state = RecurringReport(
                active = listOf(
                    RecurringExpense(
                        name = "หอพักสุขใจ",
                        key = "หอพักสุขใจ",
                        averageSatang = 550_000L,
                        typicalDay = 1,
                        monthsPaid = 4,
                        lastPaid = LocalDate.of(2026, 11, 1),
                        paidThisMonth = true,
                    ),
                    RecurringExpense(
                        name = "เน็ตบ้าน Fiber",
                        key = "เน็ตบ้านfiber",
                        averageSatang = 64_093L,
                        typicalDay = null,
                        monthsPaid = 3,
                        lastPaid = LocalDate.of(2026, 10, 22),
                        paidThisMonth = false,
                    ),
                ),
                hidden = listOf(
                    RecurringExpense(
                        name = "ร้านกาแฟปากซอย",
                        key = "ร้านกาแฟปากซอย",
                        averageSatang = 6_500L,
                        typicalDay = 15,
                        monthsPaid = 3,
                        lastPaid = LocalDate.of(2026, 11, 14),
                        paidThisMonth = true,
                    ),
                ),
            ),
            onBack = {},
            onHide = {},
            onUnhide = {},
        )
    }
}
