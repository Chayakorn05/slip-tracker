package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/**
 * Regression test จากสลิปจริง (A3.1) สร้างอัตโนมัติจากผลอ่านของ ML Kit + Tesseract บน emulator
 *
 * ความเป็นส่วนตัว: ทุกบรรทัดยกเว้นบรรทัดยอดเงินและบรรทัดวันเวลา ถูกเปลี่ยนตัวอักษรเป็น X และตัวเลขเป็น 0
 * (ชื่อ เลขบัญชี เลขอ้างอิง หายหมด แต่ความยาวและความสูงของบรรทัดยังเหมือนจริง เพื่อทดสอบการเลือกบรรทัดยอดเงิน)
 * ค่าที่คาดหวังเลือกเฉพาะสลิปที่ OCR สองตัวอ่านยอดตรงกัน และวันที่สอดคล้องกับวันที่ของไฟล์
 */
class RealSlipRegressionTest {

    private fun line(text: String, top: Int, height: Int) =
        OcrLine(text = text, left = 0, top = top, right = 1000, bottom = top + height)

    @Test
    fun `K PLUS real slip 1 - amount and date`() {
        val lines = listOf(
            line("4 W.a. 69 19:29 H.", top = 165, height = 36),
            line("0.XXXXXXX", top = 415, height = 52),
            line("XXX-X-X0000-X", top = 499, height = 41),
            line("0.XXXXXX", top = 706, height = 67),
            line("XXX-X-X0000-X", top = 792, height = 39),
            line("X000XXXXX:", top = 1142, height = 38),
            line("2,762.00 unn", top = 1039, height = 63),
            line("0.00 uNn", top = 1216, height = 37),
            line("000000000000XXXX0000", top = 1363, height = 33),
            line("X+", top = 96, height = 83),
        )
        assertEquals(276200L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 4, 19, 29), fromExif = false),
            now = LocalDateTime.of(2026, 11, 4, 19, 29).plusDays(1),
            thaiLines = listOf("4 พ.ย. 69 19:29 น."),
        )
        assertEquals(LocalDateTime.of(2026, 11, 4, 19, 29), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `K PLUS real slip 2 - amount and date`() {
        val lines = listOf(
            line("5 N.a. 69 17:55 u.", top = 165, height = 35),
            line("0.XXXXXXX", top = 413, height = 54),
            line("XXX-X-X0000-X", top = 500, height = 40),
            line("0", top = 678, height = 15),
            line("0.XXXXXXX", top = 706, height = 53),
            line("XXX-X-X0000-X", top = 792, height = 39),
            line("X000XXXXX:", top = 1142, height = 38),
            line("95.00 unn", top = 1034, height = 71),
            line("0.00 uNn", top = 1216, height = 37),
            line("000000000000XXXX0000", top = 1363, height = 34),
            line("X+", top = 96, height = 83),
        )
        assertEquals(9500L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 5, 17, 55), fromExif = false),
            now = LocalDateTime.of(2026, 11, 5, 17, 55).plusDays(1),
            thaiLines = listOf("5 พ.ุย. 69 17:55 น.                 +"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 5, 17, 55), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `K PLUS real slip 3 - amount and date`() {
        val lines = listOf(
            line("6 N.a. 69 15:00 .", top = 165, height = 35),
            line("0.XXXXXXX", top = 413, height = 54),
            line("XXX-X-X0000-X", top = 500, height = 40),
            line("X XXX XXX XXXX (XXXXXX)", top = 624, height = 64),
            line("000000000000000", top = 718, height = 34),
            line("XXX", top = 789, height = 33),
            line("XXXXXXXXXX:", top = 1285, height = 41),
            line("28.00 unn", top = 1029, height = 71),
            line("0.00 uNn", top = 1209, height = 39),
            line("000000000000XXX00000", top = 1357, height = 34),
            line("X+", top = 96, height = 83),
        )
        assertEquals(2800L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 6, 15, 0), fromExif = false),
            now = LocalDateTime.of(2026, 11, 6, 15, 0).plusDays(1),
            thaiLines = listOf("6 พ.ย. 69 15:00 น.                 +"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 6, 15, 0), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `Krungthai NEXT real slip 4 - amount and date`() {
        val lines = listOf(
            line("XXXXXX0", top = 395, height = 41),
            line("X00000000000000000000", top = 472, height = 38),
            line("XX 0X***", top = 667, height = 61),
            line("XXXXXX", top = 752, height = 62),
            line("XXX-X-XX000-0", top = 836, height = 38),
            line("XXXX-XXXXXXXXXXXXXXX000", top = 1038, height = 46),
            line("XXXXXXXXX", top = 118, height = 62),
            line("XXXXXX", top = 178, height = 46),
            line("(000000000000000)", top = 1126, height = 42),
            line("XXXXXX)", top = 1243, height = 54),
            line("XXXXXXXXX", top = 1359, height = 55),
            line("XXXXXXXX", top = 1644, height = 45),
            line("XXXXXXXXXX", top = 1755, height = 49),
            line("0XXXXXXXXX", top = 1856, height = 65),
            line("000000000000000", top = 1254, height = 42),
            line("XXX000000000000000", top = 1364, height = 40),
            line("00", top = 1447, height = 40),
            line("150.00 Un", top = 1635, height = 57),
            line("0.00 Uin", top = 1759, height = 45),
            line("01 w.a. 2569 - 14:28", top = 1870, height = 49),
        )
        assertEquals(15000L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 1, 14, 28), fromExif = false),
            now = LocalDateTime.of(2026, 11, 1, 14, 28).plusDays(1),
            thaiLines = listOf("วันที่ทํารายการ           01 พ.ย. 2569 - 14:28"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 1, 14, 28), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `Krungthai NEXT real slip 5 - amount and date`() {
        val lines = listOf(
            line("X", top = 904, height = 75),
            line("XXXXXXXXX", top = 293, height = 61),
            line("XXXXXXXX X00000000X00000 X0", top = 392, height = 41),
            line("XXX", top = 514, height = 28),
            line("XXX 0XXX***", top = 572, height = 65),
            line("XXXXXX", top = 659, height = 63),
            line("XXXXXXXXX", top = 119, height = 63),
            line("XXXXXX", top = 178, height = 44),
            line("XXX-X-XX000-0", top = 744, height = 38),
            line("XXXXXX", top = 1029, height = 43),
            line("XXX-XXXXXXXX-0000", top = 1108, height = 36),
            line("XXXXXXX", top = 1241, height = 51),
            line("XXXXXXXXX", top = 1341, height = 50),
            line("XXXXXXXXXX", top = 1424, height = 67),
            line("65.00 Uin", top = 1233, height = 64),
            line("0.00 Un", top = 1345, height = 46),
            line("01 w.a. 2569 - 17:45", top = 1441, height = 49),
        )
        assertEquals(6500L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 1, 17, 45), fromExif = false),
            now = LocalDateTime.of(2026, 11, 1, 17, 45).plusDays(1),
            thaiLines = listOf("วันทีทํารายการ              01 พ.ุย. 2569 - 17:45"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 1, 17, 45), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `Krungthai NEXT real slip 6 - amount and date`() {
        val lines = listOf(
            line("XXXXXXXXXX", top = 293, height = 61),
            line("XXXXXXXX X00000000000X000X", top = 392, height = 35),
            line("XXX", top = 514, height = 28),
            line("XXXXXX", top = 659, height = 63),
            line("XXX-X-XX000-0", top = 744, height = 38),
            line("XXXXXXXXX", top = 119, height = 63),
            line("XXXXXX", top = 178, height = 44),
            line("XXX XXXXX XXXXXX", top = 940, height = 70),
            line("XXXXXX", top = 1029, height = 43),
            line("XXX-X-XX000-0", top = 1108, height = 36),
            line("XXXXXXX", top = 1241, height = 51),
            line("XXXXXXXXX", top = 1339, height = 52),
            line("0XXXXXXXXXX", top = 1423, height = 68),
            line("300.00 uin", top = 1233, height = 64),
            line("0.00 Uin", top = 1346, height = 45),
            line("01 w.. 2569 - 20:01", top = 1442, height = 42),
        )
        assertEquals(30000L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 1, 20, 1), fromExif = false),
            now = LocalDateTime.of(2026, 11, 1, 20, 1).plusDays(1),
            thaiLines = listOf("วันทีทํารายการ           01 พ.ย. 2569 - 20:01"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 1, 20, 1), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `MAKE by KBank real slip 7 - amount and date`() {
        val lines = listOf(
            line("XXXXXXXXX", top = 68, height = 46),
            line("04 W.J. 2569 19:28", top = 134, height = 21),
            line("XXX-X-X0000-X", top = 307, height = 21),
            line("XXXXX XXXX=XXXXXXX", top = 412, height = 41),
            line("XXX-X-X0000-X", top = 469, height = 21),
            line("3,000.00 vnn", top = 642, height = 55),
            line("XXXXXXXXXX", top = 738, height = 25),
            line("0.00 UNn", top = 785, height = 23),
            line("XXXXXXXXXX: 000000000XXXXXXXX0XX", top = 852, height = 37),
            line("XXXX", top = 60, height = 54),
            line("XX XXXXX", top = 121, height = 19),
            line("XXXXXXXXXXXXXX", top = 783, height = 16),
        )
        assertEquals(300000L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 4, 19, 28), fromExif = false),
            now = LocalDateTime.of(2026, 11, 4, 19, 28).plusDays(1),
            thaiLines = listOf("04 พ.ุย. 2569 19:28                                        2.6 ไชอชท"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 4, 19, 28), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `MAKE by KBank real slip 8 - amount and date`() {
        val lines = listOf(
            line("XXXXXXXXXX", top = 68, height = 46),
            line("08 W.J. 2569 02:02", top = 134, height = 21),
            line("000XXX", top = 262, height = 24),
            line("XXX-X-X0000-X", top = 307, height = 21),
            line("XXXXX XXXXXXXXXXXX", top = 412, height = 41),
            line("XXX-X-X0000-X", top = 469, height = 21),
            line("1,000.00 um", top = 645, height = 52),
            line("XXXXXXXXXX", top = 738, height = 25),
            line("0.00 UNn", top = 785, height = 23),
            line("XXXXXXXXXX: 000000000X0X0X00XXXX", top = 851, height = 39),
            line("XXXX", top = 59, height = 54),
            line("XX XXXXX", top = 121, height = 18),
            line("XXXXXXXXXXXXX", top = 781, height = 18),
        )
        assertEquals(100000L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 8, 2, 2), fromExif = false),
            now = LocalDateTime.of(2026, 11, 8, 2, 2).plusDays(1),
            thaiLines = listOf("08 พ.ข. 2569 02:02                                        2.6 ไชอท"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 8, 2, 2), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT_MONTH_GUESSED, resolved.source)
    }

    @Test
    fun `MAKE by KBank real slip 9 - amount and date`() {
        val lines = listOf(
            line("XXXXXXXXXX", top = 68, height = 46),
            line("06 W.J. 2569 02:13", top = 134, height = 21),
            line("X0XXXX", top = 262, height = 24),
            line("XXX-X-X0000-X", top = 305, height = 24),
            line("XXXXX XXXXXXXXXXXX", top = 412, height = 41),
            line("XXX-X-X0000-X", top = 469, height = 21),
            line("3,000.00 um", top = 645, height = 52),
            line("XXXXXXXXXX", top = 738, height = 25),
            line("0.00 UNn", top = 785, height = 23),
            line("XXXXXXXXXX: 000000000XXX0XXX0XXX", top = 853, height = 36),
            line("XXXXXX 0000 XXXX000", top = 950, height = 38),
            line("XXXX", top = 59, height = 54),
            line("XX XXXXX", top = 121, height = 18),
            line("XXXXXXXXXXXXX", top = 781, height = 18),
        )
        assertEquals(300000L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 6, 2, 13), fromExif = false),
            now = LocalDateTime.of(2026, 11, 6, 2, 13).plusDays(1),
            thaiLines = listOf("06 พ.ข. 2569 02:13                                        2.6 ไชอท"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 6, 2, 13), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT_MONTH_GUESSED, resolved.source)
    }

    @Test
    fun `TrueMoney real slip 10 - amount and date`() {
        val lines = listOf(
            line("<<", top = 697, height = 52),
            line("XXXXXXXXX", top = 75, height = 77),
            line("00XXX XXXXXXXXX****", top = 511, height = 56),
            line("XXXXXXXX 00*.***-0000", top = 590, height = 61),
            line("XXXXXX", top = 659, height = 54),
            line("XXXXXXXXXXX", top = 1069, height = 61),
            line("B 72.00", top = 296, height = 73),
            line("XXXXXXXX XXXXXXX", top = 847, height = 59),
            line("XXXXXXXXX X0*.***-0000", top = 922, height = 56),
            line("XXXXXXXXXXXXXXXXX", top = 1172, height = 36),
            line("XXXXXXXXXXXXXXX", top = 1467, height = 43),
            line("XXXXXXX0XXX", top = 1682, height = 46),
            line("17 w.J. 2569 14:30:52", top = 1088, height = 34),
            line("XXXXXXXXXXXXXXXXXXXXXXX", top = 1392, height = 62),
            line("00000000000000", top = 1175, height = 33),
            line("XXXXX, XX:XXXXXX", top = 1684, height = 49),
        )
        assertEquals(7200L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 17, 14, 30), fromExif = false),
            now = LocalDateTime.of(2026, 11, 17, 14, 30).plusDays(1),
            thaiLines = listOf("วันที่ทํารายการ                17 พ.ย. 2569 14:30:52"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 17, 14, 30), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `TrueMoney real slip 11 - amount and date`() {
        val lines = listOf(
            line("<<", top = 697, height = 52),
            line("XXXXXXXXX", top = 73, height = 78),
            line("00XXX XXXXXXXXX****", top = 512, height = 55),
            line("XXXXXXXX 00*.***-0000", top = 590, height = 61),
            line("XXXXXX", top = 659, height = 54),
            line("XXXXXXXXXXX", top = 1069, height = 61),
            line("B 51.00", top = 296, height = 72),
            line("XXXXXXXX XXXXXXX", top = 847, height = 59),
            line("XXXXXXXX X0*.***-0000", top = 920, height = 58),
            line("XXXXXXXXXXXXXXXXX", top = 1172, height = 36),
            line("XXXXXXXXXXXXXXX", top = 1467, height = 43),
            line("XXXXXXX0XXX", top = 1682, height = 46),
            line("18 w.J. 2569 19:50:44", top = 1088, height = 34),
            line("XXXXXXXXXXXXXXXXXXXXXXXX", top = 1394, height = 60),
            line("00000000000000", top = 1175, height = 33),
            line("X:00), XX:XXXX", top = 1685, height = 51),
        )
        assertEquals(5100L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 18, 19, 50), fromExif = false),
            now = LocalDateTime.of(2026, 11, 18, 19, 50).plusDays(1),
            thaiLines = listOf("วันที่ทํารายการ                18 พ.ย. 2569 19:50:44"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 18, 19, 50), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }

    @Test
    fun `TrueMoney real slip 12 - amount and date`() {
        val lines = listOf(
            line("<<<", top = 693, height = 53),
            line("XXXXXXXXX", top = 74, height = 76),
            line("XXXXX XXX:XXXX****", top = 513, height = 54),
            line("XXXXXXXX 00*.***-0000", top = 590, height = 61),
            line("XXXXXXXXXX", top = 1073, height = 56),
            line("B 10.00", top = 296, height = 74),
            line("XXXXXXXX XXXXXXX", top = 845, height = 63),
            line("XXXXXXXXX X0*.**0000", top = 920, height = 61),
            line("XXXXXXXXXXXXXXXXX", top = 1174, height = 34),
            line("XXXXXXXXXXXXX", top = 1467, height = 45),
            line("XXXXXXX0XXX", top = 1684, height = 46),
            line("23 w.J. 2569 16:07:16", top = 1088, height = 34),
            line("XXXXXXXXXXXXXXXXXXXXXXX", top = 1392, height = 62),
            line("00000000000000", top = 1174, height = 34),
            line("XXXXX XXX XXXXXX,", top = 1694, height = 44),
            line("XX:XXXXXX", top = 1752, height = 42),
        )
        assertEquals(1000L, SlipParser.parseAmount(lines))
        val resolved = TxnTimeResolver.resolve(
            lines = lines,
            imageTime = ImageTime(LocalDateTime.of(2026, 11, 23, 16, 7), fromExif = false),
            now = LocalDateTime.of(2026, 11, 23, 16, 7).plusDays(1),
            thaiLines = listOf("วันที่ทํารายการ                23 พ.ย. 2569 16:07:16"),
        )
        assertEquals(LocalDateTime.of(2026, 11, 23, 16, 7), resolved.dateTime)
        assertEquals(TimeSource.SLIP_TEXT, resolved.source)
    }
}
