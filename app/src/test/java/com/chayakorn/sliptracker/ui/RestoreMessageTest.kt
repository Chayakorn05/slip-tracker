package com.chayakorn.sliptracker.ui

import com.chayakorn.sliptracker.data.BackupManager
import org.junit.Assert.assertEquals
import org.junit.Test

class RestoreMessageTest {

    @Test
    fun `formats restore message without budget`() {
        val msg = formatRestoreMessage(
            BackupManager.RestoreResult(added = 3, skipped = 0),
        )
        assertEquals("กู้คืน 3 รายการ", msg)
    }

    @Test
    fun `formats restore message when budget is restored`() {
        val msg = formatRestoreMessage(
            BackupManager.RestoreResult(
                added = 2,
                skipped = 1,
                budgetStatus = BackupManager.BudgetRestoreStatus.RESTORED,
                restoredBudgetSatang = 700_000L,
            ),
        )
        assertEquals(
            "กู้คืน 2 รายการ · ข้าม 1 (มีอยู่แล้ว)\nกู้คืนงบรายเดือน 7,000.00 บาทแล้ว",
            msg,
        )
    }

    @Test
    fun `formats restore message when existing budget is kept`() {
        val msg = formatRestoreMessage(
            BackupManager.RestoreResult(
                added = 1,
                skipped = 0,
                budgetStatus = BackupManager.BudgetRestoreStatus.KEPT_EXISTING,
                restoredBudgetSatang = null,
            ),
        )
        assertEquals(
            "กู้คืน 1 รายการ\nคงงบรายเดือนเดิมที่มีในเครื่องไว้ (ไม่ได้ทับ)",
            msg,
        )
    }
}
