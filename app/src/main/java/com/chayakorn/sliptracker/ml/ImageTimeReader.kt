package com.chayakorn.sliptracker.ml

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.chayakorn.sliptracker.domain.ImageTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * อ่านเวลาของรูปจากตัวไฟล์ (ไม่ใช่จากข้อความบนสลิป)
 *
 * ไม่ได้ใช้ ML Kit แต่วางไว้ในโฟลเดอร์ ml/ เพราะเป็นงาน "อ่านข้อมูลจากรูป" ที่ต้องใช้คลาสของ Android
 * เหมือนกัน ส่วนการตัดสินใจว่าจะเชื่อเวลาไหนอยู่ใน domain/TxnTime.kt
 *
 * ลำดับที่ลอง:
 * 1. EXIF DateTimeOriginal = เวลาที่ถ่าย/สร้างรูป (กล้องและแอปบางตัวใส่ไว้)
 * 2. DATE_TAKEN จาก Photo Picker = ถ้าไม่มี EXIF ระบบมักใช้เวลาแก้ไขไฟล์แทน
 */
object ImageTimeReader {

    // รูปแบบเวลาใน EXIF เช่น "2026:11:20 19:43:10" (ใช้ : คั่นวันที่ ต่างจากปกติ)
    private val EXIF_FORMAT = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** null = หาเวลาจากไฟล์ไม่ได้เลย */
    suspend fun read(context: Context, uri: Uri): ImageTime? = withContext(Dispatchers.IO) {
        readExif(context, uri)?.let { return@withContext ImageTime(it, fromExif = true) }
        readDateTaken(context, uri)?.let { return@withContext ImageTime(it, fromExif = false) }
        null
    }

    private fun readExif(context: Context, uri: Uri): LocalDateTime? =
        try {
            // use { } = ปิด stream ให้อัตโนมัติเมื่อจบ (เหมือน using ใน C#)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                raw?.let { LocalDateTime.parse(it.trim(), EXIF_FORMAT) }
            }
        } catch (e: Exception) {
            null  // ไฟล์ไม่มี EXIF, รูปแบบเวลาเพี้ยน หรือเปิดไฟล์ไม่ได้ → ถือว่าไม่มี
        }

    /**
     * ถามเวลาจาก ContentResolver (เหมือน query ฐานข้อมูล: SELECT datetaken FROM <uri>)
     * Uri จาก Photo Picker ยอมให้ถามได้แค่บางคอลัมน์ DATE_TAKEN เป็นหนึ่งในนั้น
     */
    private fun readDateTaken(context: Context, uri: Uri): LocalDateTime? =
        try {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATE_TAKEN),
                null, null, null,
            )?.use { cursor ->
                // Cursor = ตัวชี้แถวผลลัพธ์ (คล้าย DataReader ใน .NET)
                if (!cursor.moveToFirst() || cursor.isNull(0)) return@use null
                val millis = cursor.getLong(0)  // epoch millis (เวลา UTC)
                // แปลงเป็นเวลาท้องถิ่นของเครื่อง เพื่อเทียบกับเวลาบนสลิปได้
                LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
            }
        } catch (e: Exception) {
            null
        }
}
