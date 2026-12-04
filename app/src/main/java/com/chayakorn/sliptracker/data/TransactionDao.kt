package com.chayakorn.sliptracker.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.chayakorn.sliptracker.domain.ReceiverCategory
import kotlinx.coroutines.flow.Flow

/** ผลรวมของ 1 วัน (จาก GROUP BY) ชื่อ property ต้องตรงกับชื่อคอลัมน์ใน SELECT (AS ...) */
data class DailyTotal(
    val day: String,    // "2026-11-21"
    val totalSatang: Long,
    val count: Int,
)

/** ผลรวมของ 1 เดือน (จาก GROUP BY) ชื่อ property ต้องตรงกับชื่อคอลัมน์ใน SELECT (AS ...) */
data class MonthlyTotal(
    val month: String,  // "2026-11"
    val totalSatang: Long,
    val count: Int,
)

/** ผลรวมของ 1 หมวด (จาก GROUP BY) */
data class CategoryTotal(
    val category: String,
    val totalSatang: Long,
    val count: Int,
)

/**
 * DAO (Data Access Object) = รวมคำสั่งที่ใช้กับตาราง transactions
 *
 * เขียนแค่ "interface" + SQL ใน @Query แล้ว Room (ผ่าน KSP) จะสร้างคลาสที่ทำงานจริงให้ตอน compile
 * ถ้าเขียน SQL ผิด (ชื่อคอลัมน์ผิด ฯลฯ) จะ compile ไม่ผ่าน ไม่ต้องรอไปพังตอนรัน
 *
 * - suspend fun = ทำงานนอก main thread ให้อัตโนมัติ เรียกจาก coroutine
 * - คืนค่า Flow = "ท่อข้อมูล" ที่ส่งผลใหม่มาให้เองทุกครั้งที่ตารางเปลี่ยน (ไม่ต้อง query ซ้ำเอง)
 */
@Dao
interface TransactionDao {

    /**
     * เพิ่มรายการใหม่ คืนค่า id ของแถวที่เพิ่ม
     * OnConflictStrategy.IGNORE = ถ้า slipKey ซ้ำ ไม่เพิ่มและไม่ error แต่คืนค่า -1
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(transaction: TransactionEntity): Long

    /** แก้ไขแถวที่มี id ตรงกัน คืนจำนวนแถวที่แก้ได้ (0 = ไม่เจอ) */
    @Update
    suspend fun update(transaction: TransactionEntity): Int

    /** ลบแถวที่มี id ตรงกัน คืนจำนวนแถวที่ลบได้ */
    @Delete
    suspend fun delete(transaction: TransactionEntity): Int

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun findById(id: Long): TransactionEntity?

