package com.chayakorn.sliptracker.ui

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.chayakorn.sliptracker.domain.AppLockPolicy
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme

/** ตรวจว่าเครื่องตั้งลายนิ้วมือหรือรหัสล็อกหน้าจอที่ใช้งานกับล็อกแอปได้หรือไม่ */
fun canUseAppLock(context: Context): Boolean =
    BiometricManager.from(context)
        .canAuthenticate(AppLockPolicy.authenticators(Build.VERSION.SDK_INT)) ==
        BiometricManager.BIOMETRIC_SUCCESS

/**
 * แสดงหน้าต่างยืนยันตัวตนของระบบ (ลายนิ้วมือหรือรหัสหน้าจอ)
 * หมายเหตุ: ไม่ตั้ง setNegativeButtonText เพราะอนุญาต DEVICE_CREDENTIAL (ข้อกำหนดของ BiometricPrompt)
 */
fun showAppLockPrompt(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onError: (code: Int, message: CharSequence) -> Unit,
) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errorCode, errString)
            }
        },
    )
    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(AppLockPolicy.authenticators(Build.VERSION.SDK_INT))
        .build()
    prompt.authenticate(promptInfo)
}

/** ไล่ ContextWrapper เพื่อหา FragmentActivity จาก LocalContext ของ Compose */
fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        val next = current.baseContext
        if (next === current) return null
        current = next
    }
    return null
}

/** ตรวจว่ารหัส error จาก BiometricPrompt บ่งชี้ว่าไม่มีตัวเลือกยืนยันตัวตนบนเครื่อง */
internal fun isAuthUnavailableError(code: Int): Boolean =
    code == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL ||
        code == BiometricPrompt.ERROR_HW_NOT_PRESENT ||
        code == BiometricPrompt.ERROR_HW_UNAVAILABLE

/** หน้าจอตอนแอปล็อกอยู่ (วาดล้วนเพื่อใช้ทดสอบ UI ได้โดยตรง) */
@Composable
fun LockContent(
    onUnlockClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Slip Tracker",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "แอปล็อกอยู่",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "ยืนยันตัวตนด้วยลายนิ้วมือหรือรหัสหน้าจอของเครื่องเพื่อดูข้อมูล",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onUnlockClick) {
                Text("ปลดล็อก")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LockContentPreview() {
    SlipTrackerTheme {
        LockContent(onUnlockClick = {})
    }
}
