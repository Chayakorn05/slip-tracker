package com.chayakorn.sliptracker.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/**
 * จัดรูปแบบวันเวลาสำหรับ "แสดงให้ผู้ใช้เห็น" โดยใช้ปี พ.ศ. (ค.ศ. + 543) (D3)
 *
 * แยกเฉพาะฝั่งแสดงผล: ข้อมูลที่เก็บในฐานข้อมูล, ไฟล์ CSV ส่งออก, และไฟล์สำรอง
 * ยังใช้ปี ค.ศ. ตามมาตรฐานสากล เพื่อให้ Excel และโปรแกรมอื่นอ่านได้ถูกต้อง
 *
 * ใช้ชื่อเดือนไทยคงที่และบวก 543 เอง แทนการพึ่ง ThaiBuddhistChronology ของระบบ
 * เพราะให้ผลเหมือนกันทุกเครื่องตั้งแต่ Android 8.0 จนถึง unit test บนคอม
 * และระบุ Locale.US เพื่อไม่ให้ตัวเลขถูกแปลงเป็นเลขไทย (๐-๙) บนเครื่องที่ตั้งค่าไว้
 */
object ThaiDateFormat {

    const val BUDDHIST_ERA_OFFSET = 543

    private val THAI_MONTHS = listOf(
        "มกราคม",
        "กุมภาพันธ์",
        "มีนาคม",
        "เมษายน",
        "พฤษภาคม",
        "มิถุนายน",
        "กรกฎาคม",
        "สิงหาคม",
        "กันยายน",
        "ตุลาคม",
        "พฤศจิกายน",
        "ธันวาคม",
    )

    /** ค.ศ. → พ.ศ. เช่น 2026 → 2569 */
    fun toBuddhistYear(gregorianYear: Int): Int = gregorianYear + BUDDHIST_ERA_OFFSET

    /** เช่น LocalDate(2026, 11, 27) → "27/11/2569" */
    fun date(date: LocalDate): String =
        String.format(Locale.US, "%02d/%02d/%04d", date.dayOfMonth, date.monthValue, toBuddhistYear(date.year))

    /** เช่น LocalTime(9, 5) → "09:05" */
    fun time(time: LocalTime): String =
        String.format(Locale.US, "%02d:%02d", time.hour, time.minute)

    /** เช่น LocalDateTime(2026, 11, 27, 19, 43) → "27/11/2569 19:43" */
    fun dateTime(dateTime: LocalDateTime): String =
        "${date(dateTime.toLocalDate())} ${time(dateTime.toLocalTime())}"

    /** เช่น YearMonth(2026, 11) → "พฤศจิกายน 2569" */
    fun monthYear(month: YearMonth): String =
        "${THAI_MONTHS[month.monthValue - 1]} ${toBuddhistYear(month.year)}"
}
