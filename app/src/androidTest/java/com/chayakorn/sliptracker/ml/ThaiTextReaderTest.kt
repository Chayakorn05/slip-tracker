package com.chayakorn.sliptracker.ml

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chayakorn.sliptracker.domain.ThaiSlipParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * ทดสอบ [ThaiTextReader] (Tesseract ภาษาไทย) บนเครื่อง Android จริง/emulator (C3)
 * สร้างรูปสลิปจำลองด้วย Canvas เพื่อยืนยันว่าคัดลอก tha.traineddata และอ่านเดือนไทย + ชื่อผู้รับได้
 */
@RunWith(AndroidJUnit4::class)
class ThaiTextReaderTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun readsThaiMonthAndReceiverFromSyntheticSlip() = runBlocking<Unit> {
        val file = File(context.cacheDir, "synthetic_thai_slip.png")
        try {
            val bitmap = Bitmap.createBitmap(720, 900, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 42f
            }
            val slipLines = listOf(
                "โอนเงินสำเร็จ",
                "จาก นาย สมชาย ตัวอย่าง",
                "ไปยัง",
                "ร้านข้าวมันไก่ ตัวอย่าง",
                "จำนวนเงิน 50.00 บาท",
                "20 พ.ย. 2569 - 19:43",
            )
            slipLines.forEachIndexed { index, text ->
                canvas.drawText(text, 60f, 120f + index * 110f, paint)
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()

            val start = System.currentTimeMillis()
            val lines = ThaiTextReader.read(context, Uri.fromFile(file))
            val elapsedMs = System.currentTimeMillis() - start
            Log.i("ThaiTextReaderTest", "Thai OCR took ${elapsedMs}ms: $lines")

            assertTrue("Tesseract ควรอ่านข้อความไทยได้บางบรรทัด", lines.isNotEmpty())
            assertEquals(11, ThaiSlipParser.findThaiMonth(lines))
            assertNotNull("ควรดึงชื่อผู้รับหลังคำว่า ไปยัง ได้", ThaiSlipParser.parseReceiver(lines))
        } finally {
            file.delete()
        }
    }
}
