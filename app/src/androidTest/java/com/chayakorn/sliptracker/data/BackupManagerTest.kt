package com.chayakorn.sliptracker.data

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chayakorn.sliptracker.domain.DefaultCategories
import com.chayakorn.sliptracker.domain.HiddenRecurring
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * ทดสอบ BackupManager (C1) ครบวงจร: สำรอง → ล้างข้อมูล → กู้คืน
 * ใช้ไฟล์ใน cache ของแอปทดสอบแทนไฟล์ที่ผู้ใช้เลือก (Uri.fromFile ใช้กับ ContentResolver ได้เหมือนกัน)
 *
 * runBlocking<Unit> = บังคับให้ test คืนค่า Unit (void) เสมอ ถ้าบรรทัดสุดท้ายคืนค่าอื่น (เช่น File.delete() คืน Boolean)
 * JUnit จะไม่ยอมรัน และฟ้องว่า "Method ... should be void"
 */
@RunWith(AndroidJUnit4::class)
class BackupManagerTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    // โฟลเดอร์รูปย่อของ test เอง (ไม่ใช่ filesDir/thumbnails ของแอปจริง ที่ test เคยลบทิ้งทุกครั้งที่รัน)
    private val thumbnailsDir = File(context.cacheDir, "test-thumbnails-backup")
    private val backupFile = File(context.cacheDir, "test-backup.zip")
    private val settings = SettingsRepository(context)
    private lateinit var db: AppDatabase
    private lateinit var repository: TransactionRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var manager: BackupManager

    /** สร้างฐานข้อมูลว่างใหม่ (จำลองการติดตั้งแอปใหม่บนเครื่องใหม่) */
    private fun freshDatabase() {
        if (::db.isInitialized) db.close()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.SEED_CALLBACK)
            .build()
        val store = ThumbnailStore(context, thumbnailsDir)
        repository = TransactionRepository(db.transactionDao(), store)
        categoryRepository = CategoryRepository(db.categoryDao())
        manager = BackupManager(context, repository, store, settings, categoryRepository)
    }

    // ค่าตั้งค่าใน DataStore ใช้ไฟล์เดียวกับแอปจริง จึงจำค่าเดิมไว้แล้วคืนให้หลัง test
    private var budgetBeforeTest: Long? = null
    private var hiddenRecurringBeforeTest: Set<HiddenRecurring> = emptySet()

    @Before
    fun setUp() = runBlocking<Unit> {
        budgetBeforeTest = settings.getMonthlyBudget()
        hiddenRecurringBeforeTest = settings.getHiddenRecurring()
        thumbnailsDir.deleteRecursively()
        backupFile.delete()
        settings.setMonthlyBudget(null)
        settings.setHiddenRecurring(emptySet())
        freshDatabase()
    }

    @After
    fun tearDown() = runBlocking<Unit> {
        db.close()
        thumbnailsDir.deleteRecursively()
        backupFile.delete()
        settings.setMonthlyBudget(budgetBeforeTest)
        settings.setHiddenRecurring(hiddenRecurringBeforeTest)
    }

    private fun slipImage(): Uri {
        val file = File(context.cacheDir, "slip.png")
        val bmp = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    @Test
    fun backupThenRestoreOnEmptyDevice_bringsBackRowsAndThumbnails() = runBlocking<Unit> {
        repository.add(
            TransactionEntity(slipKey = "qr:A", txnTime = 1_000, amountSatang = 8900, category = "อาหาร", note = "ข้าว, ไข่"),
            sourceImage = slipImage(),
        )
        repository.add(TransactionEntity(slipKey = "sha256:B", txnTime = 2_000, amountSatang = 13550, category = "เดินทาง"))

        assertEquals(2, manager.backup(Uri.fromFile(backupFile)))
        assertTrue(backupFile.length() > 0)

        // จำลองเครื่องใหม่: ฐานข้อมูลว่าง และไม่มีรูปย่อเลย
        freshDatabase()
        thumbnailsDir.deleteRecursively()

        assertEquals(BackupManager.RestoreResult(added = 2, skipped = 0), manager.restore(Uri.fromFile(backupFile)))

        val a = repository.findBySlipKey("qr:A")!!
        assertEquals(8900L, a.amountSatang)
        assertEquals("ข้าว, ไข่", a.note)
        assertNotNull(repository.thumbnailOf(a))  // รูปย่อกลับมาด้วย
        assertEquals(13550L, repository.findBySlipKey("sha256:B")!!.amountSatang)
    }

    @Test
    fun restoringTwiceDoesNotDuplicate() = runBlocking<Unit> {
        repository.add(TransactionEntity(slipKey = "qr:A", txnTime = 1_000, amountSatang = 100))
        manager.backup(Uri.fromFile(backupFile))

        // กู้คืนทับข้อมูลที่มีอยู่แล้ว: ต้องข้ามทั้งหมด
        assertEquals(BackupManager.RestoreResult(added = 0, skipped = 1), manager.restore(Uri.fromFile(backupFile)))
        assertEquals(1, repository.getAll().size)
    }

    @Test
    fun notABackupFileIsRejected() {
        ZipOutputStream(backupFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("photo.jpg"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { manager.restore(Uri.fromFile(backupFile)) }
        }
    }

    @Test
    fun exportCsvWritesReadableRows() = runBlocking<Unit> {
        repository.add(TransactionEntity(slipKey = "qr:A", txnTime = 1_000, amountSatang = 4550, category = "อาหาร"))
        val csvFile = File(context.cacheDir, "export.csv")
        assertEquals(1, manager.exportCsv(Uri.fromFile(csvFile)))

        val lines = csvFile.readText(Charsets.UTF_8).lines()
        assertEquals("﻿วันที่,เวลา,ยอดเงิน (บาท),หมวด,หมายเหตุ", lines[0])
        assertTrue(lines[1].endsWith(",45.50,อาหาร,"))
        csvFile.delete()
    }

    @Test
    fun backupThenRestoreOnEmptyDevice_restoresMonthlyBudget() = runBlocking<Unit> {
        settings.setMonthlyBudget(700_000L)
        repository.add(TransactionEntity(slipKey = "qr:A", txnTime = 1_000, amountSatang = 5000))

        manager.backup(Uri.fromFile(backupFile))

        // จำลองเครื่องใหม่: ล้างทั้งฐานข้อมูลและงบที่ตั้งไว้
        freshDatabase()
        settings.setMonthlyBudget(null)

        val result = manager.restore(Uri.fromFile(backupFile))
        assertEquals(
            BackupManager.RestoreResult(
                added = 1,
                skipped = 0,
                budgetStatus = BackupManager.BudgetRestoreStatus.RESTORED,
                restoredBudgetSatang = 700_000L,
            ),
            result,
        )
        assertEquals(700_000L, settings.getMonthlyBudget())
    }

    @Test
    fun restoreDoesNotOverwriteExistingBudget() = runBlocking<Unit> {
        settings.setMonthlyBudget(700_000L)
        repository.add(TransactionEntity(slipKey = "qr:A", txnTime = 1_000, amountSatang = 5000))
        manager.backup(Uri.fromFile(backupFile))

        // เครื่องปัจจุบันตั้งงบใหม่ไว้แล้ว ต้องไม่ถูกไฟล์สำรองเขียนทับ
        freshDatabase()
        settings.setMonthlyBudget(500_000L)

        val result = manager.restore(Uri.fromFile(backupFile))
        assertEquals(
            BackupManager.RestoreResult(
                added = 1,
                skipped = 0,
                budgetStatus = BackupManager.BudgetRestoreStatus.KEPT_EXISTING,
                restoredBudgetSatang = null,
            ),
            result,
        )
        assertEquals(500_000L, settings.getMonthlyBudget())
    }

    @Test
    fun legacyBackupWithoutBudgetRestoresCleanly() = runBlocking<Unit> {
        val tx = TransactionEntity(slipKey = "qr:OLD", txnTime = 1_000, amountSatang = 9900, category = "อาหาร")
        ZipOutputStream(backupFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("slip-tracker-backup.txt"))
            zip.write("app=Slip Tracker\nformat=1\ncount=1\n".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("transactions.csv"))
            zip.write(BackupCodec.encodeBackup(listOf(tx)).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val result = manager.restore(Uri.fromFile(backupFile))
        assertEquals(
            BackupManager.RestoreResult(
                added = 1,
                skipped = 0,
                budgetStatus = BackupManager.BudgetRestoreStatus.NONE,
                restoredBudgetSatang = null,
            ),
            result,
        )
        assertEquals(null, settings.getMonthlyBudget())
        assertEquals(9900L, repository.findBySlipKey("qr:OLD")!!.amountSatang)
    }

    @Test
    fun backupThenRestore_bringsBackCustomCategoriesAndMergesWithExisting() = runBlocking<Unit> {
        categoryRepository.add("กาแฟ")
        categoryRepository.add("ชา")  // หมวดที่ยังไม่มีรายการ ก็ต้องถูกสำรองกลับมาด้วย
        repository.add(TransactionEntity(slipKey = "qr:CAT1", txnTime = 1_000, amountSatang = 6500, category = "กาแฟ"))

        manager.backup(Uri.fromFile(backupFile))

        // จำลองเครื่องใหม่ที่มีหมวดของตัวเองอยู่แล้ว ("ของขวัญ") → ต้องรวมกันโดยไม่ลบของเดิม
        freshDatabase()
        categoryRepository.add("ของขวัญ")

        val result = manager.restore(Uri.fromFile(backupFile))
        assertEquals(1, result.added)

        val restoredNames = categoryRepository.getAll().map { it.name }
        assertTrue("ของขวัญ" in restoredNames)
        assertTrue("กาแฟ" in restoredNames)
        assertTrue("ชา" in restoredNames)
        assertTrue(DefaultCategories.ALL_NAMES.all { it in restoredNames })
        assertEquals(UNCATEGORIZED, restoredNames.last())
        assertEquals("กาแฟ", repository.findBySlipKey("qr:CAT1")!!.category)
    }

    @Test
    fun legacyBackupWithoutCategoriesTxt_createsCategoriesForRestoredRows() = runBlocking<Unit> {
        val txCustom = TransactionEntity(slipKey = "qr:OLD_CUSTOM", txnTime = 1_000, amountSatang = 7500, category = "กาแฟ")
        val txFood = TransactionEntity(slipKey = "qr:OLD_FOOD", txnTime = 2_000, amountSatang = 5000, category = "อาหาร")
        ZipOutputStream(backupFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("slip-tracker-backup.txt"))
            zip.write("app=Slip Tracker\nformat=1\ncount=2\n".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("transactions.csv"))
            zip.write(BackupCodec.encodeBackup(listOf(txCustom, txFood)).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val result = manager.restore(Uri.fromFile(backupFile))
        assertEquals(2, result.added)

        val categories = categoryRepository.getAll()
        val coffee = categories.firstOrNull { it.name == "กาแฟ" }
        assertNotNull(coffee)
        assertEquals(false, coffee!!.isSystem)
        assertEquals(UNCATEGORIZED, categories.last().name)
    }

    @Test
    fun backupThenRestore_bringsBackCategoryBudgets() = runBlocking<Unit> {
        categoryRepository.add("กาแฟ")
        categoryRepository.setBudget("อาหาร", 300_000L)
        categoryRepository.setBudget("กาแฟ", 150_000L)
        repository.add(TransactionEntity(slipKey = "qr:CATBUD1", txnTime = 1_000, amountSatang = 5_000, category = "กาแฟ"))

        manager.backup(Uri.fromFile(backupFile))

        freshDatabase()
        val result = manager.restore(Uri.fromFile(backupFile))
        assertEquals(1, result.added)

        val byName = categoryRepository.getAll().associateBy { it.name }
        assertEquals(300_000L, byName["อาหาร"]?.budgetSatang)
        assertEquals(150_000L, byName["กาแฟ"]?.budgetSatang)
        assertNull(byName["เดินทาง"]?.budgetSatang)
    }

    @Test
    fun restore_doesNotOverwriteExistingCategoryBudget_andIgnoresUnknownOrSystemEntries() = runBlocking<Unit> {
        categoryRepository.add("กาแฟ")
        categoryRepository.setBudget("อาหาร", 300_000L)
        categoryRepository.setBudget("กาแฟ", 150_000L)
        manager.backup(Uri.fromFile(backupFile))

        // เครื่องปัจจุบันตั้งงบหมวด "อาหาร" ไว้แล้ว (500,000) แต่ "กาแฟ" ยังไม่ได้ตั้งงบ
        freshDatabase()
        categoryRepository.add("กาแฟ")
        categoryRepository.setBudget("อาหาร", 500_000L)

        manager.restore(Uri.fromFile(backupFile))

        val byName = categoryRepository.getAll().associateBy { it.name }
        assertEquals(500_000L, byName["อาหาร"]?.budgetSatang)
        assertEquals(150_000L, byName["กาแฟ"]?.budgetSatang)

        // ทดสอบไฟล์สำรองที่มีหมวดไม่รู้จัก, หมวดระบบ, และบรรทัดผิดรูปแบบใน category_budgets.txt
        ZipOutputStream(backupFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("slip-tracker-backup.txt"))
            zip.write("app=Slip Tracker\nformat=1\ncount=0\n".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("transactions.csv"))
            zip.write(BackupCodec.encodeBackup(emptyList()).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("category_budgets.txt"))
            zip.write(
                (
                    "ไม่มีหมวดนี้\t100000\n" +
                        "$OWN_TRANSFER\t200000\n" +
                        "$UNCATEGORIZED\t300000\n" +
                        "badline\n" +
                        "เดินทาง\t250000\n"
                    ).toByteArray(Charsets.UTF_8),
            )
            zip.closeEntry()
        }

        manager.restore(Uri.fromFile(backupFile))
        val after = categoryRepository.getAll().associateBy { it.name }
        assertNull(after["ไม่มีหมวดนี้"])
        assertNull(after[OWN_TRANSFER]?.budgetSatang)
        assertNull(after[UNCATEGORIZED]?.budgetSatang)
        assertEquals(250_000L, after["เดินทาง"]?.budgetSatang)
    }

    @Test
    fun backupThenRestore_bringsBackHiddenRecurringAndUnionsWithExisting() = runBlocking<Unit> {
        val fromBackup = HiddenRecurring("หอพักสุขใจ", 25_000L)
        val localExisting = HiddenRecurring("ร้านกาแฟมุมตึก", 6_500L)
        settings.hideRecurring(fromBackup)
        repository.add(TransactionEntity(slipKey = "qr:REC1", txnTime = 1_000, amountSatang = 25_000))

        manager.backup(Uri.fromFile(backupFile))

        // จำลองเครื่องใหม่ที่มีรายการซ่อนของตัวเองอยู่แล้ว → ต้องรวมกันแบบ union ไม่ลบของเดิม
        freshDatabase()
        settings.setHiddenRecurring(setOf(localExisting))

        val result = manager.restore(Uri.fromFile(backupFile))
        assertEquals(1, result.added)
        assertEquals(setOf(fromBackup, localExisting), settings.getHiddenRecurring())
    }

    @Test
    fun legacyBackupWithoutRecurringHidden_andMalformedLines_restoreCleanly() = runBlocking<Unit> {
        val existing = HiddenRecurring("ร้านกาแฟมุมตึก", 6_500L)
        settings.setHiddenRecurring(setOf(existing))

        // 1) ไฟล์สำรองรุ่นเก่าที่ไม่มี recurring_hidden.txt
        ZipOutputStream(backupFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("slip-tracker-backup.txt"))
            zip.write("app=Slip Tracker\nformat=1\ncount=0\n".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("transactions.csv"))
            zip.write(BackupCodec.encodeBackup(emptyList()).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        manager.restore(Uri.fromFile(backupFile))
        assertEquals(setOf(existing), settings.getHiddenRecurring())

        // 2) ไฟล์สำรองที่มีทั้งบรรทัดผิดรูปแบบและบรรทัดที่ใช้ได้ใน recurring_hidden.txt
        ZipOutputStream(backupFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("slip-tracker-backup.txt"))
            zip.write("app=Slip Tracker\nformat=1\ncount=0\n".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("transactions.csv"))
            zip.write(BackupCodec.encodeBackup(emptyList()).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("recurring_hidden.txt"))
            zip.write("badline\nzero\t0\nstreambox\t41900\n".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        manager.restore(Uri.fromFile(backupFile))
        assertEquals(
            setOf(existing, HiddenRecurring("streambox", 41_900L)),
            settings.getHiddenRecurring(),
        )
    }
}
