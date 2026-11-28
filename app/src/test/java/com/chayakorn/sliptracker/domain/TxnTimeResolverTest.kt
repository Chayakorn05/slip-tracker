package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class TxnTimeResolverTest {

    private fun line(text: String) = OcrLine(text, 0, 0, 500, 40)

    /** LocalDateTime แบบย่อ: dt(2026, 11, 20, 19, 43) */
    private fun dt(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi)

    private val now = dt(2026, 11, 21, 20, 0)

    // ข้อความ OCR จริงจากสลิปกรุงไทย: "20 พ.ย. 2569 - 19:43"
    private val krungthaiDateLine = line("20 W.a. 2569- 19:43")

    // ---------------------------------------------------------------------------------
    // findSlipDate
    // ---------------------------------------------------------------------------------

    @Test
    fun `Krungthai OCR date - day, Buddhist year and time, month unknown`() {
        val date = TxnTimeResolver.findSlipDate(listOf(line("Suñnnsums"), krungthaiDateLine))
        assertEquals(TxnTimeResolver.SlipDate(day = 20, month = null, year = 2026, hour = 19, minute = 43), date)
    }

    /** บรรทัดวันที่จริงจากสลิป K PLUS: "1 ม.ค. 69 02:15 น." OCR อ่านวันกับเดือนติดกัน (ไม่มีช่องว่าง) */
    private val kplusDateLine = line("1A.A. 69 02:15 H.")

    @Test
    fun `K PLUS OCR date - no space between day and month`() {
        // เดิม regex บังคับให้มีช่องว่างหลังวัน จึงหาไม่เจอ (พบตอนทดสอบบนมือถือจริง)
        val date = TxnTimeResolver.findSlipDate(listOf(line("K+"), kplusDateLine))
        assertEquals(TxnTimeResolver.SlipDate(day = 1, month = null, year = 2026, hour = 2, minute = 15), date)
    }

    @Test
    fun `real K PLUS slip - date comes from slip text, month guessed from file time`() {
        // เวลาไฟล์จริงของสลิปใบนี้ใกล้เวลาโอน (K PLUS เซฟสลิปทันที) แต่ต้องได้ที่มาเป็น "วันเวลาบนสลิป"
        val fileTime = ImageTime(dt(2026, 1, 1, 2, 15), fromExif = false)
        val result = TxnTimeResolver.resolve(listOf(kplusDateLine), fileTime, now)
        assertEquals(ResolvedTime(dt(2026, 1, 1, 2, 15), TimeSource.SLIP_TEXT_MONTH_GUESSED), result)
    }

    @Test
    fun `K PLUS slip saved a week later still gets the slip date`() {
        // ถ้าเซฟสลิปทีหลัง (เช่น อีก 7 วัน) เวลาไฟล์จะผิด แต่วันที่บนสลิปยังถูก
        val fileTime = ImageTime(dt(2026, 1, 8, 20, 0), fromExif = false)
        val result = TxnTimeResolver.resolve(listOf(kplusDateLine), fileTime, now)
        assertEquals(dt(2026, 1, 1, 2, 15), result.dateTime)
    }

    @Test
    fun `account and reference numbers are not mistaken for a date`() {
        val lines = listOf(line("XXX-X-x1234-x"), line("202601O10000001"), line("016001000000BQRO0001"), line("20 25"))
        assertNull(TxnTimeResolver.findSlipDate(lines))
    }

    @Test
    fun `English month with 2-digit year`() {
        val date = TxnTimeResolver.findSlipDate(listOf(line("21 Nov 26 17:45")))
        assertEquals(TxnTimeResolver.SlipDate(21, 11, 2026, 17, 45), date)
    }

    @Test
    fun `English full month name with comma and 4-digit year`() {
        val date = TxnTimeResolver.findSlipDate(listOf(line("5 March 2026, 08:05")))
        assertEquals(TxnTimeResolver.SlipDate(5, 3, 2026, 8, 5), date)
    }

    @Test
    fun `2-digit Buddhist year 69 becomes 2026`() {
        val date = TxnTimeResolver.findSlipDate(listOf(line("20 W.u. 69 19:43")))
        assertEquals(2026, date?.year)
    }

    @Test
    fun `lines without a date return null`() {
        val lines = listOf(line("50.00 Un"), line("XXX-X-XX123-4"), line("Ref 0123456789ABC"))
        assertNull(TxnTimeResolver.findSlipDate(lines))
    }

    @Test
    fun `impossible time is ignored`() {
        assertNull(TxnTimeResolver.findSlipDate(listOf(line("20 W.a. 2569 25:99"))))
    }

    // ---------------------------------------------------------------------------------
    // resolve
    // ---------------------------------------------------------------------------------

    @Test
    fun `real Krungthai slip - month guessed from file time`() {
        // เวลาไฟล์จริงของสลิปใบนี้: 21 พ.ย. 2026 18:52 (ไม่มี EXIF)
        val fileTime = ImageTime(dt(2026, 11, 21, 18, 52), fromExif = false)
        val result = TxnTimeResolver.resolve(listOf(krungthaiDateLine), fileTime, now)
        assertEquals(ResolvedTime(dt(2026, 11, 20, 19, 43), TimeSource.SLIP_TEXT_MONTH_GUESSED), result)
    }

    @Test
    fun `month guess uses now when there is no image time`() {
        val result = TxnTimeResolver.resolve(listOf(krungthaiDateLine), imageTime = null, now = now)
        assertEquals(dt(2026, 11, 20, 19, 43), result.dateTime)
    }

    @Test
    fun `month guess never goes after the reference time`() {
        // ไฟล์ถูกเซฟ 5 ธ.ค. → 20 ธ.ค. ยังไม่ถึง จึงต้องเป็น 20 พ.ย.
        val fileTime = ImageTime(dt(2026, 12, 5, 9, 0), fromExif = false)
        val result = TxnTimeResolver.resolve(listOf(krungthaiDateLine), fileTime, now)
        assertEquals(dt(2026, 11, 20, 19, 43), result.dateTime)
    }

    @Test
    fun `month guess skips months without that day`() {
        // วันที่ 31 แต่ พ.ย. มีแค่ 30 วัน → ต้องถอยไป 31 ต.ค.
        val result = TxnTimeResolver.resolve(listOf(line("31 W.a. 2569 10:00")), null, now)
        assertEquals(dt(2026, 10, 31, 10, 0), result.dateTime)
    }

    @Test
    fun `English date on slip wins over file time`() {
        val fileTime = ImageTime(dt(2026, 11, 21, 17, 49), fromExif = false)
        val result = TxnTimeResolver.resolve(listOf(line("21 Nov 26 17:45")), fileTime, now)
        assertEquals(ResolvedTime(dt(2026, 11, 21, 17, 45), TimeSource.SLIP_TEXT), result)
    }

    @Test
    fun `no date on slip - uses EXIF`() {
        val exif = ImageTime(dt(2026, 11, 1, 12, 30), fromExif = true)
        val result = TxnTimeResolver.resolve(listOf(line("50.00")), exif, now)
        assertEquals(ResolvedTime(dt(2026, 11, 1, 12, 30), TimeSource.EXIF), result)
    }

    @Test
    fun `no date on slip and no EXIF - uses file time`() {
        val fileTime = ImageTime(dt(2026, 11, 1, 12, 30), fromExif = false)
        val result = TxnTimeResolver.resolve(emptyList(), fileTime, now)
        assertEquals(TimeSource.FILE_TIME, result.source)
    }

    @Test
    fun `nothing at all - uses now`() {
        assertEquals(ResolvedTime(now, TimeSource.NOW), TxnTimeResolver.resolve(emptyList(), null, now))
    }

    @Test
    fun `Thai OCR supplies month for Krungthai slip even when saved months later`() {
        // ไฟล์ถูกเซฟทีหลัง 3 เดือน (ก.พ. 2027) ถ้าเดาเดือนจากเวลาไฟล์จะได้เดือนผิด
        // แต่ Tesseract อ่าน "พ.ย." จากสลิปได้ จึงได้ พ.ย. 2026 และที่มาเป็น "วันเวลาบนสลิป" (ไม่ใช่เดาเดือน)
        val lateFileTime = ImageTime(dt(2027, 2, 15, 10, 0), fromExif = false)
        val thaiLines = listOf("โอนเงินสำเร็จ", "วันที่ทำรายการ", "20 พ.ย. 2569 - 19:43")

        val result = TxnTimeResolver.resolve(
            lines = listOf(krungthaiDateLine),
            imageTime = lateFileTime,
            now = now,
            thaiLines = thaiLines,
        )
        assertEquals(ResolvedTime(dt(2026, 11, 20, 19, 43), TimeSource.SLIP_TEXT), result)
    }

    @Test
    fun `Thai OCR supplies month for K PLUS slip`() {
        val lateFileTime = ImageTime(dt(2026, 6, 10, 12, 0), fromExif = false)
        val thaiLines = listOf("1 ม.ค. 69 02:15 น.", "โอนเงินสำเร็จ")

        val result = TxnTimeResolver.resolve(
            lines = listOf(kplusDateLine),
            imageTime = lateFileTime,
            now = now,
            thaiLines = thaiLines,
        )
        assertEquals(ResolvedTime(dt(2026, 1, 1, 2, 15), TimeSource.SLIP_TEXT), result)
    }

    @Test
    fun `Thai OCR date works as fallback when Latin OCR misses the date line`() {
        val thaiLines = listOf("20 พ. ย. 2569 - 19:43")
        val result = TxnTimeResolver.resolve(
            lines = listOf(line("50.00")),
            imageTime = null,
            now = now,
            thaiLines = thaiLines,
        )
        assertEquals(ResolvedTime(dt(2026, 11, 20, 19, 43), TimeSource.SLIP_TEXT), result)
    }

    /**
     * A3.1: Tesseract อ่านชื่อเดือนไทยผิดเป็นเดือนถัดไป (สลิปเป๋าตังจริง 17 พ.ย. แต่ได้ ธ.ค.)
     * วันโอนจะอยู่หลังเวลาที่เซฟรูปซึ่งเป็นไปไม่ได้ จึงต้องไม่เชื่อเดือนนั้น แล้วเดาเดือนจากเวลาไฟล์แทน
     */
    @Test
    fun `thai month that puts the transfer after the file time is rejected`() {
        val fileTime = ImageTime(LocalDateTime.of(2026, 11, 17, 13, 20), fromExif = false)
        val resolved = TxnTimeResolver.resolve(
            lines = listOf(line("9aaaaaaaaaa 17 a.a. 2569 13:14:52")),
            imageTime = fileTime,
            now = LocalDateTime.of(2026, 11, 28, 12, 0),
            thaiLines = listOf("17 ธ.ค. 2569 13:14:52"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 17, 13, 14), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT_MONTH_GUESSED, resolved.source)
    }

    @Test
    fun `thai month in the past is still trusted`() {
        val resolved = TxnTimeResolver.resolve(
            lines = listOf(line("9aaaaaaaaaa 17 a.a. 2569 13:14:52")),
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 28, 9, 0), fromExif = false),
            now = LocalDateTime.of(2026, 11, 28, 12, 0),
            thaiLines = listOf("17 ต.ค. 2569 13:14:52"),
        )
        assertEquals(LocalDateTime.of(2026, 10, 17, 13, 14), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    /**
     * สลิปจ่ายบิล K PLUS จริง (A3.1): OCR อ่านเดือนย่อออกมามีตัวเลขปน เช่น "6a.1. 69 20:22 a."
     * เดิมจับเลข 1 ในชื่อเดือนมาเป็นวันที่ 1 (ได้ 1 พ.ย. แทน 6 พ.ย.) เจอ 3 ใบจาก 142 ใบ
     */
    @Test
    fun `month token with digits does not steal the day`() {
        val fileTime = ImageTime(LocalDateTime.of(2026, 11, 28, 9, 0), fromExif = false)
        val now = LocalDateTime.of(2026, 11, 28, 12, 0)
        fun day(text: String) = TxnTimeResolver.resolve(listOf(line(text)), fileTime, now).dateTime.dayOfMonth
        assertEquals(6, day("6a.1. 69 20:22 a."))
        assertEquals(11, day("11 a.8. 69 20:35 a."))
        assertEquals(27, day("27 a.a1. 69 14:47 a."))
        // รูปแบบเดิมยังได้ผลเหมือนเดิม
        assertEquals(1, day("1A.A. 69 02:15 H."))
        assertEquals(20, day("20 W.a. 2569- 19:43"))
    }
}
