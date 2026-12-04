package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.domain.isSpending
import java.time.format.DateTimeFormatter

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * หัวหน้าจอ: ปุ่มกลับ + ชื่อหน้า + ปุ่มเสริมทางขวา (ถ้ามี)
 * (ใช้ข้อความแทนไอคอนลูกศร จะได้ไม่ต้องเพิ่ม library ไอคอน)
 */
@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack) { Text("‹ กลับ") }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

/**
 * 1 แถวของรายการ: เวลา (หรือวันที่+เวลา) | หมวด + หมายเหตุ | ยอดเงิน
 * ใช้ทั้งหน้าแรก หน้าสรุปเดือน และหน้าค้นหา กดแล้วไปหน้าแก้ไข
 */
@Composable
fun TransactionRow(
    tx: TransactionEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDate: Boolean = false,
) {
    val dateTime = tx.txnTime.toLocalDateTime()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)  // ทั้งแถวกดได้ (มี ripple effect ให้เอง)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showDate) {
            Column {
                Text(
                    text = ThaiDateFormat.date(dateTime.toLocalDate()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = dateTime.format(TIME_FORMAT),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Text(
                text = dateTime.format(TIME_FORMAT),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val spending = isSpending(tx.category)
        Column(modifier = Modifier.weight(1f)) {
            Text(tx.category, style = MaterialTheme.typography.bodyLarge)
            if (!spending) {
                Text(
                    "ไม่นับเป็นรายจ่าย",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val detail = listOfNotNull(
                tx.receiver?.takeIf { it.isNotBlank() },
                tx.note?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = AmountInput.formatForDisplay(tx.amountSatang),
            style = MaterialTheme.typography.bodyLarge,
            // ยอดที่ไม่นับเป็นรายจ่ายใช้ตัวบางสีจาง ให้ต่างจากรายจ่ายจริง (มีข้อความกำกับด้วย ไม่ใช้สีอย่างเดียว)
            fontWeight = if (spending) FontWeight.SemiBold else FontWeight.Normal,
            color = if (spending) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
    }
}
