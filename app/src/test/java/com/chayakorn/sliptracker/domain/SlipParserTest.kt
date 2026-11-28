package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit test ของ SlipParser
 *
 * โฟลเดอร์ src/test = test ที่รันบน JVM ของคอม (เร็ว ไม่ต้องใช้ emulator)
 * ต่างจาก src/androidTest ที่ต้องรันบนเครื่อง Android
 *
 * รันได้ 2 ทาง:
 * - Android Studio: กดไอคอน ▶ ข้าง class หรือข้างแต่ละ @Test
 * - PowerShell: .\gradlew.bat :app:testDebugUnitTest
 */
class SlipParserTest {

    /**
     * สร้าง OcrLine แบบย่อ: สนใจแค่ข้อความกับความสูง
     * top ไม่มีผลกับ parser แต่ใส่ให้เรียงจากบนลงล่างเหมือนสลิปจริง
     */
    private fun line(text: String, height: Int, top: Int = 0) =
        OcrLine(text = text, left = 0, top = top, right = 500, bottom = top + height)

    /** ยอดเงินเป็นสตางค์ (Long) เทียบตรง ๆ ได้เลย ไม่ต้องมี delta เหมือน Double */
    private fun assertAmount(expected: Long, actual: Long?) =
        assertEquals(expected, actual)

    // ---------------------------------------------------------------------------------
    // สลิปจริง
    // ---------------------------------------------------------------------------------

    /**
     * ข้อความ OCR จริงจากสลิปกรุงไทย (Krungthai NEXT) โอน 50.00 บาท วันที่ 20 พ.ย. 2569
     * ได้จากแอปขั้นที่ 3 บน emulator ความสูง (h) เป็นค่าจริงทุกบรรทัด
     *
     * เปลี่ยนเป็นค่าปลอมแล้ว: รหัสอ้างอิง, เลขบัญชีท้าย ๆ, ชื่อผู้โอนที่ OCR อ่านมั่ว
     *
     * จุดสำคัญ: บรรทัดที่สูงที่สุดคือไอคอน "e" (75) และคำไทยมั่ว ๆ "Suñnnsums" (71)
     * ไม่ใช่ยอดเงิน (65) ถ้าเทียบความสูงทุกบรรทัดจะเดาผิด
     */
    private val krungthaiSlip50 = listOf(
        line("e", 75, top = 860),                       // ไอคอนแอป e-wallet ของผู้รับ
        line("lauLūuäiỗ", 61, top = 300),               // "โอนเงินสำเร็จ"
        line("sKaðvāu A1b2c3d4e5f6a7b8c", 35, top = 395), // "รหัสอ้างอิง ..." (ค่าปลอม)
        line("Din", 28, top = 510),                     // "จาก"
        line("Una XXXX ***", 62, top = 580),            // ชื่อผู้โอน (ค่าปลอม)
        line("nşulna", 64, top = 660),                  // "กรุงไทย"
        line("Krungthai", 63, top = 110),               // โลโก้ธนาคาร
        line("nşulna", 49, top = 180),                  // "กรุงไทย" ใต้โลโก้
        line("XXX-X-XX123-4", 37, top = 745),           // เลขบัญชีผู้โอน (ค่าปลอม)
        line("wšoULWá", 45, top = 1030),                // "พร้อมเพย์"
        line("XXX-XXXXXXXX-9999", 36, top = 1110),      // พร้อมเพย์ผู้รับ (ค่าปลอม)
        line("auɔutūu", 50, top = 1240),                // "จำนวนเงิน"
        line("AisssuLūau", 48, top = 1345),             // "ค่าธรรมเนียม"
        line("Suñnnsums", 71, top = 1440),              // "วันที่ทำรายการ"
        line("50.00 Un", 65, top = 1235),               // "50.00 บาท" ← ยอดเงิน
        line("0.00 Uin", 46, top = 1345),               // "0.00 บาท" ← ค่าธรรมเนียม
        line("20 W.a. 2569- 19:43", 41, top = 1440),    // "20 พ.ย. 2569 - 19:43"
    )

    @Test
    fun `real Krungthai slip - finds 50,00 not the taller icon or Thai text`() {
        assertAmount(5000L, SlipParser.parseAmount(krungthaiSlip50))
    }

