package com.chayakorn.sliptracker.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ทดสอบ [CategoryDao] และ [CategoryRepository] บน Room in-memory (F4)
 */
@RunWith(AndroidJUnit4::class)
class CategoryDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var categoryDao: CategoryDao
    private lateinit var transactionDao: TransactionDao
    private lateinit var categoryRepository: CategoryRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        categoryDao = db.categoryDao()
        transactionDao = db.transactionDao()
        categoryRepository = CategoryRepository(categoryDao)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun tx(slipKey: String, category: String) =
        TransactionEntity(slipKey = slipKey, txnTime = 1_000L, amountSatang = 5_000L, category = category)

    @Test
    fun rename_updatesCategoryRowAndMovesAllTransactions() = runBlocking<Unit> {
        categoryDao.insert(CategoryEntity("กาแฟ", sortOrder = 0, isSystem = false))
        categoryDao.insert(CategoryEntity("อาหาร", sortOrder = 1, isSystem = false))
        transactionDao.insert(tx("qr:1", "กาแฟ"))
        transactionDao.insert(tx("qr:2", "กาแฟ"))
        transactionDao.insert(tx("qr:3", "อาหาร"))

        categoryDao.rename("กาแฟ", "เครื่องดื่ม")

        assertEquals(listOf("เครื่องดื่ม", "อาหาร"), categoryDao.getAll().map { it.name })
        assertEquals("เครื่องดื่ม", transactionDao.findBySlipKey("qr:1")!!.category)
        assertEquals("เครื่องดื่ม", transactionDao.findBySlipKey("qr:2")!!.category)
        assertEquals("อาหาร", transactionDao.findBySlipKey("qr:3")!!.category)
        assertEquals(mapOf("เครื่องดื่ม" to 2, "อาหาร" to 1), categoryDao.observeCounts().first())
    }

    @Test
    fun deleteAndMove_movesTransactionsAndRemovesCategory() = runBlocking<Unit> {
        categoryDao.insert(CategoryEntity("กาแฟ", sortOrder = 0, isSystem = false))
        categoryDao.insert(CategoryEntity("อาหาร", sortOrder = 1, isSystem = false))
        categoryDao.insert(CategoryEntity(UNCATEGORIZED, sortOrder = 2, isSystem = true))
        transactionDao.insert(tx("qr:1", "กาแฟ"))
        transactionDao.insert(tx("qr:2", "กาแฟ"))
        transactionDao.insert(tx("qr:3", "อาหาร"))

        categoryDao.deleteAndMove("กาแฟ", "อาหาร")

        assertEquals(listOf("อาหาร", UNCATEGORIZED), categoryDao.getAll().map { it.name })
        assertEquals("อาหาร", transactionDao.findBySlipKey("qr:1")!!.category)
        assertEquals("อาหาร", transactionDao.findBySlipKey("qr:2")!!.category)
        assertEquals(mapOf("อาหาร" to 3), categoryDao.observeCounts().first())
    }

    @Test
    fun updateOrder_setsSortOrderByIndex() = runBlocking<Unit> {
        categoryDao.insert(CategoryEntity("อาหาร", sortOrder = 0, isSystem = false))
        categoryDao.insert(CategoryEntity("เดินทาง", sortOrder = 1, isSystem = false))
        categoryDao.insert(CategoryEntity("ช้อปปิ้ง", sortOrder = 2, isSystem = false))

        categoryDao.updateOrder(listOf("ช้อปปิ้ง", "อาหาร", "เดินทาง"))

        val result = categoryDao.observeAll().first()
        assertEquals(listOf("ช้อปปิ้ง", "อาหาร", "เดินทาง"), result.map { it.name })
        assertEquals(listOf(0, 1, 2), result.map { it.sortOrder })
    }

    @Test
    fun ensureExists_appendsOnlyMissingCategoriesAtEnd() = runBlocking<Unit> {
        categoryDao.insert(CategoryEntity("อาหาร", sortOrder = 0, isSystem = false))
        categoryDao.insert(CategoryEntity("เดินทาง", sortOrder = 1, isSystem = false))

        categoryDao.ensureExists(listOf("เดินทาง", "กาแฟ", "", "   ", "ช้อปปิ้ง", "กาแฟ"))

        val result = categoryDao.getAll()
        assertEquals(listOf("อาหาร", "เดินทาง", "กาแฟ", "ช้อปปิ้ง"), result.map { it.name })
        assertEquals(listOf(0, 1, 2, 3), result.map { it.sortOrder })
        assertFalse(result[2].isSystem)
        assertFalse(result[3].isSystem)
    }

    @Test
    fun repository_keepsUncategorizedLastAndProtectsSystemCategories() = runBlocking<Unit> {
        categoryDao.insert(CategoryEntity("อาหาร", sortOrder = 0, isSystem = false))
        categoryDao.insert(CategoryEntity(OWN_TRANSFER, sortOrder = 1, isSystem = true))
        categoryDao.insert(CategoryEntity(UNCATEGORIZED, sortOrder = 2, isSystem = true))

        categoryRepository.add("กาแฟ")
        assertEquals(listOf("อาหาร", OWN_TRANSFER, "กาแฟ", UNCATEGORIZED), categoryRepository.getAll().map { it.name })

        // เลื่อน "กาแฟ" ลงไม่ได้เพราะอยู่หน้า "ไม่ระบุ" แล้ว
        categoryRepository.moveDown("กาแฟ")
        assertEquals(listOf("อาหาร", OWN_TRANSFER, "กาแฟ", UNCATEGORIZED), categoryRepository.getAll().map { it.name })

        // เลื่อน "กาแฟ" ขึ้นสลับกับ OWN_TRANSFER ได้ และ "ไม่ระบุ" ยังอยู่ท้ายสุด
        categoryRepository.moveUp("กาแฟ")
        assertEquals(listOf("อาหาร", "กาแฟ", OWN_TRANSFER, UNCATEGORIZED), categoryRepository.getAll().map { it.name })

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { categoryRepository.rename(OWN_TRANSFER, "โอนเงิน") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { categoryRepository.delete(UNCATEGORIZED, "อาหาร") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { categoryRepository.moveUp(UNCATEGORIZED) }
        }
    }
}
