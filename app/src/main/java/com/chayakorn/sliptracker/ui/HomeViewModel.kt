package com.chayakorn.sliptracker.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.SlipAlbumMatcher
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.isSpending
import com.chayakorn.sliptracker.ml.AlbumScanResult
import com.chayakorn.sliptracker.ml.AlbumSlipScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** ข้อมูลของหน้าแรก: รายการของวันนี้ (ทุกหมวด รวมโอนเข้าบัญชีตัวเอง) */
data class TodayUiState(
    val date: LocalDate,
    val items: List<TransactionEntity>,
) {
    /** partition = แบ่ง list เป็น 2 ก้อนตามเงื่อนไข (ก้อนที่ตรง, ก้อนที่ไม่ตรง) */
    private val split = items.partition { isSpending(it.category) }

    /** ยอดใช้จ่ายวันนี้ ไม่นับโอนเข้าบัญชีตัวเอง (sumOf = Sum ใน LINQ) */
    val totalSatang: Long get() = split.first.sumOf { it.amountSatang }

    /** จำนวนรายการที่นับเป็นรายจ่าย */
    val spendingCount: Int get() = split.first.size

    /** ยอดโอนเข้าบัญชีตัวเองวันนี้ (แสดงแยก ไม่รวมในยอดใช้จ่าย) */
    val ownTransferSatang: Long get() = split.second.sumOf { it.amountSatang }
}

/** สถานะของปุ่ม "หาสลิปในอัลบั้ม" (C5) */
data class AlbumScanUiState(
    val isScanning: Boolean = false,
    val statusMessage: String? = null,
)

/**
 * ViewModel ของหน้าแรก แยกจาก SlipViewModel (หน้าเพิ่มสลิป)
 * แต่ละหน้าจอมี ViewModel ของตัวเอง ไฟล์จะไม่ใหญ่เกินไป และรับผิดชอบเรื่องเดียว
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
    private val albumScanner: AlbumSlipScanner,
) : ViewModel() {

    private val _scanState = MutableStateFlow(AlbumScanUiState())
    val scanState: StateFlow<AlbumScanUiState> = _scanState.asStateFlow()

    /**
     * "วันนี้" ในรูป Flow: เช็กวันที่ทุก 30 วินาที แต่ส่งค่าออกไปเฉพาะตอนวันที่เปลี่ยน
     * ทำไมไม่ใช้ LocalDate.now() ครั้งเดียว? ถ้าเปิดแอปค้างไว้ข้ามเที่ยงคืน
     * หน้าแรกจะยังโชว์ยอดของเมื่อวาน
     *
     * flow { } = สร้าง Flow เองโดย emit() ค่าออกไปทีละตัว
     * delay() ไม่บล็อก thread (ต่างจาก Thread.sleep) และหยุดเองเมื่อไม่มีใครฟังแล้ว
     */
    private val today: Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now())
            delay(30_000)
        }
    }.distinctUntilChanged()  // ค่าเดิมซ้ำ = ไม่ส่งต่อ

    /**
     * flatMapLatest = ทุกครั้งที่วันที่เปลี่ยน ให้ "สลับ" ไปฟัง query ของวันใหม่ (และเลิกฟังของวันเก่า)
     * map = แปลงรายการจากฐานข้อมูลเป็น TodayUiState
     * null = ยังโหลดไม่เสร็จ
     *
     * stateIn = แปลง Flow เป็น StateFlow ที่หน้าจอ collect ได้
     * WhileSubscribed(5000) = ฟังฐานข้อมูลเฉพาะตอนมีหน้าจอดูอยู่ และรอ 5 วินาทีก่อนหยุด
     *   (หมุนจอใช้เวลาไม่ถึง 5 วิ จะได้ไม่ต้อง query ใหม่)
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val todayState: StateFlow<TodayUiState?> = today
        .flatMapLatest { date ->
            repository.observeRange(TimeRange.ofDay(date, ZoneId.systemDefault()))
                .map { items -> TodayUiState(date, items) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * งบของเดือนนี้ (C6) null = ยังไม่ได้ตั้งงบ (หน้าแรกจะไม่แสดงการ์ดงบ)
     * combine = ยอดของเดือนเปลี่ยน (บันทึก/แก้/ลบรายการ) หรืองบเปลี่ยน → คำนวณสถานะใหม่
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val monthBudget: StateFlow<BudgetStatus?> = today
        .map { YearMonth.from(it) }
        .distinctUntilChanged()
        .flatMapLatest { month ->
            combine(
                repository.observeTotal(TimeRange.ofMonth(month, ZoneId.systemDefault())),
                settings.monthlyBudgetSatang,
            ) { spent, budget -> BudgetStatus.of(spent, budget) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** ค้นหาสลิปใหม่ในอัลบั้มธนาคารเมื่อผู้ใช้กดปุ่ม (C5) */
    fun scanBankAlbums(onFoundSlips: (List<Uri>) -> Unit) {
        if (_scanState.value.isScanning) return
        _scanState.value = AlbumScanUiState(
            isScanning = true,
            statusMessage = "กำลังค้นหาสลิปใหม่ในอัลบั้มธนาคาร...",
        )
        viewModelScope.launch {
            try {
                val result = albumScanner.scanNewSlips()
                if (result.newSlips.isNotEmpty()) {
                    _scanState.value = AlbumScanUiState()
                    onFoundSlips(result.newSlips)
                } else {
                    _scanState.value = AlbumScanUiState(statusMessage = formatEmptyScanMessage(result))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _scanState.value = AlbumScanUiState(
                    statusMessage = "ค้นหาสลิปไม่สำเร็จ: ${e.message ?: e.javaClass.simpleName}",
                )
            }
        }
    }

    fun onAlbumPermissionDenied() {
        _scanState.value = AlbumScanUiState(
            statusMessage = "ไม่ได้อนุญาตสิทธิ์อ่านรูป (ยังใช้ปุ่ม \"เพิ่มสลิป\" เลือกเองได้ตามเดิม)",
        )
    }

    fun clearScanMessage() {
        if (!_scanState.value.isScanning && _scanState.value.statusMessage != null) {
            _scanState.value = AlbumScanUiState()
        }
    }
}

/** ข้อความแจ้งผู้ใช้เมื่อสแกนอัลบั้มแล้วไม่เจอสลิปใหม่ */
internal fun formatEmptyScanMessage(result: AlbumScanResult): String = when {
    result.skippedDuplicates > 0 ->
        "ไม่พบสลิปใหม่ในอัลบั้มธนาคาร (ข้าม ${result.skippedDuplicates} ใบที่บันทึกแล้ว)"
    result.wasFirstScan ->
        "ไม่พบสลิปใหม่ในอัลบั้มธนาคารช่วง ${SlipAlbumMatcher.DEFAULT_LOOKBACK_DAYS} วันที่ผ่านมา"
    else ->
        "ไม่พบสลิปใหม่ในอัลบั้มธนาคารตั้งแต่สแกนล่าสุด"
}
