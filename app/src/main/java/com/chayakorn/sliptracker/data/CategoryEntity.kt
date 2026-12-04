package com.chayakorn.sliptracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 1 แถวในตาราง categories = หมวดหมู่ 1 หมวด (F4)
 *
 * ใช้ชื่อหมวดเป็น PrimaryKey โดยตรง (ทางเลือก 2 แบบตาราง) เพื่อให้คอลัมน์ category ใน transactions
 * ยังเป็น String เหมือนเดิม และการเปลี่ยนชื่อจะอัปเดตทั้งตาราง categories และ transactions ใน transaction เดียว
 *
 * @param name ชื่อหมวด (ไม่ซ้ำ)
 * @param sortOrder ลำดับการแสดงผล (น้อยอยู่บน)
 * @param isSystem true = หมวดระบบ ("โอนเข้าบัญชีตัวเอง", "ไม่ระบุ") แก้ชื่อหรือลบไม่ได้
 */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val sortOrder: Int,
    val isSystem: Boolean,
)
