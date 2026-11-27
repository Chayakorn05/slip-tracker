package com.chayakorn.sliptracker.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.chayakorn.sliptracker.domain.ImageSizing
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ตัวห่อ Tesseract4Android สำหรับอ่านข้อความภาษาไทยจากรูปสลิปแบบออฟไลน์ในเครื่อง (C3)
 *
 * ใช้ "เสริม" ML Kit (TextReader) ไม่ใช่แทน:
 * - ML Kit อ่านตัวเลข (ยอดเงิน, วันที่, เวลา) แม่นและเร็ว แต่อ่านภาษาไทยไม่ได้
 * - Tesseract อ่านภาษาไทยได้ เพื่อดึง "ชื่อเดือนไทย" (ไม่ต้องเดาเดือน) และ "ชื่อผู้รับ"
 *
 * รายละเอียดสำคัญ:
 * - Tesseract (โค้ด C++) อ่านไฟล์โมเดลจากระบบไฟล์จริง ไม่รับ InputStream จาก assets
 *   จึงต้องคัดลอก `assets/tessdata/tha.traineddata` ไปเก็บใน `filesDir/tesseract/tessdata/` ครั้งแรก
 * - `TessBaseAPI` ไม่ thread-safe จึงล็อกด้วย [Mutex] ให้ทำงานทีละรูป
 */
object ThaiTextReader {

    private const val TESS_ROOT_DIR = "tesseract"
    private const val TESSDATA_DIR = "tessdata"
    private const val LANG = "tha"
    private const val MODEL_FILE = "$LANG.traineddata"
    private const val MAX_LONG_EDGE = 1280  // ย่อรูปก่อนส่งให้ Tesseract ช่วยให้อ่านเร็วขึ้นและไม่กิน RAM

    private val mutex = Mutex()
    private var api: TessBaseAPI? = null

    /** อ่านข้อความภาษาไทยเป็นบรรทัด (ข้ามบรรทัดว่าง) ทำงานบน Dispatchers.IO */
    suspend fun read(context: Context, uri: Uri): List<String> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val bitmap = decodeForOcr(appContext, uri) ?: return@withContext emptyList()
        try {
            mutex.withLock {
                val tess = getOrCreateApi(appContext)
                tess.setImage(bitmap)
                val raw = tess.utF8Text.orEmpty()
                tess.clear()
                raw.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toList()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun getOrCreateApi(appContext: Context): TessBaseAPI {
        api?.let { return it }

        val dataRoot = ensureTrainedData(appContext)
        val created = TessBaseAPI()
        val ok = created.init(dataRoot.absolutePath, LANG)
        if (!ok) {
            created.recycle()
            throw IllegalStateException("เริ่มต้น Tesseract ภาษาไทยไม่สำเร็จ")
        }
        created.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        api = created
        return created
    }

    /** คัดลอก tha.traineddata จาก assets ลง filesDir (ทำครั้งเดียว เขียนไฟล์ชั่วคราวก่อนแล้วค่อยเปลี่ยนชื่อกันไฟล์เสีย) */
    private fun ensureTrainedData(appContext: Context): File {
        val rootDir = File(appContext.filesDir, TESS_ROOT_DIR)
        val tessDataDir = File(rootDir, TESSDATA_DIR).apply { mkdirs() }
        val target = File(tessDataDir, MODEL_FILE)
        if (target.exists() && target.length() > 0) return rootDir

        val temp = File(tessDataDir, "$MODEL_FILE.tmp")
        appContext.assets.open("$TESSDATA_DIR/$MODEL_FILE").use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        return rootDir
    }

    /** ถอดรหัสรูปแบบย่อขนาดและบังคับเป็น ARGB_8888 ตามที่ TessBaseAPI ต้องการ */
    private fun decodeForOcr(appContext: Context, uri: Uri): Bitmap? {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = ImageSizing.inSampleSize(bounds.outWidth, bounds.outHeight, MAX_LONG_EDGE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampled = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return null

        val (w, h) = ImageSizing.targetSize(sampled.width, sampled.height, MAX_LONG_EDGE)
        val scaled = if (w == sampled.width && h == sampled.height) {
            sampled
        } else {
            Bitmap.createScaledBitmap(sampled, w, h, true).also { sampled.recycle() }
        }

        return if (scaled.config == Bitmap.Config.ARGB_8888) {
            scaled
        } else {
            scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() }
        }
    }
}
