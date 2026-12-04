package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.BudgetLevel
import com.chayakorn.sliptracker.domain.BudgetStatus

/**
 * แถบงบประมาณ (C6): หัวข้อ + % ที่ใช้ไป, แท่งสัดส่วน, ยอดที่ใช้/งบ, และยอดที่เหลือ
 *
 * สถานะไม่ได้บอกด้วยสีอย่างเดียว (คนตาบอดสีก็อ่านได้): มีคำว่า "ใกล้หมดงบ" / "เกินงบ" กำกับเสมอ
 * สีแดง (error) ใช้เฉพาะตอนเกินงบ เพราะเป็นสีของ "สถานะ" ไม่ใช่สีตกแต่ง
 */
@Composable
fun BudgetProgress(status: BudgetStatus, title: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val isOver = status.level == BudgetLevel.OVER
    val remaining = when (status.level) {
        BudgetLevel.UNDER -> "เหลือ ${AmountInput.formatForDisplay(status.remainingSatang)} บาท"
        BudgetLevel.NEAR -> "ใกล้หมดงบ · เหลือ ${AmountInput.formatForDisplay(status.remainingSatang)} บาท"
        BudgetLevel.OVER -> "เกินงบ ${AmountInput.formatForDisplay(-status.remainingSatang)} บาท"
    }
    val usedText = "ใช้ไป ${AmountInput.formatForDisplay(status.spentSatang)} จาก ${AmountInput.formatForDisplay(status.budgetSatang)} บาท"

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            // TalkBack อ่านเป็นประโยคเดียว แทนการอ่านทีละชิ้น
            contentDescription = "$title ใช้ไป ${status.percentUsed}% $usedText $remaining"
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${status.percentUsed}%", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        ShareBar(status.fraction, color = if (isOver) colors.error else colors.primary)
        Text(usedText, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text(
            remaining,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (status.level == BudgetLevel.UNDER) FontWeight.Normal else FontWeight.SemiBold,
            color = if (isOver) colors.error else colors.onSurface,
        )
    }
}

/**
 * กล่องตั้งงบประมาณรายเดือน (ใช้ทั้งงบรวมทั้งเดือน C6 และงบรายหมวด F5)
 *
 * @param currentSatang งบเดิม (null = ยังไม่ได้ตั้ง)
 * @param onSave งบใหม่หน่วยสตางค์ (null = ลบงบ)
 * @param title หัวข้อของกล่องโต้ตอบ
 * @param description คำอธิบายใต้หัวข้อ
 * @param warningMessage ฟังก์ชันสร้างข้อความเตือนแบบไม่บล็อก (เช่น เตือนเมื่องบรายหมวดรวมเกินงบรวม)
 */
@Composable
fun BudgetDialog(
    currentSatang: Long?,
    onSave: (Long?) -> Unit,
    onDismiss: () -> Unit,
    title: String = "งบประมาณต่อเดือน",
    description: String = "ใช้กับทุกเดือน แอปจะเตือนหลังบันทึกสลิปเมื่อใช้ถึง ${BudgetStatus.NEAR_PERCENT}% และเมื่อเกินงบ",
    warningMessage: (Long) -> String? = { null },
) {
    // rememberSaveable = ค่าที่พิมพ์ไว้ไม่หายตอนหมุนจอ
    var text by rememberSaveable { mutableStateOf(currentSatang?.let(AmountInput::formatForInput) ?: "") }
    val parsed = AmountInput.parse(text)
    val invalid = text.isNotBlank() && parsed == null
    val warning = parsed?.let(warningMessage)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("งบ (บาท)") },
                    singleLine = true,
                    isError = invalid,
                    supportingText = { if (invalid) Text("ใส่ตัวเลขมากกว่า 0 ทศนิยมไม่เกิน 2 ตำแหน่ง") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (warning != null) {
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(parsed) }, enabled = parsed != null) { Text("บันทึก") }
        },
        dismissButton = {
            Row {
                if (currentSatang != null) {
                    TextButton(onClick = { onSave(null) }) { Text("ลบงบ") }
                }
                TextButton(onClick = onDismiss) { Text("ยกเลิก") }
            }
        },
    )
}
