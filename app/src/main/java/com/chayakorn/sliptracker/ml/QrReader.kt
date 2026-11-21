package com.chayakorn.sliptracker.ml

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * ตัวห่อ (wrapper) ML Kit Barcode Scanning สำหรับอ่าน QR จากรูป
 *
 * แยกไว้ในโฟลเดอร์ ml/ เพื่อให้ส่วน UI ไม่ต้องรู้รายละเอียดของ ML Kit
 * ถ้าวันหลังเปลี่ยนไปใช้ library อื่น ก็แก้แค่ไฟล์นี้
 *
 * `object` ใน Kotlin = คลาสที่มีได้ตัวเดียวทั้งแอป (singleton) คล้าย static class ใน C#
 */
object QrReader {

    // สร้าง scanner ครั้งเดียวแล้วใช้ซ้ำ ("by lazy" = สร้างตอนถูกใช้ครั้งแรก)
    // จำกัดให้หาแค่ QR เพราะเร็วกว่าหาบาร์โค้ดทุกชนิด
    private val scanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }

    /**
     * อ่าน QR ทั้งหมดในรูป แล้วคืนข้อความของแต่ละ QR (list ว่าง = ไม่เจอ QR)
     *
     * `suspend` = ฟังก์ชันนี้ "รอ" ได้โดยไม่บล็อก thread (คล้าย async/await ใน C#)
     * ต้องเรียกจากใน coroutine เช่น LaunchedEffect เท่านั้น
     *
     * @throws java.io.IOException ถ้าเปิดไฟล์รูปไม่ได้
     */
    suspend fun read(context: Context, uri: Uri): List<String> {
        // การเปิดและถอดรหัสไฟล์รูปเป็นงาน I/O ต้องย้ายไปทำบน Dispatchers.IO
        // ไม่อย่างนั้นจะไปทำบน main thread แล้ว UI ค้าง
        val image = withContext(Dispatchers.IO) {
            InputImage.fromFilePath(context, uri)
        }

        // process() คืนค่าเป็น Task (งานที่ยังไม่เสร็จ)
        // await() รอผลแบบไม่บล็อก thread (ML Kit ประมวลผลใน background ให้เอง)
        val barcodes = scanner.process(image).await()

        // rawValue = ข้อความดิบใน QR (อาจเป็น null ถ้าถอดรหัสไม่ได้ จึงใช้ mapNotNull กรองทิ้ง)
        return barcodes.mapNotNull { it.rawValue }
    }
}
