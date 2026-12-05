package com.chayakorn.sliptracker.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.BackupManager
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.CategorySuggester
import com.chayakorn.sliptracker.domain.OwnerNameLearner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DataUiState(
    val isWorking: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val ownAccountNamesText: String = "",
    val ownAccountSaved: Boolean = false,
    val learnedOwnerName: String? = null,
    val autoScanOnOpen: Boolean = true,
    val appLockEnabled: Boolean = false,
)

/** ViewModel ของหน้า "ข้อมูล": ส่งออก CSV, สำรอง, กู้คืน (C1) และตั้งชื่อบัญชีตัวเอง (C4) */
@HiltViewModel
class DataViewModel @Inject constructor(
    private val backup: BackupManager,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DataUiState())
    val uiState: StateFlow<DataUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val savedNames = settings.getOwnAccountNames()
            _uiState.update {
                it.copy(ownAccountNamesText = savedNames.joinToString("\n"))
            }
        }
        viewModelScope.launch {
            settings.senderCounts.collect { counts ->
                _uiState.update {
                    it.copy(learnedOwnerName = OwnerNameLearner.primaryOwnerName(counts))
                }
            }
        }
        viewModelScope.launch {
            settings.autoScanOnOpen.collect { enabled ->
                _uiState.update { it.copy(autoScanOnOpen = enabled) }
            }
        }
        viewModelScope.launch {
            settings.appLockEnabled.collect { enabled ->
                _uiState.update { it.copy(appLockEnabled = enabled) }
            }
        }
    }

    fun setAutoScanOnOpen(enabled: Boolean) {
        _uiState.update { it.copy(autoScanOnOpen = enabled) }
        viewModelScope.launch {
            settings.setAutoScanOnOpen(enabled)
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        _uiState.update { it.copy(appLockEnabled = enabled) }
        viewModelScope.launch {
            settings.setAppLockEnabled(enabled)
        }
    }

    fun onOwnAccountNamesChange(text: String) {
        _uiState.update { it.copy(ownAccountNamesText = text, ownAccountSaved = false) }
    }

    fun saveOwnAccountNames() {
        val names = CategorySuggester.parseOwnAccountNames(_uiState.value.ownAccountNamesText)
        viewModelScope.launch {
            settings.setOwnAccountNames(names)
            _uiState.update {
                it.copy(
                    ownAccountNamesText = names.joinToString("\n"),
                    ownAccountSaved = true,
                    message = if (names.isEmpty()) "ล้างชื่อบัญชีของตัวเองแล้ว" else "บันทึกชื่อบัญชีของตัวเอง ${names.size} ชื่อแล้ว",
                    isError = false,
                )
            }
        }
    }

    fun clearLearnedOwner() {
        viewModelScope.launch {
            settings.clearSenderCounts()
            _uiState.update {
                it.copy(
                    learnedOwnerName = null,
                    message = "ล้างชื่อที่แอปเรียนรู้แล้ว",
                    isError = false,
                )
            }
        }
    }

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
        _uiState.update { it.copy(isWorking = true, message = progressText, isError = false) }
        viewModelScope.launch {
            try {
                val resultMessage = work()
                _uiState.update { it.copy(isWorking = false, message = resultMessage, isError = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        message = "ไม่สำเร็จ: ${e.message ?: e.javaClass.simpleName}",
                        isError = true,
                    )
                }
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
