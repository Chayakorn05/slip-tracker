package com.chayakorn.sliptracker.data

import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.Csv
import com.chayakorn.sliptracker.domain.DefaultCategories
import com.chayakorn.sliptracker.domain.HiddenRecurring
import com.chayakorn.sliptracker.domain.RecurringDetector
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * แปลงรายการ ↔ ข้อความ CSV (C1) เป็นโค้ด Kotlin ล้วน จึงทดสอบบนคอมได้
 *
 * มี 2 แบบ:
 * 1. [encodeBackup] / [decodeBackup] = สำหรับสำรองและกู้คืน: เก็บค่าดิบครบทุกฟิลด์ (สตางค์, epoch millis)
 *    ให้กู้คืนได้ตรงเป๊ะ
 * 2. [encodeExport] = สำหรับเปิดใน Excel: วันที่/เวลาอ่านง่าย ยอดเป็นบาท (อ่านกลับเข้าแอปไม่ได้)
 */
object BackupCodec {

    /** เวอร์ชันของรูปแบบไฟล์สำรอง ถ้าวันหลังเปลี่ยนคอลัมน์ ต้องเพิ่มเลขและรองรับไฟล์เก่า */
    const val FORMAT_VERSION = 1

    /** ข้อมูลสรุปในไฟล์ manifest (slip-tracker-backup.txt) ของไฟล์สำรอง .zip */
    data class BackupManifest(
        val format: Int,
        val count: Int? = null,
        val monthlyBudgetSatang: Long? = null,  // C6.1: null = ไม่ได้ตั้งงบ หรือเป็นไฟล์สำรองรุ่นเก่า
    )

    /**
     * เขียนไฟล์ manifest (slip-tracker-backup.txt)
     * ใส่บรรทัด monthlyBudgetSatang เฉพาะเมื่อตั้งงบไว้ (> 0)
     */
    fun encodeManifest(count: Int, monthlyBudgetSatang: Long? = null): String = buildString {
        appendLine("app=Slip Tracker")
        appendLine("format=$FORMAT_VERSION")
        appendLine("count=$count")
        if (monthlyBudgetSatang != null && monthlyBudgetSatang > 0) {
            appendLine("monthlyBudgetSatang=$monthlyBudgetSatang")
        }
    }

    /**
     * อ่านไฟล์ manifest (slip-tracker-backup.txt)
     * รองรับไฟล์สำรองรุ่นเก่าที่ไม่มีบรรทัด monthlyBudgetSatang (จะได้ค่า null)
     * และข้ามบรรทัดที่ไม่รู้จักเผื่ออนาคตเพิ่มฟิลด์ใหม่
     *
     * @throws IllegalArgumentException ถ้าไม่ใช่ไฟล์สำรองของแอปนี้ หรือรูปแบบไม่รองรับ
     */
    fun decodeManifest(text: String): BackupManifest {
        val values = text.removePrefix(BOM)
            .lineSequence()
            .map { it.trim() }
            .filter { '=' in it }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }

        val format = values["format"]?.toIntOrNull()
            ?: throw IllegalArgumentException("ไม่ใช่ไฟล์สำรองของ Slip Tracker")
        require(format == FORMAT_VERSION) { "ไฟล์สำรองรูปแบบ $format ยังไม่รองรับ" }

