package com.chayakorn.sliptracker.di

import android.content.Context
import com.chayakorn.sliptracker.data.AppDatabase
import com.chayakorn.sliptracker.data.BackupManager
import com.chayakorn.sliptracker.data.CategoryDao
import com.chayakorn.sliptracker.data.CategoryRepository
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.ThumbnailStore
import com.chayakorn.sliptracker.data.TransactionDao
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.ml.AlbumSlipScanner
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt Module (D1): บอก Hilt ว่าจะสร้างของที่ใช้ร่วมกันทั้งแอปอย่างไร
 *
 * เดิมเราสร้างของพวกนี้ด้วยมือใน SlipTrackerApp (manual DI) แล้วให้ ViewModel cast `application as SlipTrackerApp`
 * เมื่อใช้ Hilt:
 * - @InstallIn(SingletonComponent::class) = ของใน Module นี้อยู่คู่กับแอป
 * - @Singleton = สร้างครั้งเดียวแล้วใช้ร่วมกันทั้งแอป (เช่น ฐานข้อมูล และ Repository ที่มี pendingDelete)
 * - @ApplicationContext = ขอ Context ระดับแอปจาก Hilt โดยตรง ไม่ทำให้ Activity รั่ว (memory leak)
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        AppDatabase.create(context)

    @Provides
    @Singleton
    fun provideTransactionDao(database: AppDatabase): TransactionDao =
        database.transactionDao()

    @Provides
    @Singleton
    fun provideCategoryDao(database: AppDatabase): CategoryDao =
        database.categoryDao()

    @Provides
    @Singleton
    fun provideThumbnailStore(@ApplicationContext context: Context): ThumbnailStore =
        ThumbnailStore(context)

    @Provides
    @Singleton
    fun provideTransactionRepository(
        dao: TransactionDao,
        thumbnails: ThumbnailStore,
    ): TransactionRepository = TransactionRepository(dao, thumbnails)

    @Provides
    @Singleton
    fun provideCategoryRepository(dao: CategoryDao): CategoryRepository =
        CategoryRepository(dao)

    @Provides
    @Singleton
    fun provideSettingsRepository(@ApplicationContext context: Context): SettingsRepository =
        SettingsRepository(context)

    @Provides
    @Singleton
    fun provideBackupManager(
        @ApplicationContext context: Context,
        repository: TransactionRepository,
        thumbnails: ThumbnailStore,
        settings: SettingsRepository,
        categories: CategoryRepository,
    ): BackupManager = BackupManager(context, repository, thumbnails, settings, categories)

    @Provides
    @Singleton
    fun provideAlbumSlipScanner(
        @ApplicationContext context: Context,
        repository: TransactionRepository,
        settings: SettingsRepository,
    ): AlbumSlipScanner = AlbumSlipScanner(context, repository, settings)
}