    /** มีสลิปนี้แล้วหรือยัง (:slipKey = เอาค่าจาก parameter ชื่อเดียวกันมาใส่ ปลอดภัยจาก SQL injection) */
    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE slipKey = :slipKey)")
    suspend fun existsBySlipKey(slipKey: String): Boolean

    @Query("SELECT * FROM transactions WHERE slipKey = :slipKey LIMIT 1")
    suspend fun findBySlipKey(slipKey: String): TransactionEntity?

    /**
     * รายการในช่วงเวลา [start, end) ใหม่สุดอยู่บน
     * ยังไม่ได้สร้าง index บน txnTime เพราะข้อมูลของคนคนเดียวมีแค่หลักพันแถว query เร็วพออยู่แล้ว
     */
    @Query("SELECT * FROM transactions WHERE txnTime >= :start AND txnTime < :end ORDER BY txnTime DESC")
    fun observeBetween(start: Long, end: Long): Flow<List<TransactionEntity>>

    /**
     * ยอดรวมแยกรายวันในช่วงเวลา (ใหม่สุดอยู่บน)
     *
     * GROUP BY = รวมแถวที่มีค่าเดียวกันเป็นกลุ่ม แล้วใช้ SUM/COUNT คำนวณต่อกลุ่ม
     * strftime(... 'unixepoch', 'localtime') = แปลง epoch วินาที เป็นวันที่ตามเวลาท้องถิ่นของเครื่อง
     * (txnTime เป็นมิลลิวินาที จึงหาร 1000 ก่อน)
     */
    @Query(
        """
        SELECT strftime('%Y-%m-%d', txnTime / 1000, 'unixepoch', 'localtime') AS day,
               SUM(amountSatang) AS totalSatang,
               COUNT(*) AS count
        FROM transactions
        WHERE txnTime >= :start AND txnTime < :end AND category != :excludedCategory
        GROUP BY day
        ORDER BY day DESC
        """,
    )
    fun observeDailyTotals(start: Long, end: Long, excludedCategory: String): Flow<List<DailyTotal>>

    /**
     * ยอดรวมแยกรายเดือนในช่วงเวลา เรียงจากเดือนแรกไปเดือนสุดท้าย (F6)
     * ไม่นับหมวด :excludedCategory (ส่งเป็นพารามิเตอร์ ไม่เขียนชื่อหมวดภาษาไทยใน SQL)
     */
    @Query(
        """
        SELECT strftime('%Y-%m', txnTime / 1000, 'unixepoch', 'localtime') AS month,
               SUM(amountSatang) AS totalSatang,
               COUNT(*) AS count
        FROM transactions
        WHERE txnTime >= :start AND txnTime < :end AND category != :excludedCategory
        GROUP BY month
        ORDER BY month ASC
        """,
    )
    fun observeMonthlyTotals(start: Long, end: Long, excludedCategory: String): Flow<List<MonthlyTotal>>

    /** ยอดรวมแยกตามหมวดในช่วงเวลา (มากสุดอยู่บน) */
    @Query(
        """
        SELECT category, SUM(amountSatang) AS totalSatang, COUNT(*) AS count
        FROM transactions
        WHERE txnTime >= :start AND txnTime < :end
        GROUP BY category
        ORDER BY totalSatang DESC
        """,
    )
    fun observeCategoryTotals(start: Long, end: Long): Flow<List<CategoryTotal>>

    /** ยอดรวมแยกตามหมวดในช่วงเวลาแบบอ่านครั้งเดียว (ใช้คำนวณแจ้งเตือนงบรายหมวด F5) */
    @Query(
        """
        SELECT category, SUM(amountSatang) AS totalSatang, COUNT(*) AS count
        FROM transactions
        WHERE txnTime >= :start AND txnTime < :end
        GROUP BY category
        ORDER BY totalSatang DESC
        """,
    )
    suspend fun categoryTotals(start: Long, end: Long): List<CategoryTotal>

    /**
     * ยอดรวมในช่วงเวลา ไม่นับหมวด excludedCategory (งบประมาณ C6)
     * COALESCE(x, 0) = ถ้า x เป็น NULL ให้ใช้ 0 แทน (SUM ของ 0 แถวได้ NULL ไม่ใช่ 0)
     * :excludedCategory = ส่งเป็นพารามิเตอร์ ไม่เขียนชื่อหมวดภาษาไทยลงใน SQL ตรง ๆ
     */
    @Query(
        """
        SELECT COALESCE(SUM(amountSatang), 0) FROM transactions
        WHERE txnTime >= :start AND txnTime < :end AND category != :excludedCategory
        """,
    )
    fun observeTotalBetween(start: Long, end: Long, excludedCategory: String): Flow<Long>

    @Query(
        """
        SELECT COALESCE(SUM(amountSatang), 0) FROM transactions
        WHERE txnTime >= :start AND txnTime < :end AND category != :excludedCategory
        """,
    )
    suspend fun totalBetween(start: Long, end: Long, excludedCategory: String): Long

    /** ชื่อไฟล์รูปย่อที่ยังมีรายการใช้อยู่ (ใช้เก็บกวาดไฟล์ขยะ B4) */
    @Query("SELECT thumbnailFile FROM transactions WHERE thumbnailFile IS NOT NULL")
    suspend fun thumbnailNames(): List<String>

    /**
     * ประวัติ (ผู้รับ → หมวด) เรียงจากรายการที่บันทึกล่าสุดไปเก่าสุด (C4: จัดหมวดอัตโนมัติ)
     * ตัดรายการที่ไม่มีชื่อผู้รับหรือหมวดเป็น "ไม่ระบุ" ทิ้งตั้งแต่ใน SQL
     */
    @Query(
        """
        SELECT receiver, category FROM transactions
        WHERE receiver IS NOT NULL AND TRIM(receiver) != '' AND category != :uncategorized
        ORDER BY createdAt DESC, id DESC
        """,
    )
    suspend fun receiverCategoryHistory(uncategorized: String): List<ReceiverCategory>

    /** ทุกรายการ เรียงตามเวลา (ใช้ตอนสำรอง/ส่งออก C1) */
    @Query("SELECT * FROM transactions ORDER BY txnTime")
    suspend fun getAll(): List<TransactionEntity>

    /** ทุกรายการ ใหม่สุดอยู่บน */
    @Query("SELECT * FROM transactions ORDER BY txnTime DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    /** จำนวนรายการของหมวดที่ระบุ (ใช้แสดง "รอเลือกหมวด (n)" บนหน้าแรก E1) */
    @Query("SELECT COUNT(*) FROM transactions WHERE category = :category")
    fun observeCountByCategory(category: String): Flow<Int>

    /** รายการทั้งหมดของหมวดที่ระบุ เรียงใหม่สุดอยู่บน (หน้า "รอเลือกหมวด" E1) */
    @Query("SELECT * FROM transactions WHERE category = :category ORDER BY txnTime DESC, id DESC")
    fun observeByCategory(category: String): Flow<List<TransactionEntity>>
}
