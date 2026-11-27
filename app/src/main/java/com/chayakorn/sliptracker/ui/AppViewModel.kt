package com.chayakorn.sliptracker.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel ระดับ "ทั้งแอป" (ผูกกับ Activity ไม่ใช่กับหน้าใดหน้าหนึ่ง) ใช้กับงานที่ข้ามหน้าจอ
 *
 * - เลิกทำการลบ (B4): หน้าแก้ไขปิดไปแล้ว แต่ Snackbar "เลิกทำ" แสดงที่หน้าก่อนหน้า
 *   งานนี้จึงต้องอยู่ใน ViewModel ที่อยู่นานกว่าหน้าแก้ไข
 * - เก็บกวาดไฟล์รูปย่อที่ไม่มีใครใช้ ตอนเปิดแอป
 *
 * ทุกคำสั่งรันใน viewModelScope จึงไม่ถูกยกเลิกตอนหมุนจอ (ต่างจาก coroutine ใน Composable)
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val repository: TransactionRepository,
) : ViewModel() {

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

    // ----- ส่งต่อคิวสลิปจากการสแกนอัลบั้ม (C5) ไปหน้ายืนยัน -----
    private var pendingSlips: List<Uri> = emptyList()

    fun setPendingSlips(uris: List<Uri>) {
        pendingSlips = uris
    }

    /** ดึงคิวสลิปที่ฝากไว้แล้วล้างทิ้งทันที (ป้องกันเปิดซ้ำ) */
    fun consumePendingSlips(): List<Uri> {
        val uris = pendingSlips
        pendingSlips = emptyList()
        return uris
    }
}
