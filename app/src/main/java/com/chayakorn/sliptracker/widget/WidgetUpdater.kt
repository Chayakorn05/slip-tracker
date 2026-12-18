package com.chayakorn.sliptracker.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import com.chayakorn.sliptracker.data.AppDatabase
import com.chayakorn.sliptracker.data.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * อัปเดต widget เมื่อข้อมูลเปลี่ยน (F8)
 *
 * ฟังตาราง transactions จาก Room โดยตรง แทนการเรียก update ในทุกฟังก์ชันของ Repository
 * จึงครอบคลุมทุกทาง: บันทึก แก้ ลบ เลิกทำ สแกนอัตโนมัติ และกู้คืนจากไฟล์สำรอง
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val settings: SettingsRepository,
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(
                database.invalidationTracker.createFlow("transactions"),
                settings.monthlyBudgetSatang,
                settings.appLockEnabled,
            ) { _, _, _ -> }
                // สแกนทีละหลายสิบใบจะเปลี่ยนถี่มาก: conflate = ระหว่างรอ เก็บแค่สัญญาณล่าสุด ไม่ทิ้งครั้งสุดท้าย
                .conflate()
                .collect {
                    SpendingWidget().updateAll(context)  // ไม่มี widget วางอยู่ = ไม่ทำอะไร
                    delay(500)
                }
        }
    }
}

/** ปลุกให้อัปเดต widget ตอนขึ้นวันใหม่ ยอด "วันนี้" จะได้เริ่มที่ 0 */
internal object WidgetMidnightAlarm {

    private const val WINDOW_MILLIS = 10 * 60 * 1000L

    /**
     * - RTC (ไม่ใช่ RTC_WAKEUP) = ถ้าจอดับอยู่ไม่ต้องปลุกเครื่อง รอจนเครื่องตื่นเองค่อยอัปเดต ประหยัดแบต
     * - setWindow = ยอมให้ช้าได้ไม่เกิน 10 นาที จึงไม่ต้องขอสิทธิ์ตั้งปลุกแบบตรงเวลา (exact alarm)
     */
    fun schedule(context: Context) {
        val triggerAt = nextMidnightMillis(System.currentTimeMillis(), ZoneId.systemDefault())
        context.getSystemService(AlarmManager::class.java)
            .setWindow(AlarmManager.RTC, triggerAt, WINDOW_MILLIS, pendingIntent(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WidgetRefreshReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** รับสัญญาณเที่ยงคืนจาก [WidgetMidnightAlarm] และตอนผู้ใช้เปลี่ยนเวลาหรือโซนเวลาของเครื่อง */
class WidgetRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val widgetIds = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, SpendingWidgetReceiver::class.java))
        if (widgetIds.isEmpty()) return

        WidgetMidnightAlarm.schedule(context)  // ตั้งของคืนถัดไป
        val pending = goAsync()  // ขอเวลาทำงานต่อหลัง onReceive จบ
        CoroutineScope(Dispatchers.Default).launch {
            try {
                SpendingWidget().updateAll(context)
            } finally {
                pending.finish()
            }
        }
    }
}
