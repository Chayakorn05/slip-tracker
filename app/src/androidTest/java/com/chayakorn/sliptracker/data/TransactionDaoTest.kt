package com.chayakorn.sliptracker.data

import androidx.room.Room
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.ReceiverCategory
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import java.time.ZoneId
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

    /** amountSatang = ยอดเงินหน่วยสตางค์ เช่น 5000L = 50.00 บาท */
    private fun tx(slipKey: String, amountSatang: Long, txnTime: Long) =
        TransactionEntity(slipKey = slipKey, txnTime = txnTime, amountSatang = amountSatang)

    // runBlocking = รอให้ suspend fun ทำงานเสร็จ (ใช้ใน test ได้ แต่ห้ามใช้ในโค้ดแอปจริงเพราะบล็อก thread)
    @Test
    fun insertThenFind() = runBlocking {
        val id = dao.insert(tx("qr:A", 5000L, 1_000))
        assertTrue(id > 0)
        assertEquals(5000L, dao.findBySlipKey("qr:A")!!.amountSatang)
        assertTrue(dao.existsBySlipKey("qr:A"))
        assertFalse(dao.existsBySlipKey("qr:B"))
        assertNull(dao.findBySlipKey("qr:B"))
    }

    @Test
    fun duplicateSlipKeyIsIgnored() = runBlocking {
        assertTrue(repository.add(tx("qr:A", 5000L, 1_000)) is TransactionRepository.AddResult.Added)
        // slipKey เดิม แต่ยอดต่าง: ต้องไม่ถูกบันทึก และของเดิมต้องไม่ถูกเขียนทับ
        assertEquals(TransactionRepository.AddResult.Duplicate, repository.add(tx("qr:A", 99900L, 2_000)))

        val all = dao.observeAll().first()  // first() = เอาค่าแรกจาก Flow แล้วหยุดฟัง
        assertEquals(1, all.size)
        assertEquals(5000L, all[0].amountSatang)
    }

    @Test
    fun observeAllIsNewestFirst() = runBlocking {
        dao.insert(tx("qr:old", 1000L, 1_000))
        dao.insert(tx("qr:new", 2000L, 3_000))
        dao.insert(tx("qr:mid", 3000L, 2_000))

        val keys = dao.observeAll().first().map { it.slipKey }
        assertEquals(listOf("qr:new", "qr:mid", "qr:old"), keys)
    }

    @Test
    fun observeBetweenIncludesStartAndExcludesEnd() = runBlocking {
        dao.insert(tx("qr:before", 100L, 999))     // ก่อนช่วง
        dao.insert(tx("qr:start", 200L, 1_000))    // ตรงจุดเริ่ม → ต้องนับ
        dao.insert(tx("qr:inside", 300L, 1_500))
        dao.insert(tx("qr:end", 400L, 2_000))      // ตรงจุดสิ้นสุด → ต้องไม่นับ (เป็นของวันถัดไป)

        val keys = dao.observeBetween(1_000, 2_000).first().map { it.slipKey }
        assertEquals(listOf("qr:inside", "qr:start"), keys)
    }

    @Test
    fun updateAndDelete() = runBlocking {
        val id = dao.insert(tx("qr:A", 5000L, 1_000))
        val saved = dao.findById(id)!!

        assertTrue(repository.update(saved.copy(amountSatang = 5550L, category = "อาหาร", note = "แก้แล้ว")))
        val updated = dao.findById(id)!!
        assertEquals(5550L, updated.amountSatang)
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
        dao.insert(tx("qr:1", 4500L, at(2026, 11, 21, 13, 20)))
        dao.insert(tx("qr:2", 125000L, at(2026, 11, 21, 23, 59)))
        dao.insert(tx("qr:3", 5000L, at(2026, 11, 20, 0, 1)))

        val totals = dao.observeDailyTotals(at(2026, 11, 1, 0, 0), at(2026, 12, 1, 0, 0), OWN_TRANSFER).first()
        assertEquals(
            listOf(
                DailyTotal(day = "2026-11-21", totalSatang = 129500L, count = 2),
                DailyTotal(day = "2026-11-20", totalSatang = 5000L, count = 1),
            ),
            totals,
        )
    }

    @Test
    fun categoryTotalsLargestFirst() = runBlocking {
        dao.insert(tx("qr:1", 4500L, 1_000).copy(category = "อาหาร"))
        dao.insert(tx("qr:2", 6000L, 1_100).copy(category = "อาหาร"))
        dao.insert(tx("qr:3", 125000L, 1_200).copy(category = "เดินทาง"))

        val totals = dao.observeCategoryTotals(0, 10_000).first()
        assertEquals(
            listOf(
                CategoryTotal(category = "เดินทาง", totalSatang = 125000L, count = 1),
                CategoryTotal(category = "อาหาร", totalSatang = 10500L, count = 2),
            ),
            totals,
        )
    }

    /** ยอดรวมของช่วงเวลา (งบ C6): ช่วงว่างต้องได้ 0 ไม่ใช่ NULL และนับแบบ [start, end) */
    @Test
    fun totalBetweenSumsRangeAndIsZeroWhenEmpty() = runBlocking<Unit> {
        assertEquals(0L, dao.totalBetween(0, 10_000, OWN_TRANSFER))
        assertEquals(0L, dao.observeTotalBetween(0, 10_000, OWN_TRANSFER).first())

        dao.insert(tx("qr:before", 100L, 999))
        dao.insert(tx("qr:start", 5000L, 1_000))   // ตรงจุดเริ่ม: นับ
        dao.insert(tx("qr:mid", 2550L, 1_500))
        dao.insert(tx("qr:end", 700L, 2_000))      // ตรงจุดจบ: ไม่นับ

        assertEquals(7550L, dao.totalBetween(1_000, 2_000, OWN_TRANSFER))
        assertEquals(7550L, dao.observeTotalBetween(1_000, 2_000, OWN_TRANSFER).first())
    }

    /** โอนเข้าบัญชีตัวเองไม่นับในยอดรวมและยอดรายวัน แต่ยังอยู่ในยอดแยกหมวด (เพื่อแสดงแยก) */
    @Test
    fun ownTransfersAreExcludedFromSpendingTotals() = runBlocking<Unit> {
        dao.insert(tx("qr:food", 4500L, at(2026, 11, 21, 12, 0)).copy(category = "อาหาร"))
        dao.insert(tx("qr:save", 500000L, at(2026, 11, 21, 18, 0)).copy(category = OWN_TRANSFER))
        dao.insert(tx("qr:save2", 100000L, at(2026, 11, 22, 9, 0)).copy(category = OWN_TRANSFER))
        val start = at(2026, 11, 1, 0, 0)
        val end = at(2026, 12, 1, 0, 0)

        assertEquals(4500L, dao.totalBetween(start, end, OWN_TRANSFER))
        assertEquals(4500L, dao.observeTotalBetween(start, end, OWN_TRANSFER).first())
        // วันที่ 22 มีแต่โอนเข้าบัญชีตัวเอง จึงไม่มีในยอดรายวันเลย
        assertEquals(
            listOf(DailyTotal(day = "2026-11-21", totalSatang = 4500L, count = 1)),
            dao.observeDailyTotals(start, end, OWN_TRANSFER).first(),
        )
        assertEquals(
            listOf(
                CategoryTotal(category = OWN_TRANSFER, totalSatang = 600000L, count = 2),
                CategoryTotal(category = "อาหาร", totalSatang = 4500L, count = 1),
            ),
            dao.observeCategoryTotals(start, end).first(),
        )
    }

    /** ประวัติผู้รับ → หมวด (C4): ใหม่สุดอยู่บน ข้ามรายการที่ไม่มีผู้รับหรือหมวดเป็น "ไม่ระบุ" */
    @Test
    fun receiverCategoryHistoryReturnsNewestCategorizedEntriesFirst() = runBlocking<Unit> {
        dao.insert(tx("qr:1", 4500L, 1_000).copy(receiver = "ร้านป้าแดง", category = "อาหาร", createdAt = 100))
        dao.insert(tx("qr:2", 6000L, 2_000).copy(receiver = "ร้านป้าแดง", category = "เดินทาง", createdAt = 300))
        dao.insert(tx("qr:3", 5000L, 3_000).copy(receiver = "ร้านไม่ระบุ", category = UNCATEGORIZED, createdAt = 400))
        dao.insert(tx("qr:4", 5000L, 4_000).copy(receiver = null, category = "อาหาร", createdAt = 500))
        dao.insert(tx("qr:5", 5000L, 5_000).copy(receiver = "   ", category = "อาหาร", createdAt = 600))

        assertEquals(
            listOf(
                ReceiverCategory("ร้านป้าแดง", "เดินทาง"),
                ReceiverCategory("ร้านป้าแดง", "อาหาร"),
            ),
            repository.receiverCategoryHistory(),
        )
    }

    /** รายการรอเลือกหมวด (E1): นับเฉพาะ "ไม่ระบุ" และเรียงจากใหม่สุดไปเก่าสุด */
    @Test
    fun uncategorizedCountAndList_observeNewestFirstAndUpdateOnCategorize() = runBlocking<Unit> {
        val idOld = dao.insert(tx("qr:u1", 4500L, 1_000).copy(category = UNCATEGORIZED))
        val idNew = dao.insert(tx("qr:u2", 6000L, 3_000).copy(category = UNCATEGORIZED))
        dao.insert(tx("qr:cat", 8000L, 4_000).copy(category = "อาหาร"))

        assertEquals(2, repository.observeUncategorizedCount().first())
        assertEquals(listOf("qr:u2", "qr:u1"), repository.observeUncategorized().first().map { it.slipKey })

        // เลือกหมวดให้รายการแรก → จำนวนลดลงและหายจากรายการรอเลือกหมวดทันที
        val target = dao.findById(idNew)!!
        assertTrue(repository.update(target.copy(category = "เดินทาง")))

        assertEquals(1, repository.observeUncategorizedCount().first())
        assertEquals(listOf(idOld), repository.observeUncategorized().first().map { it.id })
    }

    /** ยอดรายเดือนของ 1 ปี (F6): จัดกลุ่มตามเดือนท้องถิ่น, เรียง ม.ค.→ธ.ค., และไม่นับโอนเข้าบัญชีตัวเอง */
    @Test
    fun monthlyTotalsGroupByLocalMonthAndExcludeOwnTransfer() = runBlocking<Unit> {
        // นอกปี 2026 (ต้องไม่ถูกนับ)
        dao.insert(tx("qr:prevYear", 9000L, at(2025, 12, 31, 23, 59)).copy(category = "อาหาร"))
        dao.insert(tx("qr:nextYear", 9000L, at(2027, 1, 1, 0, 0)).copy(category = "อาหาร"))

        // เดือน ม.ค. 2026: รายจ่าย 2 รายการ + โอนเข้าบัญชีตัวเอง 1 รายการ (ต้องตัดโอนทิ้ง)
        dao.insert(tx("qr:jan1", 4500L, at(2026, 1, 1, 0, 0)).copy(category = "อาหาร"))
        dao.insert(tx("qr:jan2", 5500L, at(2026, 1, 20, 12, 30)).copy(category = "เดินทาง"))
        dao.insert(tx("qr:janOwn", 500_000L, at(2026, 1, 25, 9, 0)).copy(category = OWN_TRANSFER))

        // เดือน ก.พ. 2026: มีแต่โอนเข้าบัญชีตัวเอง → ต้องไม่ปรากฏในผลลัพธ์
        dao.insert(tx("qr:febOwn", 300_000L, at(2026, 2, 14, 10, 0)).copy(category = OWN_TRANSFER))

        // เดือน พ.ย. 2026: รายจ่าย 1 รายการ
        dao.insert(tx("qr:nov1", 120_000L, at(2026, 11, 30, 23, 59)).copy(category = "ช้อปปิ้ง"))

        val range = TimeRange.ofYear(2026, ZoneId.systemDefault())
        val expected = listOf(
            MonthlyTotal(month = "2026-01", totalSatang = 10_000L, count = 2),
            MonthlyTotal(month = "2026-11", totalSatang = 120_000L, count = 1),
        )

        assertEquals(expected, dao.observeMonthlyTotals(range.start, range.endExclusive, OWN_TRANSFER).first())
        assertEquals(expected, repository.observeMonthlyTotals(range).first())
    }
}
