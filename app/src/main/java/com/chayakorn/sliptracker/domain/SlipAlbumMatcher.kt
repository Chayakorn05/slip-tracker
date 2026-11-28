package com.chayakorn.sliptracker.domain

/**
 * กฎกรองโฟลเดอร์สลิปธนาคารและช่วงเวลาสำหรับปุ่ม "หาสลิปในอัลบั้ม" (C5)
 *
 * เป็นฟังก์ชันล้วนใน domain/ เพื่อทดสอบบนคอมได้ทันที
 */
object SlipAlbumMatcher {

    /**
     * ชื่ออัลบั้มมาตรฐานที่แอปธนาคาร/กระเป๋าเงินไทยเซฟสลิปลงเครื่อง
     * ตรวจสอบจริงบน Samsung Galaxy A52 5G: K PLUS, Krungthai NEXT, MAKE by KBank, PaoTang, TrueMoney
     * และเพิ่มธนาคารหลักอื่น ๆ เพื่อรองรับเครื่องทั่วไป
     */
    val DEFAULT_BANK_ALBUMS: Set<String> = setOf(
        "K PLUS",
        "Krungthai NEXT",
        "MAKE by KBank",
        "PaoTang",
        "TrueMoney",
        "SCB EASY",
        "SCB",
        "Bangkok Bank",
        "BualuangM",
        "KMA",
        "ttb touch",
        "MyMo",
        "BAAC",
        "BAAC Mobile",
        "UOB TMRW",
    )

    private val MULTI_SPACE = Regex("""\s+""")

    private val NORMALIZED_BANK_ALBUMS: Set<String> =
        DEFAULT_BANK_ALBUMS.map(::normalizeFolder).toSet()

    /** ย้อนหลังกี่วันเมื่อกดค้นหาครั้งแรก (กันดึงสลิปเก่าหลายร้อยใบขึ้นมาทีเดียว) */
    const val DEFAULT_LOOKBACK_DAYS: Long = 30L

    /** เผื่อเวลาทับซ้อน 5 นาทีจากครั้งก่อน กันตกหล่นรูปที่เพิ่งเซฟ (ใบซ้ำถูกกรองด้วย slipKey อยู่แล้ว) */
    const val SCAN_OVERLAP_MILLIS: Long = 5 * 60 * 1000L

    private const val DAY_MILLIS: Long = 24L * 60 * 60 * 1000L

    /**
     * ตรวจว่ารูปนี้อยู่ในอัลบั้มสลิปธนาคารหรือไม่
     * ใช้ได้ทั้ง [bucketName] (`BUCKET_DISPLAY_NAME`, มีตั้งแต่ Android 8)
     * และ [relativePath] (`RELATIVE_PATH` เช่น `"Pictures/K PLUS/"`, มีตั้งแต่ Android 10)
     */
    fun isBankAlbum(bucketName: String?, relativePath: String? = null): Boolean {
        val fromBucket = bucketName?.let(::normalizeFolder)
        if (fromBucket != null && fromBucket in NORMALIZED_BANK_ALBUMS) return true

        val fromPath = leafFolderName(relativePath)?.let(::normalizeFolder)
        return fromPath != null && fromPath in NORMALIZED_BANK_ALBUMS
    }

    /** ดึงชื่อโฟลเดอร์ชั้นสุดท้ายจาก relativePath เช่น "Pictures/K PLUS/" → "K PLUS" */
    internal fun leafFolderName(relativePath: String?): String? =
        relativePath
            ?.replace('\\', '/')
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }

    /**
     * เวลาเริ่มต้น (epoch millis) สำหรับค้นหารูปใหม่:
     * - เคยสแกนแล้ว → ย้อนหลังเล็กน้อย [SCAN_OVERLAP_MILLIS] เพื่อไม่ตกหล่น
     * - สแกนครั้งแรก → ย้อนหลัง [defaultLookbackDays] วันจาก [nowMillis]
     */
    fun cutoffMillis(
        lastScanMillis: Long?,
        nowMillis: Long,
        defaultLookbackDays: Long = DEFAULT_LOOKBACK_DAYS,
    ): Long = if (lastScanMillis != null && lastScanMillis > 0L) {
        (lastScanMillis - SCAN_OVERLAP_MILLIS).coerceAtLeast(0L)
    } else {
        (nowMillis - defaultLookbackDays * DAY_MILLIS).coerceAtLeast(0L)
    }

    /**
     * คำนวณเวลา [nextScanMillis] ที่จะเก็บไว้สำหรับสแกนรอบถัดไป (E1)
     *
     * เมื่อสแกนแบบเรียงเก่าสุดก่อน (DATE_ADDED ASC):
     * - ถ้าตรวจครบทุกใบโดยไม่ชนเพดาน ([hitCandidateLimit] == false และ [hitMaxNew] == false)
     *   → ใช้ [scanStartedAtMillis]
     * - ถ้าชนเพดาน (ยังมีใบใหม่กว่าค้างอยู่)
     *   → ใช้เวลาของรูปสุดท้ายที่ตรวจจริง ([examinedCount] - 1) เพื่อให้รอบถัดไปเริ่มต่อจากตรงนั้น
     *   (ยังคงช่วงทับซ้อน 5 นาทีใน [cutoffMillis] และข้ามใบที่บันทึกแล้วด้วย slipKey)
     */
    fun nextScanMillis(
        candidateDateAddedMillis: List<Long>,
        examinedCount: Int,
        scanStartedAtMillis: Long,
        hitCandidateLimit: Boolean,
        hitMaxNew: Boolean,
    ): Long {
        if (!hitCandidateLimit && !hitMaxNew) return scanStartedAtMillis
        val lastExamined = candidateDateAddedMillis
            .take(examinedCount.coerceAtLeast(0).coerceAtMost(candidateDateAddedMillis.size))
            .lastOrNull()
            ?.takeIf { it > 0L }
        return lastExamined ?: scanStartedAtMillis
    }

    private fun normalizeFolder(name: String): String =
        name.trim().replace(MULTI_SPACE, " ").lowercase()
}
