package com.chayakorn.sliptracker.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.DEFAULT_CATEGORIES
import com.chayakorn.sliptracker.domain.OcrBlock
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.domain.TimeSource
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** เลือกสลิปได้สูงสุดครั้งละกี่ใบ */
private const val MAX_SLIPS = 20

/**
 * หน้าเพิ่มสลิป: เปิด Photo Picker ทันทีที่เข้าหน้า (เลือกได้หลายใบ)
 * → อ่านสลิปทีละใบ → ให้ผู้ใช้ตรวจ/แก้ก่อนบันทึก → ใบถัดไป → จบแล้วสรุปผล
 *
 * ส่วนนี้เชื่อมกับ ViewModel แล้วส่งต่อให้ SlipContent ที่วาดหน้าจอล้วน ๆ
 *
 * @param onFinished เรียกเมื่อจบงาน (บันทึก/ข้าม/ยกเลิกการเลือกรูป) พร้อมข้อความผล (null = ไม่มี)
 */
@Composable
fun AddSlipScreen(
    onFinished: (String?) -> Unit,
    modifier: Modifier = Modifier,
    initialUris: List<Uri> = emptyList(),
    // hiltViewModel() ใน NavHost = Hilt สร้าง ViewModel ที่ผูกกับ "หน้านี้" ปิดหน้าแล้วถูกล้าง เปิดใหม่ได้ตัวใหม่
    viewModel: SlipViewModel = hiltViewModel(),
) {
    // แปลง StateFlow เป็น State ของ Compose: ค่าใน ViewModel เปลี่ยน → หน้าจอวาดใหม่เอง
    // WithLifecycle = หยุดฟังเมื่อแอปไปอยู่เบื้องหลัง (ประหยัดแบตเตอรี่)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()

    // PickMultipleVisualMedia = เลือกได้หลายรูป (สูงสุด MAX_SLIPS) ผลที่ได้เป็น List<Uri>
    val pickImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_SLIPS),
    ) { uris ->
        // list ว่าง = ผู้ใช้กดยกเลิกใน Photo Picker → กลับหน้าแรก
        if (uris.isNotEmpty()) viewModel.onImagesPicked(uris) else onFinished(null)
    }
    val launchPicker = {
        pickImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // เริ่มงานครั้งเดียวตอนเข้าหน้า (rememberSaveable กันเปิดซ้ำตอนหมุนจอ):
    // - ถ้าได้รายการรูปจากการสแกนอัลบั้ม (C5) ให้เข้าคิวทันทีโดยไม่ต้องเปิด Photo Picker
    // - ถ้าเข้ามาจากปุ่ม "เพิ่มสลิป" ปกติ ให้เปิด Photo Picker
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            initialized = true
            if (initialUris.isNotEmpty()) {
                viewModel.onImagesPicked(initialUris)
            } else {
                launchPicker()
            }
        }
    }

    // ViewModel บอกว่าจบงานแล้ว → แจ้ง Navigation ให้ปิดหน้านี้
    LaunchedEffect(state.finished) {
        if (state.finished) onFinished(state.message)
    }

    SlipContent(
        state = state,
        categories = categories,
        onPickClick = launchPicker,
        // viewModel::onAmountChange = "method reference" ส่งฟังก์ชันไปทั้งตัว
        // เท่ากับเขียน { text -> viewModel.onAmountChange(text) }
        onAmountChange = viewModel::onAmountChange,
        onDateChange = viewModel::onDateChange,
        onTimeChange = viewModel::onTimeChange,
        onReceiverChange = viewModel::onReceiverChange,
        onCategoryClick = viewModel::onCategoryClick,
        onNoteChange = viewModel::onNoteChange,
        onSave = viewModel::onSave,
        onSkip = viewModel::onSkip,
        onSaveAllRemaining = viewModel::onSaveAllRemaining,
        modifier = modifier,
    )
}

