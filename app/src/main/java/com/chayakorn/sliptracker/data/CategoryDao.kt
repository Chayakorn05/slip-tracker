package com.chayakorn.sliptracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.chayakorn.sliptracker.domain.DefaultCategories
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** จำนวนรายการของแต่ละหมวด (จาก GROUP BY category) */
data class CategoryCount(
    val category: String,
    val count: Int,
)

/**
 * DAO สำหรับตาราง categories และการแก้/ลบหมวดที่ต้องอัปเดตตาราง transactions พร้อมกัน (F4)
 */
@Dao
interface CategoryDao {

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: CategoryEntity): Long

    @Query("SELECT category, COUNT(*) AS count FROM transactions GROUP BY category")
    fun observeCategoryCounts(): Flow<List<CategoryCount>>

    /** แปลงเป็น Map<ชื่อหมวด, จำนวนรายการ> */
    fun observeCounts(): Flow<Map<String, Int>> =
        observeCategoryCounts().map { rows -> rows.associate { it.category to it.count } }

    @Query("UPDATE categories SET name = :newName WHERE name = :oldName")
    suspend fun updateCategoryName(oldName: String, newName: String): Int

    @Query("UPDATE transactions SET category = :newName WHERE category = :oldName")
    suspend fun updateTransactionsCategory(oldName: String, newName: String)

    /** เปลี่ยนชื่อหมวดใน categories และทุกรายการใน transactions ภายใน database transaction เดียว
     *  (คอลัมน์ budgetSatang อยู่บนแถวเดิม จึงติดไปกับชื่อใหม่อัตโนมัติ) */
    @Transaction
    suspend fun rename(oldName: String, newName: String) {
        updateCategoryName(oldName, newName)
        updateTransactionsCategory(oldName, newName)
    }

    /** ตั้งหรือลบงบรายเดือนของหมวด (null = ลบงบ) (F5) */
    @Query("UPDATE categories SET budgetSatang = :budget WHERE name = :name")
    suspend fun setBudget(name: String, budget: Long?)

    @Query("DELETE FROM categories WHERE name = :name")
    suspend fun deleteCategoryByName(name: String): Int

    /** ย้ายรายการทั้งหมดของหมวด [name] ไป [moveTo] แล้วลบหมวด [name] ใน transaction เดียว
     *  (งบของหมวดที่ถูกลบจะหายไปพร้อมแถว ไม่ย้ายไปหมวดปลายทาง) */
    @Transaction
    suspend fun deleteAndMove(name: String, moveTo: String) {
        updateTransactionsCategory(name, moveTo)
        deleteCategoryByName(name)
    }

    @Query("UPDATE categories SET sortOrder = :sortOrder WHERE name = :name")
    suspend fun updateSortOrder(name: String, sortOrder: Int)

    /** จัดลำดับหมวดใหม่ตามตำแหน่งใน [names] ภายใน transaction เดียว */
    @Transaction
    suspend fun updateOrder(names: List<String>) {
        names.forEachIndexed { index, name ->
            updateSortOrder(name, index)
        }
    }

    /** เพิ่มหมวดใหม่พร้อมจัดลำดับใหม่ใน transaction เดียว */
    @Transaction
    suspend fun insertAndUpdateOrder(category: CategoryEntity, orderedNames: List<String>) {
        insert(category)
        updateOrder(orderedNames)
    }

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM categories")
    suspend fun maxSortOrder(): Int

    /**
     * เพิ่มหมวดที่ยังไม่มีในตารางต่อท้ายลำดับเดิม (ไม่ลบและไม่เรียงทับหมวดที่มีอยู่แล้ว)
     */
    @Transaction
    suspend fun ensureExists(names: List<String>) {
        val existingNames = getAll().map { it.name }.toMutableSet()
        var nextOrder = maxSortOrder() + 1
        for (raw in names) {
            val name = raw.trim()
            if (name.isEmpty() || !existingNames.add(name)) continue
            insert(
                CategoryEntity(
                    name = name,
                    sortOrder = nextOrder,
                    isSystem = name in DefaultCategories.SYSTEM_NAMES,
                ),
            )
            nextOrder++
        }
    }
}
