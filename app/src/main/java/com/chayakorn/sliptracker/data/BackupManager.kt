package com.chayakorn.sliptracker.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * ส่งออก / สำรอง / กู้คืนข้อมูลเป็นไฟล์ (C1)
 *
 * ผู้ใช้เลือกที่เก็บไฟล์เองผ่านหน้าต่างของระบบ (Storage Access Framework) แอปได้ Uri ของไฟล์นั้นมาเขียน/อ่าน
 * จึงไม่ต้องขอสิทธิ์อ่านไฟล์ทั้งเครื่อง และไม่ต้องใช้อินเทอร์เน็ต
 * (ผู้ใช้จะเลือกเก็บใน Google Drive เองก็ได้ ระบบเป็นคนส่ง ไม่ใช่แอป)
 *
 * ไฟล์สำรองเป็น .zip ภายในมี:
 *   slip-tracker-backup.txt  = บอกว่าเป็นไฟล์ของแอปนี้, รูปแบบเวอร์ชันไหน และงบรายเดือน (C6.1)
 *   transactions.csv          = ทุกรายการ (BackupCodec)
 *   categories.txt            = รายชื่อหมวดหมู่เรียงตามลำดับ (F4)
 *   category_budgets.txt      = งบรายหมวดในรูปแบบ name<TAB>budgetSatang (F5)
 *   recurring_hidden.txt      = รายจ่ายประจำที่ซ่อนไว้ในรูปแบบ key<TAB>satang (F9)
 *   thumbnails/<ชื่อไฟล์>.jpg = รูปย่อของสลิป
 */
