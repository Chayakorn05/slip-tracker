package com.chayakorn.sliptracker.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * ช่วงเวลาในรูป epoch millis ใช้ query ฐานข้อมูล (txnTime เก็บเป็น epoch millis)
 *
 * start = จุดเริ่ม (รวม), endExclusive = จุดสิ้นสุด (ไม่รวม)
 * ใช้ "ไม่รวมปลาย" เพื่อให้ช่วงที่ติดกันต่อกันพอดี ไม่ทับกันและไม่มีช่องว่าง
 * เช่น รายการเวลา 00:00:00.000 ของวันพรุ่งนี้ จะนับเป็นของพรุ่งนี้เท่านั้น
 *
 * (ขั้นที่ 8 ชื่อ DayRange ขั้นที่ 9 เปลี่ยนเป็น TimeRange เพราะใช้กับ "เดือน" ด้วย)
 */
data class TimeRange(val start: Long, val endExclusive: Long) {
    companion object {
        /**
         * ทั้งวัน ใช้ atStartOfDay(zone) แทนการบวก 24 ชั่วโมงเอง
         * เพราะบางประเทศมีวันที่ยาว 23 หรือ 25 ชั่วโมง (ช่วงเปลี่ยนเวลาฤดูร้อน daylight saving)
         */
        fun ofDay(date: LocalDate, zone: ZoneId): TimeRange = TimeRange(
            start = date.atStartOfDay(zone).toInstant().toEpochMilli(),
            endExclusive = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )

        /** ทั้งเดือน: วันที่ 1 เวลาเที่ยงคืน ถึงวันที่ 1 ของเดือนถัดไป (YearMonth = ปี+เดือน ไม่มีวัน) */
        fun ofMonth(month: YearMonth, zone: ZoneId): TimeRange = TimeRange(
            start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            endExclusive = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )

        /** ช่วงวันที่แบบรวมทั้งวันเริ่มและวันสิ้นสุด [start]..[endInclusive] */
        fun ofDays(start: LocalDate, endInclusive: LocalDate, zone: ZoneId): TimeRange {
            require(!endInclusive.isBefore(start)) { "วันสิ้นสุดต้องไม่น้อยกว่าวันเริ่มต้น" }
            return TimeRange(
                start = start.atStartOfDay(zone).toInstant().toEpochMilli(),
                endExclusive = endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            )
        }

        /** ทั้งปี: 1 ม.ค. เวลาเที่ยงคืน ถึง 1 ม.ค. ของปีถัดไป */
        fun ofYear(year: Int, zone: ZoneId): TimeRange = TimeRange(
            start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
            endExclusive = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }
}
