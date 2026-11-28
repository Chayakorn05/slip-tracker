package com.chayakorn.sliptracker.ml

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.SlipAlbumMatcher
import com.chayakorn.sliptracker.domain.SlipKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** ผลจากการสแกนอัลบั้มสลิปธนาคาร (C5 + E1) */
data class AlbumScanResult(
    val newSlips: List<Uri>,
    val skippedDuplicates: Int,
    val scannedCount: Int,
    val wasFirstScan: Boolean,
    val nextScanMillis: Long = 0L,
    val remainingCount: Int = 0,
    val hasMoreCandidates: Boolean = false,
)

/**
 * ค้นหารูปสลิปใหม่จากอัลบั้มของแอปธนาคารผ่าน MediaStore (C5 + E1)
 *
 * - ทำงานเฉพาะเมื่อผู้ใช้กดปุ่ม "หาสลิปในอัลบั้ม" เท่านั้น (ไม่ทำงานเบื้องหลัง)
 * - กรองเฉพาะโฟลเดอร์แอปธนาคารตาม [SlipAlbumMatcher] และเฉพาะรูปใหม่กว่าเวลาสแกนครั้งก่อน
 *   (ครั้งแรกย้อนหลัง 30 วัน)
 * - เรียงเก่าสุดก่อน (`DATE_ADDED ASC`) และคืน [AlbumScanResult.nextScanMillis]
 *   เพื่อให้รอบถัดไปเดินหน้าต่อได้แม้ชนเพดาน [maxNew] หรือ [maxCandidates]
 */
class AlbumSlipScanner(
    context: Context,
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
) {
    private val appContext = context.applicationContext

    private data class Candidate(
        val uri: Uri,
        val dateAddedMillis: Long,
    )

    private data class CandidateQueryResult(
        val candidates: List<Candidate>,
        val hitCandidateLimit: Boolean,
    )

    suspend fun scanNewSlips(
        maxNew: Int = MAX_NEW_SLIPS,
        maxCandidates: Int = MAX_CANDIDATES,
    ): AlbumScanResult = withContext(Dispatchers.IO) {
        val lastScan = settings.getLastAlbumScanMillis()
        val now = System.currentTimeMillis()
        val cutoffSeconds = SlipAlbumMatcher.cutoffMillis(lastScan, now) / 1000L

        val queryResult = queryBankAlbumImages(cutoffSeconds = cutoffSeconds, limit = maxCandidates)
        val candidates = queryResult.candidates
        val newSlips = mutableListOf<Uri>()
        var skippedDuplicates = 0
        var scannedCount = 0
        var hitMaxNew = false

        for (candidate in candidates) {
            if (newSlips.size >= maxNew) {
                hitMaxNew = true
                break
            }
            scannedCount++
            val slipKey = computeSlipKey(candidate.uri)
            if (slipKey != null && repository.findBySlipKey(slipKey) != null) {
                skippedDuplicates++
            } else {
                newSlips.add(candidate.uri)
            }
        }

        val remainingCount = (candidates.size - scannedCount).coerceAtLeast(0)
        val nextScanMillis = SlipAlbumMatcher.nextScanMillis(
            candidateDateAddedMillis = candidates.map { it.dateAddedMillis },
            examinedCount = scannedCount,
            scanStartedAtMillis = now,
            hitCandidateLimit = queryResult.hitCandidateLimit,
            hitMaxNew = hitMaxNew,
        )

        AlbumScanResult(
            newSlips = newSlips,
            skippedDuplicates = skippedDuplicates,
            scannedCount = scannedCount,
            wasFirstScan = lastScan == null,
            nextScanMillis = nextScanMillis,
            remainingCount = remainingCount,
            hasMoreCandidates = queryResult.hitCandidateLimit,
        )
    }

    /**
     * Query MediaStore เฉพาะรูปใหม่กว่า cutoffSeconds ที่อยู่ในอัลบั้มแอปธนาคาร
     * เรียงเก่าสุดก่อน (DATE_ADDED ASC) เพื่อเก็บจากใบเก่าไล่ไปใหม่ไม่ให้ตกหล่นเมื่อชนเพดาน
     */
    private fun queryBankAlbumImages(cutoffSeconds: Long, limit: Int): CandidateQueryResult {
        val hasRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_ADDED)
            if (hasRelativePath) add(MediaStore.Images.Media.RELATIVE_PATH)
        }.toTypedArray()

        val result = mutableListOf<Candidate>()
        var hitCandidateLimit = false
        appContext.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Images.Media.DATE_ADDED} >= ?",
            arrayOf(cutoffSeconds.toString()),
            "${MediaStore.Images.Media.DATE_ADDED} ASC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val pathCol = if (hasRelativePath) cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH) else -1
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)

            while (cursor.moveToNext()) {
                val bucket = if (bucketCol >= 0 && !cursor.isNull(bucketCol)) cursor.getString(bucketCol) else null
                val path = if (pathCol >= 0 && !cursor.isNull(pathCol)) cursor.getString(pathCol) else null
                if (SlipAlbumMatcher.isBankAlbum(bucket, path)) {
                    if (result.size >= limit) {
                        hitCandidateLimit = true
                        break
                    }
                    val id = cursor.getLong(idCol)
                    val dateAddedSeconds = if (dateAddedCol >= 0 && !cursor.isNull(dateAddedCol)) {
                        cursor.getLong(dateAddedCol)
                    } else {
                        0L
                    }
                    result.add(
                        Candidate(
                            uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                            dateAddedMillis = dateAddedSeconds * 1000L,
                        ),
                    )
                }
            }
        }
        return CandidateQueryResult(candidates = result, hitCandidateLimit = hitCandidateLimit)
    }

    /** สร้าง slipKey เพื่อเช็กซ้ำ: ถ้ามี QR ใช้ QR เลยโดยไม่ต้องคำนวณ SHA-256 ให้เสียเวลา */
    private suspend fun computeSlipKey(uri: Uri): String? {
        val qrTexts = try {
            QrReader.read(appContext, uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        SlipKey.of(qrTexts, null)?.let { return it }

        val hash = try {
            appContext.contentResolver.openInputStream(uri)?.use(SlipKey::sha256)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return SlipKey.of(emptyList(), hash)
    }

    companion object {
        const val MAX_NEW_SLIPS = 100
        const val MAX_CANDIDATES = 500
    }
}
