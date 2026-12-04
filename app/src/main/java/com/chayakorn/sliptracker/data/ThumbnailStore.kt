package com.chayakorn.sliptracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.chayakorn.sliptracker.domain.ImageSizing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * เก็บ "รูปย่อ" ของสลิปไว้ในพื้นที่ส่วนตัวของแอป (A4)
 *
 * ทำไม? Uri จาก Photo Picker เป็นสิทธิ์ชั่วคราว และผู้ใช้อาจลบรูปต้นฉบับทิ้ง
 * ถ้าอยากเปิดดูสลิปย้อนหลังได้เสมอ ต้องมีสำเนาของเราเอง
 *
 * เก็บที่ filesDir/thumbnails/ = โฟลเดอร์ที่แอปอื่นเข้าไม่ได้ และถูกลบเมื่อถอนแอป
 * ในฐานข้อมูลเก็บแค่ "ชื่อไฟล์" (ไม่ใช่ path เต็ม) เพราะ path ของ filesDir อาจเปลี่ยนได้ เช่น ย้ายไป SD card
 */
class ThumbnailStore(
    context: Context,
    // test ส่งโฟลเดอร์แยกมาเอง ไม่งั้นการล้างโฟลเดอร์ใน test จะลบรูปย่อจริงของแอปในเครื่องที่รัน test
    private val dir: File = File(context.applicationContext.filesDir, DIR_NAME),
) {

    // applicationContext = Context ของทั้งแอป (อยู่ตลอด) เก็บไว้ได้ ไม่ทำให้ Activity รั่ว (memory leak)
    private val appContext = context.applicationContext

    /** ไฟล์ของรูปย่อชื่อนี้ (ไม่รับประกันว่ามีอยู่จริง ใช้ exists() ตรวจ) */
    fun fileFor(name: String): File = File(dir, name)

    /**
     * สร้างรูปย่อจากรูปสลิป แล้วคืน "ชื่อไฟล์" (null = ทำไม่สำเร็จ เช่น อ่านรูปไม่ได้)
     * ไม่ throw: ถ้าทำรูปย่อไม่ได้ ก็ยังบันทึกรายการได้ตามปกติ แค่ไม่มีรูป
     */
    suspend fun save(source: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val resolver = appContext.contentResolver

            // รอบที่ 1: อ่านแค่ "ขนาด" ของรูป ยังไม่โหลดพิกเซล (inJustDecodeBounds = ประหยัดหน่วยความจำ)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            // รอบที่ 2: โหลดจริงแบบข้ามพิกเซล แล้วย่อให้พอดีขนาดเป้าหมาย
            val options = BitmapFactory.Options().apply {
                inSampleSize = ImageSizing.inSampleSize(bounds.outWidth, bounds.outHeight, MAX_LONG_EDGE)
            }
            val sampled = resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@withContext null
            val (w, h) = ImageSizing.targetSize(sampled.width, sampled.height, MAX_LONG_EDGE)
            val scaled = if (w == sampled.width && h == sampled.height) {
                sampled
            } else {
                Bitmap.createScaledBitmap(sampled, w, h, true).also { sampled.recycle() }
            }

            // บันทึกเป็น JPEG ชื่อสุ่ม (UUID) กันชื่อซ้ำ
            dir.mkdirs()
            val name = "${UUID.randomUUID()}.jpg"
            fileFor(name).outputStream().use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
            scaled.recycle()  // คืนหน่วยความจำของ Bitmap ทันที ไม่ต้องรอ garbage collector
            name
        } catch (e: Exception) {
            null
        }
    }

    /** ไฟล์รูปย่อทั้งหมดที่มีอยู่ (ใช้เก็บกวาดไฟล์ขยะ) */
    suspend fun listFiles(): List<File> = withContext(Dispatchers.IO) {
        dir.listFiles()?.filter { it.isFile }.orEmpty()
    }

    /** ลบรูปย่อ (ไม่ทำอะไรถ้า name เป็น null หรือไม่มีไฟล์) */
    suspend fun delete(name: String?) {
        if (name == null) return
        withContext(Dispatchers.IO) { fileFor(name).delete() }
    }

    private companion object {
        const val DIR_NAME = "thumbnails"
        const val MAX_LONG_EDGE = 1280  // ด้านยาวสุด (พิกเซล): ยังอ่านตัวเลขบนสลิปได้ชัด แต่ไฟล์เล็ก
        const val JPEG_QUALITY = 85
    }
}
