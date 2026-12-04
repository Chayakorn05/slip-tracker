package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoScanPolicyTest {

    private val baseTime = 1_700_000_000_000L

    @Test
    fun `returns false when auto scan is disabled`() {
        assertFalse(
            AutoScanPolicy.shouldScan(
                enabled = false,
                hasPermission = true,
                isScanning = false,
                nowMillis = baseTime,
                lastAutoScanMillis = null,
            ),
        )
    }

    @Test
    fun `returns false when album read permission is missing`() {
        assertFalse(
            AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = false,
                isScanning = false,
                nowMillis = baseTime,
                lastAutoScanMillis = null,
            ),
        )
    }

    @Test
    fun `returns false when already scanning`() {
        assertFalse(
            AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = true,
                isScanning = true,
                nowMillis = baseTime,
                lastAutoScanMillis = null,
            ),
        )
    }

    @Test
    fun `returns true on first run when lastAutoScanMillis is null`() {
        assertTrue(
            AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = true,
                isScanning = false,
                nowMillis = baseTime,
                lastAutoScanMillis = null,
            ),
        )
    }

    @Test
    fun `returns false within minimum 10 minute interval`() {
        assertFalse(
            AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = true,
                isScanning = false,
                nowMillis = baseTime + AutoScanPolicy.MIN_INTERVAL_MILLIS - 1L,
                lastAutoScanMillis = baseTime,
            ),
        )
    }

    @Test
    fun `returns true at exactly 10 minutes`() {
        assertTrue(
            AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = true,
                isScanning = false,
                nowMillis = baseTime + AutoScanPolicy.MIN_INTERVAL_MILLIS,
                lastAutoScanMillis = baseTime,
            ),
        )
    }

    @Test
    fun `returns true after 10 minutes`() {
        assertTrue(
            AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = true,
                isScanning = false,
                nowMillis = baseTime + AutoScanPolicy.MIN_INTERVAL_MILLIS + 60_000L,
                lastAutoScanMillis = baseTime,
            ),
        )
    }

    @Test
    fun `returns true when device clock moved backward`() {
        assertTrue(
            AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = true,
                isScanning = false,
                nowMillis = baseTime - 5_000L,
                lastAutoScanMillis = baseTime,
            ),
        )
    }
}
