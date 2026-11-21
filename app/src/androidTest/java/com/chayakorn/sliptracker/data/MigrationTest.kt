package com.chayakorn.sliptracker.data

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ทดสอบ Migration บน emulator/มือถือ (ต้องใช้ SQLite จริง)
 *
 * MigrationTestHelper สร้างฐานข้อมูล "เวอร์ชันเก่า" จากไฟล์ app/schemas/.../1.json
 * ใส่ข้อมูลแบบเก่าลงไป แล้วรัน Migration และตรวจว่าโครงสร้างหลัง migrate ตรงกับ 2.json ทุกจุด
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test.db"

    // @get:Rule = ตัวช่วยที่ JUnit เตรียมให้ก่อนทุก test และเก็บกวาดหลัง test (ลบไฟล์ฐานข้อมูลทดสอบ)
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    /** ใส่ 1 แถวแบบเวอร์ชัน 1 (amount เป็นบาท ชนิด REAL) */
    private fun insertV1(db: androidx.sqlite.db.SupportSQLiteDatabase, id: Long, slipKey: String, amount: Double) {
        db.execSQL(
            "INSERT INTO transactions (id, slipKey, txnTime, amount, category, receiver, note, imageUri, createdAt) " +
                "VALUES (?, ?, ?, ?, ?, NULL, ?, NULL, ?)",
            arrayOf<Any>(id, slipKey, 1_000L * id, amount, "อาหาร", "note-$id", 99L),
        )
    }

    @Test
    fun migrate1To2_convertsBahtToSatangExactly() {
        // 1. สร้างฐานข้อมูลเวอร์ชัน 1 แล้วใส่ข้อมูล
        helper.createDatabase(dbName, 1).use { db ->
            insertV1(db, 1, "qr:A", 50.0)
            insertV1(db, 2, "qr:B", 1234.56)
            insertV1(db, 3, "qr:C", 0.29)   // Double เก็บเป็น 0.28999... ถ้าไม่ ROUND จะได้ 28 สตางค์ (ผิด)
            insertV1(db, 4, "sha256:D", 0.01)
        }

        // 2. รัน Migration และให้ helper ตรวจโครงสร้างเทียบกับ 2.json (validateDroppedTables = true)
        helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2).use { db ->
            db.query("SELECT id, amountSatang, slipKey, note, createdAt FROM transactions ORDER BY id").use { c ->
                val rows = buildList {
                    while (c.moveToNext()) add(listOf(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getLong(4)))
                }
                assertEquals(
                    listOf(
                        listOf(1L, 5000L, "qr:A", "note-1", 99L),
                        listOf(2L, 123456L, "qr:B", "note-2", 99L),
                        listOf(3L, 29L, "qr:C", "note-3", 99L),
                        listOf(4L, 1L, "sha256:D", "note-4", 99L),
                    ),
                    rows,
                )
            }

            // 3. index กันซ้ำต้องยังทำงาน: ใส่ slipKey เดิมต้องไม่ได้
            assertThrows(SQLiteConstraintException::class.java) {
                db.execSQL(
                    "INSERT INTO transactions (slipKey, txnTime, amountSatang, category, createdAt) VALUES ('qr:A', 1, 1, 'x', 1)",
                )
            }
        }
    }

    @Test
    fun migrate2To3_addsEmptyThumbnailColumnAndKeepsData() {
        helper.createDatabase(dbName, 2).use { db ->
            db.execSQL(
                "INSERT INTO transactions (id, slipKey, txnTime, amountSatang, category, receiver, note, imageUri, createdAt) " +
                    "VALUES (1, 'qr:A', 1000, 5050, 'อาหาร', NULL, 'n', 'content://x', 99)",
            )
        }

        helper.runMigrationsAndValidate(dbName, 3, true, MIGRATION_2_3).use { db ->
            db.query("SELECT amountSatang, slipKey, imageUri, thumbnailFile FROM transactions").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(5050L, c.getLong(0))
                assertEquals("qr:A", c.getString(1))
                assertEquals("content://x", c.getString(2))
                assertTrue(c.isNull(3))  // รายการเก่า: ยังไม่มีรูปย่อ
            }
        }
    }

    @Test
    fun migratedDatabase_opensWithRoomAndDaoWorks() = runBlocking {
        helper.createDatabase(dbName, 1).use { db -> insertV1(db, 7, "qr:Z", 89.0) }

        // เปิดด้วย Room จริง (แบบเดียวกับในแอป) Room จะ migrate เองและตรวจโครงสร้างอีกรอบ
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .build()
        try {
            val dao = db.transactionDao()
            // ผ่านทั้ง 1→2 และ 2→3: ยอดแปลงเป็นสตางค์ และยังไม่มีรูปย่อ
            assertEquals(8900L, dao.findBySlipKey("qr:Z")!!.amountSatang)
            assertNull(dao.findBySlipKey("qr:Z")!!.thumbnailFile)
            assertNull(dao.findBySlipKey("qr:missing"))
        } finally {
            db.close()
        }
    }
}
