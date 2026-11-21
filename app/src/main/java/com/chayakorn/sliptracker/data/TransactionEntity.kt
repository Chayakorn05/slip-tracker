package com.chayakorn.sliptracker.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 1 แถวในตาราง transactions = รายจ่าย 1 รายการ (ตาม CONCEPT หัวข้อ 5)
 *
 * @Entity = บอก Room ว่าคลาสนี้คือตาราง แต่ละ property คือคอลัมน์
 * indices unique บน slipKey = ฐานข้อมูลจะไม่ยอมให้มี slipKey ซ้ำ (กันบันทึกสลิปเดิมสองครั้ง)
 *
 * ชื่อคลาสไม่ใช้ "Transaction" ตาม CONCEPT เพราะชนกับ annotation @Transaction ของ Room
 * (ใช้กำหนดว่าหลายคำสั่ง SQL ต้องสำเร็จพร้อมกัน) จะสับสนเวลา import
 */
@Entity(
    tableName = "transactions",
    indices = [Index(value = ["slipKey"], unique = true)],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,  // 0 = ให้ฐานข้อมูลสร้างเลขให้
    val slipKey: String,          // "qr:..." หรือ "sha256:..." ใช้กันบันทึกซ้ำ
    val txnTime: Long,            // epoch millis (มิลลิวินาทีนับจาก 1 ม.ค. 1970 UTC)
    val amountSatang: Long,       // ยอดเงินหน่วยสตางค์ เช่น 50.50 บาท = 5050 (B3: เดิมเป็น amount: Double)
    val category: String = "ไม่ระบุ",
    val receiver: String? = null, // v1 ยังไม่อ่านชื่อผู้รับ
    val note: String? = null,
    val imageUri: String? = null, // Uri จาก Photo Picker เป็นสิทธิ์ชั่วคราว อาจเปิดไม่ได้ภายหลัง
    val createdAt: Long = System.currentTimeMillis(),
    // A4 (version 3): ชื่อไฟล์รูปย่อใน filesDir/thumbnails/ (null = ไม่มี เช่น รายการที่บันทึกก่อนมีฟีเจอร์นี้)
    // ต้องอยู่ท้ายสุด เพราะ ALTER TABLE ADD COLUMN ของ SQLite เพิ่มคอลัมน์ต่อท้ายตารางเสมอ
    val thumbnailFile: String? = null,
)
