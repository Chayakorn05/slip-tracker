package com.chayakorn.sliptracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.domain.AppLockPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** สถานะของประตูล็อกแอป (F7) */
enum class LockState {
    /** กำลังอ่านค่าตั้งค่าจาก DataStore ตอนเปิดแอป เพื่อกันไม่ให้เนื้อหาโผล่แวบเดียวก่อนล็อก */
    CHECKING,
    LOCKED,
    UNLOCKED,
}

/**
 * ViewModel ระดับ Activity สำหรับควบคุมการล็อก/ปลดล็อกแอป (F7)
 */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LockState.CHECKING)
    val state: StateFlow<LockState> = _state.asStateFlow()

    private val _lockEnabled = MutableStateFlow(false)
    val lockEnabled: StateFlow<Boolean> = _lockEnabled.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var backgroundedAtMillis: Long? = null

    init {
        viewModelScope.launch {
            // อ่านค่าเริ่มต้นทันทีเพื่อให้ process ใหม่ที่เปิดล็อกไว้เริ่มที่ LOCKED เสมอโดยไม่เห็นข้อมูลแวบเดียว
            val initialEnabled = settings.appLockEnabled.first()
            _lockEnabled.value = initialEnabled
            _state.value = if (initialEnabled) LockState.LOCKED else LockState.UNLOCKED

            // ติดตามค่าตั้งค่าต่อเนื่อง: ถ้าปิดล็อกให้ปลดล็อกทันที แต่ถ้าเปิดระหว่างใช้งานอยู่ให้ยัง UNLOCKED ต่อไป
            settings.appLockEnabled.collect { enabled ->
                _lockEnabled.value = enabled
                if (!enabled) {
                    backgroundedAtMillis = null
                    _state.value = LockState.UNLOCKED
                }
            }
        }
    }

    /** บันทึกเวลาที่แอปถูกสลับไปพื้นหลังเฉพาะตอนที่ปลดล็อกอยู่แล้ว */
    fun onAppBackgrounded(nowMillis: Long = System.currentTimeMillis()) {
        if (_state.value == LockState.UNLOCKED) {
            backgroundedAtMillis = nowMillis
        }
    }

    /** ตรวจเมื่อแอปกลับมาอยู่หน้าจอว่าต้องล็อกใหม่ตามระยะเวลาหรือไม่ แล้วล้างเวลาพื้นหลังเดิม */
    fun onAppForegrounded(nowMillis: Long = System.currentTimeMillis()) {
        val bgAt = backgroundedAtMillis
        backgroundedAtMillis = null
        if (
            AppLockPolicy.shouldRelock(
                enabled = _lockEnabled.value,
                backgroundedAtMillis = bgAt,
                nowMillis = nowMillis,
            )
        ) {
            _state.value = LockState.LOCKED
        }
    }

    /** เรียกเมื่อยืนยันตัวตนผ่าน */
    fun onUnlockSucceeded() {
        backgroundedAtMillis = null
        _state.value = LockState.UNLOCKED
    }

    /**
     * เครื่องไม่มีการตั้งล็อกหน้าจอเหลืออยู่แล้ว (เช่น ผู้ใช้ไปลบ PIN/ลายนิ้วมือภายหลัง)
     * ปิดฟีเจอร์และปลดล็อกให้ทันทีพร้อมข้อความแจ้ง เพื่อไม่ให้ผู้ใช้เข้าแอปไม่ได้
     */
    fun onAuthUnavailable() {
        if (_state.value == LockState.UNLOCKED && !_lockEnabled.value) return
        backgroundedAtMillis = null
        _lockEnabled.value = false
        _state.value = LockState.UNLOCKED
        _message.value = "ปิดล็อกแอปให้แล้ว เพราะเครื่องไม่ได้ตั้งล็อกหน้าจอ"
        viewModelScope.launch {
            settings.setAppLockEnabled(false)
        }
    }

    /** ล้างข้อความแจ้งเตือนแบบแสดงครั้งเดียวหลังส่งเข้า Snackbar แล้ว */
    fun consumeMessage() {
        _message.value = null
    }
}
