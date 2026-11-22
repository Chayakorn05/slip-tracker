package com.chayakorn.sliptracker.domain

/** ระดับการใช้งบ: ปกติ / ใกล้หมด (ตั้งแต่ 80%) / เกินงบ */
enum class BudgetLevel { UNDER, NEAR, OVER }

/**
 * สถานะงบประมาณของ 1 เดือน (C6) ค่าเงินเป็นสตางค์เหมือนส่วนอื่นของแอป
 * แยกจาก UI เพื่อทดสอบบนคอมได้
 *
 * @param spentSatang ยอดที่ใช้ไปในเดือนนั้น
 * @param budgetSatang งบที่ตั้งไว้ (ต้องมากกว่า 0 ถ้าไม่ได้ตั้งงบ ให้ใช้ null แทนการสร้างออบเจกต์นี้)
 */
data class BudgetStatus(val spentSatang: Long, val budgetSatang: Long) {

    init {
        require(budgetSatang > 0) { "งบต้องมากกว่า 0" }
    }

    /** งบที่เหลือ ติดลบ = ใช้เกินงบไปเท่านั้น */
    val remainingSatang: Long get() = budgetSatang - spentSatang

    /** ใช้ไปกี่เปอร์เซ็นต์ของงบ (ปัดลง เช่น 79.9% → 79 จะได้ไม่เตือนก่อนถึง 80% จริง) */
    val percentUsed: Long get() = spentSatang * 100 / budgetSatang

    /** สัดส่วน 0.0–1.0 สำหรับความยาวแท่ง (เกินงบก็เต็มแท่ง) */
    val fraction: Float get() = ChartMath.fraction(spentSatang, budgetSatang)

    val level: BudgetLevel
        get() = when {
            spentSatang > budgetSatang -> BudgetLevel.OVER
            percentUsed >= NEAR_PERCENT -> BudgetLevel.NEAR
            else -> BudgetLevel.UNDER
        }

    /**
     * ข้อความเตือนหลังบันทึกสลิป null = ยังไม่ต้องเตือน
     * เช่น "พฤศจิกายน 2026 ใช้ไปแล้ว 85% ของงบ (เหลือ 1,500.00 บาท)"
     *
     * @param monthLabel ชื่อเดือนที่จะขึ้นต้นข้อความ
     */
    fun alertMessage(monthLabel: String): String? = when (level) {
        BudgetLevel.UNDER -> null
        BudgetLevel.NEAR ->
            "$monthLabel ใช้ไปแล้ว $percentUsed% ของงบ (เหลือ ${AmountInput.formatForDisplay(remainingSatang)} บาท)"
        BudgetLevel.OVER ->
            "$monthLabel เกินงบแล้ว ${AmountInput.formatForDisplay(-remainingSatang)} บาท " +
                "(งบ ${AmountInput.formatForDisplay(budgetSatang)} บาท)"
    }

    companion object {
        /** ใช้ถึงกี่เปอร์เซ็นต์แล้วเริ่มเตือนว่างบใกล้หมด */
        const val NEAR_PERCENT = 80

        /** สร้างสถานะเฉพาะเมื่อตั้งงบไว้ (budget = null หรือ ≤ 0 แปลว่ายังไม่ได้ตั้งงบ) */
        fun of(spentSatang: Long, budgetSatang: Long?): BudgetStatus? =
            budgetSatang?.takeIf { it > 0 }?.let { BudgetStatus(spentSatang, it) }
    }
}
