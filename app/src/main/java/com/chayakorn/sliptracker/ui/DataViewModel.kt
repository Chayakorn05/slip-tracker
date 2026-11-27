package com.chayakorn.sliptracker.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.SlipTrackerApp
import com.chayakorn.sliptracker.data.BackupManager
import com.chayakorn.sliptracker.domain.AmountInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

data class DataUiState(
    val isWorking: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
)

/** ViewModel ของหน้า "ข้อมูล": ส่งออก CSV, สำรอง, กู้คืน (C1) */
class DataViewModel(application: Application) : AndroidViewModel(application) {

    private val backup = (application as SlipTrackerApp).backupManager

    private val _uiState = MutableStateFlow(DataUiState())
    val uiState: StateFlow<DataUiState> = _uiState.asStateFlow()

    /** ชื่อไฟล์ที่เสนอในหน้าต่างบันทึก เช่น slip-tracker-2026-11-22.csv (ผู้ใช้แก้ได้) */
    fun suggestedCsvName() = "slip-tracker-${LocalDate.now()}.csv"
    fun suggestedBackupName() = "slip-tracker-backup-${LocalDate.now()}.zip"

    fun exportCsv(target: Uri) = run("กำลังส่งออก...") {
        val count = backup.exportCsv(target)
        "ส่งออก $count รายการแล้ว"
    }

    fun backup(target: Uri) = run("กำลังสำรองข้อมูล...") {
        val count = backup.backup(target)
        "สำรอง $count รายการแล้ว (รวมรูปสลิปและงบรายเดือน)\nเก็บไฟล์นี้ไว้ที่อื่นด้วย เช่น คอมพิวเตอร์ หรือ cloud ที่คุณเลือกเอง"
    }

    fun restore(source: Uri) = run("กำลังกู้คืน...") {
        formatRestoreMessage(backup.restore(source))
    }

    /** รันงานไฟล์ แล้วแสดงผลเป็นข้อความ (สำเร็จ/ล้มเหลว) */
    private fun run(progressText: String, work: suspend () -> String) {
        if (_uiState.value.isWorking) return  // กันกดซ้ำระหว่างทำงาน
        _uiState.value = DataUiState(isWorking = true, message = progressText)
        viewModelScope.launch {
            _uiState.value = try {
                DataUiState(message = work())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DataUiState(message = "ไม่สำเร็จ: ${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        }
    }
}

/** แปลงผลกู้คืนเป็นข้อความแสดงผู้ใช้ (แยกเป็นฟังก์ชันล้วนเพื่อเขียน unit test บนคอมได้) */
internal fun formatRestoreMessage(result: BackupManager.RestoreResult): String = buildString {
    append("กู้คืน ${result.added} รายการ")
    if (result.skipped > 0) append(" · ข้าม ${result.skipped} (มีอยู่แล้ว)")
    when (result.budgetStatus) {
        BackupManager.BudgetRestoreStatus.RESTORED -> {
            result.restoredBudgetSatang?.let { budget ->
                append("\nกู้คืนงบรายเดือน ${AmountInput.formatForDisplay(budget)} บาทแล้ว")
            }
        }
        BackupManager.BudgetRestoreStatus.KEPT_EXISTING ->
            append("\nคงงบรายเดือนเดิมที่มีในเครื่องไว้ (ไม่ได้ทับ)")
        BackupManager.BudgetRestoreStatus.NONE -> Unit
    }
}
