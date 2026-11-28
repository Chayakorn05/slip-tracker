package com.chayakorn.sliptracker.domain

import java.time.DateTimeException
import java.time.LocalDateTime

/**
 * หา "เวลาโอน" ของสลิป จากหลายแหล่งตามลำดับความน่าเชื่อถือ
 *
 * ทำไมต้องหลายแหล่ง? จากสลิปกรุงไทยจริง (ขั้นที่ 3) พบว่า:
 * - ไฟล์รูปไม่มี EXIF วันเวลาเลย และเวลาของไฟล์ช้ากว่าเวลาโอนจริงเกือบ 1 วัน
 * - แต่ OCR อ่านวันที่บนสลิปได้เกือบครบ: "20 W.a. 2569- 19:43" (W.a. = "พ.ย." ที่อ่านมั่ว)
 *   ได้วัน ปี เวลา ครบ ขาดแค่เดือน
 *
 * ใช้ java.time (LocalDateTime) ซึ่งเป็น Kotlin/Java ล้วน จึงทดสอบบนคอมได้
 * LocalDateTime = วันเวลาแบบไม่มี time zone (เหมือนที่พิมพ์บนสลิป) เทียบได้กับ DateTime ใน C#
 */

/** เวลาที่ได้จากตัวไฟล์รูป */
data class ImageTime(
    val dateTime: LocalDateTime,
    val fromExif: Boolean,  // true = EXIF (เวลาถ่าย/สร้างรูป), false = เวลาของไฟล์จาก MediaStore
)

/** แหล่งที่มาของเวลาโอน เรียงจากน่าเชื่อถือมากไปน้อย */
enum class TimeSource(val label: String) {
    SLIP_TEXT("วันเวลาบนสลิป"),
    SLIP_TEXT_MONTH_GUESSED("วันเวลาบนสลิป (เดาเดือน)"),
    EXIF("EXIF ของรูป"),
    FILE_TIME("เวลาของไฟล์รูป"),
    NOW("เวลาปัจจุบัน (หาจากรูปไม่ได้)"),
    MANUAL("แก้ไขเอง"),
}

data class ResolvedTime(
    val dateTime: LocalDateTime,
    val source: TimeSource,
)

object TxnTimeResolver {

    /** วันเวลาที่อ่านได้จากสลิป เดือนอาจเป็น null ถ้า OCR อ่านชื่อเดือนภาษาไทยไม่ออก */
    data class SlipDate(
        val day: Int,
        val month: Int?,
        val year: Int,  // ค.ศ. เสมอ (แปลงจาก พ.ศ. แล้ว)
        val hour: Int,
        val minute: Int,
    )

    private val ENGLISH_MONTHS =
        listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /**
     * แบบที่ 1: เดือนภาษาอังกฤษ เช่น "21 Nov 26 17:45" หรือ "21 Nov 2026, 17:45"
     * (?i) = ไม่สนตัวพิมพ์เล็ก/ใหญ่
     */
    private val ENGLISH_DATE = Regex(
        """(?i)(?<![0-9])([0-9]{1,2})\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?\s+([0-9]{4}|[0-9]{2})\s*[-,]?\s*([0-9]{1,2}):([0-9]{2})(?![0-9])""",
    )