    @Test
    fun `real Krungthai slip - only candidate is 50 after dropping fee 0,00`() {
        val values = SlipParser.findAmountCandidates(krungthaiSlip50).map { it.satang }
        assertEquals(listOf(5000L), values)
    }

    /**
     * ข้อความ OCR จริงจากสลิป K PLUS (กสิกรไทย) โอน 517.66 บาท วันที่ 1 ม.ค. 2569 เวลา 02:15
     * ดึงจากแอปบนมือถือจริง (Samsung Galaxy A52 5G) ความสูง (h) เป็นค่าจริงทุกบรรทัด
     * เรียงตามลำดับ Block ที่ ML Kit ส่งมา (top ไม่ใช่ค่าจริง ใส่ให้เรียงลงมาเฉย ๆ)
     *
     * เปลี่ยนเป็นค่าปลอมแล้ว: ชื่อผู้โอน/ผู้รับที่ OCR อ่านมั่ว, เลขบัญชี, เลขที่รายการ, รหัสอ้างอิง
     *
     * จุดสำคัญ: บรรทัดที่สูงที่สุด (h=67–68) คือโลโก้/แบนเนอร์ด้านล่างของสลิป ("K+", "20 25", "L026 PLAN")
     * ไม่ใช่ยอดเงิน และมีตัวเลข "20 25" ที่ไม่มีจุดทศนิยม parser ต้องไม่หยิบมา
     */
    private val kplusSlip517 = listOf(
        line("1A.A. 69 02:15 H.", 33, top = 100),       // "1 ม.ค. 69 02:15 น."
        line("K+", 11, top = 150),                       // โลโก้เล็ก
        line("LauñsNams:", 46, top = 200),               // "โอนเงินสำเร็จ"
        line("Una XXXX", 46, top = 260),                 // ชื่อผู้โอน (ค่าปลอม)
        line("XXX-X-x1234-x", 34, top = 320),            // เลขบัญชีผู้โอน (ค่าปลอม)
        line("XXXX XXXX-XXXXXXXX", 52, top = 380),       // ชื่อผู้รับ (ค่าปลอม)
        line("202601O10000001", 28, top = 440),          // เลขที่รายการ (ค่าปลอม, OCR อ่าน 0 เป็น O)
        line("016001000000BQRO0001", 29, top = 480),     // รหัสอ้างอิง (ค่าปลอม)
        line("517.66 UNn", 34, top = 540),               // "517.66 บาท" ← ยอดเงิน
        line("0.00 unn", 32, top = 590),                 // "0.00 บาท" ← ค่าธรรมเนียม
        line("K+", 67, top = 700),                       // แบนเนอร์ด้านล่าง
        line("20 25", 67, top = 780),                    // แบนเนอร์ด้านล่าง
        line("L026 PLAN", 68, top = 860),                // แบนเนอร์ด้านล่าง
    )

    @Test
    fun `real K PLUS slip - finds 517,66 not the taller banner`() {
        assertAmount(51766L, SlipParser.parseAmount(kplusSlip517))
    }

    @Test
    fun `real K PLUS slip - only candidate is 517,66`() {
        assertEquals(listOf(51766L), SlipParser.findAmountCandidates(kplusSlip517).map { it.satang })
    }

    // ---------------------------------------------------------------------------------
    // สลิปจำลอง (จากขั้นที่ 2–3) ความสูงเป็นค่าจริงจาก OCR บน emulator
    // ---------------------------------------------------------------------------------

    @Test
    fun `fake slip with comma amount - 1,250,00`() {
        val lines = listOf(
            line("TEST SLIP + QR", 42),
            line("21 Nov 26 17:45", 27),
            line("Ref 987654321 0XYZ", 27),  // OCR แทรกช่องว่างในเลขอ้างอิง
            line("1,250.00", 86),
            line("Fee 0.00", 27),
        )
        assertAmount(125000L, SlipParser.parseAmount(lines))
    }

    @Test
    fun `fake slip - 45,00`() {
        val lines = listOf(
            line("TEST SLIP", 46),
            line("21 Nov 26 13:20", 32),
            line("Ref 0123456789ABC", 27),
            line("45.00", 72),
            line("Fee 0.00", 27),
        )
        assertAmount(4500L, SlipParser.parseAmount(lines))
    }

    // ---------------------------------------------------------------------------------
    // กรณีขอบ (edge cases)
    // ---------------------------------------------------------------------------------

    @Test
    fun `no lines - returns null`() {
        assertNull(SlipParser.parseAmount(emptyList()))
    }

