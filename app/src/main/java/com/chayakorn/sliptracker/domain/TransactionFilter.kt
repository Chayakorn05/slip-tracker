package com.chayakorn.sliptracker.domain

import com.chayakorn.sliptracker.data.TransactionEntity
import java.time.LocalDate
import java.time.ZoneId

/**
 * เงื่อนไขสำหรับค้นหาและกรองรายการ (F2)
 *
 * ค่าเริ่มต้นทุกช่อง = ไม่กรอง (คืนทุกรายการ)
 */
data class TransactionQuery(
    val text: String = "",
    val categories: Set<String> = emptySet(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val minSatang: Long? = null,
    val maxSatang: Long? = null,
) {
    val isEmpty: Boolean
        get() = text.isBlank() &&
            categories.isEmpty() &&
            from == null &&
            to == null &&
            minSatang == null &&
            maxSatang == null
}

/**
 * สรุปยอดของผลลัพธ์การค้นหา (F2):
 * แยกยอด "โอนเข้าบัญชีตัวเอง" ออกจากรายจ่ายเหมือนหน้าแรกและหน้าสรุปเดือน
 */
data class TransactionFilterSummary(
    val count: Int,
    val spendingSatang: Long,
    val ownTransferSatang: Long,
)

/**
 * กรองและสรุปรายการแบบฟังก์ชันล้วน (F2)
 *
 * กรองในชั้น Kotlin แทน SQL LIKE เพราะคอลัมน์ receiver เก็บชื่อดิบจาก OCR
 * การ normalize ด้วย [CategorySuggester.normalizeKey] ทำให้ค้นหาเจอ
 * แม้คำนำหน้า ช่องว่าง จุด ดอกจัน หรือสระ "ำ" ที่แยกเป็น "ํา" จะต่างกัน
 */
object TransactionFilter {

    /** หมวดทั้งหมดที่ใช้กรองได้ (หมวดเดียวกับฟอร์ม + "ไม่ระบุ") */
    val FILTER_CATEGORIES: List<String> = DEFAULT_CATEGORIES + UNCATEGORIZED

    /** กรอง [items] ตาม [query] แล้วเรียงจากรายการใหม่สุดไปเก่าสุด */
    fun apply(
        items: List<TransactionEntity>,
        query: TransactionQuery,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<TransactionEntity> {
        val fromMillis = query.from?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
        // ใช้ "< วันถัดไป 00:00" เพื่อให้รวมรายการตลอดทั้งวันของ query.to (รวมถึง 23:59:59.999)
        val toExclusiveMillis = query.to?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()

        val rawText = query.text.trim()
        val normalizedKey = if (rawText.isNotEmpty()) CategorySuggester.normalizeKey(rawText) else ""
        // กรณีผู้ใช้พิมพ์เฉพาะคำนำหน้า (เช่น "นาย") แล้ว normalizeKey ตัดจนว่าง ให้เทียบแบบไม่ตัดคำนำหน้าแทน
        val fallbackText = if (rawText.isNotEmpty() && normalizedKey.isEmpty()) {
            ThaiSlipParser.normalize(rawText).lowercase()
        } else {
            ""
        }

        return items
            .filter { tx ->
                matchesText(tx, rawText, normalizedKey, fallbackText) &&
                    (query.categories.isEmpty() || tx.category in query.categories) &&
                    (fromMillis == null || tx.txnTime >= fromMillis) &&
                    (toExclusiveMillis == null || tx.txnTime < toExclusiveMillis) &&
                    (query.minSatang == null || tx.amountSatang >= query.minSatang) &&
                    (query.maxSatang == null || tx.amountSatang <= query.maxSatang)
            }
            .sortedWith(compareByDescending<TransactionEntity> { it.txnTime }.thenByDescending { it.id })
    }

    /** สรุปจำนวนรายการ ยอดรายจ่าย และยอดโอนเข้าบัญชีตัวเองแยกกัน */
    fun summarize(items: List<TransactionEntity>): TransactionFilterSummary {
        val (spending, ownTransfers) = items.partition { isSpending(it.category) }
        return TransactionFilterSummary(
            count = items.size,
            spendingSatang = spending.sumOf { it.amountSatang },
            ownTransferSatang = ownTransfers.sumOf { it.amountSatang },
        )
    }

    private fun matchesText(
        tx: TransactionEntity,
        rawText: String,
        normalizedKey: String,
        fallbackText: String,
    ): Boolean {
        if (rawText.isEmpty()) return true
        return if (normalizedKey.isNotEmpty()) {
            tx.receiver?.let { CategorySuggester.normalizeKey(it).contains(normalizedKey) } == true ||
                tx.note?.let { CategorySuggester.normalizeKey(it).contains(normalizedKey) } == true
        } else {
            tx.receiver?.let { ThaiSlipParser.normalize(it).lowercase().contains(fallbackText) } == true ||
                tx.note?.let { ThaiSlipParser.normalize(it).lowercase().contains(fallbackText) } == true
        }
    }
}
