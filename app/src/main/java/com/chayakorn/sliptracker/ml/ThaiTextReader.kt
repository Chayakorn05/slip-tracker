package com.chayakorn.sliptracker.ml

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.chayakorn.sliptracker.domain.ImageSizing
import com.chayakorn.sliptracker.domain.ModelFileCheck
import com.chayakorn.sliptracker.domain.OcrLine
import com.chayakorn.sliptracker.domain.OtsuThreshold
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/**
 * ตัวเลือกการเตรียมภาพและโหมดอ่านของ Tesseract (E2)
 * ค่าเริ่มต้นเปิด grayscale + Otsu binarize (ย่อไม่เกิน 1280px, PSM_AUTO) จากผล benchmark 142 สลิปจริง
 */
data class ThaiOcrOptions(
    val maxSidePx: Int = 1280,
    val grayscale: Boolean = true,
    val contrast: Float = 1f, // 1f = ไม่ปรับ contrast
    val binarize: Boolean = true,
    val pageSegMode: Int = TessBaseAPI.PageSegMode.PSM_AUTO,
    // F1: อ่านบรรทัดชื่อผู้รับซ้ำแบบตัดเฉพาะบรรทัด + ขยาย 3 เท่า (ใช้เฉพาะสลิปที่ไม่มีป้าย "ไปยัง" ดู ThaiSlipParser.shouldRereadReceiverLine)
    // วัดกับคำตอบจริง 142 ใบ: ชื่อผู้รับถูก/ใกล้เคียง 74 → 84 ใบ (K PLUS 16 → 27) ใช้เวลาเพิ่มราว 0.1 วินาทีต่อใบ
    val rereadReceiverLine: Boolean = true,
)

/**
 * ตัวห่อ Tesseract4Android สำหรับอ่านข้อความภาษาไทยจากรูปสลิปแบบออฟไลน์ในเครื่อง (C3, E2)
 *
 * ใช้ "เสริม" ML Kit (TextReader) ไม่ใช่แทน:
 * - ML Kit อ่านตัวเลข (ยอดเงิน, วันที่, เวลา) แม่นและเร็ว แต่อ่านภาษาไทยไม่ได้
 * - Tesseract อ่านภาษาไทยได้ เพื่อดึง "ชื่อเดือนไทย" (ไม่ต้องเดาเดือน) และ "ชื่อผู้รับ"
 *
 * รายละเอียดสำคัญ:
 * - Tesseract (โค้ด C++) อ่านไฟล์โมเดลจากระบบไฟล์จริง ไม่รับ InputStream จาก assets
 *   จึงต้องคัดลอก `assets/tessdata/tha.traineddata` ไปเก็บใน `filesDir/tesseract/tessdata/`
 *   โดยเช็กขนาดไฟล์เทียบกับ assets เพื่อเขียนทับอัตโนมัติเมื่ออัปเดตโมเดล (cache-busting)
 * - `TessBaseAPI` ไม่ thread-safe จึงล็อกด้วย [Mutex] ให้ทำงานทีละรูป
 */
object ThaiTextReader {

    private const val TESS_ROOT_DIR = "tesseract"
    private const val TESSDATA_DIR = "tessdata"
    private const val LANG = "tha"
    private const val MODEL_FILE = "$LANG.traineddata"

    private data class DecodedBitmap(
        val bitmap: Bitmap,
        val originalWidth: Int,
        val originalHeight: Int,
    )

    private val mutex = Mutex()
    private var api: TessBaseAPI? = null

