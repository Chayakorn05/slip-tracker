package com.chayakorn.sliptracker.domain

import java.io.InputStream
import java.security.MessageDigest

/**
 * สร้าง "slipKey" = ตัวระบุสลิปที่ไม่ซ้ำกัน ใช้กันบันทึกสลิปใบเดิมสองครั้ง (CONCEPT หัวข้อ 4)
 *
 * 1. ถ้ามี QR → "qr:<ข้อความใน QR>"
 *    QR บนสลิปไทยมีรหัสอ้างอิงของรายการอยู่ข้างใน (ตรวจแล้วกับสลิปกรุงไทยจริง)
 *    สลิปใบเดียวกันจะได้ key เดียวกัน แม้ไฟล์รูปต่างกัน (เช่น แคปหน้าจอซ้ำ หรือส่งผ่านแอปแชท)
 * 2. ถ้าไม่มี QR → "sha256:<hash ของไฟล์>"
 *    hash = "ลายนิ้วมือ" ของไฟล์ ไฟล์เดียวกันได้ค่าเดียวกันเสมอ แต่ถ้าไฟล์ต่างแม้ 1 byte ค่าจะต่างกันมาก
 *    ข้อจำกัด: รูปเดียวกันที่ถูกบีบอัดใหม่ (ส่งผ่าน LINE ฯลฯ) จะได้ hash ต่างกัน
 */
object SlipKey {

    /** null = สร้าง key ไม่ได้ (ไม่มี QR และอ่านไฟล์ไม่ได้) */
    fun of(qrTexts: List<String>, fileSha256: ByteArray?): String? {
        val qr = qrTexts.map { it.trim() }.firstOrNull { it.isNotEmpty() }
        return when {
            qr != null -> "qr:$qr"
            fileSha256 != null -> "sha256:" + fileSha256.toHex()
            else -> null
        }
    }

    /**
     * คำนวณ SHA-256 ของข้อมูลทั้งหมดใน stream
     * อ่านทีละ 8 KB แทนการโหลดทั้งไฟล์เข้าหน่วยความจำ (รูปใหญ่ก็ไม่เปลือง RAM)
     */
    fun sha256(input: InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break  // -1 = อ่านจนจบไฟล์แล้ว
            digest.update(buffer, 0, read)
        }
        return digest.digest()
    }

    /** byte → ตัวอักษรฐาน 16 สองตัว เช่น 0xBA → "ba" */
    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
