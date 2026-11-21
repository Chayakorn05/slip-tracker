package com.chayakorn.sliptracker.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * ธีมของแอป ห่อ UI ทั้งหมดไว้ข้างใน เพื่อให้ทุกหน้าจอใช้สีชุดเดียวกัน
 *
 * - Android 12 ขึ้นไป: ใช้ "dynamic color" สีจะเปลี่ยนตามวอลเปเปอร์ของผู้ใช้
 * - ต่ำกว่านั้น: ใช้สีมาตรฐานของ Material 3
 * - เปลี่ยนเป็นธีมมืดเองถ้าเครื่องเปิด dark mode
 */
@Composable
fun SlipTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }

    MaterialTheme(colorScheme = colorScheme, content = content)
}