    /**
     * อ่านข้อความภาษาไทยเป็นบรรทัด พร้อมกรอบพิกัดในรูปต้นฉบับ (หลังหมุนตาม EXIF ให้ตรงกับ ML Kit)
     * และค่าความมั่นใจเฉลี่ยของบรรทัด (0..1) ทำงานบน Dispatchers.IO
     */
    suspend fun readLines(
        context: Context,
        uri: Uri,
        options: ThaiOcrOptions = ThaiOcrOptions(),
    ): List<OcrLine> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val decoded = decodeAndPreprocess(appContext, uri, options) ?: return@withContext emptyList()
        val bitmap = decoded.bitmap
        // คูณกลับจากพิกัดของภาพย่อเป็นพิกัดพิกเซลของรูปต้นฉบับ เพื่อให้เทียบกรอบกับ ML Kit ได้ตรงกัน
        val scaleX = decoded.originalWidth.toDouble() / bitmap.width
        val scaleY = decoded.originalHeight.toDouble() / bitmap.height
        try {
            mutex.withLock {
                val tess = getOrCreateApi(appContext)
                // ตั้งค่า PSM ทุกครั้งเผื่อผู้เรียกเปลี่ยนโหมดระหว่างรัน benchmark บน instance เดิม
                tess.pageSegMode = options.pageSegMode
                tess.setImage(bitmap)
                try {
                    // เรียก utF8Text เพื่อบังคับให้ Tesseract ประมวลผลภาพก่อนอ่าน ResultIterator
                    tess.utF8Text
                    val iterator = tess.resultIterator ?: return@withLock emptyList()
                    val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
                    val lines = mutableListOf<OcrLine>()
                    try {
                        iterator.begin()
                        do {
                            val text = iterator.getUTF8Text(level)?.trim().orEmpty()
                            if (text.isEmpty()) continue
                            val rect = iterator.getBoundingRect(level) ?: continue
                            val conf = (iterator.confidence(level) / 100f).coerceIn(0f, 1f)
                            lines.add(
                                OcrLine(
                                    text = text,
                                    left = (rect.left * scaleX).roundToInt().coerceIn(0, decoded.originalWidth),
                                    top = (rect.top * scaleY).roundToInt().coerceIn(0, decoded.originalHeight),
                                    right = (rect.right * scaleX).roundToInt().coerceIn(0, decoded.originalWidth),
                                    bottom = (rect.bottom * scaleY).roundToInt().coerceIn(0, decoded.originalHeight),
                                    confidence = conf,
                                ),
                            )
                        } while (iterator.next(level))
                    } finally {
                        iterator.delete()
                    }
                    lines
                } finally {
                    tess.clear()
                }
            }
        } finally {
            bitmap.recycle()
        }
    }

    /** อ่านข้อความภาษาไทยเป็นบรรทัด (ข้ามบรรทัดว่าง) ทำงานบน Dispatchers.IO */
    suspend fun read(
        context: Context,
        uri: Uri,
        options: ThaiOcrOptions = ThaiOcrOptions(),
    ): List<String> = readLines(context, uri, options).map { it.text }

    /**
     * อ่านซ้ำเฉพาะกรอบ [box] (พิกัดพิกเซลของรูปต้นฉบับหลังหมุน EXIF) แบบบรรทัดเดียว (`PSM_SINGLE_LINE`)
     * เพื่อลดปัญหา Tesseract อ่านอักษรไทยบนบรรทัดบาง ๆ ผิดจากภาพทั้งใบที่ถูกย่อขนาด (F1)
     */
    suspend fun readLineRegion(
        context: Context,
        uri: Uri,
        box: OcrLine,
        scale: Float = 3f,
        padPx: Int = 6,
    ): String? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val decoded = decodeForOcr(appContext, uri, maxSidePx = null) ?: return@withContext null
        val processed = cropAndPreprocessRegion(decoded.bitmap, box, scale, padPx)
            ?: return@withContext null
        try {
            mutex.withLock {
                val tess = getOrCreateApi(appContext)
                val previousMode = tess.pageSegMode
                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE
                tess.setImage(processed)
                try {
                    tess.utF8Text?.trim()?.ifEmpty { null }
                } finally {
                    tess.clear()
                    tess.pageSegMode = previousMode
                }
            }
        } finally {
            processed.recycle()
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

    /**
     * คัดลอก tha.traineddata จาก assets ลง filesDir เมื่อยังไม่มีไฟล์หรือขนาดไม่ตรงกับ assets
     * เขียนลงไฟล์ชั่วคราวก่อนแล้วค่อยเปลี่ยนชื่อ เพื่อไม่ให้เหลือไฟล์ครึ่งเดียวหากแอปดับกลางทาง
     */
    private fun ensureTrainedData(appContext: Context): File {
        val rootDir = File(appContext.filesDir, TESS_ROOT_DIR)
        val tessDataDir = File(rootDir, TESSDATA_DIR).apply { mkdirs() }
        val target = File(tessDataDir, MODEL_FILE)
        val assetPath = "$TESSDATA_DIR/$MODEL_FILE"
        val expectedSize = assetSize(appContext.assets, assetPath)
        val existingSize = if (target.exists()) target.length() else null
        if (!ModelFileCheck.needsCopy(existingSize, expectedSize)) return rootDir

        val temp = File(tessDataDir, "$MODEL_FILE.tmp")
        if (temp.exists()) temp.delete()
        appContext.assets.open(assetPath).use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        return rootDir
    }

    /** อ่านขนาดไฟล์ใน assets ด้วย openFd (เร็วกว่า) และ fallback ไปนับไบต์จาก stream หากไฟล์ถูกบีบอัด */
    private fun assetSize(assets: AssetManager, assetPath: String): Long {
        val fdLength = try {
            assets.openFd(assetPath).use { it.length }
        } catch (_: IOException) {
            -1L
        }
        if (fdLength >= 0L) return fdLength

        return assets.open(assetPath).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
            }
            total
        }
    }

    private fun decodeAndPreprocess(appContext: Context, uri: Uri, options: ThaiOcrOptions): DecodedBitmap? {
        val decoded = decodeForOcr(appContext, uri, options.maxSidePx) ?: return null
        val processed = preprocessBitmap(decoded.bitmap, options)
        return DecodedBitmap(processed, decoded.originalWidth, decoded.originalHeight)
    }

    private fun preprocessBitmap(src: Bitmap, options: ThaiOcrOptions): Bitmap {
        var current = src
        if (options.grayscale || options.contrast != 1f) {
            val adjusted = applyColorAdjustments(current, options.grayscale, options.contrast)
            current.recycle()
            current = adjusted
        }
        if (options.binarize) {
            val binarized = binarizeOtsu(current)
            current.recycle()
            current = binarized
        }
        return current
    }

    private fun cropAndPreprocessRegion(
        fullBitmap: Bitmap,
        box: OcrLine,
        scale: Float,
        padPx: Int,
    ): Bitmap? {
        try {
            val left = (box.left - padPx).coerceIn(0, fullBitmap.width)
            val top = (box.top - padPx).coerceIn(0, fullBitmap.height)
            val right = (box.right + padPx).coerceIn(0, fullBitmap.width)
            val bottom = (box.bottom + padPx).coerceIn(0, fullBitmap.height)
            val cropWidth = right - left
            val cropHeight = bottom - top
            if (cropWidth <= 0 || cropHeight <= 0) {
                fullBitmap.recycle()
                return null
            }

            val cropped = Bitmap.createBitmap(fullBitmap, left, top, cropWidth, cropHeight)
            if (cropped !== fullBitmap) {
                fullBitmap.recycle()
            }
            val scaledWidth = (cropWidth * scale).roundToInt().coerceAtLeast(1)
            val scaledHeight = (cropHeight * scale).roundToInt().coerceAtLeast(1)
            val scaled = if (scaledWidth == cropWidth && scaledHeight == cropHeight) {
                cropped
            } else {
                try {
                    Bitmap.createScaledBitmap(cropped, scaledWidth, scaledHeight, true)
                } finally {
                    cropped.recycle()
                }
            }
            return try {
                preprocessBitmap(scaled, ThaiOcrOptions())
            } catch (t: Throwable) {
                if (!scaled.isRecycled) scaled.recycle()
                throw t
            }
        } catch (t: Throwable) {
            if (!fullBitmap.isRecycled) fullBitmap.recycle()
            throw t
        }
    }

    /** ถอดรหัสรูป (ย่อขนาดเมื่อกำหนด [maxSidePx]) หมุนตาม EXIF ให้ตรงกับ ML Kit และบังคับเป็น ARGB_8888 ตามที่ TessBaseAPI ต้องการ */
    private fun decodeForOcr(appContext: Context, uri: Uri, maxSidePx: Int?): DecodedBitmap? {
        val resolver = appContext.contentResolver
        val orientation = readExifOrientation(resolver, uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val swapsAxes = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        val originalWidth = if (swapsAxes) bounds.outHeight else bounds.outWidth
        val originalHeight = if (swapsAxes) bounds.outWidth else bounds.outHeight

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = if (maxSidePx != null) {
                ImageSizing.inSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
            } else {
                1
            }
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val sampled = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
            ?: return null

        val scaled = if (maxSidePx != null) {
            val (w, h) = ImageSizing.targetSize(sampled.width, sampled.height, maxSidePx)
            if (w == sampled.width && h == sampled.height) {
                sampled
            } else {
                Bitmap.createScaledBitmap(sampled, w, h, true).also { sampled.recycle() }
            }
        } else {
            sampled
        }

        val oriented = applyExifOrientation(scaled, orientation)
        val argb = if (oriented.config == Bitmap.Config.ARGB_8888) {
            oriented
        } else {
            oriented.copy(Bitmap.Config.ARGB_8888, false).also { oriented.recycle() }
        }
        return DecodedBitmap(argb, originalWidth, originalHeight)
    }

    private fun readExifOrientation(resolver: ContentResolver, uri: Uri): Int =
        try {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

    /** หมุน/กลับภาพตามแท็ก EXIF เพื่อให้พิกัดตรงกับ InputImage.fromFilePath ของ ML Kit */
    private fun applyExifOrientation(src: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return src
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true).also { src.recycle() }
    }

    private fun applyColorAdjustments(src: Bitmap, grayscale: Boolean, contrast: Float): Bitmap {
        val matrix = ColorMatrix()
        if (grayscale) {
            matrix.setSaturation(0f)
        }
        if (contrast != 1f) {
            // ขยายความต่างความสว่างรอบจุดกึ่งกลาง 128: out = contrast * in + 128 * (1 - contrast)
            val translate = 128f * (1f - contrast)
            val contrastMatrix = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            matrix.postConcat(contrastMatrix)
        }

        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun binarizeOtsu(src: Bitmap): Bitmap {
        val width = src.width
        val height = src.height
        val pixels = IntArray(width * height)
        src.getPixels(pixels, 0, width, 0, 0, width, height)

        val histogram = IntArray(256)
        val grays = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            // คำนวณความสว่างตามน้ำหนักสีของตา (ITU-R BT.601) เผื่อกรณีเปิด binarize โดยไม่ได้เปิด grayscale ก่อน
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val gray = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
            grays[i] = gray
            histogram[gray]++
        }

        val threshold = OtsuThreshold.compute(histogram)
        for (i in pixels.indices) {
            pixels[i] = if (grays[i] > threshold) Color.WHITE else Color.BLACK
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        return out
    }
}
