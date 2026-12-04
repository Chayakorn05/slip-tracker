package com.chayakorn.sliptracker.domain

import java.time.YearMonth

/**
 * สถานะงบประมาณรายเดือนของ 1 หมวด (F5)
 */
data class CategoryBudgetStatus(
    val category: String,
    val status: BudgetStatus,
)

/**
 * คำนวณสถานะ, ผลรวม, และข้อความเตือนของงบรายหมวด (F5)
 * แยกเป็นฟังก์ชันล้วนใน domain/ เพื่อทดสอบบน JVM ได้โดยไม่ต้องพึ่ง Android/Room
 */
object CategoryBudgets {

    /**
     * คืนสถานะงบของทุกหมวดที่ตั้งงบไว้ (> 0)
     * - ข้ามหมวดระบบ ([OWN_TRANSFER], [UNCATEGORIZED])
     * - หมวดที่ยังไม่มียอดใช้จ่ายในเดือนนั้นถือว่าใช้ไป 0 สตางค์
     * - เรียงลำดับ: OVER → NEAR → UNDER และภายในระดับเดียวกันเรียงตาม % ที่ใช้จากมากไปน้อย แล้วตามชื่อหมวด
     */
    fun statuses(
        budgets: Map<String, Long>,
        spentByCategory: Map<String, Long>,
    ): List<CategoryBudgetStatus> = budgets.entries
        .mapNotNull { (category, budgetSatang) ->
            if (category in DefaultCategories.SYSTEM_NAMES) return@mapNotNull null
            val spent = spentByCategory[category] ?: 0L
            val status = BudgetStatus.of(spent, budgetSatang) ?: return@mapNotNull null
            CategoryBudgetStatus(category = category, status = status)
        }
        .sortedWith(
            compareBy<CategoryBudgetStatus> { levelPriority(it.status.level) }
                .thenByDescending { it.status.percentUsed }
                .thenBy { it.category },
        )

    /**
     * ตรวจว่าผลรวมงบรายหมวดเกินงบรวมทั้งเดือนกี่สตางค์
     * คืน `null` เมื่อยังไม่ได้ตั้งงบรวม (null หรือ ≤ 0) หรือผลรวมยังไม่เกินงบรวม
     * (ข้ามหมวดระบบและค่าที่ไม่มากกว่า 0)
     */
    fun sumExceedsTotal(
        categoryBudgets: Map<String, Long>,
        totalBudgetSatang: Long?,
    ): Long? {
        val total = totalBudgetSatang?.takeIf { it > 0L } ?: return null
        val sum = categoryBudgets.entries
            .filter { (category, budget) -> category !in DefaultCategories.SYSTEM_NAMES && budget > 0L }
            .sumOf { it.value }
        val excess = sum - total
        return if (excess > 0L) excess else null
    }

    /**
     * สร้างข้อความเตือนหลังบันทึกสลิป เฉพาะหมวดที่อยู่ใน [touchedCategories] (มีรายจ่ายในชุดที่เพิ่งบันทึก)
     * ใช้รูปแบบข้อความเดียวกับงบรวม เช่น `พฤศจิกายน 2569 หมวด "อาหาร" ใช้ไปแล้ว 85% ของงบ (เหลือ …)`
     */
    fun alerts(
        month: YearMonth,
        budgets: Map<String, Long>,
        spentByCategory: Map<String, Long>,
        touchedCategories: Set<String>,
    ): List<String> {
        if (touchedCategories.isEmpty()) return emptyList()
        val monthText = ThaiDateFormat.monthYear(month)
        return statuses(budgets, spentByCategory)
            .filter { it.category in touchedCategories }
            .mapNotNull { entry ->
                entry.status.alertMessage("$monthText หมวด \"${entry.category}\"")
            }
    }

    private fun levelPriority(level: BudgetLevel): Int = when (level) {
        BudgetLevel.OVER -> 0
        BudgetLevel.NEAR -> 1
        BudgetLevel.UNDER -> 2
    }
}
