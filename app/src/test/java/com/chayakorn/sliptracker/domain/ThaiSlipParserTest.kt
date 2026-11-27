package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThaiSlipParserTest {

    @Test
    fun `normalizes Tesseract decomposed sara am and extra spaces`() {
        // Tesseract มักอ่าน "ำ" (\u0E33) เป็น "ํา" (\u0E4D\u0E32)
        val raw = "จ\u0E4D\u0E32นวนเงิน   ส\u0E4D\u0E32เร็จ\u200B"
        assertEquals("จำนวนเงิน สำเร็จ", ThaiSlipParser.normalize(raw))
    }

    @Test
    fun `finds all 12 Thai month abbreviations including spaced OCR dots`() {
        val samples = listOf(
            "1 ม.ค. 69 02:15 น.",
            "14 ก. พ. 2569 10:00",
            "5 มี.ค. 2569 - 08:30",
            "13 เม.ย. 2569 12:00",
            "1 พ.ค. 69 09:15",
            "20 มิ.ย. 2569 18:00",
            "15 ก.ค. 2569 11:11",
            "12 ส.ค. 2569 14:20",
            "30 ก.ย. 2569 16:45",
            "23 ต.ค. 2569 21:05",
            "20 พ. ย. 2569 - 19:43",
            "31 ธ.ค. 2569 23:59",
        )
        val actual = samples.map { ThaiSlipParser.findThaiMonth(listOf(it)) }
        assertEquals((1..12).toList(), actual)
    }

    @Test
    fun `finds full Thai month names`() {
        assertEquals(11, ThaiSlipParser.findThaiMonth(listOf("20 พฤศจิกายน 2569 19:43")))
        assertEquals(1, ThaiSlipParser.findThaiMonth(listOf("1 มกราคม 2569 02:15")))
    }

    @Test
    fun `tolerates stray lower vowel attached to dot by Tesseract`() {
        // พบจริงจาก Tesseract บน Android: อ่าน "พ.ย." เป็น "พ.ุย."
        assertEquals(11, ThaiSlipParser.findThaiMonth(listOf("20 พ.\u0E38ย. 2569 - 19:43")))
    }

    @Test
    fun `does not falsely match ordinary Thai words without dots`() {
        // "พยากรณ์" มีตัว "พย" แต่ไม่มีจุด ต้องไม่ถูกเข้าใจผิดว่าเป็น พ.ย.
        assertNull(ThaiSlipParser.findThaiMonth(listOf("ร้านพยากรณ์ 50.00 บาท")))
    }

    @Test
    fun `prefers month on date line over unrelated text`() {
        val lines = listOf(
            "ห้างหุ้นส่วน จ.ก.ด.",
            "20 พ.ย. 2569 - 19:43",
        )
        assertEquals(11, ThaiSlipParser.findThaiMonth(lines))
    }

    @Test
    fun `parses full Thai slip date with Thai or Arabic digits`() {
        val parsed = ThaiSlipParser.findThaiSlipDate(listOf("20 พ. ย. 2569 - 19:43"))
        assertEquals(TxnTimeResolver.SlipDate(20, 11, 2026, 19, 43), parsed)

        val thaiDigits = ThaiSlipParser.findThaiSlipDate(listOf("๑ ม.ค. ๖๙ ๐๒:๑๕ น."))
        assertEquals(TxnTimeResolver.SlipDate(1, 1, 2026, 2, 15), thaiDigits)
    }

    @Test
    fun `extracts receiver after explicit Thai label on same or next line`() {
        val sameLine = listOf(
            "โอนเงินสำเร็จ",
            "จาก นาย สมชาย ตัวอย่าง",
            "ไปยัง ร้านข้าวมันไก่ ป้าแดง",
            "จำนวนเงิน 50.00 บาท",
        )
        assertEquals("ร้านข้าวมันไก่ ป้าแดง", ThaiSlipParser.parseReceiver(sameLine))

        val nextLine = listOf(
            "โอนเงินสำเร็จ",
            "ไปยัง",
            "พร้อมเพย์",
            "นาย สมศักดิ์ ใจดี",
            "XXX-XXXXXXXX-9999",
            "จำนวนเงิน 120.00 บาท",
        )
        assertEquals("นาย สมศักดิ์ ใจดี", ThaiSlipParser.parseReceiver(nextLine))
    }

    @Test
    fun `extracts receiver in K PLUS layout without explicit label`() {
        val kplus = listOf(
            "1 ม.ค. 69 02:15 น.",
            "โอนเงินสำเร็จ",
            "นาย สมชาย ตัวอย่าง",
            "XXX-X-x1234-x",
            "บจก. ร้านสะดวกซื้อ ตัวอย่าง",
            "เลขที่รายการ 202601010000001",
            "517.66 บาท",
        )
        assertEquals("บจก. ร้านสะดวกซื้อ ตัวอย่าง", ThaiSlipParser.parseReceiver(kplus))
    }

    @Test
    fun `extracts receiver and month from real Krungthai Tesseract layout with icon noise`() {
        // โครงสร้างจากผล Tesseract จริงบนสลิปกรุงไทย (เปลี่ยนชื่อ เลขบัญชี และรหัสอ้างอิงเป็นค่าปลอมแล้ว)
        // บทเรียนจริง: ไอคอนข้างคำว่า "ไปยัง" กลายเป็น "| 6]  ไปยัง" และ XXX กลายเป็น %%%
        val krungthaiThaiOcr = listOf(
            "[ กรุงไทย",
            "โอนเงินส\u0E4D\u0E32เรือ",
            "รหัสอ้างอิง A1b2c3d4e5f6a7b8c",
            "นาย สมชาย ตัวอย่าง",
            "กรุงไทย",
            "%%%-%-%%123-4",
            "| 6]  ไปยัง",
            "นาย สมศักดิ์ ตัวอย่าง",
            "พร้อมเพย์",
            ")00(200000006(-9999",
            "จ\u0E4D\u0E32นวนเงิน 50.00 บาท",
            "ค่าธรรมเนียม 0.00 บาท",
            "วันที่ท\u0E4D\u0E32รายการ 20 พ.ย. 2569 - 19:43",
        )
        assertEquals(11, ThaiSlipParser.findThaiMonth(krungthaiThaiOcr))
        assertEquals("นาย สมศักดิ์ ตัวอย่าง", ThaiSlipParser.parseReceiver(krungthaiThaiOcr))
    }

    @Test
    fun `extracts receiver after percent-masked sender account when label is absent`() {
        val percentMasked = listOf(
            "1 ม.ค. 69 02:15 น.",
            "นาย สมชาย ตัวอย่าง",
            "%%%-%-%%123-4",
            "ร้านกาแฟ ตัวอย่าง",
            "จ\u0E4D\u0E32นวนเงิน 65.00 บาท",
        )
        assertEquals("ร้านกาแฟ ตัวอย่าง", ThaiSlipParser.parseReceiver(percentMasked))
    }

    @Test
    fun `returns null when slip has only account numbers and totals`() {
        val noReceiver = listOf(
            "โอนเงินสำเร็จ",
            "XXX-X-XX123-4",
            "พร้อมเพย์",
            "XXX-XXXXXXXX-9999",
            "จำนวนเงิน 50.00 บาท",
        )
        assertNull(ThaiSlipParser.parseReceiver(noReceiver))
    }
}
