package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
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
    fun `returns matched raw Thai month token for benchmark diagnostics`() {
        val match = ThaiSlipParser.findThaiMonthMatch(listOf("20 พ. ย. 2569 - 19:43"))
        assertEquals(ThaiSlipParser.ThaiMonthMatch(month = 11, token = "พ. ย."), match)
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

    @Test
    fun `extracts receiver after Krungthai label with Thai icon garbage before label`() {
        val krungthaiPromptPay = listOf(
            "รหัสอ้างอิง 99กข9",
            "ภข  จาก",
            "นาย สมชาย ใจดี\"* *",
            "กรุงไทย",
            "%%%-%-%%99-9",
            "ภข'  ไปยัง",
            "นาย สมศักดิ์ มีสุข",
            "พร้อมเพย์",
            ")99(-99<-99",
            "ยอด 99.99 บาท",
            "ค่าธรรมเนียม   0.00 บาท",
            "ภข  20 พ.ย. 69 - 19:43",
        )
        assertEquals("นาย สมศักดิ์ มีสุข", ThaiSlipParser.parseReceiver(krungthaiPromptPay))

        val krungthaiBank = listOf(
            "รหัสอ้างอิง 99กข9",
            "ภข  จาก",
            "นาย สมชาย ใจดี\"* *",
            "กรุงไทย",
            "%#%#-%-%%99-9",
            "ภข9  ไปยัง",
            "น.ส. สุดา มีสุข",
            "กสิกรไทย",
            "%%%-%-%%99-9",
        )
        assertEquals("น.ส. สุดา มีสุข", ThaiSlipParser.parseReceiver(krungthaiBank))

        val krungthaiNoSpaceHonorific = listOf(
            "รหัสอ้างอิง 1234",
            "ภข|    ไปยัง",
            "นายสมศักดิ์ ใจดี",
            "พร้อมเพย์",
        )
        assertEquals("นายสมศักดิ์ ใจดี", ThaiSlipParser.parseReceiver(krungthaiNoSpaceHonorific))

        val krungthaiBillerCode = listOf(
            "»: กข",
            "รหัสอ้างอิง",
            "99",
            "นาย สมชาย ใจดี\"\"”",
            "กรุงไทย",
            "%*%-%-%%99-9",
            "ไปยัง",
            "ร้านป้า9แดง-สาขา99",
            "(กข99)",
        )
        assertEquals("ร้านป้า9แดง-สาขา99", ThaiSlipParser.parseReceiver(krungthaiBillerCode))
    }

    @Test
    fun `extracts receiver in K PLUS transfer with garbage prefix before honorific`() {
        val kplusTransfer = listOf(
            "โอนเงินสำเร็จ",
            "' กข<“+",
            "9 พ.ย. 69 19:43 น.",
            "นาย สมชาย",
            "กขค.กสิกรไทย",
            "กขค    %%%-%-%99-%",
            "กขค)  น.ส. สุดา มีสุข",
            "กขค.กรุงไทย",
            "%%%-%-%99-%",
            "ยอด:",
            "9,99.99(9 บาท",
        )
        assertEquals("น.ส. สุดา มีสุข", ThaiSlipParser.parseReceiver(kplusTransfer))

        val kplusWithoutMaskedAccount = listOf(
            "โอนเงินสำเร็จ",
            "นาย สมชาย ใจดี",
            "ธ.กสิกรไทย",
            "กขค)  นาย สมศักดิ์ รักดี",
            "ธ.กรุงไทย",
            "50.00 บาท",
        )
        assertEquals("นาย สมศักดิ์ รักดี", ThaiSlipParser.parseReceiver(kplusWithoutMaskedAccount))
    }

    @Test
    fun `extracts trimmed biller line in K PLUS bill payment`() {
        val kplusBill = listOf(
            "จ่ายบิลสำเร็จ 9<",
            "9 พ.ย. 69 19:43 น. +",
            "นาย สมชาย",
            "กขค.กสิกรไทย",
            "กขค    %%%-%-%99-%",
            "  กข9  99 ร้าน ป้าแดง 9สาขา99 (ตัวอย่าง)  ",
            "99",
            "99",
            "ยอด:",
            "99.9 9 บาท",
        )
        assertEquals("กข9 99 ร้าน ป้าแดง 9สาขา99 (ตัวอย่าง)", ThaiSlipParser.parseReceiver(kplusBill))
    }

    @Test
    fun `never returns sender or label or short junk`() {
        val senderOnlyKrungthai = listOf(
            "รหัสอ้างอิง 1234",
            "ภข  จาก",
            "นาย สมชาย ใจดี\"* *",
            "กรุงไทย",
            "ค่าธรรมเนียม 0.00 บาท",
        )
        assertNull(ThaiSlipParser.parseReceiver(senderOnlyKrungthai))

        val senderOnlyKPlus = listOf(
            "โอนเงินสำเร็จ",
            "นาย สมชาย ใจดี",
            "ธ.กสิกรไทย",
            "50.00 บาท",
        )
        assertNull(ThaiSlipParser.parseReceiver(senderOnlyKPlus))

        val junkAfterLabel = listOf(
            "ภข'  ไปยัง",
            "กข",
            "99",
            "AB",
            ")99(-99<-99",
            "ภข  จาก",
            "วันที่ 20 พ.ย. 69",
            "99.9 9 บาท",
            "เลขที่รายการ 1234",
            "รหัสอ้างอิง 1234",
            "ค่าธรรมเนียม 0.00 บาท",
        )
        assertNull(ThaiSlipParser.parseReceiver(junkAfterLabel))
    }

    @Test
    fun `strips trailing OCR quote and star noise while keeping masked surname asterisks`() {
        val trailingNoise = listOf(
            "ไปยัง",
            "นาย สมชาย ใจดี\"* *",
        )
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.parseReceiver(trailingNoise))

        val trailingQuotes = listOf(
            "ไปยัง",
            "ร้าน ป้าแดง\"\"”",
        )
        assertEquals("ร้าน ป้าแดง", ThaiSlipParser.parseReceiver(trailingQuotes))

        val maskedSurname = listOf(
            "ไปยัง",
            "นาย สมชาย ใ***",
        )
        assertEquals("นาย สมชาย ใ***", ThaiSlipParser.parseReceiver(maskedSurname))
    }

    @Test
    fun `month abbreviation with a lower vowel instead of the first dot`() {
        // Tesseract หลังปรับภาพแบบ Otsu อ่าน "20 พ.ย. 2569" เป็น "20 พุย. 2569" (พบใน ThaiTextReaderTest)
        assertEquals(11, ThaiSlipParser.findThaiMonth(listOf("20 พุย. 2569 - 19:43")))
        assertEquals(1, ThaiSlipParser.findThaiMonth(listOf("1 มุค. 69 02:15 น.")))
        // ไม่มีจุดท้ายเลย ไม่ถือว่าเป็นเดือน (กันคำทั่วไปที่บังเอิญมีตัวอักษรเรียงกัน)
        assertEquals(null, ThaiSlipParser.findThaiMonth(listOf("พุยพุ้ย")))
    }

    @Test
    fun `findReceiverLineIndex returns original line index even with blank lines`() {
        val linesWithBlanks = listOf(
            "",
            "ไปยัง",
            "   ",
            "พร้อมเพย์",
            "นาย สมศักดิ์ ใจดี",
            "จำนวนเงิน 120.00 บาท",
        )
        assertEquals(4, ThaiSlipParser.findReceiverLineIndex(linesWithBlanks))
        assertEquals("นาย สมศักดิ์ ใจดี", ThaiSlipParser.parseReceiver(linesWithBlanks))

        val inlineLines = listOf(
            "โอนเงินสำเร็จ",
            "ไปยัง ร้านข้าวมันไก่ ป้าแดง",
            "จำนวนเงิน 50.00 บาท",
        )
        assertEquals(1, ThaiSlipParser.findReceiverLineIndex(inlineLines))
        assertEquals("ร้านข้าวมันไก่ ป้าแดง", ThaiSlipParser.parseReceiver(inlineLines))
    }

    @Test
    fun `findReceiverLabelIndex returns label index and null for label-less layouts`() {
        val krungthai = listOf(
            "",
            "จาก",
            "นาย สมชาย ตัวอย่าง",
            "ภข' ไปยัง",
            "พร้อมเพย์",
        )
        assertEquals(3, ThaiSlipParser.findReceiverLabelIndex(krungthai))

        val kplus = listOf(
            "โอนเงินสำเร็จ",
            "นาย สมชาย ตัวอย่าง",
            "XXX-X-x1234-x",
            "บจก. ร้านสะดวกซื้อ ตัวอย่าง",
        )
        assertNull(ThaiSlipParser.findReceiverLabelIndex(kplus))
    }

    @Test
    fun `extracts TrueMoney wallet-to-wallet receiver after arrow line with quote`() {
        val trueMoneyWithQuote = listOf(
            "ทรูมันนี่",
            "9 99.99",
            "ผู้โอน  สมนึก ใจร้าย+***",
            "บัญชีทรูมันนี่ 99*-**-99",
            "จากผู้ส่ง",
            "<<<",
            "ผู้รับ ”สมชาย ใจดี",
            "บัญชีทรูมันนี่ 99*-***-99",
            "วันที่ทำรายการ  20 พ.ย. 69 19:43:00",
        )
        assertEquals(6, ThaiSlipParser.findReceiverLineIndex(trueMoneyWithQuote))
        assertEquals("สมชาย ใจดี", ThaiSlipParser.parseReceiver(trueMoneyWithQuote))
    }

    @Test
    fun `extracts TrueMoney receiver after arrow line with two or more spaces`() {
        val trueMoneyWithSpaces = listOf(
            "ทรูมันนี่",
            "50.00",
            "ผู้โอน  สมนึก ใจร้าย+***",
            "บัญชีทรูมันนี่ 99*-**-99",
            "จากผู้ส่ง",
            "<<<",
            "ไปยัง   สมชาย ใจดี",
            "บัญชีทรูมันนี่ 99*-***-99",
            "วันที่ทำรายการ  20 พ.ย. 69 19:43:00",
        )
        assertEquals(6, ThaiSlipParser.findReceiverLineIndex(trueMoneyWithSpaces))
        assertEquals("สมชาย ใจดี", ThaiSlipParser.parseReceiver(trueMoneyWithSpaces))
    }

    @Test
    fun `TrueMoney never returns sender with trailing asterisks when receiver is missing after arrow`() {
        val trueMoneyMissingReceiver = listOf(
            "ทรูมันนี่",
            "9 99.99",
            "ผู้โอน  สมนึก ใจร้าย+***",
            "บัญชีทรูมันนี่ 99*-**-99",
            "จากผู้ส่ง",
            "<<<",
            "บัญชีทรูมันนี่ 99*-***-99",
            "วันที่ทำรายการ  20 พ.ย. 69 19:43:00",
        )
        assertEquals(2, ThaiSlipParser.findSenderLineIndex(trueMoneyMissingReceiver))
        assertEquals("สมนึก ใจร้าย+***", ThaiSlipParser.parseSender(trueMoneyMissingReceiver))
        assertNull(ThaiSlipParser.findReceiverLineIndex(trueMoneyMissingReceiver))
        assertNull(ThaiSlipParser.parseReceiver(trueMoneyMissingReceiver))
    }

    @Test
    fun `Krungthai bill payment with only sender name never returns sender as receiver`() {
        val krungthaiBillOnlySender = listOf(
            "โอนเงินสำเร็จ",
            "รหัสอ้างอิง 99กข9",
            "ภข  จาก",
            "นาย สมชาย ใจดี\"* *",
            "กรุงไทย",
            "%%%-%-%%99-9",
            "ภข'  ไปยัง",
            "50.00 บาท",
        )
        val senderIdx = ThaiSlipParser.findSenderLineIndex(krungthaiBillOnlySender)
        val receiverIdx = ThaiSlipParser.findReceiverLineIndex(krungthaiBillOnlySender)
        assertEquals(3, senderIdx)
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.parseSender(krungthaiBillOnlySender))
        assertNotEquals(senderIdx, receiverIdx)
        assertNull(receiverIdx)
        assertNull(ThaiSlipParser.parseReceiver(krungthaiBillOnlySender))

        // กรณีไม่มีคำว่า "ไปยัง" และบรรทัดยอดเงินอยู่ถัดจากชื่อธนาคาร: ต้องไม่คืนบรรทัดผู้โอนเช่นกัน
        val krungthaiBillNoToLabel = listOf(
            "โอนเงินสำเร็จ",
            "ภข  จาก",
            "นาย สมชาย ใจดี",
            "กรุงไทย",
            "50.00 บาท",
        )
        assertEquals(2, ThaiSlipParser.findSenderLineIndex(krungthaiBillNoToLabel))
        assertNull(ThaiSlipParser.findReceiverLineIndex(krungthaiBillNoToLabel))
    }

    @Test
    fun `Krungthai normal transfer extracts both sender and receiver`() {
        val krungthaiTransfer = listOf(
            "รหัสอ้างอิง 99กข9",
            "ภข  จาก",
            "นาย สมชาย ใจดี\"* *",
            "กรุงไทย",
            "%%%-%-%%99-9",
            "ภข'  ไปยัง",
            "น.ส. สุดา มีสุข",
            "กสิกรไทย",
            "%%%-%-%%88-8",
            "จำนวนเงิน 120.00 บาท",
        )
        assertEquals(2, ThaiSlipParser.findSenderLineIndex(krungthaiTransfer))
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.parseSender(krungthaiTransfer))
        assertEquals(6, ThaiSlipParser.findReceiverLineIndex(krungthaiTransfer))
        assertEquals("น.ส. สุดา มีสุข", ThaiSlipParser.parseReceiver(krungthaiTransfer))
    }

    @Test
    fun `K PLUS extracts first honorific line as sender`() {
        val kplus = listOf(
            "โอนเงินสำเร็จ",
            "9 พ.ย. 69 19:43 น.",
            "นางสาว สมหญิง รักดี",
            "ธ.กสิกรไทย",
            "%%%-%-%99-%",
            "นาย สมศักดิ์ มีสุข",
            "ธ.กรุงไทย",
            "%%%-%-%88-%",
            "50.00 บาท",
        )
        assertEquals(2, ThaiSlipParser.findSenderLineIndex(kplus))
        assertEquals("นางสาว สมหญิง รักดี", ThaiSlipParser.parseSender(kplus))
        assertEquals(5, ThaiSlipParser.findReceiverLineIndex(kplus))
        assertEquals("นาย สมศักดิ์ มีสุข", ThaiSlipParser.parseReceiver(kplus))
    }

    @Test
    fun `own transfer with same name on sender and receiver lines still returns receiver`() {
        val krungthaiOwnTransfer = listOf(
            "ภข  จาก",
            "นาย สมชาย ใจดี",
            "กรุงไทย",
            "%%%-%-%%11-1",
            "ภข'  ไปยัง",
            "นาย สมชาย ใจดี",
            "กสิกรไทย",
            "%%%-%-%%22-2",
        )
        assertEquals(1, ThaiSlipParser.findSenderLineIndex(krungthaiOwnTransfer))
        assertEquals(5, ThaiSlipParser.findReceiverLineIndex(krungthaiOwnTransfer))
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.parseSender(krungthaiOwnTransfer))
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.parseReceiver(krungthaiOwnTransfer))

        val kplusOwnTransfer = listOf(
            "โอนเงินสำเร็จ",
            "นาย สมชาย ใจดี",
            "ธ.กสิกรไทย",
            "XXX-X-x1111-x",
            "นาย สมชาย ใจดี",
            "ธ.กรุงไทย",
            "XXX-X-x2222-x",
        )
        assertEquals(1, ThaiSlipParser.findSenderLineIndex(kplusOwnTransfer))
        assertEquals(4, ThaiSlipParser.findReceiverLineIndex(kplusOwnTransfer))
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.parseReceiver(kplusOwnTransfer))
    }

    @Test
    fun `cleanReceiverLine strips leading honorific garbage, trailing quote stars, labels, and rejects junk`() {
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.cleanReceiverLine("ฮิ) นาย สมชาย ใจดี"))
        assertEquals("น.ส. สุดา มีสุข", ThaiSlipParser.cleanReceiverLine("กขค)  น.ส. สุดา มีสุข"))
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.cleanReceiverLine("นาย สมชาย ใจดี\"* *"))
        assertEquals("นาย สมชาย ใจดี", ThaiSlipParser.cleanReceiverLine("ฮิ) นาย สมชาย ใจดี\"* *"))
        assertEquals("ร้าน ป้าแดง", ThaiSlipParser.cleanReceiverLine("ภข' ไปยัง ร้าน ป้าแดง\"\"”"))
        assertEquals("บจก. ตัวอย่าง การค้า", ThaiSlipParser.cleanReceiverLine("\"บจก. ตัวอย่าง การค้า\""))
        assertEquals("นาย สมชาย ใ***", ThaiSlipParser.cleanReceiverLine("นาย สมชาย ใ***"))
        assertEquals(
            "สมชาย ใจดี",
            ThaiSlipParser.cleanReceiverLine("ผู้รับ ”สมชาย ใจดี", isTrueMoney = true),
        )

        val junkLines = listOf(
            "",
            "   ",
            "กข",
            "99",
            "พร้อมเพย์",
            "ธ.กสิกรไทย",
            "XXX-X-XX123-4",
            "%%%-%-%%99-9",
            "จำนวนเงิน 50.00 บาท",
            "\"* *",
        )
        for (junk in junkLines) {
            assertNull("Expected null for junk line: $junk", ThaiSlipParser.cleanReceiverLine(junk))
        }
    }

    @Test
    fun `re-read the receiver line only when there is no receiver label`() {
        // K PLUS ไม่มีป้าย "ไปยัง" → อ่านซ้ำ (วัดแล้วแม่นขึ้น) / Krungthai มีป้าย → ไม่อ่านซ้ำ (วัดแล้วแย่ลง)
        assertTrue(ThaiSlipParser.shouldRereadReceiverLine(listOf("นาย สมชาย ใจดี", "ธ.กสิกรไทย", "xxx-x-x1234-x", "น.ส. สุดา มีสุข", "ธ.กรุงไทย")))
        assertFalse(ThaiSlipParser.shouldRereadReceiverLine(listOf("ฮิ  จาก", "นาย สมชาย ใจดี", "กรุงไทย", "ฮิ'  ไปยัง", "น.ส. สุดา มีสุข", "พร้อมเพย์")))
    }
}