    /**
     * แบบที่ 2: เดือนเป็นอะไรก็ได้ที่ไม่ใช่ตัวเลข (เช่น "พ.ย." ที่ OCR อ่านเป็น "W.a.")
     * เช่น "20 W.a. 2569- 19:43" (กรุงไทย) หรือ "1A.A. 69 02:15 H." (K PLUS: "1 ม.ค. 69 02:15 น.")
     * จับได้แค่ วัน ปี ชั่วโมง นาที ส่วนเดือนต้องเดาทีหลัง
     *
     * ระหว่างวันกับเดือนใช้ \s* (มีช่องว่างหรือไม่ก็ได้) เพราะสลิป K PLUS จริง OCR อ่านติดกันเป็น "1A.A."
     * (เดิมใช้ \s+ ทำให้หาวันที่บนสลิป K PLUS ไม่เจอ และไปใช้เวลาของไฟล์แทน)
     */
    // เดือนที่อ่านมั่วอาจมี "ตัวเลข" ปนได้ เช่นสลิปจ่ายบิล K PLUS จริง "6 พ.ย. 69" → "6a.1. 69" (ย อ่านเป็น 1)
    // จึงยอมให้มีตัวเลขในชื่อเดือนได้ ขอแค่มีอักขระที่ไม่ใช่ตัวเลขอย่างน้อย 1 ตัว
    // และวันที่ต้องไม่อยู่ต่อจากจุด (?<![0-9.]) ไม่งั้นจะจับ "1" ในชื่อเดือน "a.1." มาเป็นวันที่ 1 (A3.1 เจอ 3 ใบ)
    private val UNKNOWN_MONTH_DATE = Regex(
        """(?<![0-9.])([0-9]{1,2})\s*(?=\S*[^0-9\s])\S{1,8}\s+([0-9]{4}|[0-9]{2})\s*-?\s*([0-9]{1,2}):([0-9]{2})(?![0-9])""",
    )

    /**
     * แปลงปีบนสลิปเป็น ค.ศ.
     * - 4 หลักและมากกว่า 2400 = พ.ศ. → ลบ 543 (2569 → 2026)
     * - 2 หลัก: 60 ขึ้นไปถือเป็น พ.ศ. (69 → 2569 → 2026), ต่ำกว่า 60 ถือเป็น ค.ศ. (26 → 2026)
     *   (ข้อสันนิษฐาน: ใช้ได้ถึงปี ค.ศ. 2059 / พ.ศ. 2560 ขึ้นไป)
     */
    internal fun toGregorianYear(raw: String): Int {
        val n = raw.toInt()
        return when {
            raw.length == 4 && n > 2400 -> n - 543
            raw.length == 4 -> n
            n >= 60 -> 2500 + n - 543
            else -> 2000 + n
        }
    }

    /** หาวันเวลาบนสลิปจากบรรทัด OCR (null = ไม่เจอ) */
    fun findSlipDate(lines: List<OcrLine>): SlipDate? {
        for (line in lines) {
            ENGLISH_DATE.find(line.text)?.let { m ->
                val (day, monthName, year, hour, minute) = m.destructured
                val month = ENGLISH_MONTHS.indexOf(monthName.lowercase()) + 1
                val date = SlipDate(day.toInt(), month, toGregorianYear(year), hour.toInt(), minute.toInt())
                if (date.isValidTime()) return date
            }
            UNKNOWN_MONTH_DATE.find(line.text)?.let { m ->
                val (day, year, hour, minute) = m.destructured
                val date = SlipDate(day.toInt(), null, toGregorianYear(year), hour.toInt(), minute.toInt())
                if (date.isValidTime()) return date
            }
        }
        return null
    }

    private fun SlipDate.isValidTime() = day in 1..31 && hour in 0..23 && minute in 0..59

    /**
     * เดาเดือนเมื่อรู้แค่ วัน ปี เวลา:
     * เลือกเดือนที่ทำให้วันเวลาอยู่ "ล่าสุดแต่ไม่เกิน" เวลาอ้างอิง
     * เหตุผล: สลิปต้องถูกเซฟหลังโอนเสมอ เวลาโอนจึงไม่ควรอยู่หลังเวลาของไฟล์
     * เผื่อนาฬิกาคลาดเคลื่อน 10 นาที
     *
     * ตัวอย่าง: สลิปวันที่ 20 ปี 2026 เวลา 19:43, ไฟล์ถูกเซฟ 21 พ.ย. 2026
     *   → ลองตั้งแต่ ธ.ค. ถอยลงมา: 20 ธ.ค. เกินเวลาอ้างอิง → 20 พ.ย. ไม่เกิน → เลือก 20 พ.ย.
     */
    private fun guessMonth(date: SlipDate, reference: LocalDateTime): LocalDateTime? {
        val limit = reference.plusMinutes(10)
        for (month in 12 downTo 1) {
            val candidate = date.toDateTime(month) ?: continue  // เช่น 31 พ.ย. ไม่มีจริง ข้ามไป
            if (!candidate.isAfter(limit)) return candidate
        }
        return null
    }

