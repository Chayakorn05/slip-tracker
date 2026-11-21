package com.chayakorn.sliptracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * ตัวฐานข้อมูลของแอป (ไฟล์ SQLite ชื่อ slip-tracker.db ในพื้นที่ส่วนตัวของแอป)
 *
 * - entities = มีตารางอะไรบ้าง
 * - version = เลขเวอร์ชันของโครงสร้างตาราง ทุกครั้งที่เพิ่ม/แก้คอลัมน์ ต้องเพิ่มเลข และเขียน Migration
 *   ประวัติ: 1 = MVP (amount เป็น Double), 2 = B3 (amountSatang เป็น Long), 3 = A4 (thumbnailFile)
 * - exportSchema = true: Room เขียนโครงสร้างแต่ละเวอร์ชันเป็น JSON ไว้ที่ app/schemas/ (ต้อง commit)
 */
@Database(entities = [TransactionEntity::class], version = 3, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao

    companion object {
        /** ทุก Migration ของแอป เรียงตามเวอร์ชัน (ใช้ทั้งในแอปจริงและใน MigrationTest) */
        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

        /** สร้างฐานข้อมูลจริง (เรียกครั้งเดียวทั้งแอป ดู SlipTrackerApp) */
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "slip-tracker.db")
                .addMigrations(*ALL_MIGRATIONS)  // * = กระจาย array เป็น argument หลายตัว (เหมือน params ใน C#)
                .build()
    }
}
