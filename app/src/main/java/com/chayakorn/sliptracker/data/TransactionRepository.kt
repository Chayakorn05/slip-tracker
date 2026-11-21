package com.chayakorn.sliptracker.data

import android.net.Uri
import com.chayakorn.sliptracker.domain.TimeRange
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * Repository = ประตูเดียวที่ส่วนอื่นของแอปใช้คุยกับข้อมูล
 *
 * ข้อดี: ViewModel ไม่ต้องรู้ว่าข้อมูลเก็บที่ไหน ตอนนี้มี 2 ที่ คือฐานข้อมูล (Room) และไฟล์รูปย่อ (A4)
 * Repository ดูแลให้ทั้งสองอย่างไปด้วยกัน เช่น ลบรายการแล้วรูปย่อต้องหายด้วย
 *
 * @param thumbnails ที่เก็บรูปย่อ (null = ไม่ใช้ เช่น ใน DAO test ที่ทดสอบแค่ฐานข้อมูล)
 */
class TransactionRepository(
    private val dao: TransactionDao,
    private val thumbnails: ThumbnailStore? = null,
) {

    /** ผลของการบันทึก */
    sealed interface AddResult {
        data class Added(val id: Long) : AddResult
        data object Duplicate : AddResult   // มี slipKey นี้อยู่แล้ว
    }

    /** รายการที่บันทึกไว้แล้วของสลิปนี้ (null = ยังไม่เคยบันทึก) */
    suspend fun findBySlipKey(slipKey: String): TransactionEntity? = dao.findBySlipKey(slipKey)

    suspend fun findById(id: Long): TransactionEntity? = dao.findById(id)

    /**
     * บันทึกรายการ ถ้าส่งรูปสลิปมาด้วย จะทำรูปย่อเก็บไว้ในแอป
     * ถ้าทำรูปย่อไม่สำเร็จ ก็ยังบันทึกรายการได้ (แค่ไม่มีรูป)
     */
    suspend fun add(transaction: TransactionEntity, sourceImage: Uri? = null): AddResult {
        val thumbnail = sourceImage?.let { thumbnails?.save(it) }

        val id = dao.insert(transaction.copy(thumbnailFile = thumbnail ?: transaction.thumbnailFile))
        // -1 = ฐานข้อมูลไม่เพิ่ม เพราะ slipKey ซ้ำ (จาก OnConflictStrategy.IGNORE)
        if (id == -1L) {
            thumbnails?.delete(thumbnail)  // ไม่ได้บันทึก จึงลบรูปย่อที่เพิ่งสร้างทิ้ง ไม่ให้เป็นไฟล์ขยะ
            return AddResult.Duplicate
        }
        return AddResult.Added(id)
    }

    /** true = แก้สำเร็จ */
    suspend fun update(transaction: TransactionEntity): Boolean = dao.update(transaction) > 0

    /** true = ลบสำเร็จ (ลบรูปย่อของรายการนั้นด้วย) */
    suspend fun delete(transaction: TransactionEntity): Boolean {
        val deleted = dao.delete(transaction) > 0
        if (deleted) thumbnails?.delete(transaction.thumbnailFile)
        return deleted
    }

    /** ไฟล์รูปย่อของรายการ (null = ไม่มี หรือไฟล์หายไปแล้ว) */
    fun thumbnailOf(transaction: TransactionEntity): File? {
        val name = transaction.thumbnailFile ?: return null
        return thumbnails?.fileFor(name)?.takeIf { it.exists() }
    }

    /** ทุกรายการ เรียงตามเวลา (สำรอง/ส่งออก) */
    suspend fun getAll(): List<TransactionEntity> = dao.getAll()

    fun observeAll(): Flow<List<TransactionEntity>> = dao.observeAll()

    /** รายการในช่วงเวลา (ใหม่สุดอยู่บน) */
    fun observeRange(range: TimeRange): Flow<List<TransactionEntity>> =
        dao.observeBetween(range.start, range.endExclusive)

    fun observeDailyTotals(range: TimeRange): Flow<List<DailyTotal>> =
        dao.observeDailyTotals(range.start, range.endExclusive)

    fun observeCategoryTotals(range: TimeRange): Flow<List<CategoryTotal>> =
        dao.observeCategoryTotals(range.start, range.endExclusive)
}
