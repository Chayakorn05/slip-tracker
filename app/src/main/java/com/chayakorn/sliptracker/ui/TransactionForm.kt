package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.CategorySource
import com.chayakorn.sliptracker.domain.DEFAULT_CATEGORIES
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.domain.TimeSource
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * ช่องกรอกของรายการ 1 รายการ: ยอดเงิน, วันเวลา, หมวด, หมายเหตุ
 *
 * ใช้ร่วมกัน 2 ที่: หน้าเพิ่มสลิป (ConfirmForm) และหน้าแก้ไข (EditScreen)
 * แยกออกมาเป็น composable เดียว แก้ที่เดียวแล้วทั้งสองหน้าเปลี่ยนตาม (หลัก DRY: Don't Repeat Yourself)
 *
 * @param amountHint ข้อความใต้ช่องยอดเงินเมื่อค่าถูกต้อง (แต่ละหน้าอยากบอกต่างกัน)
 * @param timeSource ที่มาของเวลา (null = ไม่ต้องแสดง เช่น ในหน้าแก้ไข)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionFormFields(
    amountText: String,
    amountHint: String,
    dateTime: LocalDateTime,
    timeSource: TimeSource?,
    category: String?,
    note: String,
    onAmountChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (Int, Int) -> Unit,
    onCategoryClick: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    receiver: String = "",
    onReceiverChange: (String) -> Unit = {},
    categorySource: CategorySource? = null,
    categories: List<String> = DEFAULT_CATEGORIES,
) {
    // state ของ "ตัว UI" เอง (dialog เปิดอยู่ไหม) เก็บใน Composable ได้ ไม่ต้องย้ายไป ViewModel
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ----- ยอดเงิน -----
        val amountInvalid = AmountInput.parse(amountText) == null
        OutlinedTextField(
            value = amountText,
            onValueChange = onAmountChange,
            label = { Text("ยอดเงิน (บาท)") },
            singleLine = true,
            isError = amountInvalid,
            supportingText = {
                Text(
                    when {
                        amountText.isBlank() -> "กรุณากรอกยอดเงิน"
                        amountInvalid -> "ตัวเลขไม่ถูกต้อง (มากกว่า 0 และทศนิยมไม่เกิน 2 ตำแหน่ง)"
                        else -> amountHint
                    },
                )
            },
            // แป้นพิมพ์แบบตัวเลขมีจุดทศนิยม
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )

        // ----- วันเวลา -----
        Text("วันเวลาโอน", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showDatePicker = true }) {
                Text(ThaiDateFormat.date(dateTime.toLocalDate()))
            }
            OutlinedButton(onClick = { showTimePicker = true }) {
                Text(ThaiDateFormat.time(dateTime.toLocalTime()))
            }
        }
        timeSource?.let { source ->
            Text(
                text = "ที่มา: ${source.label}",
                style = MaterialTheme.typography.bodySmall,
                // เน้นสีถ้าเป็นค่าที่ "เดา" ให้ผู้ใช้สังเกต
                color = if (source == TimeSource.SLIP_TEXT || source == TimeSource.MANUAL) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.tertiary
                },
            )
        }

        // ----- ผู้รับ / ร้านค้า (C3: อ่านจาก OCR ภาษาไทย แก้ได้) -----
        OutlinedTextField(
            value = receiver,
            onValueChange = onReceiverChange,
            label = { Text("ผู้รับ / ร้านค้า (ไม่บังคับ)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // ----- หมวด -----
        Text("หมวด", style = MaterialTheme.typography.titleSmall)
        // FlowRow = วางชิปเรียงแนวนอน ถ้าล้นจะขึ้นบรรทัดใหม่เอง (เหมือน WrapPanel ใน WPF)
        // ตัด "ไม่ระบุ" ออก และถ้าหมวดปัจจุบันของรายการไม่อยู่ในรายชื่อ (เช่น orphan จากข้อมูลเก่า) ให้ยังแสดงเป็นชิปที่เลือกอยู่
        val selectableCategories = categories.filter { it != UNCATEGORIZED }
        val chipCategories = if (category != null && category != UNCATEGORIZED && category !in selectableCategories) {
            selectableCategories + category
        } else {
            selectableCategories
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chipCategories.forEach { item ->
                FilterChip(
                    selected = category == item,
                    onClick = { onCategoryClick(item) },
                    label = { Text(item) },
                )
            }
        }
        categorySource?.let { source ->
            Text(
                text = "ที่มา: ${source.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // ----- หมายเหตุ -----
        OutlinedTextField(
            value = note,
            onValueChange = onNoteChange,
            label = { Text("หมายเหตุ (ไม่บังคับ)") },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (showDatePicker) {
        SlipDatePickerDialog(
            initial = dateTime.toLocalDate(),
            onConfirm = onDateChange,
            onDismiss = { showDatePicker = false },
        )
    }
    if (showTimePicker) {
        SlipTimePickerDialog(
            initialHour = dateTime.hour,
            initialMinute = dateTime.minute,
            onConfirm = onTimeChange,
            onDismiss = { showTimePicker = false },
        )
    }
}

/**
 * ปฏิทินเลือกวันที่ของ Material 3
 * DatePicker ทำงานกับ "มิลลิวินาทีตอนเที่ยงคืนของวันนั้นในเวลา UTC" จึงต้องแปลงไปกลับกับ LocalDate
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlipDatePickerDialog(
    initial: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { millis ->
                    onConfirm(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                }
                onDismiss()
            }) { Text("ตกลง") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    ) {
        DatePicker(state = pickerState)
    }
}

/** นาฬิกาเลือกเวลาแบบ 24 ชั่วโมง */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlipTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onConfirm(pickerState.hour, pickerState.minute)
                onDismiss()
            }) { Text("ตกลง") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
        text = { TimePicker(state = pickerState) },
    )
}
