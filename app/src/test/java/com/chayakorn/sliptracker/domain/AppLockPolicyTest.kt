package com.chayakorn.sliptracker.domain

import androidx.biometric.BiometricManager.Authenticators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockPolicyTest {

    private val baseTime = 1_700_000_000_000L

    @Test
    fun `returns false when app lock is disabled`() {
        assertFalse(
            AppLockPolicy.shouldRelock(
                enabled = false,
                backgroundedAtMillis = baseTime,
                nowMillis = baseTime + AppLockPolicy.RELOCK_AFTER_MILLIS + 60_000L,
            ),
        )
    }

    @Test
    fun `returns false when backgroundedAtMillis is null`() {
        assertFalse(
            AppLockPolicy.shouldRelock(
                enabled = true,
                backgroundedAtMillis = null,
                nowMillis = baseTime,
            ),
        )
    }

    @Test
    fun `returns false just before 1 minute boundary at 59_999 ms`() {
        assertFalse(
            AppLockPolicy.shouldRelock(
                enabled = true,
                backgroundedAtMillis = baseTime,
                nowMillis = baseTime + 59_999L,
            ),
        )
    }

    @Test
    fun `returns true at exact 1 minute boundary of 60_000 ms`() {
        assertTrue(
            AppLockPolicy.shouldRelock(
                enabled = true,
                backgroundedAtMillis = baseTime,
                nowMillis = baseTime + 60_000L,
            ),
        )
    }

    @Test
    fun `returns true when device clock moved backward`() {
        assertTrue(
            AppLockPolicy.shouldRelock(
                enabled = true,
                backgroundedAtMillis = baseTime,
                nowMillis = baseTime - 1L,
            ),
        )
    }

    @Test
    fun `authenticators uses BIOMETRIC_WEAK or DEVICE_CREDENTIAL on API 26 to 29`() {
        val expected = Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        for (sdk in listOf(26, 27, 28, 29)) {
            assertEquals("SDK $sdk", expected, AppLockPolicy.authenticators(sdk))
        }
    }

    @Test
    fun `authenticators uses BIOMETRIC_STRONG or DEVICE_CREDENTIAL on API 30 and above`() {
        val expected = Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
        for (sdk in listOf(30, 36)) {
            assertEquals("SDK $sdk", expected, AppLockPolicy.authenticators(sdk))
        }
    }
}
