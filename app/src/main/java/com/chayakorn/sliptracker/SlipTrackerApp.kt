package com.chayakorn.sliptracker

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application = ออบเจกต์ที่ระบบสร้าง "ครั้งเดียว" ตอนเปิดแอป และอยู่จนแอปถูกปิด
 * (ต้องลงชื่อใน AndroidManifest.xml ที่ android:name=".SlipTrackerApp")
 *
 * @HiltAndroidApp (D1) = สั่งให้ Hilt สร้าง dependency graph ระดับทั้งแอปจากไฟล์นี้
 * ของที่ใช้ร่วมกัน (Database, Repository ฯลฯ) ย้ายไปประกาศใน di/AppModule.kt แทนการสร้างเองที่นี่
 */
@HiltAndroidApp
class SlipTrackerApp : Application()
