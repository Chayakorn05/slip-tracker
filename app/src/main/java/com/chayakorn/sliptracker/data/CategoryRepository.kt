package com.chayakorn.sliptracker.data

import com.chayakorn.sliptracker.domain.CategoryRules
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Repository สำหรับจัดการรายชื่อหมวดหมู่ (F4)
 *
 * ครอบ [CategoryDao] และตรวจความถูกต้องด้วย [CategoryRules]
 * ใช้ [Mutex] กันการแก้ไขลำดับชนกันเมื่อกดเร็ว ๆ และบังคับให้ [UNCATEGORIZED] อยู่ท้ายสุดเสมอ
 */
class CategoryRepository(
    private val dao: CategoryDao,
) {
    private val mutex = Mutex()

    fun observeCategories(): Flow<List<CategoryEntity>> = dao.observeAll()

    fun observeCategoryNames(): Flow<List<String>> = dao.observeAll().map { list -> list.map { it.name } }

    fun observeCounts(): Flow<Map<String, Int>> = dao.observeCounts()

    /** งบรายเดือนเฉพาะหมวดที่ตั้งงบไว้ (> 0) และไม่ใช่หมวดระบบ (F5) */
    fun observeBudgets(): Flow<Map<String, Long>> = dao.observeAll().map { list ->
        buildMap {
            for (item in list) {
                val budget = item.budgetSatang ?: continue
                if (budget > 0L && !item.isSystem && CategoryRules.canEdit(item.name)) {
                    put(item.name, budget)
                }
            }
        }
    }

    suspend fun getAll(): List<CategoryEntity> = dao.getAll()

    /** เพิ่มหมวดใหม่ (จัดให้อยู่ก่อนหมวด "ไม่ระบุ" เสมอ) */
    suspend fun add(rawName: String) {
        val name = CategoryRules.normalizeName(rawName)
        mutex.withLock {
            val current = dao.getAll()
            val error = CategoryRules.validateName(rawName, current.map { it.name })
            if (error != null) throw IllegalArgumentException(error)

            val withoutUncategorized = current.filter { it.name != UNCATEGORIZED }.map { it.name }
            val hasUncategorized = current.any { it.name == UNCATEGORIZED }
            val orderedNames = if (hasUncategorized) {
                withoutUncategorized + name + UNCATEGORIZED
            } else {
                withoutUncategorized + name
            }
            dao.insertAndUpdateOrder(
                category = CategoryEntity(name = name, sortOrder = orderedNames.lastIndex, isSystem = false),
                orderedNames = orderedNames,
            )
        }
    }

    /** เปลี่ยนชื่อหมวดและอัปเดตรายการทั้งหมดใน transaction เดียว (ชื่อเดิมหลัง normalize = ไม่ต้องทำอะไร) */
    suspend fun rename(oldName: String, rawNewName: String) {
        val newName = CategoryRules.normalizeName(rawNewName)
        mutex.withLock {
            require(CategoryRules.canEdit(oldName)) { "ไม่สามารถแก้ชื่อหมวดระบบได้" }
            val current = dao.getAll()
            val target = current.firstOrNull { it.name == oldName }
                ?: throw IllegalArgumentException("ไม่พบหมวด \"$oldName\"")
            require(!target.isSystem) { "ไม่สามารถแก้ชื่อหมวดระบบได้" }

            val error = CategoryRules.validateName(rawNewName, current.map { it.name }, renamingFrom = oldName)
            if (error != null) throw IllegalArgumentException(error)
            if (newName == oldName) return

            dao.rename(oldName, newName)
        }
    }

    /**
     * ตั้งหรือลบงบรายเดือนของหมวด (F5)
     * - ปฏิเสธหมวดระบบ ("โอนเข้าบัญชีตัวเอง", "ไม่ระบุ")
     * - `budgetSatang == null` หรือ `<= 0` หมายถึงลบงบ
     */
    suspend fun setBudget(name: String, budgetSatang: Long?) {
        val normalizedBudget = budgetSatang?.takeIf { it > 0L }
        mutex.withLock {
            require(CategoryRules.canEdit(name)) { "ไม่สามารถตั้งงบให้หมวดระบบได้" }
            val current = dao.getAll()
            val target = current.firstOrNull { it.name == name }
                ?: throw IllegalArgumentException("ไม่พบหมวด \"$name\"")
            require(!target.isSystem) { "ไม่สามารถตั้งงบให้หมวดระบบได้" }
            dao.setBudget(target.name, normalizedBudget)
        }
    }

    /**
     * ตั้งงบรายหมวดเฉพาะหมวดที่มีอยู่แล้ว, ไม่ใช่หมวดระบบ, และยังไม่มีงบในเครื่อง (F5: ใช้ตอนกู้คืนแบบรวม)
     * คืนจำนวนหมวดที่ตั้งงบให้ใหม่
     */
    suspend fun setBudgetsIfUnset(budgets: Map<String, Long>): Int {
        if (budgets.isEmpty()) return 0
        var applied = 0
        mutex.withLock {
            val byName = dao.getAll().associateBy { it.name }
            for ((name, budget) in budgets) {
                if (budget <= 0L) continue
                val target = byName[name] ?: continue
                if (target.isSystem || !CategoryRules.canEdit(target.name)) continue
                if (target.budgetSatang != null && target.budgetSatang > 0L) continue
                dao.setBudget(target.name, budget)
                applied++
            }
        }
        return applied
    }

    /** ลบหมวดและย้ายรายการทั้งหมดของหมวดนั้นไปยัง [moveTo] ใน transaction เดียว */
    suspend fun delete(name: String, moveTo: String = UNCATEGORIZED) {
        mutex.withLock {
            require(CategoryRules.canEdit(name)) { "ไม่สามารถลบหมวดระบบได้" }
            require(name != moveTo) { "กรุณาเลือกหมวดปลายทางอื่น" }
            val current = dao.getAll()
            val target = current.firstOrNull { it.name == name }
                ?: throw IllegalArgumentException("ไม่พบหมวด \"$name\"")
            require(!target.isSystem) { "ไม่สามารถลบหมวดระบบได้" }
            require(current.any { it.name == moveTo }) { "ไม่พบหมวดปลายทาง \"$moveTo\"" }

            dao.deleteAndMove(name, moveTo)
        }
    }

    /** เลื่อนหมวดขึ้น 1 อันดับ ("ไม่ระบุ" ย้ายไม่ได้และอยู่ท้ายสุดเสมอ) */
    suspend fun moveUp(name: String) = move(name, delta = -1)

    /** เลื่อนหมวดลง 1 อันดับ ("ไม่ระบุ" ย้ายไม่ได้และอยู่ท้ายสุดเสมอ) */
    suspend fun moveDown(name: String) = move(name, delta = +1)

    private suspend fun move(name: String, delta: Int) {
        mutex.withLock {
            require(name != UNCATEGORIZED) { "ไม่สามารถย้ายตำแหน่งหมวด \"$UNCATEGORIZED\" ได้" }
            val current = dao.getAll()
            val movable = current.filter { it.name != UNCATEGORIZED }.map { it.name }.toMutableList()
            val hasUncategorized = current.any { it.name == UNCATEGORIZED }
            val index = movable.indexOf(name)
            if (index == -1) throw IllegalArgumentException("ไม่พบหมวด \"$name\"")

            val targetIndex = index + delta
            if (targetIndex !in movable.indices) return
            val swapped = movable[targetIndex]
            movable[targetIndex] = movable[index]
            movable[index] = swapped

            val ordered = if (hasUncategorized) movable + UNCATEGORIZED else movable
            dao.updateOrder(ordered)
        }
    }

    /** เพิ่มหมวดที่ยังไม่มี (ใช้ตอนกู้คืนข้อมูล โดยคงลำดับเดิมและให้ "ไม่ระบุ" อยู่ท้ายสุด) */
    suspend fun ensureExists(names: List<String>) {
        val cleaned = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return
        mutex.withLock {
            dao.ensureExists(cleaned)
            val current = dao.getAll()
            if (current.any { it.name == UNCATEGORIZED } && current.lastOrNull()?.name != UNCATEGORIZED) {
                val ordered = current.filter { it.name != UNCATEGORIZED }.map { it.name } + UNCATEGORIZED
                dao.updateOrder(ordered)
            }
        }
    }
}
