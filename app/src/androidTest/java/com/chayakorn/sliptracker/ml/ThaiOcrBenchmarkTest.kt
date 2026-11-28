package com.chayakorn.sliptracker.ml

import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chayakorn.sliptracker.domain.ImageTime
import com.chayakorn.sliptracker.domain.ReceiverResolver
import com.chayakorn.sliptracker.domain.SlipParser
import com.chayakorn.sliptracker.domain.ThaiSlipParser
import com.chayakorn.sliptracker.domain.TimeSource
import com.chayakorn.sliptracker.domain.TxnTimeResolver
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * Benchmark วัดความเร็วและความแม่นยำของการอ่านสลิปจริงในเครื่อง (E2)
 *
 * ข้ามการรันอัตโนมัติ (SKIP) เมื่อไม่มีโฟลเดอร์รูปตัวอย่าง เพื่อไม่ให้กระทบชุด test ปกติ
 *
 * วิธีรันพร้อมเลือก preset:
 *   adb shell am instrument -w -e class com.chayakorn.sliptracker.ml.ThaiOcrBenchmarkTest \
 *     -e variant gray_contrast com.chayakorn.sliptracker.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class ThaiOcrBenchmarkTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun benchmarkSlipFolder() = runBlocking<Unit> {
        val variant = InstrumentationRegistry.getArguments()
            .getString("variant")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "base"
        val options = optionsForVariant(variant)

        val imageFiles = findBenchmarkImages()
        assumeTrue(
            "ไม่พบไฟล์ .jpg/.png ใน /sdcard/Download/slipbench/ (หรือ externalFilesDir/slipbench) — ข้าม benchmark",
            imageFiles.isNotEmpty(),
        )

        val benchDir = context.getExternalFilesDir("bench")
            ?: error("ไม่สามารถเข้าถึง getExternalFilesDir(\"bench\") ได้")
        benchDir.mkdirs()
        val outputFile = File(benchDir, "$variant.tsv")

        val tsv = StringBuilder()
        tsv.appendLine(
            listOf(
                "bank",
                "fileName",
                "tessMs",
                "amountSatang",
                "timeSource",
                "resolvedDateTime",
                "fileMonth",
                "monthMatchesFile",
                "receiver",
                "thaiMonthToken",
                "thaiLinesJoined",
                "mlkitLines",
                "receiverSource",
                "thaiReceiverText",
                "thaiReceiverConf",
                "mlkitAlignedText",
                "mlkitAlignedConf",
                "sender",
                "receiverReread",
                "rereadMs",
            ).joinToString("\t"),
        )

        var totalTessMs = 0L
        var totalRereadMs = 0L
        var amountFoundCount = 0
        var exactSlipTimeCount = 0
        var monthMatchCount = 0
        var receiverFoundCount = 0

        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)

        for (file in imageFiles) {
            val uri = Uri.fromFile(file)
            val ocrBlocks = TextReader.read(context, uri)
            val lines = ocrBlocks.flatMap { it.lines }

            val tessStartMs = System.currentTimeMillis()
            val thaiOcrLines = ThaiTextReader.readLines(context, uri, options)
            val tessMs = System.currentTimeMillis() - tessStartMs
            totalTessMs += tessMs
            val thaiLines = thaiOcrLines.map { it.text }

            val amountSatang = SlipParser.parseAmount(lines)
            if (amountSatang != null && amountSatang > 0L) amountFoundCount++

            val lastModifiedMillis = file.lastModified()
            val fileDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(lastModifiedMillis), zone)
            val imageTime = if (lastModifiedMillis > 0L) {
                ImageTime(fileDateTime, fromExif = false)
            } else {
                null
            }

            val resolvedTime = TxnTimeResolver.resolve(
                lines = lines,
                imageTime = imageTime,
                now = now,
                thaiLines = thaiLines,
            )
            if (resolvedTime.source == TimeSource.SLIP_TEXT) exactSlipTimeCount++

            val fileMonth = YearMonth.from(fileDateTime)
            val monthMatchesFile = YearMonth.from(resolvedTime.dateTime) == fileMonth
            if (monthMatchesFile) monthMatchCount++

            val receiverDebug = ReceiverResolver.resolveWithDebug(thaiOcrLines, lines)
            val receiverChoice = receiverDebug.choice
            val thaiLineBox = receiverDebug.thaiReceiverLine

            var receiverReread: String? = null
            var rereadMs = 0L
            if (options.rereadReceiverLine &&
                receiverChoice?.source == ReceiverResolver.Source.THAI &&
                thaiLineBox != null &&
                ThaiSlipParser.shouldRereadReceiverLine(thaiOcrLines.map { it.text })
            ) {
                val rereadStartMs = System.currentTimeMillis()
                val rawReread = ThaiTextReader.readLineRegion(context, uri, thaiLineBox)
                rereadMs = System.currentTimeMillis() - rereadStartMs
                totalRereadMs += rereadMs
                if (rawReread != null) {
                    val isTrueMoney = ThaiSlipParser.hasArrowLine(thaiLines)
                    receiverReread = ThaiSlipParser.cleanReceiverLine(rawReread, isTrueMoney = isTrueMoney)
                }
            }

            val receiver = receiverReread ?: receiverChoice?.text
            if (!receiver.isNullOrBlank()) receiverFoundCount++

            val thaiMonthToken = ThaiSlipParser.findThaiMonthMatch(thaiLines)?.token.orEmpty()
            val thaiLinesJoined = thaiLines
                .map(::sanitizeCell)
                .filter { it.isNotEmpty() }
                .joinToString(" | ")

            // บรรทัดจาก ML Kit แบบ "ข้อความ@top@ความสูง@ความมั่นใจ" ไว้ทำ test case ของยอดเงิน/วันที่ และจูน threshold
            val mlkitLines = lines
                .map { "${sanitizeCell(it.text)}@${it.top}@${it.bottom - it.top}@${formatConfidence(it.confidence)}" }
                .joinToString(" | ")

            val sender = ThaiSlipParser.parseSender(thaiLines)
            val bank = sanitizeCell(file.parentFile?.name.orEmpty())
            val fileName = sanitizeCell(file.name)

            tsv.appendLine(
                listOf(
                    bank,
                    fileName,
                    tessMs.toString(),
                    amountSatang?.toString().orEmpty(),
                    resolvedTime.source.name,
                    resolvedTime.dateTime.toString(),
                    fileMonth.toString(),
                    monthMatchesFile.toString(),
                    sanitizeCell(receiver.orEmpty()),
                    sanitizeCell(thaiMonthToken),
                    thaiLinesJoined,
                    mlkitLines,
                    receiverChoice?.source?.name.orEmpty(),
                    sanitizeCell(receiverDebug.thaiReceiverText.orEmpty()),
                    formatConfidence(receiverDebug.thaiReceiverConf),
                    sanitizeCell(receiverDebug.mlkitAlignedText.orEmpty()),
                    formatConfidence(receiverDebug.mlkitAlignedConf),
                    sanitizeCell(sender.orEmpty()),
                    sanitizeCell(receiverReread.orEmpty()),
                    rereadMs.toString(),
                ).joinToString("\t"),
            )
        }

        outputFile.writeText(tsv.toString(), Charsets.UTF_8)

        val count = imageFiles.size
        val avgTessMs = totalTessMs.toDouble() / count
        val avgRereadMs = totalRereadMs.toDouble() / count
        val pctAmount = 100.0 * amountFoundCount / count
        val pctSlipTime = 100.0 * exactSlipTimeCount / count
        val pctMonthMatch = 100.0 * monthMatchCount / count
        val pctReceiver = 100.0 * receiverFoundCount / count

        Log.i(
            TAG,
            String.format(
                Locale.US,
                "variant=%s count=%d avgTessMs=%.1f avgRereadMs=%.1f amountFound=%.1f%% slipTextTime=%.1f%% monthMatchesFile=%.1f%% receiverNonBlank=%.1f%% tsv=%s",
                variant,
                count,
                avgTessMs,
                avgRereadMs,
                pctAmount,
                pctSlipTime,
                pctMonthMatch,
                pctReceiver,
                outputFile.absolutePath,
            ),
        )
    }

    private fun findBenchmarkImages(): List<File> {
        val candidates = listOfNotNull(
            File("/sdcard/Download/slipbench"),
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "slipbench"),
            context.getExternalFilesDir("slipbench"),
        )
        for (dir in candidates) {
            val found = collectImages(dir)
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    private fun collectImages(dir: File): List<File> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase(Locale.US) in IMAGE_EXTENSIONS }
            .sortedBy { it.absolutePath }
            .toList()
    }

    private fun optionsForVariant(variant: String): ThaiOcrOptions = when (variant) {
        "base" -> ThaiOcrOptions()
        "noreread" -> ThaiOcrOptions(rereadReceiverLine = false)
        "legacy" -> ThaiOcrOptions(grayscale = false, binarize = false)
        "gray" -> ThaiOcrOptions(grayscale = true, binarize = false)
        "gray_contrast" -> ThaiOcrOptions(grayscale = true, contrast = 1.5f, binarize = false)
        "otsu" -> ThaiOcrOptions(grayscale = true, binarize = true)
        "big" -> ThaiOcrOptions(maxSidePx = 1600)
        "big_gray" -> ThaiOcrOptions(maxSidePx = 1600, grayscale = true, binarize = false)
        "sparse" -> ThaiOcrOptions(pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
        else -> throw IllegalArgumentException(
            "ไม่รู้จัก variant '$variant' (รองรับ: base, crop, legacy, gray, gray_contrast, otsu, big, big_gray, sparse)",
        )
    }

    private fun sanitizeCell(value: String): String =
        value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim()

    private fun formatConfidence(value: Float?): String =
        value?.let { String.format(Locale.US, "%.3f", it) }.orEmpty()

    companion object {
        private const val TAG = "SlipBench"
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png")
    }
}
