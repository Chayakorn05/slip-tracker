package com.chayakorn.sliptracker.domain

/**
 * กฎตัดสินใจว่าควรสแกนสลิปในอัลบั้มอัตโนมัติตอนเปิดแอปหรือไม่ (F3)
 *
 * เป็นฟังก์ชันล้วนใน domain/ เพื่อทดสอบเงื่อนไขทั้งหมดบน JVM ได้โดยไม่ต้องพึ่ง Android
 */
object AutoScanPolicy {

    /** เว้นระยะอย่างน้อย 10 นาทีระหว่างการสแกนอัตโนมัติแต่ละรอบ */
    const val MIN_INTERVAL_MILLIS = 10 * 60 * 1000L

    fun shouldScan(
        enabled: Boolean,
        hasPermission: Boolean,
        isScanning: Boolean,
        nowMillis: Long,
        lastAutoScanMillis: Long?,
    ): Boolean {
        if (!enabled || !hasPermission || isScanning) return false
        if (lastAutoScanMillis == null) return true
        // ถ้านาฬิกาเครื่องถอยหลัง (nowMillis < lastAutoScanMillis) ยอมให้สแกนได้
        if (nowMillis < lastAutoScanMillis) return true
        return nowMillis - lastAutoScanMillis >= MIN_INTERVAL_MILLIS
    }
}