    /**
     * วันโอนที่ได้จากเดือนภาษาไทย (Tesseract) ต้องไม่อยู่หลังเวลาที่เซฟรูป (หรือเวลาปัจจุบัน ถ้าไม่รู้เวลาไฟล์)
     * เพราะต้องโอนก่อนจึงจะมีสลิปให้เซฟ เผื่อนาฬิกาคลาดไว้ 1 วัน
     */
    private fun isPlausible(candidate: LocalDateTime, imageTime: ImageTime?, now: LocalDateTime): Boolean =
        !candidate.isAfter((imageTime?.dateTime ?: now).plusDays(1))

    private fun SlipDate.toDateTime(month: Int): LocalDateTime? =
        try {
            LocalDateTime.of(year, month, day, hour, minute)
        } catch (e: DateTimeException) {
            null  // วันที่ไม่มีจริง เช่น 31 เม.ย.
        }

    /**
     * รวมทุกแหล่งแล้วเลือกเวลาโอนที่ดีที่สุด
     *
     * @param lines บรรทัด OCR ละติน (ML Kit) ของสลิป
     * @param imageTime เวลาที่ได้จากไฟล์รูป (null = ไม่มี)
     * @param now เวลาปัจจุบัน (รับเป็น parameter แทนการเรียก LocalDateTime.now() ข้างใน
     *            เพื่อให้ unit test กำหนดเวลาเองได้ ผลลัพธ์จะได้ไม่เปลี่ยนไปตามวันที่รัน test)
     * @param thaiLines บรรทัด OCR ภาษาไทย (Tesseract, C3) ใช้หาชื่อเดือนไทยแทนการเดา
     */
    fun resolve(
        lines: List<OcrLine>,
        imageTime: ImageTime?,
        now: LocalDateTime,
        thaiLines: List<String> = emptyList(),
    ): ResolvedTime {
        val slipDate = findSlipDate(lines)
        if (slipDate != null) {
            if (slipDate.month != null) {
                slipDate.toDateTime(slipDate.month)?.let { return ResolvedTime(it, TimeSource.SLIP_TEXT) }
            } else {
                // C3: ถ้า Tesseract อ่านชื่อเดือนไทยบนสลิปได้ ไม่ต้องเดาเดือนจากเวลาไฟล์
                // แต่ถ้าเดือนนั้นทำให้วันโอนอยู่ "หลัง" เวลาที่เซฟรูป แปลว่า Tesseract อ่านเดือนผิด (A3.1: เจอ พ.ย. → ธ.ค.)
                ThaiSlipParser.findThaiMonth(thaiLines)?.let { thaiMonth ->
                    slipDate.toDateTime(thaiMonth)
                        ?.takeIf { isPlausible(it, imageTime, now) }
                        ?.let { return ResolvedTime(it, TimeSource.SLIP_TEXT) }
                }
                // ถ้าไม่มีเดือนไทย ค่อยเดาเดือนจากเวลาของรูป (หรือเวลาปัจจุบัน)
                val reference = imageTime?.dateTime ?: now
                guessMonth(slipDate, reference)?.let {
                    return ResolvedTime(it, TimeSource.SLIP_TEXT_MONTH_GUESSED)
                }
            }
        }

        // กรณี ML Kit หาวันที่ไม่เจอเลย ลองอ่านวันเวลาเต็มจาก OCR ภาษาไทยโดยตรง
        if (thaiLines.isNotEmpty()) {
            ThaiSlipParser.findThaiSlipDate(thaiLines)?.let { thaiDate ->
                thaiDate.month?.let { m ->
                    thaiDate.toDateTime(m)
                        ?.takeIf { isPlausible(it, imageTime, now) }
                        ?.let { return ResolvedTime(it, TimeSource.SLIP_TEXT) }
                }
            }
        }

        if (imageTime != null) {
            val source = if (imageTime.fromExif) TimeSource.EXIF else TimeSource.FILE_TIME
            return ResolvedTime(imageTime.dateTime, source)
        }

        return ResolvedTime(now, TimeSource.NOW)
    }
}