/** วาดหน้าจอเพิ่มสลิปจาก state อย่างเดียว ไม่รู้จัก ViewModel (จึง @Preview ได้) */
@Composable
fun SlipContent(
    state: SlipUiState,
    onPickClick: () -> Unit,
    onAmountChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (Int, Int) -> Unit,
    onReceiverChange: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    categories: List<String> = DEFAULT_CATEGORIES,
    onSaveAllRemaining: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "เพิ่มสลิป", style = MaterialTheme.typography.headlineMedium)

        // แสดงลำดับเฉพาะตอนเลือกมาหลายใบ
        if (state.queueSize > 1) {
            Text(
                "ใบที่ ${state.queuePosition} จาก ${state.queueSize}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (state.batchStatusMessage != null && !state.isBatchImporting) {
            Text(
                text = state.batchStatusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.imageUri == null) {
            // ระหว่างรอผู้ใช้เลือกรูปใน Photo Picker (หรือถ้ากลับมาจาก Picker โดยยังไม่ได้เลือก)
            Text("กรุณาเลือกรูปสลิป", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onPickClick) { Text("เลือกรูปสลิป") }
        } else {
            AsyncImage(
                model = state.imageUri,
                contentDescription = "รูปสลิปที่เลือก",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
            )

            if (state.isBatchImporting) {
                CircularProgressIndicator()
                Text(state.batchStatusMessage ?: "กำลังอ่านและบันทึกสลิป...")
            } else if (state.isProcessing) {
                CircularProgressIndicator()
                Text("กำลังอ่านสลิป...")
            } else if (state.alreadySaved != null) {
                AlreadySavedSection(
                    existing = state.alreadySaved,
                    buttonLabel = if (state.hasNext) "ใบถัดไป" else "เสร็จ",
                    showSaveAllRemaining = state.hasNext,
                    onNext = onSkip,
                    onSaveAllRemaining = onSaveAllRemaining,
                )
            } else {
                ConfirmForm(
                    state = state,
                    categories = categories,
                    onAmountChange = onAmountChange,
                    onDateChange = onDateChange,
                    onTimeChange = onTimeChange,
                    onReceiverChange = onReceiverChange,
                    onCategoryClick = onCategoryClick,
                    onNoteChange = onNoteChange,
                    onSave = onSave,
                    onSkip = onSkip,
                    onSaveAllRemaining = onSaveAllRemaining,
                )
            }
        }
    }
}

/** สลิปนี้เคยบันทึกแล้ว: แสดงรายการเดิม และให้ไปต่อได้อย่างเดียว */
@Composable
private fun AlreadySavedSection(
    existing: TransactionEntity,
    buttonLabel: String,
    showSaveAllRemaining: Boolean,
    onNext: () -> Unit,
    onSaveAllRemaining: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "สลิปนี้บันทึกแล้ว",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Text("ยอดเงิน: ${AmountInput.formatForDisplay(existing.amountSatang)} บาท")
            Text("เวลาโอน: ${ThaiDateFormat.dateTime(existing.txnTime.toLocalDateTime())}")
            if (!existing.receiver.isNullOrBlank()) {
                Text("ผู้รับ: ${existing.receiver}")
            }
            Text("หมวด: ${existing.category}")
        }
    }
    Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) { Text(buttonLabel) }
    if (showSaveAllRemaining) {
        OutlinedButton(onClick = onSaveAllRemaining, modifier = Modifier.fillMaxWidth()) {
            Text("บันทึกที่เหลือทั้งหมด")
        }
    }
}

/**
 * ฟอร์มยืนยันของหน้าเพิ่มสลิป: error (ถ้ามี) + ช่องกรอก (ใช้ร่วมกับหน้าแก้ไข) + ปุ่ม + ข้อมูลดิบ
 */
