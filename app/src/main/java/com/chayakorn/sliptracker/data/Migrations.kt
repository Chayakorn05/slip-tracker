package com.chayakorn.sliptracker.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.chayakorn.sliptracker.domain.DefaultCategories

/**
 * Migration = คำสั่งย้ายข้อมูลจากโครงสร้างตารางเวอร์ชันเก่าไปเวอร์ชันใหม่ โดยไม่ให้ข้อมูลของผู้ใช้หาย
 *
 * ถ้าเปลี่ยนโครงสร้างตาราง (เพิ่ม/ลบ/แก้คอลัมน์) แล้วเพิ่ม version ใน AppDatabase โดยไม่มี Migration
 * Room จะ crash ตอนเปิดแอปบนเครื่องที่มีข้อมูลเก่าอยู่แล้ว
 *
 * ไฟล์ app/schemas/.../1.json และ 2.json คือโครงสร้างของแต่ละเวอร์ชันที่ Room สร้างให้
 * ใช้ดูว่า SQL ข้างล่างต้องเขียนอย่างไรให้ตรงกับที่ Room คาดหวัง และใช้ใน MigrationTest
 */

/**
 * เวอร์ชัน 1 → 2 (B3): `amount REAL` (บาท, Double) → `amountSatang INTEGER` (สตางค์, Long)
 *
 * SQLite แก้ "ชนิด" ของคอลัมน์ตรง ๆ ไม่ได้ จึงใช้วิธีมาตรฐาน 4 ขั้น:
 * 1. สร้างตารางใหม่ตามโครงสร้างเวอร์ชัน 2
 * 2. คัดลอกข้อมูลจากตารางเก่า พร้อมแปลงบาทเป็นสตางค์
 * 3. ลบตารางเก่า แล้วเปลี่ยนชื่อตารางใหม่เป็นชื่อเดิม
 * 4. สร้าง index เดิมขึ้นใหม่ (index ผูกกับตาราง ลบตารางแล้ว index ก็หายไปด้วย)
 *
 * Room รัน migrate() ภายใน transaction ให้อยู่แล้ว ถ้าขั้นไหนพัง ทุกอย่างจะย้อนกลับ ข้อมูลเก่าไม่เสียหาย
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. โครงสร้างต้องตรงกับ createSql ใน schemas/.../2.json ทุกตัวอักษร (ไม่อย่างนั้น Room จะฟ้องตอนตรวจ)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `transactions_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `slipKey` TEXT NOT NULL,
                `txnTime` INTEGER NOT NULL,
                `amountSatang` INTEGER NOT NULL,
                `category` TEXT NOT NULL,
                `receiver` TEXT,
                `note` TEXT,
                `imageUri` TEXT,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        // 2. ROUND ก่อน CAST: Double อย่าง 0.29 อาจเก็บจริงเป็น 0.28999... คูณ 100 ได้ 28.999...
        //    ถ้า CAST ตรง ๆ จะตัดทศนิยมทิ้งเหลือ 28 สตางค์ (ผิด) ปัดก่อนจึงได้ 29 ที่ถูกต้อง
        db.execSQL(
            """
            INSERT INTO `transactions_new`
                (`id`, `slipKey`, `txnTime`, `amountSatang`, `category`, `receiver`, `note`, `imageUri`, `createdAt`)
            SELECT `id`, `slipKey`, `txnTime`, CAST(ROUND(`amount` * 100) AS INTEGER),
                   `category`, `receiver`, `note`, `imageUri`, `createdAt`
            FROM `transactions`
            """.trimIndent(),
        )

        // 3. สลับตาราง
        db.execSQL("DROP TABLE `transactions`")
        db.execSQL("ALTER TABLE `transactions_new` RENAME TO `transactions`")

        // 4. index กันบันทึกซ้ำ
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_slipKey` ON `transactions` (`slipKey`)")
    }
}

/**
 * เวอร์ชัน 2 → 3 (A4): เพิ่มคอลัมน์ `thumbnailFile` (ชื่อไฟล์รูปย่อ)
 *
 * "เพิ่ม" คอลัมน์ง่ายกว่า "แก้" คอลัมน์มาก: ALTER TABLE ADD COLUMN คำสั่งเดียว ไม่ต้องสร้างตารางใหม่
 * แถวเดิมทุกแถวจะได้ค่า NULL ในคอลัมน์ใหม่ (รายการเก่าจึง "ไม่มีรูปย่อ")
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `thumbnailFile` TEXT")
    }
}

/**
 * เติมหมวดเริ่มต้น 8 หมวดลงในตาราง categories
 * ใช้ร่วมกันระหว่าง [MIGRATION_3_4] และ [AppDatabase.SEED_CALLBACK] (ตอนติดตั้งแอปใหม่)
 */
internal fun seedDefaultCategories(db: SupportSQLiteDatabase) {
    DefaultCategories.SEEDS.forEach { seed ->
        db.execSQL(
            "INSERT OR IGNORE INTO `categories` (`name`, `sortOrder`, `isSystem`) VALUES (?, ?, ?)",
            arrayOf<Any>(seed.name, seed.sortOrder, if (seed.isSystem) 1 else 0),
        )
    }
}

/**
 * เวอร์ชัน 3 → 4 (F4): เพิ่มตาราง `categories` สำหรับจัดการหมวดเอง
 *
 * 1. สร้างตาราง `categories` ให้ตรงกับโครงสร้างของ [CategoryEntity]
 * 2. เติมหมวดเริ่มต้น 8 หมวด (7 หมวดเดิม + "ไม่ระบุ")
 * 3. เก็บหมวดที่มีอยู่ใน `transactions` แล้วไม่อยู่ในค่าเริ่มต้น (เช่น จากไฟล์สำรองเก่า) มาต่อท้ายด้วย `isSystem = 0`
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `isSystem` INTEGER NOT NULL, PRIMARY KEY(`name`))",
        )
        seedDefaultCategories(db)

        val defaultNames = DefaultCategories.ALL_NAMES.toSet()
        val orphans = buildList {
            db.query("SELECT DISTINCT `category` FROM `transactions` WHERE TRIM(`category`) != '' ORDER BY `category`").use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    if (name !in defaultNames) add(name)
                }
            }
        }
        orphans.forEachIndexed { index, name ->
            db.execSQL(
                "INSERT OR IGNORE INTO `categories` (`name`, `sortOrder`, `isSystem`) VALUES (?, ?, 0)",
                arrayOf<Any>(name, DefaultCategories.SEEDS.size + index),
            )
        }
    }
}

/**
 * เวอร์ชัน 4 → 5 (F5): เพิ่มคอลัมน์ `budgetSatang` (nullable) ในตาราง `categories` สำหรับงบรายหมวด
 *
 * แถวหมวดเดิมทั้งหมดจะได้ค่า NULL (ยังไม่ได้ตั้งงบ)
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `categories` ADD COLUMN `budgetSatang` INTEGER")
    }
}
