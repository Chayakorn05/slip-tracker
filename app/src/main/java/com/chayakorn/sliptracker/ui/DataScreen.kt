package com.chayakorn.sliptracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * หน้า "ข้อมูล" (C1): ส่งออก CSV, สำรองข้อมูล, กู้คืน
 *
 * ใช้ Storage Access Framework ผ่าน ActivityResultContracts:
 * - CreateDocument = เปิดหน้าต่าง "บันทึกเป็น" ให้ผู้ใช้เลือกโฟลเดอร์และตั้งชื่อไฟล์ ได้ Uri กลับมาเขียน
 * - OpenDocument = เปิดหน้าต่างเลือกไฟล์ ได้ Uri กลับมาอ่าน
 * (คล้าย SaveFileDialog / OpenFileDialog ใน WPF)
 */
@Composable
fun DataScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onManageCategoriesClick: () -> Unit = {},
    viewModel: DataViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // ชนิดไฟล์ (MIME type) บอกระบบว่าเป็นไฟล์อะไร ระบบจะเสนอแอปที่เปิดไฟล์นั้นได้
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(viewModel::exportCsv)  // null = ผู้ใช้กดยกเลิก
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let(viewModel::backup)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::restore)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(title = "ข้อมูล", onBack = onBack)

        Section(
            title = "หมวดหมู่รายการ",
            description = "เพิ่ม เปลี่ยนชื่อ ลบ หรือเรียงลำดับหมวดหมู่ที่ใช้จัดประเภทรายจ่าย",
        ) {
            OutlinedButton(
                onClick = onManageCategoriesClick,
                enabled = !state.isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("จัดการหมวด") }
        }

        Section(
            title = "สแกนสลิปใหม่อัตโนมัติ",
            description = "เมื่อเปิดแอป จะหาสลิปใหม่ในอัลบั้มธนาคารให้เอง (ต้องเคยอนุญาตให้อ่านรูปจากปุ่ม \"หาสลิปในอัลบั้ม\" ก่อน) สแกนห่างกันอย่างน้อย 10 นาที",
        ) {
            // กดได้ทั้งแถว (ไม่ใช่แค่ตัวสวิตช์) และ TalkBack อ่านเป็นสวิตช์อันเดียว
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = state.autoScanOnOpen,
                        role = Role.Switch,
                        onValueChange = viewModel::setAutoScanOnOpen,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (state.autoScanOnOpen) "เปิดใช้งาน" else "ปิดใช้งาน",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(
                    checked = state.autoScanOnOpen,
                    onCheckedChange = null,
                )
            }
        }

        Section(
            title = "ชื่อบัญชีของตัวเอง",
            description = "ใช้จัดหมวด \"โอนเข้าบัญชีตัวเอง\" อัตโนมัติเมื่อผู้รับบนสลิปตรงกับชื่อนี้\n" +
                "ใส่ได้หลายชื่อ (ขึ้นบรรทัดใหม่หรือคั่นด้วย ,) ไม่ต้องใส่คำนำหน้า",
        ) {
            OutlinedTextField(
                value = state.ownAccountNamesText,
                onValueChange = viewModel::onOwnAccountNamesChange,
                label = { Text("เช่น ชยากร ใจดี") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = viewModel::saveOwnAccountNames,
                enabled = !state.isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("บันทึกชื่อบัญชี") }
            val learnedText = state.learnedOwnerName?.let {
                "ชื่อของคุณที่แอปเรียนรู้จากสลิป: $it"
            } ?: "ยังเรียนรู้ไม่ได้ (ต้องมีสลิปอย่างน้อย 3 ใบ)"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = learnedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = viewModel::clearLearnedOwner,
                    enabled = !state.isWorking,
                ) { Text("ล้างที่เรียนรู้") }
            }
        }

        Section(
            title = "ส่งออกเป็น CSV",
            description = "เปิดดูใน Excel หรือ Google Sheets ได้ (วันที่, เวลา, ยอดเงิน, หมวด, หมายเหตุ)",
        ) {
            Button(
                onClick = { exportLauncher.launch(viewModel.suggestedCsvName()) },
                enabled = !state.isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("ส่งออก CSV") }
        }

        Section(
            title = "สำรองข้อมูล",
            description = "บันทึกทุกรายการ หมวดหมู่ รูปสลิป และงบรายเดือนเป็นไฟล์ .zip\n" +
                "แอปนี้ไม่สำรองขึ้น cloud ให้อัตโนมัติ ถ้าเปลี่ยนเครื่องหรือลบแอป ต้องใช้ไฟล์นี้กู้คืน",
        ) {
            Button(
                onClick = { backupLauncher.launch(viewModel.suggestedBackupName()) },
                enabled = !state.isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("สำรองข้อมูล") }
        }

        Section(
            title = "กู้คืนจากไฟล์สำรอง",
            description = "รวมกับข้อมูลที่มีอยู่ ไม่ลบของเดิม รายการที่มีอยู่แล้วจะข้าม (ถ้าเครื่องยังไม่ได้ตั้งงบ จะกู้งบจากไฟล์ให้ด้วย)",
        ) {
            OutlinedButton(
                // รับทั้ง application/zip และ octet-stream เพราะบางแอปจัดการไฟล์ระบุชนิด .zip ไม่ตรง
                onClick = { restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                enabled = !state.isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("เลือกไฟล์สำรอง...") }
        }

        if (state.isWorking) CircularProgressIndicator()
        state.message?.let { message ->
            Text(
                text = message,
                color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** การ์ด 1 หัวข้อ: ชื่อ + คำอธิบาย + ปุ่ม */
@Composable
private fun Section(title: String, description: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}