    @Test
    fun `only fee 0,00 - returns null`() {
        assertNull(SlipParser.parseAmount(listOf(line("0.00 Uin", 46))))
    }

    @Test
    fun `date, time, year and account numbers are not amounts`() {
        val lines = listOf(
            line("20 W.a. 2569- 19:43", 41),
            line("XXX-X-XX123-4", 37),
            line("Ref 0123456789ABC", 27),
            line("2569", 60),
        )
        assertNull(SlipParser.parseAmount(lines))
    }

    @Test
    fun `taller amount wins over larger amount`() {
        // เช่น สลิปบางแบบแสดงยอดคงเหลือตัวเล็ก ๆ ยอดโอนตัวใหญ่
        val lines = listOf(
            line("Balance 9,999.00", 30),
            line("120.00", 80),
        )
        assertAmount(12000L, SlipParser.parseAmount(lines))
    }

    @Test
    fun `same height - larger amount wins`() {
        val lines = listOf(
            line("80.00", 50),
            line("300.00", 50),
        )
        assertAmount(30000L, SlipParser.parseAmount(lines))
    }

    @Test
    fun `comma without decimals is an amount`() {
        assertAmount(125000L, SlipParser.parseAmount(listOf(line("1,250", 60))))
    }

    @Test
    fun `amount with text around it in the same line`() {
        assertAmount(5000L, SlipParser.parseAmount(listOf(line("Amount 50.00 THB", 60))))
    }

    @Test
    fun `big amount with several commas`() {
        assertAmount(123456789L, SlipParser.parseAmount(listOf(line("1,234,567.89", 60))))
    }

    @Test
    fun `does not take part of a long number`() {
        // ถ้าไม่มี lookbehind regex อาจจับ "3456789.00" หรือ "250.00" จากเลขยาว ๆ
        val values = SlipParser.findAmountCandidates(
            listOf(
                line("123456789.00", 60),
                line("1,250.00", 60),
            ),
        ).map { it.satang }
        assertEquals(listOf(125000L), values)
    }

    @Test
    fun `Thai digits are not matched`() {
        // ใช้ [0-9] ใน regex จึงไม่จับเลขไทย (ML Kit ละตินก็อ่านเลขไทยไม่ได้อยู่แล้ว)
        assertNull(SlipParser.parseAmount(listOf(line("๕๐.๐๐", 60))))
    }

    @Test
    fun `several amounts in one line - fee dropped`() {
        val values = SlipParser.findAmountCandidates(listOf(line("50.00 / 0.00", 60))).map { it.satang }
        assertEquals(listOf(5000L), values)
    }

    /**
     * สลิปเป๋าตังจริง (A3.1, ตัวอักษรถูกปิดเป็น a และตัวเลขเปลี่ยนเป็นค่าปลอม):
     * ยอดเป็นจำนวนเต็ม "50 บาท" ที่ ML Kit อ่านเป็น "50 unn" ไม่มีทศนิยม เดิมจึงหายอดไม่เจอ
     */
    @Test
    fun `PaoTang integer amount followed by baht is found`() {
        val lines = listOf(
            line("aaaaaaaa1", 27),
            line("aaa a2", 75),           // โลโก้ตัวใหญ่ ไม่ใช่ยอดเงิน
            line("12 a.3. 2569", 24),
            line("888 aaaaaaaa 1234", 21),  // เลขบัญชี/เลขอ้างอิง ต้องไม่ถูกจับ
            line("50 unn", 39),
            line("0 Un", 20),              // ค่าธรรมเนียม 0 บาท
            line("9aaaaaaaaa 9 a.a. 2569 16:06:12", 30),
        )
        assertEquals(5000L, SlipParser.parseAmount(lines))
        assertEquals(listOf(5000L), SlipParser.findAmountCandidates(lines).map { it.satang })
    }

    @Test
    fun `integer amount is only accepted when the whole line is number plus baht`() {
        assertEquals(null, SlipParser.parseAmount(listOf(line("Ref 123 Un", 40))))
        assertEquals(null, SlipParser.parseAmount(listOf(line("1234 5678", 40))))
        assertEquals(null, SlipParser.parseAmount(listOf(line("50 lu", 40))))
        assertEquals(120000L, SlipParser.parseAmount(listOf(line("1,200 Uin", 40))))
    }
}
