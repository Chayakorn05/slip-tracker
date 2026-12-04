package com.chayakorn.sliptracker.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * ทดสอบว่า Repository ดูแลรูปย่อถูกต้อง (A4): สร้างตอนบันทึก, ไม่ทิ้งไฟล์ขยะตอนซ้ำ, ลบตอนลบรายการ
 * ใช้ฐานข้อมูล in-memory และไฟล์รูปที่สร้างขึ้นใน cache ของแอปทดสอบ
 */
@RunWith(AndroidJUnit4::class)
class ThumbnailRepositoryTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AppDatabase
    private lateinit var repository: TransactionRepository
    private lateinit var thumbnailsDir: File
    private lateinit var sourceImage: Uri

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        // โฟลเดอร์รูปย่อของ test เอง ไม่แตะ filesDir/thumbnails ของแอปจริง
        thumbnailsDir = File(context.cacheDir, "test-thumbnails-repo").apply { deleteRecursively() }
        repository = TransactionRepository(db.transactionDao(), ThumbnailStore(context, thumbnailsDir))

        // สร้างรูปจำลองขนาดเท่าสลิปจริง (1080 x 2400) เป็นไฟล์ PNG
        val file = File(context.cacheDir, "test-slip.png")
        val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        sourceImage = Uri.fromFile(file)
    }

    @After
    fun tearDown() {
        db.close()
        thumbnailsDir.deleteRecursively()
    }

    private fun tx(slipKey: String) = TransactionEntity(slipKey = slipKey, txnTime = 1_000, amountSatang = 5000)

    private fun thumbnailCount() = thumbnailsDir.listFiles()?.size ?: 0

    @Test
    fun addCreatesResizedThumbnail_deleteRemovesIt() = runBlocking<Unit> {
        val result = repository.add(tx("qr:A"), sourceImage = sourceImage)
        assertTrue(result is TransactionRepository.AddResult.Added)

        val saved = repository.findBySlipKey("qr:A")!!
        val file = repository.thumbnailOf(saved)
        assertNotNull(file)
        assertTrue(file!!.exists())

        // ย่อแล้ว: ด้านยาวไม่เกิน 1280 และคงสัดส่วน (1080 x 2400 → 576 x 1280)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        assertEquals(576, bounds.outWidth)
        assertEquals(1280, bounds.outHeight)

        // B4: ลบแล้วไฟล์ยังอยู่ (เผื่อกดเลิกทำ) จนกว่าจะ commitDelete
        assertTrue(repository.delete(saved))
        assertTrue(file.exists())
        repository.commitDelete()
        assertFalse(file.exists())
    }

    @Test
    fun undoDeleteBringsBackSameRowAndThumbnail() = runBlocking<Unit> {
        repository.add(tx("qr:A"), sourceImage = sourceImage)
        val saved = repository.findBySlipKey("qr:A")!!
        val file = repository.thumbnailOf(saved)!!

        repository.delete(saved)
        assertNull(repository.findBySlipKey("qr:A"))

        assertTrue(repository.undoDelete())
        val restored = repository.findBySlipKey("qr:A")!!
        assertEquals(saved, restored)          // id, slipKey, ยอด, ชื่อรูป เหมือนเดิมทุกอย่าง
        assertTrue(file.exists())
        assertFalse(repository.undoDelete())   // เลิกทำได้ครั้งเดียว
    }

    @Test
    fun deletingAnotherCommitsThePreviousPendingDelete() = runBlocking<Unit> {
        repository.add(tx("qr:A"), sourceImage = sourceImage)
        repository.add(tx("qr:B"), sourceImage = sourceImage)
        val a = repository.findBySlipKey("qr:A")!!
        val fileA = repository.thumbnailOf(a)!!

        repository.delete(a)
        repository.delete(repository.findBySlipKey("qr:B")!!)  // ลบอีกรายการ: รายการแรกยืนยันการลบทันที
        assertFalse(fileA.exists())
        assertTrue(repository.undoDelete())                    // เลิกทำได้เฉพาะรายการล่าสุด (B)
        assertNull(repository.findBySlipKey("qr:A"))
    }

    @Test
    fun cleanupRemovesOnlyOldUnusedFiles() = runBlocking<Unit> {
        repository.add(tx("qr:A"), sourceImage = sourceImage)             // ไฟล์ที่มีรายการใช้อยู่
        val oldOrphan = File(thumbnailsDir, "old-orphan.jpg").apply { writeText("x"); setLastModified(0) }
        val newOrphan = File(thumbnailsDir, "new-orphan.jpg").apply { writeText("x") }  // เพิ่งสร้าง อาจกำลังบันทึกอยู่

        assertEquals(1, repository.cleanupOrphanThumbnails())
        assertFalse(oldOrphan.exists())
        assertTrue(newOrphan.exists())
        assertTrue(repository.thumbnailOf(repository.findBySlipKey("qr:A")!!)!!.exists())
    }

    @Test
    fun duplicateDoesNotLeaveExtraFile() = runBlocking<Unit> {
        repository.add(tx("qr:A"), sourceImage = sourceImage)
        assertEquals(1, thumbnailCount())

        val result = repository.add(tx("qr:A"), sourceImage = sourceImage)
        assertEquals(TransactionRepository.AddResult.Duplicate, result)
        assertEquals(1, thumbnailCount())  // รูปย่อของครั้งที่ซ้ำต้องถูกลบทิ้ง
    }

    @Test
    fun unreadableImageStillSavesWithoutThumbnail() = runBlocking<Unit> {
        val missing = Uri.fromFile(File(context.cacheDir, "does-not-exist.png"))
        val result = repository.add(tx("qr:B"), sourceImage = missing)
        assertTrue(result is TransactionRepository.AddResult.Added)

        val saved = repository.findBySlipKey("qr:B")!!
        assertNull(saved.thumbnailFile)
        assertNull(repository.thumbnailOf(saved))
    }
}
