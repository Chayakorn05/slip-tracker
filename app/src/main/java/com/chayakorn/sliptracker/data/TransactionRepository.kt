package com.chayakorn.sliptracker.data

import android.net.Uri
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.ReceiverCategory
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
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

    // ----- ลบแบบเลิกทำได้ (B4) -----
    // ลบแถวในฐานข้อมูลทันที แต่ "ยังไม่ลบไฟล์รูปย่อ" จนกว่าจะแน่ใจว่าผู้ใช้ไม่กดเลิกทำ
    // เก็บรายการที่ลบล่าสุดไว้ในตัวแปรนี้ (Repository มีตัวเดียวทั้งแอป จึงอยู่รอดตอนเปลี่ยนหน้า)

    /** รายการที่เพิ่งลบ รอผู้ใช้ตัดสินใจว่าจะเลิกทำไหม (null = ไม่มี) */
    private var pendingDelete: TransactionEntity? = null

    /**
     * ลบรายการ (เลิกทำได้ด้วย [undoDelete]) คืน true ถ้าลบสำเร็จ
     * ไฟล์รูปย่อจะถูกลบจริงตอน [commitDelete] หรือตอนเก็บกวาด [cleanupOrphanThumbnails]
     */
    suspend fun delete(transaction: TransactionEntity): Boolean {
        commitDelete()  // ถ้ามีรายการที่ลบค้างไว้ก่อนหน้า ให้ลบไฟล์ของมันจริง ๆ ก่อน (เลิกทำได้ทีละรายการ)
        val deleted = dao.delete(transaction) > 0
        if (deleted) pendingDelete = transaction
        return deleted
    }

    /** เลิกทำการลบล่าสุด: ใส่รายการเดิมกลับ (id, slipKey, รูปย่อ เหมือนเดิมทุกอย่าง) คืน true ถ้าสำเร็จ */
    suspend fun undoDelete(): Boolean {
        val tx = pendingDelete ?: return false
        pendingDelete = null
        // insert ด้วย id เดิมได้ เพราะ id นั้นว่างแล้ว (OnConflictStrategy.IGNORE: ถ้าชนจะได้ -1)
        return dao.insert(tx) != -1L
    }

    /** ยืนยันการลบล่าสุด (ผู้ใช้ไม่กดเลิกทำ): ลบไฟล์รูปย่อทิ้งจริง */
    suspend fun commitDelete() {
        val tx = pendingDelete ?: return
        pendingDelete = null
        thumbnails?.delete(tx.thumbnailFile)
    }

    /**
     * เก็บกวาดไฟล์รูปย่อที่ไม่มีรายการไหนใช้แล้ว (ไฟล์ขยะ) คืนจำนวนไฟล์ที่ลบ
     *
     * เกิดได้เมื่อ: ลบรายการแล้วแอปถูกปิดก่อน commitDelete หรือแอป crash ระหว่างบันทึก
     * ข้ามไฟล์ที่เพิ่งสร้างไม่ถึง [minAgeMillis] เพราะอาจเป็นรูปของสลิปที่กำลังบันทึกอยู่พอดี
     * (สร้างไฟล์ก่อน แล้วค่อย insert แถว) และข้ามไฟล์ของรายการที่รอเลิกทำ
     */
    suspend fun cleanupOrphanThumbnails(minAgeMillis: Long = 60 * 60 * 1000L): Int {
        val store = thumbnails ?: return 0
        val inUse = dao.thumbnailNames().toSet() + listOfNotNull(pendingDelete?.thumbnailFile)
        val cutoff = System.currentTimeMillis() - minAgeMillis
        return store.listFiles()
            .filter { it.name !in inUse && it.lastModified() < cutoff }
            .count { it.delete() }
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

    /** ยอดใช้จ่ายรายวัน (ไม่นับโอนเข้าบัญชีตัวเอง) */
    fun observeDailyTotals(range: TimeRange): Flow<List<DailyTotal>> =
        dao.observeDailyTotals(range.start, range.endExclusive, OWN_TRANSFER)

    /** ยอดใช้จ่ายรายเดือน (ไม่นับโอนเข้าบัญชีตัวเอง) สำหรับมุมมองรายปี (F6) */
    fun observeMonthlyTotals(range: TimeRange): Flow<List<MonthlyTotal>> =
        dao.observeMonthlyTotals(range.start, range.endExclusive, OWN_TRANSFER)

    fun observeCategoryTotals(range: TimeRange): Flow<List<CategoryTotal>> =
        dao.observeCategoryTotals(range.start, range.endExclusive)

    suspend fun categoryTotals(range: TimeRange): List<CategoryTotal> =
        dao.categoryTotals(range.start, range.endExclusive)

    /** ยอดใช้จ่ายรวมในช่วงเวลา ไม่นับโอนเข้าบัญชีตัวเอง (งบประมาณ C6) */
    fun observeTotal(range: TimeRange): Flow<Long> =
        dao.observeTotalBetween(range.start, range.endExclusive, OWN_TRANSFER)

    suspend fun total(range: TimeRange): Long = dao.totalBetween(range.start, range.endExclusive, OWN_TRANSFER)

    /** ประวัติ (ผู้รับ → หมวด) เรียงจากล่าสุดไปเก่าสุด สำหรับจัดหมวดอัตโนมัติ (C4) */
    suspend fun receiverCategoryHistory(): List<ReceiverCategory> = dao.receiverCategoryHistory(UNCATEGORIZED)

    /** จำนวนรายการที่ยังเป็น "ไม่ระบุ" (E1) */
    fun observeUncategorizedCount(): Flow<Int> = dao.observeCountByCategory(UNCATEGORIZED)

    /** รายการที่ยังเป็น "ไม่ระบุ" เรียงจากใหม่สุดไปเก่าสุด (E1) */
    fun observeUncategorized(): Flow<List<TransactionEntity>> = dao.observeByCategory(UNCATEGORIZED)
}
