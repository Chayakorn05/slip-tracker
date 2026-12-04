package com.chayakorn.sliptracker.domain

import androidx.biometric.BiometricManager.Authenticators

/**
 * กฎตัดสินใจของฟีเจอร์ล็อกแอป (F7)
 *
 * เป็นฟังก์ชันล้วนใน domain/ เพื่อทดสอบเงื่อนไขเวลาและระดับ Android บน JVM ได้โดยตรง
 */
object AppLockPolicy {

    /** ล็อกแอปใหม่อัตโนมัติเมื่อออกจากแอปนานอย่างน้อย 1 นาที */
    const val RELOCK_AFTER_MILLIS = 60_000L

    /**
     * ตรวจว่าควรล็อกแอปใหม่เมื่อกลับเข้ามาหรือไม่
     * - ต้องเปิดฟีเจอร์อยู่ และเคยบันทึกเวลาที่ออกไปพื้นหลังไว้
     * - ถ้านาฬิกาเครื่องถอยหลัง (nowMillis < backgroundedAtMillis) ให้ล็อกไว้ก่อนเพื่อความปลอดภัย
     */
    fun shouldRelock(
        enabled: Boolean,
        backgroundedAtMillis: Long?,
        nowMillis: Long,
        timeoutMillis: Long = RELOCK_AFTER_MILLIS,
    ): Boolean =
        enabled &&
            backgroundedAtMillis != null &&
            (nowMillis - backgroundedAtMillis >= timeoutMillis || nowMillis < backgroundedAtMillis)

    /**
     * เลือกชุดวิธีตรวจสอบตัวตนที่รองรับตามรุ่น Android:
     * ตามเอกสารทางการของ androidx.biometric (setAllowedAuthenticators):
     * "DEVICE_CREDENTIAL alone is unsupported prior to API 30, and
     * BIOMETRIC_STRONG | DEVICE_CREDENTIAL is unsupported on API 28-29.
     * Setting an unsupported value ... will result in an error when calling build"
     * จึงใช้ BIOMETRIC_WEAK | DEVICE_CREDENTIAL สำหรับ API ต่ำกว่า 30 และ BIOMETRIC_STRONG | DEVICE_CREDENTIAL ตั้งแต่ API 30 ขึ้นไป
     */
    fun authenticators(sdkInt: Int): Int =
        if (sdkInt >= 30) {
            Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
        } else {
            Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        }
}