        val count = values["count"]?.toIntOrNull()
        val budget = values["monthlyBudgetSatang"]?.toLongOrNull()?.takeIf { it > 0 }
        return BackupManifest(format = format, count = count, monthlyBudgetSatang = budget)
    }

    /** เขียนรายชื่อหมวดเรียงตามลำดับ ทีละบรรทัด (UTF-8) สำหรับไฟล์ categories.txt ใน .zip (F4) */
    fun encodeCategories(categories: List<String>): String = buildString {
        categories.forEach { name ->
            val trimmed = name.trim()
            if (trimmed.isNotEmpty()) appendLine(trimmed)
        }
    }

    /** อ่านรายชื่อหมวดจาก categories.txt (ตัด BOM และบรรทัดว่าง คงลำดับเดิม) */
    fun decodeCategories(text: String): List<String> =
        text.removePrefix(BOM)
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()

    /**
     * เขียนงบรายหมวดในรูปแบบ `ชื่อหมวด<TAB>budgetSatang` ทีละบรรทัด (UTF-8) สำหรับ category_budgets.txt (F5)
     * ใส่เฉพาะหมวดที่ไม่ใช่หมวดระบบและตั้งงบ > 0 (ไม่แก้รูปแบบ categories.txt เพื่อความเข้ากันได้กับรุ่นเก่า)
     */
    fun encodeCategoryBudgets(budgets: Map<String, Long>): String = buildString {
        budgets.forEach { (rawName, satang) ->
            val name = rawName.trim()
            if (name.isNotEmpty() &&
                '\t' !in name &&
                '\n' !in name &&
                '\r' !in name &&
                name !in DefaultCategories.SYSTEM_NAMES &&
                satang > 0L
            ) {
                append(name)
                append('\t')
                appendLine(satang)
            }
        }
    }

    /**
     * อ่านงบรายหมวดจาก category_budgets.txt (รูปแบบ `ชื่อหมวด<TAB>budgetSatang`) (F5)
     * ข้ามบรรทัดว่าง, บรรทัดที่ผิดรูปแบบ, หมวดระบบ, และงบที่ไม่มากกว่า 0
     */
    fun decodeCategoryBudgets(text: String): Map<String, Long> = buildMap {
        text.removePrefix(BOM)
            .lineSequence()
            .forEach { rawLine ->
                val line = rawLine.trimEnd('\r')
                if (line.isBlank()) return@forEach
                val parts = line.split('\t')
                if (parts.size != 2) return@forEach
                val name = parts[0].trim()
                val satang = parts[1].trim().toLongOrNull() ?: return@forEach
                if (name.isEmpty() || name in DefaultCategories.SYSTEM_NAMES || satang <= 0L) return@forEach
                put(name, satang)
            }
    }

    /**
     * เขียนรายการรายจ่ายประจำที่ผู้ใช้ซ่อนไว้ในรูปแบบ `key<TAB>satang` ทีละบรรทัด (UTF-8)
     * สำหรับไฟล์ recurring_hidden.txt ใน .zip (F9)
     */
    fun encodeHiddenRecurring(entries: Collection<HiddenRecurring>): String = buildString {
        entries.mapNotNull(RecurringDetector::encodeHidden)
            .distinct()
            .sorted()
            .forEach { appendLine(it) }
    }

    /**
     * อ่านรายการรายจ่ายประจำที่ซ่อนไว้จาก recurring_hidden.txt (F9)
     * ข้ามบรรทัดว่างและบรรทัดที่ผิดรูปแบบ
     */
    fun decodeHiddenRecurring(text: String): Set<HiddenRecurring> = buildSet {
        text.removePrefix(BOM)
            .lineSequence()
            .forEach { rawLine ->
                RecurringDetector.decodeHidden(rawLine)?.let(::add)
            }
    }

    /**
     * คอลัมน์ของไฟล์สำรอง ไม่มี id (ให้ฐานข้อมูลสร้างใหม่ตอนกู้คืน)
     * และไม่มี imageUri (Uri ของ Photo Picker ใช้ได้แค่ชั่วคราว เอาไปเครื่องอื่นก็เปิดไม่ได้)
     */
    val BACKUP_HEADER = listOf(
        "slipKey", "txnTime", "amountSatang", "category", "receiver", "note", "createdAt", "thumbnailFile",
    )

    fun encodeBackup(transactions: List<TransactionEntity>): String = buildString {
        appendLine(Csv.formatRow(BACKUP_HEADER))
        transactions.forEach { tx ->
            appendLine(
                Csv.formatRow(
                    listOf(
                        tx.slipKey, tx.txnTime.toString(), tx.amountSatang.toString(), tx.category,
                        tx.receiver, tx.note, tx.createdAt.toString(), tx.thumbnailFile,
                    ),
                ),
            )
        }
    }

    /**
     * อ่านไฟล์สำรองกลับเป็นรายการ (id = 0 ให้ฐานข้อมูลสร้างให้ใหม่)
     * @throws IllegalArgumentException ถ้าหัวตารางไม่ตรง หรือข้อมูลบางแถวผิดรูปแบบ (บอกเลขแถวด้วย)
     */
    fun decodeBackup(csv: String): List<TransactionEntity> {
        val rows = Csv.parse(csv.removePrefix(BOM))
        require(rows.isNotEmpty() && rows.first() == BACKUP_HEADER) { "ไม่ใช่ไฟล์สำรองของ Slip Tracker (หัวตารางไม่ตรง)" }

        return rows.drop(1).mapIndexed { index, cols ->
            val line = index + 2  // +1 เพราะข้ามหัวตาราง, +1 เพราะคนนับแถวจาก 1
            require(cols.size == BACKUP_HEADER.size) { "แถวที่ $line มี ${cols.size} ช่อง (ต้องมี ${BACKUP_HEADER.size})" }
            fun long(i: Int) = cols[i].toLongOrNull() ?: throw IllegalArgumentException("แถวที่ $line: \"${cols[i]}\" ไม่ใช่ตัวเลข")
            TransactionEntity(
                slipKey = cols[0].also { require(it.isNotBlank()) { "แถวที่ $line: ไม่มี slipKey" } },
                txnTime = long(1),
                amountSatang = long(2),
                category = cols[3],
                receiver = cols[4].ifEmpty { null },
                note = cols[5].ifEmpty { null },
                createdAt = long(6),
                thumbnailFile = cols[7].ifEmpty { null },
            )
        }
    }

    /**
     * CSV สำหรับ Excel/Google Sheets: วันที่, เวลา, ยอดเงิน (บาท), หมวด, หมายเหตุ
     *
     * ขึ้นต้นด้วย BOM (ตัวอักษรพิเศษ ﻿) เพื่อบอก Excel ว่าไฟล์เป็น UTF-8
     * ไม่อย่างนั้น Excel บน Windows จะแสดงภาษาไทยเป็นตัวอักษรเพี้ยน
     */
    fun encodeExport(transactions: List<TransactionEntity>, zone: ZoneId): String = buildString {
        append(BOM)
        appendLine(Csv.formatRow(listOf("วันที่", "เวลา", "ยอดเงิน (บาท)", "หมวด", "หมายเหตุ")))
        transactions.forEach { tx ->
            val dateTime = Instant.ofEpochMilli(tx.txnTime).atZone(zone)
            appendLine(
                Csv.formatRow(
                    listOf(
                        dateTime.format(EXPORT_DATE),
                        dateTime.format(EXPORT_TIME),
                        AmountInput.formatForInput(tx.amountSatang),  // "1250.00" ไม่มีลูกน้ำ Excel จะได้มองเป็นตัวเลข
                        tx.category,
                        tx.note,
                    ),
                ),
            )
        }
    }

    private const val BOM = "﻿"
    private val EXPORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val EXPORT_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}
