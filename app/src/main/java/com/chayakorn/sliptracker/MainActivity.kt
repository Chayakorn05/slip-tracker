package com.chayakorn.sliptracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.chayakorn.sliptracker.ui.AppNavHost
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme

/**
 * Activity = "หน้าต่าง" หนึ่งหน้าของแอป ระบบจะเรียก onCreate() ตอนเปิดแอป
 *
 * Activity ทำหน้าที่แค่ "ที่วาง" หน้าจอ ส่วนการสลับหน้าอยู่ใน ui/AppNavHost.kt (ขั้นที่ 9)
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()  // ให้แอปวาดเต็มจอ รวมถึงใต้แถบสถานะด้านบน

        setContent {
            SlipTrackerTheme {
                // Scaffold = โครงหน้าจอมาตรฐาน innerPadding = ระยะที่ต้องเว้นไม่ให้ทับแถบสถานะ
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    AppNavHost(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}
