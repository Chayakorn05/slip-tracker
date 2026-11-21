package com.chayakorn.sliptracker.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test: รันบน emulator/มือถือจริง (โฟลเดอร์ src/androidTest)
 * เพราะ Room ต้องใช้ SQLite ของ Android จริง
 *
 * รันได้ 2 ทาง:
 * - Android Studio: กด ▶ ข้าง class (ต้องเปิด emulator ไว้)
 * - PowerShell: .\gradlew.bat :app:connectedDebugAndroidTest
 *
 * ใช้ฐานข้อมูลแบบ in-memory: อยู่ในหน่วยความจำ หายเมื่อปิด ไม่ไปยุ่งกับข้อมูลจริงของแอป
 */
@RunWith(AndroidJUnit4::class)
class TransactionDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: TransactionDao
    private lateinit var repository: TransactionRepository

    /** @Before = รันก่อนทุก @Test: สร้างฐานข้อมูลใหม่ว่าง ๆ ทุกครั้ง test จะได้ไม่กระทบกัน */
    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        dao = db.transactionDao()
        repository = TransactionRepository(dao)
    }

    /** @After = รันหลังทุก @Test: ปิดฐานข้อมูล */
    @After
    fun tearDown() {
        db.close()
    }

    private fun tx(slipKey: String, amount: Double, txnTime: Long) =
        TransactionEntity(slipKey = slipKey, txnTime = txnTime, amount = amount)

    // runBlocking = รอให้ suspend fun ทำงานเสร็จ (ใช้ใน test ได้ แต่ห้ามใช้ในโค้ดแอปจริงเพราะบล็อก thread)
    @Test
    fun insertThenFind() = runBlocking {
        val id = dao.insert(tx("qr:A", 50.0, 1_000))
        assertTrue(id > 0)
        assertEquals(50.0, dao.findBySlipKey("qr:A")!!.amount, 0.001)
        assertTrue(dao.existsBySlipKey("qr:A"))
        assertFalse(dao.existsBySlipKey("qr:B"))
        assertNull(dao.findBySlipKey("qr:B"))
    }

    @Test
    fun duplicateSlipKeyIsIgnored() = runBlocking {
        assertTrue(repository.add(tx("qr:A", 50.0, 1_000)) is TransactionRepository.AddResult.Added)
        // slipKey เดิม แต่ยอดต่าง: ต้องไม่ถูกบันทึก และของเดิมต้องไม่ถูกเขียนทับ
        assertEquals(TransactionRepository.AddResult.Duplicate, repository.add(tx("qr:A", 999.0, 2_000)))

        val all = dao.observeAll().first()  // first() = เอาค่าแรกจาก Flow แล้วหยุดฟัง
        assertEquals(1, all.size)
        assertEquals(50.0, all[0].amount, 0.001)
    }

    @Test
    fun observeAllIsNewestFirst() = runBlocking {
        dao.insert(tx("qr:old", 10.0, 1_000))
        dao.insert(tx("qr:new", 20.0, 3_000))
        dao.insert(tx("qr:mid", 30.0, 2_000))

        val keys = dao.observeAll().first().map { it.slipKey }
        assertEquals(listOf("qr:new", "qr:mid", "qr:old"), keys)
    }

    @Test
    fun observeBetweenIncludesStartAndExcludesEnd() = runBlocking {
        dao.insert(tx("qr:before", 1.0, 999))     // ก่อนช่วง
        dao.insert(tx("qr:start", 2.0, 1_000))    // ตรงจุดเริ่ม → ต้องนับ
        dao.insert(tx("qr:inside", 3.0, 1_500))
        dao.insert(tx("qr:end", 4.0, 2_000))      // ตรงจุดสิ้นสุด → ต้องไม่นับ (เป็นของวันถัดไป)

        val keys = dao.observeBetween(1_000, 2_000).first().map { it.slipKey }
        assertEquals(listOf("qr:inside", "qr:start"), keys)
    }

    @Test
    fun updateAndDelete() = runBlocking {
        val id = dao.insert(tx("qr:A", 50.0, 1_000))
        val saved = dao.findById(id)!!

        assertTrue(repository.update(saved.copy(amount = 55.5, category = "อาหาร", note = "แก้แล้ว")))
        val updated = dao.findById(id)!!
        assertEquals(55.5, updated.amount, 0.001)
        assertEquals("อาหาร", updated.category)
        assertEquals("qr:A", updated.slipKey)  // ฟิลด์ที่ไม่ได้แก้ต้องเหมือนเดิม

        assertTrue(repository.delete(updated))
        assertNull(dao.findById(id))
        assertFalse(repository.delete(updated))  // ลบซ้ำ = ไม่เจอแล้ว
    }

    /** epoch millis ของวันเวลาตาม time zone ของเครื่อง (ตรงกับที่ SQL ใช้ 'localtime') */
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        java.time.LocalDateTime.of(y, mo, d, h, mi)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun dailyTotalsGroupByLocalDay() = runBlocking {
        dao.insert(tx("qr:1", 45.0, at(2026, 11, 21, 13, 20)))
        dao.insert(tx("qr:2", 1250.0, at(2026, 11, 21, 23, 59)))
        dao.insert(tx("qr:3", 50.0, at(2026, 11, 20, 0, 1)))

        val totals = dao.observeDailyTotals(at(2026, 11, 1, 0, 0), at(2026, 12, 1, 0, 0)).first()
        assertEquals(
            listOf(
                DailyTotal(day = "2026-11-21", total = 1295.0, count = 2),
                DailyTotal(day = "2026-11-20", total = 50.0, count = 1),
            ),
            totals,
        )
    }

    @Test
    fun categoryTotalsLargestFirst() = runBlocking {
        dao.insert(tx("qr:1", 45.0, 1_000).copy(category = "อาหาร"))
        dao.insert(tx("qr:2", 60.0, 1_100).copy(category = "อาหาร"))
        dao.insert(tx("qr:3", 1250.0, 1_200).copy(category = "เดินทาง"))

        val totals = dao.observeCategoryTotals(0, 10_000).first()
        assertEquals(
            listOf(
                CategoryTotal(category = "เดินทาง", total = 1250.0, count = 1),
                CategoryTotal(category = "อาหาร", total = 105.0, count = 2),
            ),
            totals,
        )
    }
}