class BackupManager(
    context: Context,
    private val repository: TransactionRepository,
    private val thumbnails: ThumbnailStore,
    private val settings: SettingsRepository? = null,
    private val categories: CategoryRepository,
) {
    private val resolver = context.applicationContext.contentResolver

    /** ผลของการกู้คืนงบรายเดือน (C6.1) */
    enum class BudgetRestoreStatus {
        NONE,           // ไฟล์สำรองไม่มีงบ (ไม่ได้ตั้ง หรือเป็นไฟล์รุ่นเก่า)
        RESTORED,       // กู้คืนงบจากไฟล์ให้แล้ว (ในเครื่องยังไม่ได้ตั้ง)
        KEPT_EXISTING,  // ในเครื่องมีงบอยู่แล้ว จึงคงงบเดิมไว้ไม่ทับ
    }

    data class RestoreResult(
        val added: Int,
        val skipped: Int,
        val budgetStatus: BudgetRestoreStatus = BudgetRestoreStatus.NONE,
        val restoredBudgetSatang: Long? = null,
    )

    /** เขียน CSV สำหรับ Excel คืนจำนวนรายการ */
    suspend fun exportCsv(target: Uri): Int = withContext(Dispatchers.IO) {
        val all = repository.getAll()
        val text = BackupCodec.encodeExport(all, ZoneId.systemDefault())
        openOutput(target).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        all.size
    }

    /** เขียนไฟล์สำรอง .zip คืนจำนวนรายการ */
    suspend fun backup(target: Uri): Int = withContext(Dispatchers.IO) {
        val all = repository.getAll()
        val allCategories = categories.getAll()
        val categoryNames = allCategories.map { it.name }
        val categoryBudgets = allCategories
            .mapNotNull { cat ->
                cat.budgetSatang?.takeIf { it > 0L && !cat.isSystem }?.let { cat.name to it }
            }
            .toMap()
        val budget = settings?.getMonthlyBudget()
        val hiddenRecurring = settings?.getHiddenRecurring().orEmpty()
        ZipOutputStream(openOutput(target)).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(BackupCodec.encodeManifest(count = all.size, monthlyBudgetSatang = budget).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(TRANSACTIONS))
            zip.write(BackupCodec.encodeBackup(all).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(CATEGORIES))
            zip.write(BackupCodec.encodeCategories(categoryNames).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(CATEGORY_BUDGETS))
            zip.write(BackupCodec.encodeCategoryBudgets(categoryBudgets).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(RECURRING_HIDDEN))
            zip.write(BackupCodec.encodeHiddenRecurring(hiddenRecurring).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            // ใส่เฉพาะรูปย่อที่มีไฟล์อยู่จริง
            all.mapNotNull { it.thumbnailFile }.distinct().forEach { name ->
                val file = thumbnails.fileFor(name)
                if (file.exists()) {
                    zip.putNextEntry(ZipEntry(THUMBNAIL_DIR + name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        all.size
    }

    /**
     * กู้คืนจากไฟล์สำรอง แบบ "รวม" กับข้อมูลเดิม: ไม่ลบอะไรทิ้ง รายการที่ slipKey ซ้ำจะข้าม
     * จึงกดกู้คืนซ้ำกี่ครั้งก็ไม่เกิดรายการซ้ำ
     *
     * @throws IllegalArgumentException ถ้าไม่ใช่ไฟล์สำรองของแอปนี้ หรือรูปแบบไม่รองรับ
     */
    suspend fun restore(source: Uri): RestoreResult = withContext(Dispatchers.IO) {
        // รอบที่ 1: อ่านคำอธิบายไฟล์ รายการ และรายชื่อหมวด (ยังไม่แตะรูป; ข้ามไฟล์ที่ไม่รู้จัก)
        var manifest: String? = null
        var csv: String? = null
        var categoriesText: String? = null
        var categoryBudgetsText: String? = null
        var recurringHiddenText: String? = null
        openInput(source).use { input ->
            ZipInputStream(input).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    when (entry.name) {
                        MANIFEST -> manifest = zip.readBytes().toString(Charsets.UTF_8)
                        TRANSACTIONS -> csv = zip.readBytes().toString(Charsets.UTF_8)
                        CATEGORIES -> categoriesText = zip.readBytes().toString(Charsets.UTF_8)
                        CATEGORY_BUDGETS -> categoryBudgetsText = zip.readBytes().toString(Charsets.UTF_8)
                        RECURRING_HIDDEN -> recurringHiddenText = zip.readBytes().toString(Charsets.UTF_8)
                    }
                }
            }
        }
        require(manifest != null && csv != null) { "ไม่ใช่ไฟล์สำรองของ Slip Tracker" }
        val parsedManifest = BackupCodec.decodeManifest(manifest)

        val rows = BackupCodec.decodeBackup(csv)

        // กู้คืนรายชื่อหมวดแบบรวม (ไม่ลบและไม่เรียงทับหมวดเดิม) และเก็บหมวดจากรายการเดิมเผื่อไฟล์สำรองรุ่นเก่าไม่มี categories.txt
        val categoriesFromFile = categoriesText?.let(BackupCodec::decodeCategories).orEmpty()
        if (categoriesFromFile.isNotEmpty()) {
            categories.ensureExists(categoriesFromFile)
        }
        val rowCategories = rows.map { it.category }.distinct()
        if (rowCategories.isNotEmpty()) {
            categories.ensureExists(rowCategories)
        }

        // กู้คืนงบรายหมวดเฉพาะหมวดที่มีอยู่แล้วและยังไม่มีงบ (F5: แบบรวม ไม่ทับของเดิม)
        val categoryBudgetsFromFile = categoryBudgetsText?.let(BackupCodec::decodeCategoryBudgets).orEmpty()
        if (categoryBudgetsFromFile.isNotEmpty()) {
            categories.setBudgetsIfUnset(categoryBudgetsFromFile)
        }

        // เพิ่มรายการทีละตัว (slipKey ซ้ำ = ข้าม)
        val neededThumbnails = mutableSetOf<String>()
        var added = 0
        rows.forEach { row ->
            if (repository.add(row) is TransactionRepository.AddResult.Added) {
                added++
                row.thumbnailFile?.let(neededThumbnails::add)
            }
        }

        // รอบที่ 2: คัดลอกรูปย่อเฉพาะของรายการที่เพิ่มจริง
        if (neededThumbnails.isNotEmpty()) {
            openInput(source).use { input ->
                ZipInputStream(input).use { zip ->
                    generateSequence { zip.nextEntry }.forEach { entry ->
                        val name = entry.name.removePrefix(THUMBNAIL_DIR)
                        // ป้องกัน "Zip Slip": ชื่อไฟล์ใน zip อาจถูกแต่งเป็น "../../xxx" เพื่อเขียนทับไฟล์นอกโฟลเดอร์
                        // จึงรับเฉพาะชื่อที่เป็นตัวอักษร/ตัวเลข/ขีดกลาง + .jpg และต้องเป็นชื่อที่รายการต้องการเท่านั้น
                        if (entry.name.startsWith(THUMBNAIL_DIR) && SAFE_NAME.matches(name) && name in neededThumbnails) {
                            val file = thumbnails.fileFor(name)
                            file.parentFile?.mkdirs()
                            if (!file.exists()) file.outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
            }
        }

        // กู้คืนงบรายเดือนเฉพาะเมื่อในเครื่องยังไม่ได้ตั้ง (C6.1: แบบรวม ไม่ทับของเดิม)
        val backupBudget = parsedManifest.monthlyBudgetSatang
        val (budgetStatus, restoredBudget) = when {
            backupBudget == null || settings == null -> BudgetRestoreStatus.NONE to null
            settings.setMonthlyBudgetIfUnset(backupBudget) -> BudgetRestoreStatus.RESTORED to backupBudget
            else -> BudgetRestoreStatus.KEPT_EXISTING to null
        }

        // กู้คืนรายการรายจ่ายประจำที่ซ่อนไว้แบบรวมกับของเดิม (F9)
        val hiddenFromFile = recurringHiddenText?.let(BackupCodec::decodeHiddenRecurring).orEmpty()
        if (hiddenFromFile.isNotEmpty() && settings != null) {
            settings.addHiddenRecurring(hiddenFromFile)
        }

        RestoreResult(
            added = added,
            skipped = rows.size - added,
            budgetStatus = budgetStatus,
            restoredBudgetSatang = restoredBudget,
        )
    }

    private fun openOutput(uri: Uri) =
        // "wt" = เขียนทับทั้งไฟล์ (truncate) ถ้าผู้ใช้เลือกไฟล์เดิม ข้อมูลเก่าในไฟล์จะไม่ค้างอยู่ท้าย
        resolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("เปิดไฟล์เพื่อเขียนไม่ได้")

    private fun openInput(uri: Uri): InputStream =
        resolver.openInputStream(uri) ?: throw IllegalStateException("เปิดไฟล์ไม่ได้")

    private companion object {
        const val MANIFEST = "slip-tracker-backup.txt"
        const val TRANSACTIONS = "transactions.csv"
        const val CATEGORIES = "categories.txt"
        const val CATEGORY_BUDGETS = "category_budgets.txt"
        const val RECURRING_HIDDEN = "recurring_hidden.txt"
        const val THUMBNAIL_DIR = "thumbnails/"
        val SAFE_NAME = Regex("[A-Za-z0-9-]+\\.jpg")
    }
}
