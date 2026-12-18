package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chayakorn.sliptracker.data.CategoryTotal
import com.chayakorn.sliptracker.data.DailyTotal
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.ChartMath
import com.chayakorn.sliptracker.domain.DailyAverage
import com.chayakorn.sliptracker.domain.ReceiverTotal
import com.chayakorn.sliptracker.domain.RecurringReport
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE dd/MM", Locale.forLanguageTag("th"))

/** หน้าสรุปเดือน: ยอดรวม, แยกตามหมวด, แยกรายวัน (กดรายการเพื่อแก้ไขได้) */
@Composable
fun MonthScreen(
    onBack: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onSearchClick: (YearMonth) -> Unit = {},
    onYearClick: (Int) -> Unit = {},
    onRecurringClick: () -> Unit = {},
    viewModel: MonthViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // วันที่เลือกในกราฟ (C2): เปลี่ยนเดือนแล้วล้างการเลือก (key = เดือน) และรอดตอนหมุนจอ (rememberSaveable)
    var selectedDay by rememberSaveable(state?.month) { mutableStateOf<Int?>(null) }
    var showBudgetDialog by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        val current = state
        ScreenHeader(
            title = "สรุปเดือน",
            onBack = onBack,
            modifier = Modifier.padding(top = 8.dp),
            actions = {
                current?.month?.let { month ->
                    TextButton(onClick = { onYearClick(month.year) }) {
                        Text("ดูรายปี")
                    }
                    TextButton(onClick = { onSearchClick(month) }) {
                        Text("ค้นหา")
                    }
                }
            },
        )

        if (current == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        // ----- เลือกเดือน -----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = viewModel::previousMonth) { Text("‹ ก่อนหน้า") }
            Text(
                ThaiDateFormat.monthYear(current.month),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            TextButton(onClick = viewModel::nextMonth) { Text("ถัดไป ›") }
        }

        // ทั้งหน้าเป็น LazyColumn เดียว (item = แถวเดี่ยว, items = หลายแถวจาก list)
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                MonthTotalCard(
                    totalSatang = current.totalSatang,
                    count = current.count,
                    dailyAverage = current.dailyAverage,
                )
            }
            current.comparison?.let { comparison ->
                item(key = "comparison") { ComparisonCard(comparison) }
            }
            item { BudgetSection(current, onEditClick = { showBudgetDialog = true }) }
            current.recurring?.let { recurring ->
                item(key = "recurring") {
                    RecurringSummaryCard(report = recurring, onClick = onRecurringClick)
                }
            }

            val categoryBudgetStatuses = current.categoryBudgetStatuses
            if (categoryBudgetStatuses.isNotEmpty()) {
                item(key = "cat-budget-title") { SectionTitle("งบรายหมวด") }
                items(categoryBudgetStatuses, key = { "cat-budget-${it.category}" }) { entry ->
                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        BudgetProgress(
                            status = entry.status,
                            title = entry.category,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            if (current.items.isEmpty()) {
                item {
                    Text(
                        "เดือนนี้ยังไม่มีรายการ",
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@LazyColumn
            }

            item { SectionTitle("ใช้จ่ายรายวัน") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    DailySpendingChart(
                        series = current.dailySeries,
                        month = current.month,
                        selectedDay = selectedDay,
                        onSelectDay = { selectedDay = it },
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            item { SectionTitle("แยกตามหมวด") }
            items(current.spendingCategories, key = { "cat-${it.category}" }) { CategoryRow(it, current.totalSatang) }
            current.ownTransfer?.let { transfer -> item(key = "own-transfer") { OwnTransferRow(transfer) } }

            if (current.topReceivers.isNotEmpty()) {
                item(key = "top-receivers-title") { SectionTitle("ผู้รับที่จ่ายมากที่สุด") }
                itemsIndexed(
                    items = current.topReceivers,
                    key = { index, item -> "receiver-$index-${item.name}" },
                ) { _, receiver ->
                    TopReceiverRow(receiver)
                    HorizontalDivider()
                }
            }

            item { SectionTitle("แยกรายวัน") }
            val itemsByDay = current.itemsByDay
            current.dayGroups.forEach { day ->
                item(key = "day-${day.day}") { DayHeader(day) }
                items(itemsByDay[day.day].orEmpty(), key = { it.id }) { tx ->
                    TransactionRow(tx, onClick = { onTransactionClick(tx.id) })
                    HorizontalDivider()
                }
            }
        }

        if (showBudgetDialog) {
            BudgetDialog(
                currentSatang = current.budgetSatang,
                onSave = { satang ->
                    viewModel.setBudget(satang)
                    showBudgetDialog = false
                },
                onDismiss = { showBudgetDialog = false },
            )
        }
    }
}

/** งบของเดือนที่ดูอยู่ (C6): ถ้ายังไม่ได้ตั้งงบ มีแค่ปุ่มตั้งงบ */
@Composable
private fun BudgetSection(state: MonthUiState, onEditClick: () -> Unit) {
    val budget = state.budget
    if (budget == null) {
        OutlinedButton(onClick = onEditClick, modifier = Modifier.fillMaxWidth()) { Text("ตั้งงบรายเดือน") }
        return
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 8.dp, bottom = 4.dp)) {
            BudgetProgress(
                budget,
                title = "งบเดือนละ ${AmountInput.formatForDisplay(budget.budgetSatang)} บาท",
                modifier = Modifier.padding(end = 8.dp),
            )
            TextButton(onClick = onEditClick, modifier = Modifier.align(Alignment.End)) { Text("แก้งบ") }
        }
    }
}

/** การ์ดสรุปรายจ่ายประจำ (F9) แสดงเฉพาะเมื่อดูเดือนปัจจุบัน กดเพื่อเปิดหน้ารายละเอียด */
@Composable
private fun RecurringSummaryCard(
    report: RecurringReport,
    onClick: () -> Unit,
) {
    val subtitle = if (report.active.isNotEmpty()) {
        "ประมาณเดือนละ ${AmountInput.formatForDisplay(report.monthlyTotalSatang)} บาท · ${report.active.size} รายการ"
    } else {
        "ยังไม่พบ (ต้องมีสลิปของผู้รับเดิมอย่างน้อย 3 เดือน)"
    }
    Card(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("รายจ่ายประจำ", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MonthTotalCard(
    totalSatang: Long,
    count: Int,
    dailyAverage: DailyAverage?,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("ใช้ไปเดือนนี้", style = MaterialTheme.typography.titleSmall)
            Text(
                "${AmountInput.formatForDisplay(totalSatang)} บาท",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            if (dailyAverage != null) {
                Text(
                    "เฉลี่ยวันละ ${AmountInput.formatForDisplay(dailyAverage.averageSatang)} บาท (${dailyAverage.days} วัน)",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text("$count รายการ", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** การ์ดเปรียบเทียบยอดใช้จ่ายกับช่วงเดียวกันของเดือนก่อน (F6) */
@Composable
private fun ComparisonCard(data: MonthComparisonUi) {
    val c = data.comparison
    Card(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("เทียบกับเดือนก่อน", style = MaterialTheme.typography.titleSmall)
            Text(
                data.period.label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val deltaText = when {
                c.previousTotal == 0L -> "เดือนก่อนไม่มีรายจ่าย"
                c.diffSatang > 0L -> "มากขึ้น ${AmountInput.formatForDisplay(c.diffSatang)} บาท (+${c.percentChange ?: 0}%)"
                c.diffSatang < 0L -> "น้อยลง ${AmountInput.formatForDisplay(-c.diffSatang)} บาท (-${abs(c.percentChange ?: 0)}%)"
                else -> "เท่าเดิม"
            }
            val deltaColor = when {
                c.previousTotal == 0L || c.diffSatang == 0L -> MaterialTheme.colorScheme.onSurface
                c.diffSatang > 0L -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
            }
            Text(
                text = deltaText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = deltaColor,
            )
            c.topIncrease?.let { top ->
                Text(
                    "หมวดที่เพิ่มมากที่สุด: ${top.category} +${AmountInput.formatForDisplay(top.increaseSatang)} บาท",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 1 แถวในส่วน "ผู้รับที่จ่ายมากที่สุด" (F6) */
@Composable
private fun TopReceiverRow(item: ReceiverTotal) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${item.count} รายการ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            AmountInput.formatForDisplay(item.totalSatang),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

/**
 * 1 หมวด: ชื่อ, จำนวน, % และยอด แล้วมีแท่งสัดส่วนอยู่ใต้ชื่อ (C2)
 * เรียงจากมากไปน้อยอยู่แล้ว (SQL ORDER BY) ทุกแท่งเริ่มจากซ้ายเหมือนกัน จึงเทียบความยาวกันได้ง่าย
 * (อ่านง่ายกว่ากราฟวงกลม ที่ต้องเทียบมุมซึ่งสายตาคนกะได้ไม่แม่น)
 */
@Composable
private fun CategoryRow(item: CategoryTotal, monthTotalSatang: Long) {
    val fraction = ChartMath.fraction(item.totalSatang, monthTotalSatang)
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${item.category} (${item.count})", modifier = Modifier.weight(1f))
            Text(
                "%.0f%%".format(fraction * 100),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp),
            )
            Text(AmountInput.formatForDisplay(item.totalSatang), fontWeight = FontWeight.SemiBold)
        }
        ShareBar(fraction)
    }
}

/**
 * โอนเข้าบัญชีตัวเอง: แสดงต่อท้ายหมวด แต่ไม่มีแท่งและ % เพราะไม่ได้เป็นส่วนหนึ่งของยอดใช้จ่าย
 */
@Composable
private fun OwnTransferRow(item: CategoryTotal) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${item.category} (${item.count})", modifier = Modifier.weight(1f))
            Text(AmountInput.formatForDisplay(item.totalSatang), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "ไม่นับในยอดใช้จ่าย กราฟ และงบ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** หัวข้อของแต่ละวัน: วันที่ + จำนวนรายการ + ยอดใช้จ่ายของวัน */
@Composable
private fun DayHeader(day: DailyTotal) {
    val label = runCatching { LocalDate.parse(day.day).format(DAY_FORMAT) }.getOrDefault(day.day)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$label · ${day.count} รายการ", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Text(AmountInput.formatForDisplay(day.totalSatang), style = MaterialTheme.typography.labelLarge)
    }
}
