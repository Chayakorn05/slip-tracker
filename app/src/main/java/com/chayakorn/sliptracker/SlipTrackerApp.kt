package com.chayakorn.sliptracker

import android.app.Application
import com.chayakorn.sliptracker.data.AppDatabase
import com.chayakorn.sliptracker.data.BackupManager
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.ThumbnailStore
import com.chayakorn.sliptracker.data.TransactionRepository

/**
 * Application = ออบเจกต์ที่ระบบสร้าง "ครั้งเดียว" ตอนเปิดแอป และอยู่จนแอปถูกปิด
 * (ต้องลงชื่อใน AndroidManifest.xml ที่ android:name=".SlipTrackerApp")
 *
 * ใช้เป็นที่เก็บของที่ต้องมีตัวเดียวทั้งแอป เช่น ฐานข้อมูล
 * (สร้างฐานข้อมูลหลายตัวพร้อมกันจะเปลืองและอาจข้อมูลไม่ตรงกัน)
 *
 * วิธีนี้เรียกว่า manual dependency injection แบบง่าย
 * โปรเจกต์ใหญ่มักใช้ library อย่าง Hilt หรือ Koin ทำแทน
 */
class SlipTrackerApp : Application() {

    // by lazy = สร้างตอนใช้ครั้งแรก ไม่ใช่ตอนเปิดแอป (เปิดแอปเร็วขึ้น)
    val database: AppDatabase by lazy { AppDatabase.create(this) }

    val thumbnailStore: ThumbnailStore by lazy { ThumbnailStore(this) }

    val transactionRepository: TransactionRepository by lazy {
        TransactionRepository(database.transactionDao(), thumbnailStore)
    }

    /** ค่าตั้งค่าของผู้ใช้ เช่น งบรายเดือน (C6) */
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }

    /** ส่งออก / สำรอง / กู้คืนเป็นไฟล์ (C1, C6.1) */
    val backupManager: BackupManager by lazy {
        BackupManager(this, transactionRepository, thumbnailStore, settingsRepository)
    }
}
