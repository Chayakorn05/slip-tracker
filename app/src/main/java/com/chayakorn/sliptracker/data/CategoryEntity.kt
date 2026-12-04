package com.chayakorn.sliptracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 1 แถวในตาราง categories = หมวดหมู่ 1 หมวด (F4, ขยายงบรายหมวดใน F5)
 *
 * ใช้ชื่อหมวดเป็น PrimaryKey โดยตรง (ทางเลือก 2 แบบตาราง) เพื่อให้คอลัมน์ category ใน transactions
 * ยังเป็น String เหมือนเดิม และการเปลี่ยนชื่อจะอัปเดตทั้งตาราง categories และ transactions ใน transaction เดียว
 *
 * เพราะ `budgetSatang` อยู่บนแถวของหมวดโดยตรง:
 * - เปลี่ยนชื่อหมวด → งบตามไปกับหมวดนั้นโดยอัตโนมัติ (แก้แค่ `name`)
 * - ลบหมวด → งบถูกลบไปพร้อมแถว (รายการที่ย้ายไปหมวดปลายทางจะไม่พางบไปด้วย)
 *
 * @param name ชื่อหมวด (ไม่ซ้ำ)
 * @param sortOrder ลำดับการแสดงผล (น้อยอยู่บน)
 * @param isSystem true = หมวดระบบ ("โอนเข้าบัญชีตัวเอง", "ไม่ระบุ") แก้ชื่อ, ลบ, หรือตั้งงบไม่ได้
 * @param budgetSatang งบรายเดือนของหมวด หน่วยสตางค์ (F5) null = ยังไม่ได้ตั้งงบ
 */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val sortOrder: Int,
    val isSystem: Boolean,
    val budgetSatang: Long? = null,
)
