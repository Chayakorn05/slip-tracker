package com.chayakorn.sliptracker

import android.app.Application
import com.chayakorn.sliptracker.widget.WidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject

/**
 * Application = ออบเจกต์ที่ระบบสร้าง "ครั้งเดียว" ตอนเปิดแอป และอยู่จนแอปถูกปิด
 * (ต้องลงชื่อใน AndroidManifest.xml ที่ android:name=".SlipTrackerApp")
 *
 * @HiltAndroidApp (D1) = สั่งให้ Hilt สร้าง dependency graph ระดับทั้งแอปจากไฟล์นี้
 * ของที่ใช้ร่วมกัน (Database, Repository ฯลฯ) ย้ายไปประกาศใน di/AppModule.kt แทนการสร้างเองที่นี่
 */
@HiltAndroidApp
class SlipTrackerApp : Application() {

    @Inject lateinit var widgetUpdater: WidgetUpdater

    override fun onCreate() {
        super.onCreate()
        // อยู่ระดับแอป ไม่ใช่หน้าจอ: ข้อมูลเปลี่ยนตอนอยู่หน้าไหน widget ก็อัปเดต (F8)
        widgetUpdater.start(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    }
}