@Composable
private fun ConfirmForm(
    state: SlipUiState,
    categories: List<String>,
    onAmountChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (Int, Int) -> Unit,
    onReceiverChange: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onSkip: () -> Unit,
    onSaveAllRemaining: () -> Unit,
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.readErrors.forEach { error ->
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        TransactionFormFields(
            amountText = state.amountText,
            amountHint = "เดาจากรูป ตรวจสอบให้ถูกต้อง",
            dateTime = state.dateTime ?: LocalDateTime.now(),
            timeSource = state.timeSource,
            category = state.category,
            note = state.note,
            onAmountChange = onAmountChange,
            onDateChange = onDateChange,
            onTimeChange = onTimeChange,
            onCategoryClick = onCategoryClick,
            onNoteChange = onNoteChange,
            receiver = state.receiver,
            onReceiverChange = onReceiverChange,
            categorySource = state.categorySource,
            categories = categories,
        )

        // ----- ปุ่ม -----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f)) { Text("ข้าม") }
            Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.weight(1f)) {
                Text(
                    when {
                        state.isSaving -> "กำลังบันทึก..."
                        state.hasNext -> "บันทึก แล้วไปใบถัดไป"
                        else -> "บันทึก"
                    },
                )
            }
        }

        if (state.hasNext) {
            OutlinedButton(
                onClick = onSaveAllRemaining,
                enabled = !state.isProcessing && !state.isSaving && !state.isBatchImporting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("บันทึกที่เหลือทั้งหมด")
            }
        }

        // ----- ข้อมูลดิบที่อ่านได้ (ไว้ตรวจสอบ) -----
        TextButton(onClick = { showDetails = !showDetails }) {
            Text(if (showDetails) "ซ่อนข้อมูลที่อ่านได้" else "แสดงข้อมูลที่อ่านได้ (QR / OCR)")
        }
        if (showDetails) {
            ReadDetails(qrTexts = state.qrTexts, ocrBlocks = state.ocrBlocks, thaiOcrLines = state.thaiOcrLines)
        }
    }
}

/** ข้อมูลดิบจาก QR และ OCR (ML Kit + Tesseract ภาษาไทย) */
@Composable
private fun ReadDetails(qrTexts: List<String>, ocrBlocks: List<OcrBlock>, thaiOcrLines: List<String>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("QR", style = MaterialTheme.typography.titleSmall)
            Text(qrTexts.joinToString("\n").ifEmpty { "ไม่พบ QR" })
            Text("OCR (ML Kit)", style = MaterialTheme.typography.titleSmall)
            Text(
                text = formatOcrBlocks(ocrBlocks).ifEmpty { "ไม่พบข้อความ" },
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
            )
            Text("OCR ภาษาไทย (Tesseract)", style = MaterialTheme.typography.titleSmall)
            Text(
                text = thaiOcrLines.joinToString("\n").ifEmpty { "ไม่พบข้อความ" },
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** แปลง OCR เป็นข้อความหลายบรรทัด เช่น "Block 1\n  [h= 72] 1,250.00" */
fun formatOcrBlocks(blocks: List<OcrBlock>): String =
    buildString {
        blocks.forEachIndexed { index, block ->
            appendLine("Block ${index + 1}")
            block.lines.forEach { line ->
                appendLine("  [h=${line.height.toString().padStart(3)}] ${line.text}")
            }
        }
    }.trimEnd()

@Preview(showBackground = true, heightDp = 1000)
@Composable
private fun ConfirmFormPreview() {
    SlipTrackerTheme {
        SlipContent(
            state = SlipUiState(
                imageUri = Uri.EMPTY,
                amountText = "50.00",
                dateTime = LocalDateTime.of(2026, 11, 20, 19, 43),
                timeSource = TimeSource.SLIP_TEXT_MONTH_GUESSED,
                category = "อาหาร",
                slipKey = "qr:preview",
            ),
            onPickClick = {}, onAmountChange = {}, onDateChange = {}, onTimeChange = { _, _ -> },
            onReceiverChange = {}, onCategoryClick = {}, onNoteChange = {}, onSave = {}, onSkip = {},
        )
    }
}
