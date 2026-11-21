package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayakorn.sliptracker.data.CategoryTotal
import com.chayakorn.sliptracker.data.DailyTotal
import com.chayakorn.sliptracker.domain.AmountInput
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ชื่อเดือนภาษาไทย เช่น "พฤศจิกายน 2026" (ปียังเป็น ค.ศ. ถ้าอยากได้ พ.ศ. ต้องใช้ปฏิทินพุทธ)
private val MONTH_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("th"))
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE dd/MM", Locale.forLanguageTag("th"))

/** หน้าสรุปเดือน: ยอดรวม, แยกตามหมวด, แยกรายวัน (กดรายการเพื่อแก้ไขได้) */
@Composable
fun MonthScreen(
    onBack: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MonthViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenHeader(title = "สรุปเดือน", onBack = onBack, modifier = Modifier.padding(top = 8.dp))

        val current = state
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
                current.month.format(MONTH_FORMAT),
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
            item { MonthTotalCard(totalSatang = current.totalSatang, count = current.count) }

            if (current.count == 0) {
                item {
                    Text(
                        "เดือนนี้ยังไม่มีรายการ",
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@LazyColumn
            }

            item { SectionTitle("แยกตามหมวด") }
            items(current.categoryTotals, key = { "cat-${it.category}" }) { CategoryRow(it, current.totalSatang) }

            item { SectionTitle("แยกรายวัน") }
            val itemsByDay = current.itemsByDay
            current.dailyTotals.forEach { day ->
                item(key = "day-${day.day}") { DayHeader(day) }
                items(itemsByDay[day.day].orEmpty(), key = { it.id }) { tx ->
                    TransactionRow(tx, onClick = { onTransactionClick(tx.id) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun MonthTotalCard(totalSatang: Long, count: Int) {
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
            Text("$count รายการ", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

/** 1 หมวด: ชื่อ, จำนวน, ยอด, และสัดส่วน % ของทั้งเดือน */
@Composable
private fun CategoryRow(item: CategoryTotal, monthTotalSatang: Long) {
    // แปลงเป็น Double เฉพาะตอนคำนวณ % เพื่อแสดงผล (ไม่ได้เก็บค่านี้ จึงไม่มีปัญหาเรื่องคลาดเคลื่อนสะสม)
    val percent = if (monthTotalSatang > 0) item.totalSatang.toDouble() / monthTotalSatang * 100 else 0.0
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${item.category} (${item.count})", modifier = Modifier.weight(1f))
        Text(
            "%.0f%%".format(percent),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(AmountInput.formatForDisplay(item.totalSatang), fontWeight = FontWeight.SemiBold)
    }
}

/** หัวข้อของแต่ละวัน: วันที่ + จำนวน + ยอดรวมของวัน (จาก SQL GROUP BY) */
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
