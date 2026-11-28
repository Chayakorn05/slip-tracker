package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReceiverResolverTest {

    private fun line(
        text: String,
        top: Int,
        bottom: Int = top + 40,
        left: Int = 100,
        right: Int = 600,
        confidence: Float? = null,
    ) = OcrLine(
        text = text,
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        confidence = confidence,
    )

    @Test
    fun `rule 1 - chooses English when ML Kit conf is 0_85 even if Thai conf is high`() {
        val thaiLines = listOf(
            line("ภข' ไปยัง", top = 400, confidence = 0.90f),
            line("ษณ. ฮฮฮฮฮ ก", top = 460, confidence = 0.89f),
            line("พร้อมเพย์", top = 520, confidence = 0.92f),
        )
        val mlkitLines = listOf(
            line("Krungthai", top = 80, confidence = 0.95f),
            line("luyv", top = 400, confidence = 0.40f),
            line("Somchai Jaidee", top = 462, confidence = 0.85f),
            line("PromptPay", top = 520, confidence = 0.96f),
        )

        val result = ReceiverResolver.resolve(thaiLines, mlkitLines)
        assertEquals(
            ReceiverResolver.ReceiverChoice("Somchai Jaidee", ReceiverResolver.Source.ENGLISH),
            result,
        )
    }

    @Test
    fun `rule 1 - keeps Thai when ML Kit confidence is below 0_70 even if Thai conf is low`() {
        val thaiLines = listOf(
            line("ไปยัง", top = 400, confidence = 0.90f),
            line("นาย สมชาย ตัวอย่าง", top = 460, confidence = 0.55f),
        )
        val mlkitLines = listOf(
            line("Somchai Jaidee", top = 460, confidence = 0.65f),
        )

        val result = ReceiverResolver.resolve(thaiLines, mlkitLines)
        assertEquals(
            ReceiverResolver.ReceiverChoice("นาย สมชาย ตัวอย่าง", ReceiverResolver.Source.THAI),
            result,
        )
    }

    @Test
    fun `rule 2 - keeps Thai when ML Kit produces single plain word even with conf 0_9`() {
        val thaiLines = listOf(
            line("ไปยัง", top = 400, confidence = 0.92f),
            line("ร้านข้าวมันไก่ ตัวอย่าง", top = 460, confidence = 0.88f),
            line("จำนวนเงิน 50.00 บาท", top = 540, confidence = 0.95f),
        )
        val mlkitLines = listOf(
            line("Suiiisiams", top = 460, confidence = 0.90f),
            line("50.00 THB", top = 540, confidence = 0.98f),
        )

        val result = ReceiverResolver.resolve(thaiLines, mlkitLines)
        assertEquals(
            ReceiverResolver.ReceiverChoice("ร้านข้าวมันไก่ ตัวอย่าง", ReceiverResolver.Source.THAI),
            result,
        )
    }

    @Test
    fun `rule 2 - accepts single token with underscore or hyphen and rejects plain digit token`() {
        for (merchant in listOf("SOMCHAI_JD", "K-SHOP", "Store-A")) {
            val thaiLines = listOf(
                line("ไปยัง", top = 400, confidence = 0.90f),
                line("ฮฮฮ ฮฮฮ", top = 460, confidence = 0.70f),
            )
            val mlkitLines = listOf(
                line(merchant, top = 460, confidence = 0.85f),
            )
            assertEquals(
                ReceiverResolver.ReceiverChoice(merchant, ReceiverResolver.Source.ENGLISH),
                ReceiverResolver.resolve(thaiLines, mlkitLines),
            )
        }

        val thaiLines = listOf(
            line("ไปยัง", top = 400, confidence = 0.90f),
            line("ร้าน กขค ตัวอย่าง", top = 460, confidence = 0.85f),
        )
        assertEquals(
            ReceiverResolver.ReceiverChoice("ร้าน กขค ตัวอย่าง", ReceiverResolver.Source.THAI),
            ReceiverResolver.resolve(thaiLines, listOf(line("SHOP1", top = 460, confidence = 0.90f))),
        )
    }

    @Test
    fun `rule 3 - drops trailing non-ASCII parenthesised garbage and leading single char`() {
        val cases = listOf(
            "MR SOMCHAI J (âaờÜaaa)" to "MR SOMCHAI J",
            "KANOKON CHAICHOO (Īaúaữaaa)" to "KANOKON CHAICHOO",
            "a MR SOMCHAI" to "MR SOMCHAI",
            "e Somchai Jaidee" to "Somchai Jaidee",
            "J. SOMCHAI" to "J. SOMCHAI",
            "Cafe Example (Sukhumvit)" to "Cafe Example (Sukhumvit)",
        )
        for ((raw, expected) in cases) {
            val thaiLines = listOf(
                line("ไปยัง", top = 400, confidence = 0.90f),
                line("ฮฮฮ ฮฮฮฮ", top = 460, confidence = 0.75f),
            )
            val mlkitLines = listOf(
                line(raw, top = 460, confidence = 0.85f),
            )
            assertEquals(
                ReceiverResolver.ReceiverChoice(expected, ReceiverResolver.Source.ENGLISH),
                ReceiverResolver.resolve(thaiLines, mlkitLines),
            )
        }
    }

    @Test
    fun `rule 4 - picks English line between label and later Thai masked receiver line`() {
        val thaiLines = listOf(
            line("ภข' ไปยัง", top = 400, bottom = 440, confidence = 0.90f),
            // Tesseract skipped the English name at top=460 and picked this later line instead
            line("ช 8ทน***", top = 520, bottom = 560, confidence = 0.72f),
            line("จำนวนเงิน 50.00 บาท", top = 620, bottom = 660, confidence = 0.95f),
        )
        val mlkitLines = listOf(
            line("luyv", top = 400, bottom = 440, confidence = 0.35f),
            line("MR. SOMCHAI J", top = 460, bottom = 500, confidence = 0.85f),
            line("50.00 THB", top = 620, bottom = 660, confidence = 0.98f),
        )

        val result = ReceiverResolver.resolve(thaiLines, mlkitLines)
        assertEquals(
            ReceiverResolver.ReceiverChoice("MR. SOMCHAI J", ReceiverResolver.Source.ENGLISH),
            result,
        )
    }

    @Test
    fun `rule 4 - searches 3 line heights below label when Thai parser finds no receiver line`() {
        val thaiLines = listOf(
            line("ไปยัง", top = 400, bottom = 440, confidence = 0.90f),
            line("พร้อมเพย์", top = 520, bottom = 560, confidence = 0.92f),
            line("จำนวนเงิน 100.00 บาท", top = 620, bottom = 660, confidence = 0.95f),
        )
        val mlkitLines = listOf(
            line("K-SHOP", top = 460, bottom = 500, confidence = 0.88f),
            line("PromptPay", top = 520, bottom = 560, confidence = 0.96f),
        )

        val result = ReceiverResolver.resolve(thaiLines, mlkitLines)
        assertEquals(
            ReceiverResolver.ReceiverChoice("K-SHOP", ReceiverResolver.Source.ENGLISH),
            result,
        )
    }

    @Test
    fun `rule 5 - no label fallback rejects lottery office and low-conf lines, accepts MS SUDA M`() {
        val noLabelThai = listOf(
            line("โอนเงินสำเร็จ", top = 100, confidence = 0.90f),
            line("จำนวนเงิน 80.00 บาท", top = 600, confidence = 0.92f),
        )
        val lotteryOnly = listOf(
            line("THE GOVERNMENT LOTTERY OFFICE", top = 420, confidence = 0.98f),
            line("Somchai Jaidee", top = 480, confidence = 0.70f),
        )
        assertNull(ReceiverResolver.resolve(noLabelThai, lotteryOnly))

        val withHonorific = listOf(
            line("THE GOVERNMENT LOTTERY OFFICE", top = 200, confidence = 0.98f),
            line("MS SUDA M", top = 460, confidence = 0.86f),
        )
        assertEquals(
            ReceiverResolver.ReceiverChoice("MS SUDA M", ReceiverResolver.Source.ENGLISH),
            ReceiverResolver.resolve(noLabelThai, withHonorific),
        )
    }

    @Test
    fun `never chooses known bank or app label lines`() {
        val labels = listOf(
            "Krungthai",
            "PromptPay",
            "Prompt Pay",
            "PromtPay",
            "by KBank",
            "MAKE by KBank",
            "K PLUS",
            "TrueMoney Wallet",
            "SCB",
            "Kasikorn Bank",
            "Transfer Successful",
            "THE GOVERNMENT LOTTERY OFFICE",
        )
        for (label in labels) {
            val thaiLines = listOf(
                line("ไปยัง", top = 400, confidence = 0.90f),
                line("นาย สมชาย ตัวอย่าง", top = 460, confidence = 0.80f),
            )
            val mlkitLines = listOf(
                line(label, top = 460, confidence = 0.99f),
            )
            val result = ReceiverResolver.resolve(thaiLines, mlkitLines)
            assertEquals(
                "Label '$label' must not be chosen as English receiver",
                ReceiverResolver.ReceiverChoice("นาย สมชาย ตัวอย่าง", ReceiverResolver.Source.THAI),
                result,
            )

            val fallbackResult = ReceiverResolver.resolve(emptyList(), listOf(line(label, top = 460, confidence = 0.99f)))
            assertNull("Label '$label' must not be chosen in fallback", fallbackResult)
        }
    }

    @Test
    fun `returns null in fallback when multiple honorific English candidates exist`() {
        val mlkitLines = listOf(
            line("MR. SENDER EXAMPLE", top = 300, confidence = 0.95f),
            line("MS. RECEIVER EXAMPLE", top = 460, confidence = 0.95f),
        )
        assertNull(ReceiverResolver.resolve(emptyList(), mlkitLines))
    }

    @Test
    fun `joins two ML Kit pieces on the same row left to right and ignores adjacent rows`() {
        val thaiLines = listOf(
            line("ไปยัง", top = 400, confidence = 0.90f),
            line("ษณ ฮฮฮฮ ก", top = 460, bottom = 505, confidence = 0.40f),
        )
        val mlkitLines = listOf(
            line("PromptPay", top = 510, bottom = 550, left = 100, right = 300, confidence = 0.95f),
            line("SOMCHAI J", top = 462, bottom = 502, left = 220, right = 520, confidence = 0.92f),
            line("MR.", top = 460, bottom = 500, left = 110, right = 200, confidence = 0.88f),
        )

        val result = ReceiverResolver.resolve(thaiLines, mlkitLines)
        assertEquals(
            ReceiverResolver.ReceiverChoice("MR. SOMCHAI J", ReceiverResolver.Source.ENGLISH),
            result,
        )
    }

    @Test
    fun `keeps English honorifics and strips leading honorific-like garbage`() {
        val honorifics = listOf(
            "MR. SOMCHAI J" to "MR. SOMCHAI J",
            "e MR. SOMCHAI J" to "MR. SOMCHAI J",
            "6) MS. JANE DOE" to "MS. JANE DOE",
            "xx MRS. JANE DOE" to "MRS. JANE DOE",
            "ab MISS ANNA LEE" to "MISS ANNA LEE",
        )
        for ((raw, expected) in honorifics) {
            val thaiLines = listOf(
                line("ไปยัง", top = 400, confidence = 0.90f),
                line("ฮฮฮ ฮฮฮฮ", top = 460, confidence = 0.70f),
            )
            val mlkitLines = listOf(
                line(raw, top = 460, confidence = 0.90f),
            )
            assertEquals(
                ReceiverResolver.ReceiverChoice(expected, ReceiverResolver.Source.ENGLISH),
                ReceiverResolver.resolve(thaiLines, mlkitLines),
            )
        }
    }

    @Test
    fun `global fallback - Krungthai slip without label picks single English candidate`() {
        val thaiWithoutLabel = listOf(
            line("โอนเงินสำเร็จ", top = 120, confidence = 0.90f),
            line("นาย สมชาย ทดสอบ", top = 240, confidence = 0.90f),
            line("กรุงไทย", top = 300, confidence = 0.92f),
            line("จำนวนเงิน 50.00 บาท", top = 620, confidence = 0.95f),
        )
        val mlkitLines = listOf(
            line("Krungthai", top = 60, confidence = 0.98f),
            line("SOMCHAI_JD SHOP", top = 460, confidence = 0.80f),
            line("PromptPay", top = 520, confidence = 0.96f),
            line("50.00 THB", top = 620, confidence = 0.99f),
        )

        assertEquals(
            ReceiverResolver.ReceiverChoice("SOMCHAI_JD SHOP", ReceiverResolver.Source.ENGLISH),
            ReceiverResolver.resolve(thaiWithoutLabel, mlkitLines),
        )
    }

    @Test
    fun `global fallback - ignores alphanumeric reference codes and high-digit lines`() {
        val thaiWithoutLabel = listOf(
            line("โอนเงินสำเร็จ", top = 120, confidence = 0.90f),
            line("จำนวนเงิน 50.00 บาท", top = 620, confidence = 0.95f),
        )
        val mlkitLines = listOf(
            line("SOMCHAI_JD SHOP", top = 460, confidence = 0.80f),
            line("016308192921BORO0965", top = 560, confidence = 0.95f),
            line("69 PVIRTPCOPH80KYTY6", top = 600, confidence = 0.90f),
            line("ABC 12345", top = 650, confidence = 0.95f), // > 30% digits
        )

        assertEquals(
            ReceiverResolver.ReceiverChoice("SOMCHAI_JD SHOP", ReceiverResolver.Source.ENGLISH),
            ReceiverResolver.resolve(thaiWithoutLabel, mlkitLines),
        )
    }

    @Test
    fun `global fallback - keeps Thai when two valid English lines or low conf 0_70`() {
        val thaiWithReceiver = listOf(
            line("โอนเงินสำเร็จ", top = 120, confidence = 0.90f),
            line("นาย สมชาย ทดสอบ", top = 240, confidence = 0.90f),
            line("XXX-X-XX123-4", top = 300, confidence = 0.90f),
            line("นาย สมศักดิ์ ใจดี", top = 380, confidence = 0.92f),
        )
        val twoEnglish = listOf(
            line("MR SENDER ONE", top = 240, confidence = 0.85f),
            line("MS RECEIVER TWO", top = 460, confidence = 0.85f),
        )
        assertEquals(
            ReceiverResolver.ReceiverChoice("นาย สมศักดิ์ ใจดี", ReceiverResolver.Source.THAI),
            ReceiverResolver.resolve(thaiWithReceiver, twoEnglish),
        )

        val oneLowConf = listOf(
            line("SOMCHAI_JD SHOP", top = 460, confidence = 0.70f),
        )
        assertEquals(
            ReceiverResolver.ReceiverChoice("นาย สมศักดิ์ ใจดี", ReceiverResolver.Source.THAI),
            ReceiverResolver.resolve(thaiWithReceiver, oneLowConf),
        )
    }

    @Test
    fun `unwraps outer ASCII parentheses on candidate`() {
        val thaiWithoutLabel = listOf(
            line("โอนเงินสำเร็จ", top = 120, confidence = 0.90f),
            line("จำนวนเงิน 50.00 บาท", top = 620, confidence = 0.95f),
        )
        val mlkitLines = listOf(
            line("(K-SHOP)", top = 460, confidence = 0.80f),
        )

        assertEquals(
            ReceiverResolver.ReceiverChoice("K-SHOP", ReceiverResolver.Source.ENGLISH),
            ReceiverResolver.resolve(thaiWithoutLabel, mlkitLines),
        )
    }

    /**
     * สลิป TrueMoney จริง: หาผู้รับจากบรรทัดลูกศร "<<<" ได้แล้ว แต่ท้ายสลิปมีที่อยู่ภาษาอังกฤษ
     * ("Chang Wat Phayao,") ที่ ML Kit มั่นใจสูง ต้องไม่ถูกเอามาแทนชื่อไทย
     */
    @Test
    fun `TrueMoney arrow layout keeps the Thai receiver over an English address line`() {
        val thai = listOf(
            line("9 99.99 บาท", top = 100),
            line("ชื่อ   สมหญิง ใ***", top = 160),
            line("บัญชีวอลเล็ท 09*-***-12", top = 210),
            line("จากวอลเล็ท", top = 260),
            line("<<<", top = 300),
            line("ไปยัง ”สมชาย ใจดี", top = 350),
            line("บัญชีวอลเล็ท 08*-***-34", top = 400),
        )
        val mlkit = listOf(
            line("Chang Wat Phayao,", top = 900, confidence = 0.92f),
        )
        val choice = ReceiverResolver.resolve(thai, mlkit)
        assertEquals("สมชาย ใจดี", choice?.text)
        assertEquals(ReceiverResolver.Source.THAI, choice?.source)
    }

    @Test
    fun `address lines are never English receiver candidates`() {
        val thai = listOf(line("โอนเงินสำเร็จ", top = 100))
        val mlkit = listOf(line("Amphoe Mueang Chang Wat Phayao", top = 900, confidence = 0.95f))
        assertNull(ReceiverResolver.resolve(thai, mlkit))
    }

    @Test
    fun `resolveWithDebug exposes chosen Thai receiver line box and index`() {
        val receiverLine = line("ฮิ) นาย สมชาย ใจดี", top = 460, bottom = 500, left = 120, right = 540, confidence = 0.72f)
        val thaiLines = listOf(
            line("โอนเงินสำเร็จ", top = 100, confidence = 0.92f),
            line("นาย สมศักดิ์ ทดสอบ", top = 240, confidence = 0.90f),
            line("XXX-X-XX123-4", top = 300, confidence = 0.90f),
            receiverLine,
            line("ธ.กรุงไทย", top = 520, confidence = 0.91f),
        )
        val debug = ReceiverResolver.resolveWithDebug(thaiLines, emptyList())
        assertEquals(
            ReceiverResolver.ReceiverChoice("นาย สมชาย ใจดี", ReceiverResolver.Source.THAI),
            debug.choice,
        )
        assertEquals(receiverLine, debug.thaiReceiverLine)
        assertEquals(3, debug.thaiReceiverLineIndex)
    }
}
