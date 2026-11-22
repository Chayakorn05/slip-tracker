package com.chayakorn.sliptracker.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * DataStore = ที่เก็บค่าตั้งค่าเล็ก ๆ แบบ key-value (รุ่นใหม่ของ SharedPreferences)
 * ต่างจาก SharedPreferences ตรงที่อ่าน/เขียนนอก main thread เสมอ และอ่านค่าเป็น Flow
 * ค่าเปลี่ยนเมื่อไร ทุกหน้าที่ฟังอยู่จะได้ค่าใหม่ทันที (เหมือน query ของ Room)
 *
 * `by preferencesDataStore` ต้องประกาศไว้นอกคลาส (top level) ให้มีตัวเดียวทั้งแอป
 * ถ้าสร้าง DataStore ของไฟล์เดียวกันซ้ำ 2 ตัว จะ crash ตอนรัน
 * ไฟล์จริงอยู่ที่ files/datastore/settings.preferences_pb ในพื้นที่ของแอป
 */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** ค่าตั้งค่าของผู้ใช้ ตอนนี้มีแค่งบประมาณรายเดือน (C6) */
class SettingsRepository(context: Context) {

    private val dataStore = context.applicationContext.settingsDataStore

    /**
     * งบประมาณต่อเดือน หน่วยสตางค์ null = ยังไม่ได้ตั้ง
     * ใช้ค่าเดียวกับทุกเดือน
     *
     * catch: ถ้าอ่านไฟล์ไม่ได้ (IOException) ให้ถือว่ายังไม่ได้ตั้งค่า แทนที่แอปจะ crash
     */
    val monthlyBudgetSatang: Flow<Long?> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_MONTHLY_BUDGET]?.takeIf { it > 0 } }

    /** ตั้งงบ (null หรือ ≤ 0 = ลบงบ) */
    suspend fun setMonthlyBudget(satang: Long?) {
        dataStore.edit { prefs ->
            if (satang == null || satang <= 0) prefs.remove(KEY_MONTHLY_BUDGET)
            else prefs[KEY_MONTHLY_BUDGET] = satang
        }
    }

    private companion object {
        val KEY_MONTHLY_BUDGET = longPreferencesKey("monthly_budget_satang")
    }
}
