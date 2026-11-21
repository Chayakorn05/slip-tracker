package com.chayakorn.sliptracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * ตัวฐานข้อมูลของแอป (ไฟล์ SQLite ชื่อ slip-tracker.db ในพื้นที่ส่วนตัวของแอป)
 *
 * - entities = มีตารางอะไรบ้าง
 * - version = เลขเวอร์ชันของโครงสร้างตาราง ถ้าวันหลังเพิ่ม/แก้คอลัมน์ ต้องเพิ่มเลขและเขียน Migration
 * - exportSchema = false: ยังไม่เก็บไฟล์ JSON ของโครงสร้างตาราง (ไว้เปิดตอนเริ่มทำ Migration)
 */
@Database(entities = [TransactionEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao

    companion object {
        /** สร้างฐานข้อมูลจริง (เรียกครั้งเดียวทั้งแอป ดู SlipTrackerApp) */
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "slip-tracker.db").build()
    }
}
