package com.chayakorn.sliptracker.data

import com.chayakorn.sliptracker.domain.TimeRange
import kotlinx.coroutines.flow.Flow

/**
 * Repository = ประตูเดียวที่ส่วนอื่นของแอปใช้คุยกับข้อมูล
 *
 * ตอนนี้แค่ส่งต่อให้ DAO แต่ข้อดีคือ ViewModel ไม่ต้องรู้ว่าข้อมูลเก็บที่ไหน
 * ถ้าวันหลังเพิ่ม backup หรือเปลี่ยนวิธีเก็บ ก็แก้แค่ที่นี่
 */
class TransactionRepository(private val dao: TransactionDao) {

    /** ผลของการบันทึก */
    sealed interface AddResult {
        data class Added(val id: Long) : AddResult
        data object Duplicate : AddResult   // มี slipKey นี้อยู่แล้ว
    }

    /** รายการที่บันทึกไว้แล้วของสลิปนี้ (null = ยังไม่เคยบันทึก) */
    suspend fun findBySlipKey(slipKey: String): TransactionEntity? = dao.findBySlipKey(slipKey)

    suspend fun findById(id: Long): TransactionEntity? = dao.findById(id)

    suspend fun add(transaction: TransactionEntity): AddResult {
        val id = dao.insert(transaction)
        // -1 = ฐานข้อมูลไม่เพิ่ม เพราะ slipKey ซ้ำ (จาก OnConflictStrategy.IGNORE)
        return if (id == -1L) AddResult.Duplicate else AddResult.Added(id)
    }

    /** true = แก้สำเร็จ */
    suspend fun update(transaction: TransactionEntity): Boolean = dao.update(transaction) > 0

    /** true = ลบสำเร็จ */
    suspend fun delete(transaction: TransactionEntity): Boolean = dao.delete(transaction) > 0

    fun observeAll(): Flow<List<TransactionEntity>> = dao.observeAll()

    /** รายการในช่วงเวลา (ใหม่สุดอยู่บน) */
    fun observeRange(range: TimeRange): Flow<List<TransactionEntity>> =
        dao.observeBetween(range.start, range.endExclusive)

    fun observeDailyTotals(range: TimeRange): Flow<List<DailyTotal>> =
        dao.observeDailyTotals(range.start, range.endExclusive)

    fun observeCategoryTotals(range: TimeRange): Flow<List<CategoryTotal>> =
        dao.observeCategoryTotals(range.start, range.endExclusive)
}
