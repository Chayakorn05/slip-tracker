package com.chayakorn.sliptracker.domain

import com.chayakorn.sliptracker.data.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TransactionFilterTest {

    private val zone: ZoneId = ZoneId.of("Asia/Bangkok")

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun tx(
        id: Long,
        txnTime: Long,
        amountSatang: Long,
        category: String = "อาหาร",
        receiver: String? = null,
        note: String? = null,
    ) = TransactionEntity(
        id = id,
        slipKey = "qr:$id",
        txnTime = txnTime,
        amountSatang = amountSatang,
        category = category,
        receiver = receiver,
        note = note,
    )

    @Test
    fun `empty query returns all items sorted newest first`() {
        val t1 = tx(id = 1, txnTime = millis(2026, 11, 10, 9, 0), amountSatang = 5_000L)
        val t2 = tx(id = 2, txnTime = millis(2026, 11, 12, 18, 0), amountSatang = 12_000L)
        // เวลาเท่ากัน → id มากกว่าอยู่บน
        val t3 = tx(id = 3, txnTime = millis(2026, 11, 12, 18, 0), amountSatang = 8_000L)

        val result = TransactionFilter.apply(listOf(t1, t2, t3), TransactionQuery(), zone)
        assertEquals(listOf(3L, 2L, 1L), result.map { it.id })
    }

    @Test
    fun `text matches receiver with or without honorific, case-insensitive, and decomposed sara am`() {
        val somchai = tx(id = 1, txnTime = millis(2026, 11, 20), amountSatang = 10_000L, receiver = "นาย สมชาย ใจดี")
        val somchaiPlain = tx(id = 2, txnTime = millis(2026, 11, 21), amountSatang = 20_000L, receiver = "สมชาย ใจดี")
        val cafe = tx(id = 3, txnTime = millis(2026, 11, 22), amountSatang = 8_500L, receiver = "Cafe Amazon")
        val somtum = tx(id = 4, txnTime = millis(2026, 11, 23), amountSatang = 6_000L, receiver = "ร้าน ส้มต\u0E4D\u0E32")

        val all = listOf(somchai, somchaiPlain, cafe, somtum)

        // ค้นแบบไม่มีคำนำหน้า / มีคำนำหน้า / ชื่อบางส่วน ต้องเจอทั้งสองแบบ
        assertEquals(listOf(2L, 1L), TransactionFilter.apply(all, TransactionQuery(text = "สมชาย ใจดี"), zone).map { it.id })
        assertEquals(listOf(2L, 1L), TransactionFilter.apply(all, TransactionQuery(text = "นาย สมชาย ใจดี"), zone).map { it.id })
        assertEquals(listOf(2L, 1L), TransactionFilter.apply(all, TransactionQuery(text = "สมชาย"), zone).map { it.id })

        // อังกฤษไม่สนตัวพิมพ์เล็กใหญ่ และตัดคำนำหน้า Mr.
        assertEquals(listOf(3L), TransactionFilter.apply(all, TransactionQuery(text = "CAFE amazon"), zone).map { it.id })

        // สระ "ำ" ที่แยกเป็นนิคหิต + สระอา
        assertEquals(listOf(4L), TransactionFilter.apply(all, TransactionQuery(text = "ส้มตำ"), zone).map { it.id })

        // คำนำหน้าล้วน ๆ ไม่ควรไปตรงกับรายการอื่นที่ไม่มีคำนำหน้านั้น
        assertEquals(listOf(1L), TransactionFilter.apply(all, TransactionQuery(text = "นาย"), zone).map { it.id })
    }

    @Test
    fun `text matches note as well as receiver`() {
        val byNote = tx(id = 1, txnTime = millis(2026, 11, 20), amountSatang = 5_500L, receiver = "ร้านป้าแดง", note = "ข้าวมันไก่กับสมชาย")
        val byReceiver = tx(id = 2, txnTime = millis(2026, 11, 21), amountSatang = 9_000L, receiver = "นาย สมชาย ใจดี", note = null)
        val other = tx(id = 3, txnTime = millis(2026, 11, 22), amountSatang = 4_000L, receiver = "ร้านน้ำ", note = "ชาเย็น")

        val result = TransactionFilter.apply(listOf(byNote, byReceiver, other), TransactionQuery(text = "สมชาย"), zone)
        assertEquals(listOf(2L, 1L), result.map { it.id })
    }

    @Test
    fun `categories filters multiple selected categories including uncategorized and own transfer`() {
        val food = tx(id = 1, txnTime = millis(2026, 11, 20), amountSatang = 5_000L, category = "อาหาร")
        val travel = tx(id = 2, txnTime = millis(2026, 11, 21), amountSatang = 12_000L, category = "เดินทาง")
        val uncat = tx(id = 3, txnTime = millis(2026, 11, 22), amountSatang = 8_000L, category = UNCATEGORIZED)
        val own = tx(id = 4, txnTime = millis(2026, 11, 23), amountSatang = 50_000L, category = OWN_TRANSFER)

        val result = TransactionFilter.apply(
            listOf(food, travel, uncat, own),
            TransactionQuery(categories = setOf("อาหาร", UNCATEGORIZED, OWN_TRANSFER)),
            zone,
        )
        assertEquals(listOf(4L, 3L, 1L), result.map { it.id })
    }

    @Test
    fun `date range is inclusive of both from and to dates`() {
        val from = LocalDate.of(2026, 11, 10)
        val to = LocalDate.of(2026, 11, 15)

        val beforeFrom = tx(id = 1, txnTime = from.atStartOfDay(zone).toInstant().toEpochMilli() - 1, amountSatang = 1_000L)
        val atFromStart = tx(id = 2, txnTime = from.atStartOfDay(zone).toInstant().toEpochMilli(), amountSatang = 2_000L)
        val atToEnd = tx(id = 3, txnTime = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1, amountSatang = 3_000L)
        val afterTo = tx(id = 4, txnTime = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), amountSatang = 4_000L)

        val result = TransactionFilter.apply(
            listOf(beforeFrom, atFromStart, atToEnd, afterTo),
            TransactionQuery(from = from, to = to),
            zone,
        )
        assertEquals(listOf(3L, 2L), result.map { it.id })
    }

    @Test
    fun `amount range filters min and max inclusively`() {
        val low = tx(id = 1, txnTime = millis(2026, 11, 10), amountSatang = 9_999L)
        val minExact = tx(id = 2, txnTime = millis(2026, 11, 11), amountSatang = 10_000L)
        val mid = tx(id = 3, txnTime = millis(2026, 11, 12), amountSatang = 125_000L)
        val maxExact = tx(id = 4, txnTime = millis(2026, 11, 13), amountSatang = 150_000L)
        val high = tx(id = 5, txnTime = millis(2026, 11, 14), amountSatang = 150_001L)

        val result = TransactionFilter.apply(
            listOf(low, minExact, mid, maxExact, high),
            TransactionQuery(minSatang = 10_000L, maxSatang = 150_000L),
            zone,
        )
        assertEquals(listOf(4L, 3L, 2L), result.map { it.id })
    }

    @Test
    fun `combined filters apply all conditions simultaneously`() {
        val target = tx(
            id = 1,
            txnTime = millis(2026, 11, 15, 14, 30),
            amountSatang = 125_000L,
            category = "อาหาร",
            receiver = "นาย สมชาย ใจดี",
            note = "เลี้ยงทีม",
        )
        val wrongDate = target.copy(id = 2, slipKey = "qr:2", txnTime = millis(2026, 10, 31, 12, 0))
        val wrongCat = target.copy(id = 3, slipKey = "qr:3", category = "เดินทาง")
        val wrongAmount = target.copy(id = 4, slipKey = "qr:4", amountSatang = 50_000L)
        val wrongText = target.copy(id = 5, slipKey = "qr:5", receiver = "ร้านอื่น", note = "ค่าอาหาร")

        val result = TransactionFilter.apply(
            listOf(target, wrongDate, wrongCat, wrongAmount, wrongText),
            TransactionQuery(
                text = "สมชาย",
                categories = setOf("อาหาร", "ช้อปปิ้ง"),
                from = LocalDate.of(2026, 11, 1),
                to = LocalDate.of(2026, 11, 30),
                minSatang = 100_000L,
                maxSatang = 200_000L,
            ),
            zone,
        )
        assertEquals(listOf(1L), result.map { it.id })
    }

    @Test
    fun `summarize separates own transfer total from spending total`() {
        val items = listOf(
            tx(id = 1, txnTime = millis(2026, 11, 20), amountSatang = 40_000L, category = "อาหาร"),
            tx(id = 2, txnTime = millis(2026, 11, 21), amountSatang = 14_000L, category = "เดินทาง"),
            tx(id = 3, txnTime = millis(2026, 11, 22), amountSatang = 100_000L, category = OWN_TRANSFER),
        )

        val summary = TransactionFilter.summarize(items)
        assertEquals(3, summary.count)
        assertEquals(54_000L, summary.spendingSatang)
        assertEquals(100_000L, summary.ownTransferSatang)

        val onlyOwn = TransactionFilter.summarize(listOf(items[2]))
        assertEquals(1, onlyOwn.count)
        assertEquals(0L, onlyOwn.spendingSatang)
        assertEquals(100_000L, onlyOwn.ownTransferSatang)
    }
}
