package com.chayakorn.sliptracker.domain

/**
 * อ่าน/เขียน CSV (Comma-Separated Values) ตามมาตรฐาน RFC 4180 แบบย่อ (C1)
 *
 * กฎสำคัญของ CSV:
 * - แต่ละช่องคั่นด้วย , และแต่ละแถวคั่นด้วยขึ้นบรรทัดใหม่
 * - ถ้าข้อมูลมี , หรือ " หรือขึ้นบรรทัดใหม่ ต้องครอบด้วย "..." และเขียน " ข้างในเป็น "" (ซ้ำสองตัว)
 *   เช่น หมายเหตุ  ข้าวมันไก่, "พิเศษ"  →  "ข้าวมันไก่, ""พิเศษ"""
 *
 * เขียนเองแทนการใช้ library เพราะสั้น และได้เรียนรู้วิธีทำ parser ทีละตัวอักษร
 */
object Csv {

    /** แปลงค่า 1 ช่องให้ปลอดภัยสำหรับ CSV (null = ช่องว่าง) */
    fun escape(field: String?): String {
        if (field == null) return ""
        val needsQuotes = field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + field.replace("\"", "\"\"") + "\"" else field
    }

    /** รวมหลายช่องเป็น 1 แถว */
    fun formatRow(fields: List<String?>): String = fields.joinToString(",") { escape(it) }

    /**
     * แยกข้อความ CSV ทั้งไฟล์เป็นแถว/ช่อง
     * รองรับ: ช่องที่มี "..." ครอบ, "" ข้างใน, ขึ้นบรรทัดใหม่ในช่อง, แถวที่จบด้วย \n หรือ \r\n
     * ไม่นับบรรทัดว่างท้ายไฟล์
     *
     * @throws IllegalArgumentException ถ้าเปิด " แล้วไม่ปิด
     */
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        fun endField() { row.add(field.toString()); field.clear() }
        fun endRow() { endField(); rows.add(row); row = mutableListOf() }

        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                when {
                    c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }  // "" = " หนึ่งตัว
                    c == '"' -> inQuotes = false
                    else -> field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> endField()
                    '\r' -> {}  // ข้าม \r ของ \r\n (Windows)
                    '\n' -> endRow()
                    else -> field.append(c)
                }
            }
            i++
        }
        require(!inQuotes) { "CSV ไม่ถูกต้อง: มี \" ที่ไม่ได้ปิด" }
        // แถวสุดท้ายที่ไม่มี \n ปิดท้าย
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
