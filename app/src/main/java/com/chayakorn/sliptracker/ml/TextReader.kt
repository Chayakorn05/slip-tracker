package com.chayakorn.sliptracker.ml

import android.content.Context
import android.net.Uri
import com.chayakorn.sliptracker.domain.OcrBlock
import com.chayakorn.sliptracker.domain.OcrLine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * ตัวห่อ ML Kit Text Recognition (OCR) สำหรับอ่านข้อความจากรูป
 *
 * ข้อจำกัดที่ต้องรู้: ใช้โมเดลภาษาละติน อ่านตัวเลขและภาษาอังกฤษได้ แต่อ่านภาษาไทยไม่ได้
 * (คำไทยมักออกมาเป็นตัวอักษรมั่ว ๆ หรือหายไปเลย)
 *
 * โครงสร้างผลลัพธ์ของ ML Kit เป็นลำดับชั้น:
 *   Text (ทั้งรูป) → TextBlock (ย่อหน้า) → Line (บรรทัด) → Element (คำ) → Symbol (ตัวอักษร)
 * แอปเราใช้ถึงระดับ Line ก็พอ
 */
object TextReader {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /** อ่านข้อความทั้งหมดในรูป แล้วแปลงเป็นโมเดลของแอปเรา (OcrBlock / OcrLine) */
    suspend fun read(context: Context, uri: Uri): List<OcrBlock> {
        val image = withContext(Dispatchers.IO) {
            InputImage.fromFilePath(context, uri)
        }

        val result = recognizer.process(image).await()

        // แปลงจากคลาสของ ML Kit เป็นคลาสของเรา
        // map { } = แปลงสมาชิกทุกตัวใน list (เหมือน Select ใน LINQ ของ C#)
        return result.textBlocks.map { block ->
            OcrBlock(
                lines = block.lines.mapNotNull { line ->
                    // boundingBox อาจเป็น null ได้ในบางกรณี ถ้าไม่มีตำแหน่งก็ข้ามบรรทัดนั้นไป
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrLine(
                        text = line.text,
                        left = box.left,
                        top = box.top,
                        right = box.right,
                        bottom = box.bottom,
                        confidence = line.confidence,
                    )
                },
            )
        }
    }
}
