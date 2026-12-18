package com.chayakorn.sliptracker.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.chayakorn.sliptracker.domain.CategorySuggester
import com.chayakorn.sliptracker.domain.HiddenRecurring
import com.chayakorn.sliptracker.domain.OwnerNameLearner
import com.chayakorn.sliptracker.domain.RecurringDetector
import com.chayakorn.sliptracker.domain.RecurringExpense
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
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

    /** อ่านงบปัจจุบัน 1 ครั้ง (null = ยังไม่ได้ตั้ง) */
    suspend fun getMonthlyBudget(): Long? = monthlyBudgetSatang.first()

    /** ตั้งงบ (null หรือ ≤ 0 = ลบงบ) */
    suspend fun setMonthlyBudget(satang: Long?) {
        dataStore.edit { prefs ->
            if (satang == null || satang <= 0) prefs.remove(KEY_MONTHLY_BUDGET)
            else prefs[KEY_MONTHLY_BUDGET] = satang
        }
    }

    /**
     * ตั้งงบเฉพาะเมื่อในเครื่องยังไม่ได้ตั้งไว้ (C6.1: ใช้ตอนกู้คืนแบบ "รวม" ไม่ทับงบเดิม)
     * ตรวจและเขียนภายใน dataStore.edit ก้อนเดียวเพื่อกันค่าชนกัน คืน true ถ้าตั้งให้ใหม่จริง
     */
    suspend fun setMonthlyBudgetIfUnset(satang: Long): Boolean {
        if (satang <= 0) return false
        var applied = false
        dataStore.edit { prefs ->
            val current = prefs[KEY_MONTHLY_BUDGET]?.takeIf { it > 0 }
            if (current == null) {
                prefs[KEY_MONTHLY_BUDGET] = satang
                applied = true
            }
        }
        return applied
    }

    /**
     * รายชื่อบัญชีของตัวเอง (C4: ใช้เลือกหมวด "โอนเข้าบัญชีตัวเอง" ให้อัตโนมัติ)
     * เก็บเป็นข้อความคั่นด้วยขึ้นบรรทัดใหม่ใน DataStore (รักษาลำดับที่ผู้ใช้กรอก)
     */
    val ownAccountNames: Flow<List<String>> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> CategorySuggester.parseOwnAccountNames(prefs[KEY_OWN_ACCOUNT_NAMES].orEmpty()) }

    /** อ่านรายชื่อบัญชีของตัวเอง 1 ครั้ง */
    suspend fun getOwnAccountNames(): List<String> = ownAccountNames.first()

    /** บันทึกรายชื่อบัญชีของตัวเอง (list ว่าง = ล้างค่า) */
    suspend fun setOwnAccountNames(names: List<String>) {
        val cleaned = CategorySuggester.parseOwnAccountNames(names.joinToString("\n"))
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) prefs.remove(KEY_OWN_ACCOUNT_NAMES)
            else prefs[KEY_OWN_ACCOUNT_NAMES] = cleaned.joinToString("\n")
        }
    }

    /**
     * สถิติจำนวนสลิปแยกตามชื่อ "ผู้โอน" ที่อ่านได้จากสลิปที่บันทึก (เก็บแบบ "key=count" ทีละบรรทัด)
     * ใช้เรียนรู้ชื่อเจ้าของบัญชีอัตโนมัติโดยไม่ต้องให้ผู้ใช้กรอกเอง
     */
    val senderCounts: Flow<Map<String, Int>> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> OwnerNameLearner.parseSenderCounts(prefs[KEY_SENDER_COUNTS].orEmpty()) }

    /** อ่านสถิติชื่อผู้โอน 1 ครั้ง */
    suspend fun getSenderCounts(): Map<String, Int> = senderCounts.first()

    /** บันทึกการพบชื่อผู้โอน 1 ครั้ง (ข้ามถ้าดึงชื่อจริงไม่ได้) */
    suspend fun recordSender(name: String) {
        val key = OwnerNameLearner.nameKey(name)
        if (key.length < OwnerNameLearner.MIN_KEY_LENGTH) return
        dataStore.edit { prefs ->
            val current = OwnerNameLearner.parseSenderCounts(prefs[KEY_SENDER_COUNTS].orEmpty()).toMutableMap()
            current[key] = (current[key] ?: 0) + 1
            val encoded = OwnerNameLearner.encodeSenderCounts(current)
            if (encoded.isEmpty()) prefs.remove(KEY_SENDER_COUNTS)
            else prefs[KEY_SENDER_COUNTS] = encoded
        }
    }

    /** ล้างสถิติชื่อผู้โอนที่แอปเรียนรู้ไว้ทั้งหมด */
    suspend fun clearSenderCounts() {
        dataStore.edit { prefs -> prefs.remove(KEY_SENDER_COUNTS) }
    }

    /** เวลาที่สแกนอัลบั้มสลิปล่าสุด (C5) หน่วย epoch millis, null = ยังไม่เคยสแกน */
    val lastAlbumScanMillis: Flow<Long?> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_LAST_ALBUM_SCAN]?.takeIf { it > 0 } }

    suspend fun getLastAlbumScanMillis(): Long? = lastAlbumScanMillis.first()

    suspend fun setLastAlbumScanMillis(millis: Long?) {
        dataStore.edit { prefs ->
            if (millis == null || millis <= 0) prefs.remove(KEY_LAST_ALBUM_SCAN)
            else prefs[KEY_LAST_ALBUM_SCAN] = millis
        }
    }

    /**
     * รายการ Uri ของสลิปที่อ่านยอดไม่ได้หรือนำเข้าไม่สำเร็จ รอผู้ใช้ตรวจเอง (E1)
     * เก็บใน DataStore เพื่อไม่ให้หายเมื่อปิดแอปหรือล้างข้อความสรุป
     */
    val pendingReviewUris: Flow<Set<String>> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_PENDING_REVIEW_URIS].orEmpty() }

    suspend fun addPendingReviewUris(uris: Collection<String>) {
        val cleaned = uris.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return
        dataStore.edit { prefs ->
            prefs[KEY_PENDING_REVIEW_URIS] = prefs[KEY_PENDING_REVIEW_URIS].orEmpty() + cleaned
        }
    }

    suspend fun removePendingReviewUris(uris: Collection<String>) {
        val toRemove = uris.toSet()
        if (toRemove.isEmpty()) return
        dataStore.edit { prefs ->
            val updated = prefs[KEY_PENDING_REVIEW_URIS].orEmpty() - toRemove
            if (updated.isEmpty()) prefs.remove(KEY_PENDING_REVIEW_URIS)
            else prefs[KEY_PENDING_REVIEW_URIS] = updated
        }
    }

    suspend fun clearPendingReviewUris() {
        dataStore.edit { prefs -> prefs.remove(KEY_PENDING_REVIEW_URIS) }
    }

    /** เปิดใช้งานการสแกนสลิปใหม่อัตโนมัติเมื่อเปิดแอป (F3) ค่าเริ่มต้น = เปิด */
    val autoScanOnOpen: Flow<Boolean> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_AUTO_SCAN_ON_OPEN] ?: true }

    /** ตั้งค่าการสแกนสลิปใหม่อัตโนมัติเมื่อเปิดแอป (F3) */
    suspend fun setAutoScanOnOpen(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_SCAN_ON_OPEN] = enabled
        }
    }

    /** เปิดใช้งานการล็อกแอปด้วยลายนิ้วมือหรือรหัสหน้าจอของเครื่อง (F7) ค่าเริ่มต้น = ปิด */
    val appLockEnabled: Flow<Boolean> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_APP_LOCK_ENABLED] ?: false }

    /** ตั้งค่าเปิด/ปิดการล็อกแอป (F7) */
    suspend fun setAppLockEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_APP_LOCK_ENABLED] = enabled
        }
    }

    /**
     * รายการรายจ่ายประจำที่ผู้ใช้ซ่อนไว้ (F9) เก็บแต่ละรายการเป็น "key<TAB>satang"
     * ข้ามบรรทัดที่ผิดรูปแบบเพื่อกันข้อมูลเสียไม่ให้แอป crash
     */
    val hiddenRecurring: Flow<Set<HiddenRecurring>> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            prefs[KEY_HIDDEN_RECURRING]
                .orEmpty()
                .mapNotNull(RecurringDetector::decodeHidden)
                .toSet()
        }

    /** อ่านรายการรายจ่ายประจำที่ซ่อนไว้ 1 ครั้ง */
    suspend fun getHiddenRecurring(): Set<HiddenRecurring> = hiddenRecurring.first()

    /** ซ่อนรายจ่ายประจำ 1 รายการ */
    suspend fun hideRecurring(entry: HiddenRecurring) {
        val encoded = RecurringDetector.encodeHidden(entry) ?: return
        dataStore.edit { prefs ->
            prefs[KEY_HIDDEN_RECURRING] = prefs[KEY_HIDDEN_RECURRING].orEmpty() + encoded
        }
    }

    /** รวมรายการที่ซ่อนไว้เข้ากับของเดิม (ใช้ตอนกู้คืนจากไฟล์สำรอง ไม่ลบรายการเดิม) */
    suspend fun addHiddenRecurring(entries: Collection<HiddenRecurring>) {
        val encoded = entries.mapNotNull(RecurringDetector::encodeHidden)
        if (encoded.isEmpty()) return
        dataStore.edit { prefs ->
            prefs[KEY_HIDDEN_RECURRING] = prefs[KEY_HIDDEN_RECURRING].orEmpty() + encoded
        }
    }

    /** นำรายจ่ายประจำกลับมาแสดง โดยลบทุกรายการซ่อนที่ตรงกับ [expense] ตามกฎของโดเมน */
    suspend fun unhideRecurring(expense: RecurringExpense) {
        dataStore.edit { prefs ->
            val updated = prefs[KEY_HIDDEN_RECURRING].orEmpty().filterNotTo(mutableSetOf()) { raw ->
                val decoded = RecurringDetector.decodeHidden(raw)
                decoded != null && RecurringDetector.isHidden(expense, decoded)
            }
            if (updated.isEmpty()) prefs.remove(KEY_HIDDEN_RECURRING)
            else prefs[KEY_HIDDEN_RECURRING] = updated
        }
    }

    /** แทนที่รายการรายจ่ายประจำที่ซ่อนไว้ทั้งหมด (list ว่าง = ล้างค่า) */
    suspend fun setHiddenRecurring(entries: Collection<HiddenRecurring>) {
        val encoded = entries.mapNotNull(RecurringDetector::encodeHidden).toSet()
        dataStore.edit { prefs ->
            if (encoded.isEmpty()) prefs.remove(KEY_HIDDEN_RECURRING)
            else prefs[KEY_HIDDEN_RECURRING] = encoded
        }
    }

    private companion object {
        val KEY_MONTHLY_BUDGET = longPreferencesKey("monthly_budget_satang")
        val KEY_OWN_ACCOUNT_NAMES = stringPreferencesKey("own_account_names")
        val KEY_SENDER_COUNTS = stringPreferencesKey("sender_name_counts")
        val KEY_LAST_ALBUM_SCAN = longPreferencesKey("last_album_scan_millis")
        val KEY_PENDING_REVIEW_URIS = stringSetPreferencesKey("pending_review_uris")
        val KEY_AUTO_SCAN_ON_OPEN = booleanPreferencesKey("auto_scan_on_open")
        val KEY_APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val KEY_HIDDEN_RECURRING = stringSetPreferencesKey("hidden_recurring")
    }
}
