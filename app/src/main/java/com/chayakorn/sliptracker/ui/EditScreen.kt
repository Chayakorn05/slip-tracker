package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.chayakorn.sliptracker.domain.AmountInput

/**
 * หน้าแก้ไข / ลบรายการ
 *
 * @param onDone เรียกเมื่อบันทึกการแก้ไขสำเร็จ พร้อมข้อความผล
 * @param onDeleted เรียกเมื่อลบสำเร็จ (หน้าก่อนหน้าจะแสดง Snackbar ให้กดเลิกทำได้)
 */
@Composable
fun EditScreen(
    onDone: (String) -> Unit,
    onDeleted: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EditViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    // งานเสร็จ → ปิดหน้า (LaunchedEffect ใช้ key = finishedMessage จะทำงานเมื่อค่าเปลี่ยนเท่านั้น)
    LaunchedEffect(state.finishedMessage) {
        val message = state.finishedMessage ?: return@LaunchedEffect
        if (state.finishedByDelete) onDeleted(message) else onDone(message)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(title = "แก้ไขรายการ", onBack = onBack)

        when {
            state.isLoading -> CircularProgressIndicator()
            state.notFound -> Text("ไม่พบรายการนี้ (อาจถูกลบไปแล้ว)")
            else -> {
                // รูปย่อของสลิป (A4): เปิดดูสลิปย้อนหลังได้ แม้รูปต้นฉบับในคลังรูปจะถูกลบไปแล้ว
                val thumbnail = state.thumbnail
                if (thumbnail != null) {
                    AsyncImage(
                        model = thumbnail,  // Coil โหลดจาก File ได้โดยตรง
                        contentDescription = "รูปสลิปที่เก็บไว้",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(280.dp),
                    )
                } else {
                    Text(
                        "ไม่มีรูปสลิป (รายการนี้บันทึกก่อนแอปเริ่มเก็บรูป)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                TransactionFormFields(
                    amountText = state.amountText,
                    amountHint = "ยอดเงินที่บันทึกไว้",
                    dateTime = state.dateTime,
                    timeSource = null,
                    category = state.category,
                    note = state.note,
                    onAmountChange = viewModel::onAmountChange,
                    onDateChange = viewModel::onDateChange,
                    onTimeChange = viewModel::onTimeChange,
                    onCategoryClick = viewModel::onCategoryClick,
                    onNoteChange = viewModel::onNoteChange,
                    receiver = state.receiver,
                    onReceiverChange = viewModel::onReceiverChange,
                    categories = categories,
                )

                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // ปุ่มลบใช้สีแดง (error) ให้รู้ว่าเป็นการกระทำที่ย้อนกลับไม่ได้
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        enabled = !state.isWorking,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f),
                    ) { Text("ลบ") }
                    Button(
                        onClick = viewModel::onSave,
                        enabled = state.canSave,
                        modifier = Modifier.weight(1f),
                    ) { Text("บันทึกการแก้ไข") }
                }

                Text(
                    text = "slipKey: ${state.original?.slipKey?.substringBefore(':')} " +
                        "(ใช้กันบันทึกซ้ำ แก้ไขไม่ได้)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    // ถามยืนยันก่อนลบ (หลังลบยังกด "เลิกทำ" บน Snackbar ได้ราว 10 วินาที B4)
    if (confirmDelete) {
        val amount = state.original?.amountSatang
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("ลบรายการนี้?") },
            text = {
                Text(
                    "รายการ ${amount?.let(AmountInput::formatForDisplay) ?: "-"} บาท จะถูกลบ " +
                        "(กด \"เลิกทำ\" ได้ภายในไม่กี่วินาทีหลังลบ)\n" +
                        "(ถ้าเลือกสลิปใบนี้ใหม่ จะบันทึกได้อีกครั้ง)",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.onDelete()
                }) { Text("ลบ", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("ยกเลิก") } },
        )
    }
}
