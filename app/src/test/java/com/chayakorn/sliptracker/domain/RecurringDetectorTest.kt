package com.chayakorn.sliptracker.domain

import com.chayakorn.sliptracker.data.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecurringDetectorTest {

    private val bangkok: ZoneId = ZoneId.of("Asia/Bangkok")
    private var nextId = 1L

    private fun tx(
        date: LocalDate,
        amountSatang: Long,
        receiver: String?,
        category: String = "บิล",
        hour: Int = 10,
        id: Long = nextId++,
    ) = TransactionEntity(
        id = id,
        slipKey = "slip:$id",
        txnTime = LocalDateTime.of(date.year, date.monthValue, date.dayOfMonth, hour, 0)
            .atZone(bangkok)
            .toInstant()
            .toEpochMilli(),
        amountSatang = amountSatang,
        category = category,
        receiver = receiver,
    )

    @Test
    fun `firstDay returns first day of four months before today`() {
        assertEquals(LocalDate.of(2026, 7, 1), RecurringDetector.firstDay(LocalDate.of(2026, 11, 20)))
        assertEquals(LocalDate.of(2025, 9, 1), RecurringDetector.firstDay(LocalDate.of(2026, 1, 1)))
    }

    @Test
    fun `same amount every month is detected with average and typicalDay`() {
        val today = LocalDate.of(2026, 11, 20)
        val items = listOf(
            tx(LocalDate.of(2026, 8, 5), 41_900L, "สตรีมมิ่งพลัส"),
            tx(LocalDate.of(2026, 9, 5), 41_900L, "สตรีมมิ่งพลัส"),
            tx(LocalDate.of(2026, 10, 5), 41_900L, "สตรีมมิ่งพลัส"),
            tx(LocalDate.of(2026, 11, 5), 41_900L, "สตรีมมิ่งพลัส"),
        )

        val detected = RecurringDetector.detect(items, today, bangkok)
        assertEquals(1, detected.size)
        assertEquals(
            RecurringExpense(
                name = "สตรีมมิ่งพลัส",
                key = "สตรีมมิ่งพลัส",
                averageSatang = 41_900L,
                typicalDay = 5,
                monthsPaid = 4,
                lastPaid = LocalDate.of(2026, 11, 5),
                paidThisMonth = true,
            ),
            detected.single(),
        )
    }

    @Test
    fun `small amount differences are grouped and averaged half up`() {
        val today = LocalDate.of(2026, 11, 20)
        // (10000 + 10100 + 10202) / 3 = 10100.666... → ปัด HALF_UP เป็น 10101
        val items = listOf(
            tx(LocalDate.of(2026, 9, 10), 10_000L, "ค่าน้ำประปา"),
            tx(LocalDate.of(2026, 10, 11), 10_100L, "ค่าน้ำประปา"),
            tx(LocalDate.of(2026, 11, 10), 10_202L, "ค่าน้ำประปา"),
        )

        val detected = RecurringDetector.detect(items, today, bangkok)
        assertEquals(1, detected.size)
        assertEquals(10_101L, detected.single().averageSatang)
        assertEquals(10, detected.single().typicalDay)
        assertEquals(3, detected.single().monthsPaid)
    }

    @Test
    fun `exactly 10 percent spread is accepted and just above 10 percent is rejected`() {
        val today = LocalDate.of(2026, 11, 20)
        val exactTenPercent = listOf(
            tx(LocalDate.of(2026, 9, 10), 10_000L, "บิลพอดีสิบ"),
            tx(LocalDate.of(2026, 10, 10), 10_500L, "บิลพอดีสิบ"),
            tx(LocalDate.of(2026, 11, 10), 11_000L, "บิลพอดีสิบ"),
        )
        assertEquals(1, RecurringDetector.detect(exactTenPercent, today, bangkok).size)

        // 11,001 เกิน 10% ของ 10,000 → ไม่นับเป็นรายจ่ายประจำ
        val justAboveTenPercent = listOf(
            tx(LocalDate.of(2026, 9, 10), 10_000L, "บิลเกินสิบ"),
            tx(LocalDate.of(2026, 10, 10), 10_500L, "บิลเกินสิบ"),
            tx(LocalDate.of(2026, 11, 10), 11_001L, "บิลเกินสิบ"),
        )
        assertTrue(RecurringDetector.detect(justAboveTenPercent, today, bangkok).isEmpty())
    }

    @Test
    fun `one missing month is still detected`() {
        val today = LocalDate.of(2026, 11, 20)
        // ขาดเดือน ต.ค. แต่ในรอบ 4 เดือน [ส.ค..พ.ย.] มี 3 เดือน
        val items = listOf(
            tx(LocalDate.of(2026, 8, 12), 59_900L, "เน็ตบ้านไฟเบอร์"),
            tx(LocalDate.of(2026, 9, 12), 59_900L, "เน็ตบ้านไฟเบอร์"),
            tx(LocalDate.of(2026, 11, 12), 59_900L, "เน็ตบ้านไฟเบอร์"),
        )

        val detected = RecurringDetector.detect(items, today, bangkok)
        assertEquals(1, detected.size)
        assertEquals(3, detected.single().monthsPaid)
        assertTrue(detected.single().paidThisMonth)
    }

    @Test
    fun `only two months is rejected`() {
        val today = LocalDate.of(2026, 11, 20)
        val items = listOf(
            tx(LocalDate.of(2026, 10, 10), 59_900L, "สมาชิกฟิตเนส"),
            tx(LocalDate.of(2026, 11, 10), 59_900L, "สมาชิกฟิตเนส"),
        )

        assertTrue(RecurringDetector.detect(items, today, bangkok).isEmpty())
    }

    @Test
    fun `bill with one gap is still shown on the 1st before this month payment`() {
        // วันที่ 1 พ.ย. ยังไม่ถึงวันจ่ายของเดือน พ.ย. และขาดเดือน ก.ย. ไป 1 เดือน
        // ช่วง [ก.ค..ต.ค.] ยังมีครบ 3 เดือน (ก.ค., ส.ค., ต.ค.) จึงยังไม่หายไป
        val today = LocalDate.of(2026, 11, 1)
        val items = listOf(
            tx(LocalDate.of(2026, 7, 15), 45_000L, "ค่าส่วนกลางคอนโด"),
            tx(LocalDate.of(2026, 8, 15), 45_000L, "ค่าส่วนกลางคอนโด"),
            tx(LocalDate.of(2026, 10, 15), 45_000L, "ค่าส่วนกลางคอนโด"),
        )

        val detected = RecurringDetector.detect(items, today, bangkok)
        assertEquals(1, detected.size)
        val expense = detected.single()
        assertEquals(3, expense.monthsPaid)
        assertEquals(LocalDate.of(2026, 10, 15), expense.lastPaid)
        assertFalse(expense.paidThisMonth)
    }

    @Test
    fun `bill unpaid for the whole previous month and not yet this month is treated as stopped`() {
        // จ่าย ส.ค.-ต.ค. แล้วขาดทั้ง พ.ย. และ ธ.ค. → ไม่ควรรวมในยอดต่อเดือน
        val items = listOf(
            tx(LocalDate.of(2026, 8, 31), 90_000L, "ฟิตเนสใจดี"),
            tx(LocalDate.of(2026, 9, 30), 90_000L, "ฟิตเนสใจดี"),
            tx(LocalDate.of(2026, 10, 31), 90_000L, "ฟิตเนสใจดี"),
        )

        // เดือน พ.ย. ยังแสดง เพราะอาจแค่ยังไม่ถึงวันจ่าย
        assertEquals(1, RecurringDetector.detect(items, LocalDate.of(2026, 11, 30), bangkok).size)
        assertTrue(RecurringDetector.detect(items, LocalDate.of(2026, 12, 1), bangkok).isEmpty())
    }

    @Test
    fun `stopped bill disappears once window rolls past it`() {
        // จ่ายล่าสุด ก.ย. พอเข้าเดือน ธ.ค. ช่วงประวัติเริ่ม ส.ค. จึงเหลือแค่ 2 เดือน (ส.ค., ก.ย.)
        val today = LocalDate.of(2026, 12, 1)
        val items = listOf(
            tx(LocalDate.of(2026, 7, 10), 39_900L, "สมาชิกเก่า"),
            tx(LocalDate.of(2026, 8, 10), 39_900L, "สมาชิกเก่า"),
            tx(LocalDate.of(2026, 9, 10), 39_900L, "สมาชิกเก่า"),
        )

        assertTrue(RecurringDetector.detect(items, today, bangkok).isEmpty())
    }

    @Test
    fun `frequent shop with varying amounts is not detected`() {
        val today = LocalDate.of(2026, 11, 20)
        val items = listOf(
            tx(LocalDate.of(2026, 9, 2), 12_000L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 9, 8), 8_500L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 9, 15), 12_000L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 10, 3), 12_000L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 10, 11), 24_000L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 10, 19), 9_000L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 11, 4), 12_000L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 11, 10), 15_000L, "ร้านสะดวกซื้อปากซอย"),
            tx(LocalDate.of(2026, 11, 18), 6_000L, "ร้านสะดวกซื้อปากซอย"),
        )

        assertTrue(RecurringDetector.detect(items, today, bangkok).isEmpty())
    }

    @Test
    fun `fixed-price lunch bought multiple times a month is not detected`() {
        val today = LocalDate.of(2026, 11, 20)
        // ซื้อข้าวราคาเดิมเดือนละ 2 ครั้ง (ผ่าน guard 2*months ของกลุ่ม แต่ต้องโดนตัดที่ payments <= months + 1)
        val twicePerMonth = listOf(
            tx(LocalDate.of(2026, 9, 5), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
            tx(LocalDate.of(2026, 9, 18), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
            tx(LocalDate.of(2026, 10, 4), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
            tx(LocalDate.of(2026, 10, 21), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
            tx(LocalDate.of(2026, 11, 2), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
            tx(LocalDate.of(2026, 11, 16), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
        )
        assertTrue(RecurringDetector.detect(twicePerMonth, today, bangkok).isEmpty())

        // ซื้อเดือนละ 3 ครั้ง (โดนตัดตั้งแต่ guard ของกลุ่ม)
        val thricePerMonth = twicePerMonth + listOf(
            tx(LocalDate.of(2026, 9, 25), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
            tx(LocalDate.of(2026, 10, 28), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
            tx(LocalDate.of(2026, 11, 19), 5_500L, "ร้านข้าวมันไก่หน้าซอย"),
        )
        assertTrue(RecurringDetector.detect(thricePerMonth, today, bangkok).isEmpty())
    }

    @Test
    fun `title prefix, spaces, masked name, and one-char OCR typo are merged`() {
        val today = LocalDate.of(2026, 11, 20)
        // กลุ่ม 1: คำนำหน้า + ช่องว่าง + บังนามสกุลด้วย ***
        // กลุ่ม 2: OCR ตกไป 1 ตัวอักษร ("StremBox" vs "StreamBox" ความยาว >= 6 ระยะห่าง 1)
        val items = listOf(
            tx(LocalDate.of(2026, 8, 1), 500_000L, "นาย สมชาย ใจดี"),
            tx(LocalDate.of(2026, 9, 1), 500_000L, "สมชาย   ใจดี"),
            tx(LocalDate.of(2026, 10, 1), 500_000L, "นาย สมชาย ใ***"),
            tx(LocalDate.of(2026, 11, 1), 500_000L, "นาย สมชาย ใจดี"),
            tx(LocalDate.of(2026, 9, 10), 41_900L, "StreamBox"),
            tx(LocalDate.of(2026, 10, 10), 41_900L, "StremBox"),
            tx(LocalDate.of(2026, 11, 10), 41_900L, "StreamBox"),
        )

        val detected = RecurringDetector.detect(items, today, bangkok)
        assertEquals(2, detected.size)

        val landlord = detected[0]
        assertEquals("นาย สมชาย ใจดี", landlord.name)
        assertEquals("สมชายใจดี", landlord.key)
        assertEquals(4, landlord.monthsPaid)

        val stream = detected[1]
        assertEquals("StreamBox", stream.name)
        assertEquals("streambox", stream.key)
        assertEquals(3, stream.monthsPaid)
    }

    @Test
    fun `different digits in receiver keys are never merged`() {
        val today = LocalDate.of(2026, 11, 20)
        // "shop123" กับ "shop124" ต่างกันแค่ 1 ตัวแต่เลขต่างกัน จึงห้ามรวมกลุ่ม
        val items = listOf(
            tx(LocalDate.of(2026, 9, 10), 20_000L, "shop123"),
            tx(LocalDate.of(2026, 10, 10), 20_000L, "shop124"),
            tx(LocalDate.of(2026, 11, 10), 20_000L, "shop123"),
        )

        assertTrue(RecurringDetector.detect(items, today, bangkok).isEmpty())
    }

    @Test
    fun `rent and water to the same receiver produce two recurring expenses`() {
        val today = LocalDate.of(2026, 11, 20)
        val items = listOf(
            tx(LocalDate.of(2026, 8, 1), 500_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 8, 3), 25_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 9, 1), 500_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 9, 3), 26_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 10, 1), 500_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 10, 3), 24_500L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 11, 1), 500_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 11, 3), 25_500L, "หอพักสุขใจ"),
        )

        val detected = RecurringDetector.detect(items, today, bangkok)
        assertEquals(2, detected.size)

        // เรียงตามยอดเฉลี่ยมากไปน้อย: ค่าเช่ามาก่อนค่าน้ำ
        assertEquals("หอพักสุขใจ", detected[0].name)
        assertEquals(500_000L, detected[0].averageSatang)
        assertEquals(1, detected[0].typicalDay)

        assertEquals("หอพักสุขใจ", detected[1].name)
        assertEquals(25_250L, detected[1].averageSatang)
        assertEquals(3, detected[1].typicalDay)
    }

    @Test
    fun `own transfer, blank receiver, and future dated items are ignored`() {
        val today = LocalDate.of(2026, 11, 20)
        val items = listOf(
            // โอนเข้าบัญชีตัวเอง → ไม่นับ
            tx(LocalDate.of(2026, 9, 1), 300_000L, "บัญชีออม", category = OWN_TRANSFER),
            tx(LocalDate.of(2026, 10, 1), 300_000L, "บัญชีออม", category = OWN_TRANSFER),
            tx(LocalDate.of(2026, 11, 1), 300_000L, "บัญชีออม", category = OWN_TRANSFER),
            // ชื่อผู้รับว่าง/null → ไม่นับ
            tx(LocalDate.of(2026, 9, 2), 50_000L, "   "),
            tx(LocalDate.of(2026, 10, 2), 50_000L, null),
            tx(LocalDate.of(2026, 11, 2), 50_000L, ""),
            // มีรายการลงวันที่อนาคตทำให้ครบ 3 เดือน → ต้องตัดอนาคตออก เหลือแค่ 2 เดือนจึงไม่ผ่าน
            tx(LocalDate.of(2026, 10, 5), 60_000L, "บิลอนาคต"),
            tx(LocalDate.of(2026, 11, 5), 60_000L, "บิลอนาคต"),
            tx(LocalDate.of(2026, 12, 5), 60_000L, "บิลอนาคต"),
        )

        assertTrue(RecurringDetector.detect(items, today, bangkok).isEmpty())
    }

    @Test
    fun `typicalDay wraps around month end and returns null when irregular`() {
        val today = LocalDate.of(2026, 11, 28)
        // จ่ายวันที่ 30, 31, 1, 2 → วงกลม 31 วันได้ระยะเท่ากันที่วัน 1 และ 31 (tie → เลือกวันน้อยกว่าคือ 1)
        val monthEndItems = listOf(
            tx(LocalDate.of(2026, 7, 30), 100_000L, "บิลปลายเดือน"),
            tx(LocalDate.of(2026, 8, 31), 100_000L, "บิลปลายเดือน"),
            tx(LocalDate.of(2026, 10, 1), 100_000L, "บิลปลายเดือน"),
            tx(LocalDate.of(2026, 11, 2), 100_000L, "บิลปลายเดือน"),
        )
        val monthEnd = RecurringDetector.detect(monthEndItems, today, bangkok).single()
        assertEquals(1, monthEnd.typicalDay)

        // จ่ายวันที่ 1, 12, 25 → กระจายห่างเกิน 5 วัน จึงได้ null
        val irregularItems = listOf(
            tx(LocalDate.of(2026, 9, 1), 100_000L, "บิลไม่ตรงวัน"),
            tx(LocalDate.of(2026, 10, 12), 100_000L, "บิลไม่ตรงวัน"),
            tx(LocalDate.of(2026, 11, 25), 100_000L, "บิลไม่ตรงวัน"),
        )
        val irregular = RecurringDetector.detect(irregularItems, today, bangkok).single()
        assertNull(irregular.typicalDay)
    }

    @Test
    fun `paidThisMonth and lastPaid reflect whether current month has a slip`() {
        val today = LocalDate.of(2026, 11, 20)
        val items = listOf(
            // จ่ายแล้วเดือน พ.ย.
            tx(LocalDate.of(2026, 9, 5), 20_000L, "บิลจ่ายแล้ว"),
            tx(LocalDate.of(2026, 10, 5), 20_000L, "บิลจ่ายแล้ว"),
            tx(LocalDate.of(2026, 11, 6), 20_000L, "บิลจ่ายแล้ว"),
            // ยังไม่จ่ายเดือน พ.ย. (ล่าสุด 18 ต.ค.)
            tx(LocalDate.of(2026, 8, 18), 30_000L, "บิลยังไม่จ่าย"),
            tx(LocalDate.of(2026, 9, 18), 30_000L, "บิลยังไม่จ่าย"),
            tx(LocalDate.of(2026, 10, 18), 30_000L, "บิลยังไม่จ่าย"),
        )

        val detected = RecurringDetector.detect(items, today, bangkok)
        val unpaid = detected.first { it.name == "บิลยังไม่จ่าย" }
        val paid = detected.first { it.name == "บิลจ่ายแล้ว" }

        assertFalse(unpaid.paidThisMonth)
        assertEquals(LocalDate.of(2026, 10, 18), unpaid.lastPaid)

        assertTrue(paid.paidThisMonth)
        assertEquals(LocalDate.of(2026, 11, 6), paid.lastPaid)
    }

    @Test
    fun `report partitions hidden entries using key similarity and 20 percent amount rule`() {
        val today = LocalDate.of(2026, 11, 20)
        val items = listOf(
            // ผู้รับเดียวกันมี 2 บิล: ค่าเช่า 500,000 กับค่าน้ำ 25,000
            tx(LocalDate.of(2026, 9, 1), 500_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 10, 1), 500_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 11, 1), 500_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 9, 3), 25_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 10, 3), 25_000L, "หอพักสุขใจ"),
            tx(LocalDate.of(2026, 11, 3), 25_000L, "หอพักสุขใจ"),
            // บิลที่ชื่อ key เพี้ยน 1 ตัวใน hidden และยอดต่างไม่เกิน 20% → ต้องถูกซ่อน
            tx(LocalDate.of(2026, 9, 10), 10_000L, "StreamBox"),
            tx(LocalDate.of(2026, 10, 10), 10_000L, "StreamBox"),
            tx(LocalDate.of(2026, 11, 10), 10_000L, "StreamBox"),
            // บิลที่ยอดต่างเกิน 20% จาก hidden → ต้องยังแสดงอยู่
            tx(LocalDate.of(2026, 9, 12), 10_000L, "CloudDrive"),
            tx(LocalDate.of(2026, 10, 12), 10_000L, "CloudDrive"),
            tx(LocalDate.of(2026, 11, 12), 10_000L, "CloudDrive"),
        )

        val hidden = listOf(
            // ซ่อนเฉพาะค่าน้ำ (25,000) — ค่าเช่า (500,000) ต้องยังอยู่
            HiddenRecurring(key = "หอพักสุขใจ", amountSatang = 26_000L),
            // ชื่อเพี้ยน 1 ตัวอักษรและยอดพอดี 20% (12,000 vs 10,000)
            HiddenRecurring(key = "strembox", amountSatang = 12_000L),
            // ยอดเกิน 20% (12,001 vs 10,000) → ไม่ซ่อน
            HiddenRecurring(key = "clouddrive", amountSatang = 12_001L),
        )

        val report = RecurringDetector.report(items, hidden, today, bangkok)
        assertEquals(listOf("หอพักสุขใจ", "CloudDrive"), report.active.map { it.name })
        assertEquals(500_000L + 10_000L, report.monthlyTotalSatang)

        assertEquals(listOf("หอพักสุขใจ", "StreamBox"), report.hidden.map { it.name })
        assertEquals(listOf(25_000L, 10_000L), report.hidden.map { it.averageSatang })
    }

    @Test
    fun `encodeHidden and decodeHidden round trip and reject malformed lines`() {
        val entry = HiddenRecurring(key = "หอพักสุขใจ", amountSatang = 25_000L)
        val encoded = RecurringDetector.encodeHidden(entry)
        assertEquals("หอพักสุขใจ\t25000", encoded)
        assertEquals(entry, RecurringDetector.decodeHidden(encoded!!))
        assertEquals(entry, RecurringDetector.decodeHidden(" หอพักสุขใจ \t 25000 \r"))

        // encode ค่าที่ไม่ถูกต้องต้องคืน null
        assertNull(RecurringDetector.encodeHidden(HiddenRecurring("", 10_000L)))
        assertNull(RecurringDetector.encodeHidden(HiddenRecurring("bad\tkey", 10_000L)))
        assertNull(RecurringDetector.encodeHidden(HiddenRecurring("bad\nkey", 10_000L)))
        assertNull(RecurringDetector.encodeHidden(HiddenRecurring("valid", 0L)))
        assertNull(RecurringDetector.encodeHidden(HiddenRecurring("valid", -500L)))

        // decode บรรทัดผิดรูปแบบต้องคืน null
        assertNull(RecurringDetector.decodeHidden(""))
        assertNull(RecurringDetector.decodeHidden("ไม่มีแท็บ"))
        assertNull(RecurringDetector.decodeHidden("เกิน\t100\t200"))
        assertNull(RecurringDetector.decodeHidden("\t1000"))
        assertNull(RecurringDetector.decodeHidden("key\tabc"))
        assertNull(RecurringDetector.decodeHidden("key\t0"))
        assertNull(RecurringDetector.decodeHidden("key\t-100"))
        assertNull(RecurringDetector.decodeHidden("a\nb\t100"))
    }
}
