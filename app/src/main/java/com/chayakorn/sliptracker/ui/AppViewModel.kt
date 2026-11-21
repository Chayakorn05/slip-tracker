package com.chayakorn.sliptracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.SlipTrackerApp
import kotlinx.coroutines.launch

/**
 * ViewModel ระดับ "ทั้งแอป" (ผูกกับ Activity ไม่ใช่กับหน้าใดหน้าหนึ่ง) ใช้กับงานที่ข้ามหน้าจอ
 *
 * - เลิกทำการลบ (B4): หน้าแก้ไขปิดไปแล้ว แต่ Snackbar "เลิกทำ" แสดงที่หน้าก่อนหน้า
 *   งานนี้จึงต้องอยู่ใน ViewModel ที่อยู่นานกว่าหน้าแก้ไข
 * - เก็บกวาดไฟล์รูปย่อที่ไม่มีใครใช้ ตอนเปิดแอป
 *
 * ทุกคำสั่งรันใน viewModelScope จึงไม่ถูกยกเลิกตอนหมุนจอ (ต่างจาก coroutine ใน Composable)
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as SlipTrackerApp).transactionRepository

    init {
        viewModelScope.launch { repository.cleanupOrphanThumbnails() }
    }

    /** ผู้ใช้กด "เลิกทำ" */
    fun undoDelete(onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch { onDone(repository.undoDelete()) }
    }

    /** Snackbar หายไปโดยไม่ได้กดเลิกทำ: ลบไฟล์รูปย่อจริง */
    fun commitDelete() {
        viewModelScope.launch { repository.commitDelete() }
    }
}
