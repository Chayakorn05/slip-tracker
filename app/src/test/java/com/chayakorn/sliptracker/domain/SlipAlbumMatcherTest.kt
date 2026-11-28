package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlipAlbumMatcherTest {

    @Test
    fun `matches real bank folders found on phone regardless of case`() {
        assertTrue(SlipAlbumMatcher.isBankAlbum("K PLUS", "Pictures/K PLUS/"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("Krungthai NEXT", "Pictures/Krungthai NEXT/"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("MAKE by KBank", "Pictures/MAKE by KBank/"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("PaoTang", "Pictures/PaoTang/"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("TrueMoney", "Pictures/TrueMoney/"))
        // ไม่สนตัวพิมพ์เล็ก/ใหญ่
        assertTrue(SlipAlbumMatcher.isBankAlbum("k plus", null))
        assertTrue(SlipAlbumMatcher.isBankAlbum(null, "DCIM/paotang/"))
    }

    @Test
    fun `matches other major Thai bank albums`() {
        assertTrue(SlipAlbumMatcher.isBankAlbum("SCB EASY"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("Bangkok Bank"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("ttb touch"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("KMA"))
        assertTrue(SlipAlbumMatcher.isBankAlbum("MyMo"))
    }

    @Test
    fun `ignores non-bank folders like Camera, Screenshots, LINE, Messenger`() {
        assertFalse(SlipAlbumMatcher.isBankAlbum("Camera", "DCIM/Camera/"))
        assertFalse(SlipAlbumMatcher.isBankAlbum("Screenshots", "Pictures/Screenshots/"))
        assertFalse(SlipAlbumMatcher.isBankAlbum("LINE", "Pictures/LINE/"))
        assertFalse(SlipAlbumMatcher.isBankAlbum("Messenger", "Pictures/Messenger/"))
        assertFalse(SlipAlbumMatcher.isBankAlbum("Download", "Download/"))
        assertFalse(SlipAlbumMatcher.isBankAlbum(null, null))
    }

    @Test
    fun `cutoffMillis uses 30-day lookback on first scan`() {
        val now = 1_800_000_000_000L
        val expected = now - 30L * 24 * 60 * 60 * 1000
        assertEquals(expected, SlipAlbumMatcher.cutoffMillis(lastScanMillis = null, nowMillis = now))
        assertEquals(expected, SlipAlbumMatcher.cutoffMillis(lastScanMillis = 0L, nowMillis = now))
    }

    @Test
    fun `cutoffMillis subtracts 5-minute overlap from previous scan`() {
        val lastScan = 1_800_000_000_000L
        val expected = lastScan - 5 * 60 * 1000L
        assertEquals(expected, SlipAlbumMatcher.cutoffMillis(lastScanMillis = lastScan, nowMillis = lastScan + 60_000L))
    }

    @Test
    fun `nextScanMillis uses scanStartedAtMillis when all candidates examined without hitting caps`() {
        val scanStarted = 1_800_000_500_000L
        val timestamps = listOf(1_800_000_100_000L, 1_800_000_200_000L, 1_800_000_300_000L)

        assertEquals(
            scanStarted,
            SlipAlbumMatcher.nextScanMillis(
                candidateDateAddedMillis = timestamps,
                examinedCount = 3,
                scanStartedAtMillis = scanStarted,
                hitCandidateLimit = false,
                hitMaxNew = false,
            ),
        )
        assertEquals(
            scanStarted,
            SlipAlbumMatcher.nextScanMillis(
                candidateDateAddedMillis = emptyList(),
                examinedCount = 0,
                scanStartedAtMillis = scanStarted,
                hitCandidateLimit = false,
                hitMaxNew = false,
            ),
        )
    }

    @Test
    fun `nextScanMillis uses last examined candidate timestamp when capped by maxNew or candidateLimit`() {
        val scanStarted = 1_800_000_900_000L
        val timestamps = listOf(
            1_800_000_100_000L,
            1_800_000_200_000L,
            1_800_000_300_000L,
            1_800_000_400_000L,
        )

        // ชนเพดาน maxNew หลังตรวจไป 2 ใบแรก (เรียงเก่าสุดก่อน) → เก็บเวลาใบที่ 2 เพื่อไปต่อใบที่ 3 รอบหน้า
        assertEquals(
            1_800_000_200_000L,
            SlipAlbumMatcher.nextScanMillis(
                candidateDateAddedMillis = timestamps,
                examinedCount = 2,
                scanStartedAtMillis = scanStarted,
                hitCandidateLimit = false,
                hitMaxNew = true,
            ),
        )

        // ชนเพดาน candidateLimit (เช่น 500 ใบ) หลังตรวจครบทั้งชุด → เก็บเวลาใบสุดท้ายในชุดเพื่อเลื่อนหน้าต่าง
        assertEquals(
            1_800_000_400_000L,
            SlipAlbumMatcher.nextScanMillis(
                candidateDateAddedMillis = timestamps,
                examinedCount = 4,
                scanStartedAtMillis = scanStarted,
                hitCandidateLimit = true,
                hitMaxNew = false,
            ),
        )
    }
}
