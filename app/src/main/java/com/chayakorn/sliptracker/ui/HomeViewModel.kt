package com.chayakorn.sliptracker.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.data.TransactionRepository
import com.chayakorn.sliptracker.domain.AutoImportSummary
import com.chayakorn.sliptracker.domain.AutoScanPolicy
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.SlipAlbumMatcher
import com.chayakorn.sliptracker.domain.TimeRange
import com.chayakorn.sliptracker.domain.isSpending
import com.chayakorn.sliptracker.ml.AlbumScanResult
import com.chayakorn.sliptracker.ml.AlbumSlipScanner
import com.chayakorn.sliptracker.ml.SlipImporter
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
import kotlinx.coroutines.flow.first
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

/** สถานะของปุ่ม "หาสลิปในอัลบั้ม" (C5 + E1) */
data class AlbumScanUiState(
    val isScanning: Boolean = false,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
    val statusMessage: String? = null,
) {
    val progress: Pair<Int, Int>?
        get() = if (isScanning && progressTotal > 0) progressCurrent to progressTotal else null
}

/**
 * ViewModel ของหน้าแรก แยกจาก SlipViewModel (หน้าเพิ่มสลิป)
 * แต่ละหน้าจอมี ViewModel ของตัวเอง ไฟล์จะไม่ใหญ่เกินไป และรับผิดชอบเรื่องเดียว
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: TransactionRepository,
    private val settings: SettingsRepository,
    private val albumScanner: AlbumSlipScanner,
    private val slipImporter: SlipImporter,
) : ViewModel() {

    private val _scanState = MutableStateFlow(AlbumScanUiState())
    val scanState: StateFlow<AlbumScanUiState> = _scanState.asStateFlow()

    private var isOpeningPendingReview = false
    // เก็บเวลาสแกนอัตโนมัติล่าสุดในหน่วยความจำเท่านั้น (เปิดโปรเซสใหม่ = สแกนใหม่)
    private var lastAutoScanMillis: Long? = null
    // กัน onAppStarted ที่ถูกเรียกติดกันเร็ว ๆ ระหว่างรออ่านค่าจาก DataStore
    private var isCheckingAutoScan = false

    /** จำนวนรายการที่ยังเป็น "ไม่ระบุ" (E1) สำหรับแสดงปุ่ม "รอเลือกหมวด (n)" */
    val uncategorizedCount: StateFlow<Int> = repository.observeUncategorizedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** รายการ Uri ที่อ่านยอดไม่ได้/นำเข้าไม่สำเร็จ เก็บถาวรใน DataStore จนกว่าผู้ใช้จะกดตรวจ (E1) */
    val pendingReviewUris: StateFlow<List<Uri>> = settings.pendingReviewUris
        .map { uris -> uris.map(Uri::parse) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * "วันนี้" ในรูป Flow: เช็กวันที่ทุก 30 วินาที แต่ส่งค่าออกไปเฉพาะตอนวันที่เปลี่ยน
     * ทำไมไม่ใช้ LocalDate.now() ครั้งเดียว? ถ้าเปิดแอปค้างไว้ข้ามเที่ยงคืน
     * หน้าแรกจะยังโชว์ยอดของเมื่อวาน
     */
    private val today: Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now())
            delay(30_000)
        }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val todayState: StateFlow<TodayUiState?> = today
        .flatMapLatest { date ->
            repository.observeRange(TimeRange.ofDay(date, ZoneId.systemDefault()))
                .map { items -> TodayUiState(date, items) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * งบของเดือนนี้ (C6) null = ยังไม่ได้ตั้งงบ (หน้าแรกจะไม่แสดงการ์ดงบ)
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

    /**
     * เรียกเมื่อหน้าแรกเข้าสู่ ON_START (F3):
     * สแกนอัลบั้มอัตโนมัติเมื่อเปิดสวิตช์ไว้, ได้รับสิทธิ์แล้ว, ไม่ได้สแกนอยู่,
     * และพ้นระยะขั้นต่ำ 10 นาทีจากรอบอัตโนมัติล่าสุด
     */
    fun onAppStarted(hasPermission: Boolean, nowMillis: Long = System.currentTimeMillis()) {
        if (!AutoScanPolicy.shouldScan(
                enabled = true,
                hasPermission = hasPermission,
                isScanning = _scanState.value.isScanning || isCheckingAutoScan,
                nowMillis = nowMillis,
                lastAutoScanMillis = lastAutoScanMillis,
            )
        ) {
            return
        }
        isCheckingAutoScan = true
        viewModelScope.launch {
            try {
                val enabled = settings.autoScanOnOpen.first()
                if (AutoScanPolicy.shouldScan(
                        enabled = enabled,
                        hasPermission = hasPermission,
                        isScanning = _scanState.value.isScanning,
                        nowMillis = nowMillis,
                        lastAutoScanMillis = lastAutoScanMillis,
                    )
                ) {
                    lastAutoScanMillis = nowMillis
                    scanBankAlbums(auto = true)
                }
            } finally {
                isCheckingAutoScan = false
            }
        }
    }

    /**
     * ค้นหาและนำเข้าสลิปใหม่ในอัลบั้มธนาคารแบบอัตโนมัติ (C5 + E1)
     * - สลิปที่อ่านยอดได้ (> 0) และไม่ซ้ำ จะถูกบันทึกทันทีพร้อมเดาหมวด
     * - สลิปที่อ่านยอดไม่ได้หรืออ่านไม่สำเร็จ จะถูกเก็บลง DataStore ไว้ให้ผู้ใช้กดตรวจเอง
     * - เก็บ [AlbumScanResult.nextScanMillis] ลง DataStore ทุกครั้งที่รอบนี้ทำงานจบสมบูรณ์
     *   (ไม่เก็บถ้าถูกยกเลิกหรือ throw กลางคัน)
     */
    fun scanBankAlbums() {
        // เพิ่งกดสแกนเอง → นับเป็นรอบล่าสุดด้วย ไม่ต้องสแกนอัตโนมัติซ้ำภายใน 10 นาที
        if (!_scanState.value.isScanning) lastAutoScanMillis = System.currentTimeMillis()
        scanBankAlbums(auto = false)
    }

    private fun scanBankAlbums(auto: Boolean) {
        if (_scanState.value.isScanning) return
        _scanState.value = AlbumScanUiState(
            isScanning = true,
            statusMessage = if (auto) null else "กำลังค้นหาสลิปใหม่ในอัลบั้มธนาคาร...",
        )
        viewModelScope.launch {
            try {
                val scanResult = albumScanner.scanNewSlips()
                if (scanResult.newSlips.isEmpty()) {
                    if (scanResult.nextScanMillis > 0L) {
                        settings.setLastAlbumScanMillis(scanResult.nextScanMillis)
                    }
                    _scanState.value = AlbumScanUiState(
                        isScanning = false,
                        statusMessage = if (auto) null else formatEmptyScanMessage(scanResult),
                    )
                    return@launch
                }

                val uris = scanResult.newSlips
                var summary = AutoImportSummary(
                    remainingCapCount = scanResult.remainingCount,
                    hasMoreCandidates = scanResult.hasMoreCandidates,
                )
                val pendingUris = mutableListOf<Uri>()

                for ((index, uri) in uris.withIndex()) {
                    val step = index + 1
                    _scanState.value = AlbumScanUiState(
                        isScanning = true,
                        progressCurrent = step,
                        progressTotal = uris.size,
                        statusMessage = "กำลังอ่านและบันทึก $step/${uris.size}…",
                    )
                    val importResult = slipImporter.importSlip(uri)
                    summary = summary.record(importResult.toDomainOutcome())
                    if (importResult is SlipImporter.ImportResult.NoAmount ||
                        importResult is SlipImporter.ImportResult.Failed
                    ) {
                        pendingUris.add(uri)
                    }
                }

                // บันทึกรายการค้างตรวจ (อ่านยอดไม่ได้ + อ่านไม่สำเร็จ) แล้วเลื่อนเวลาสแกนไปยัง nextScanMillis เสมอ
                if (pendingUris.isNotEmpty()) {
                    settings.addPendingReviewUris(pendingUris.map(Uri::toString))
                }
                if (scanResult.nextScanMillis > 0L) {
                    settings.setLastAlbumScanMillis(scanResult.nextScanMillis)
                }

                val alerts = slipImporter.budgetAlerts(summary.spendingMonths, summary.spendingCategoriesByMonth)
                val summaryLine = summary.toMessage(initialSkippedDuplicates = scanResult.skippedDuplicates)
                val fullMessage = (listOf(summaryLine) + alerts).joinToString("\n")

                _scanState.value = AlbumScanUiState(
                    isScanning = false,
                    statusMessage = fullMessage,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _scanState.value = AlbumScanUiState(
                    isScanning = false,
                    statusMessage = if (auto) null else "ค้นหาสลิปไม่สำเร็จ: ${e.message ?: e.javaClass.simpleName}",
                )
            }
        }
    }

    /**
     * เปิดคิวยืนยันสำหรับรายการค้างตรวจที่เก็บใน DataStore (E1):
     * - ตัดรูปที่เปิดไม่ได้ (เช่น ถูกลบ) หรือมี slipKey บันทึกไปแล้วออกก่อน
     * - ลบชุดนี้ออกจาก DataStore แล้วเปิดหน้ายืนยันเฉพาะใบที่ยังต้องตรวจ
     */
    fun openPendingReview(onReady: (List<Uri>) -> Unit) {
        val current = pendingReviewUris.value
        if (current.isEmpty() || _scanState.value.isScanning || isOpeningPendingReview) return
        isOpeningPendingReview = true
        viewModelScope.launch {
            try {
                val rawStrings = current.map(Uri::toString)
                val validUris = slipImporter.filterPendingReviewUris(current)
                settings.removePendingReviewUris(rawStrings)
                clearScanMessage()
                if (validUris.isNotEmpty()) {
                    onReady(validUris)
                } else {
                    _scanState.value = AlbumScanUiState(
                        statusMessage = "ไม่มีสลิปค้างตรวจที่เปิดได้แล้ว (อาจถูกลบหรือบันทึกไปแล้ว)",
                    )
                }
            } finally {
                isOpeningPendingReview = false
            }
        }
    }

    fun onAlbumPermissionDenied() {
        _scanState.value = AlbumScanUiState(
            statusMessage = "ไม่ได้อนุญาตสิทธิ์อ่านรูป (ยังใช้ปุ่ม \"เพิ่มสลิป\" เลือกเองได้ตามเดิม)",
        )
    }

    /** ล้างเฉพาะข้อความสถานะ ไม่ยุ่งกับรายการค้างตรวจที่บันทึกไว้ใน DataStore */
    fun clearScanMessage() {
        if (!_scanState.value.isScanning && _scanState.value.statusMessage != null) {
            _scanState.value = AlbumScanUiState()
        }
    }
}

/** ข้อความแจ้งผู้ใช้เมื่อสแกนอัลบั้มแล้วไม่เจอสลิปใหม่ */
internal fun formatEmptyScanMessage(result: AlbumScanResult): String {
    val base = when {
        result.skippedDuplicates > 0 ->
            "ไม่พบสลิปใหม่ในอัลบั้มธนาคาร (ข้าม ${result.skippedDuplicates} ใบที่บันทึกแล้ว)"
        result.wasFirstScan ->
            "ไม่พบสลิปใหม่ในอัลบั้มธนาคารช่วง ${SlipAlbumMatcher.DEFAULT_LOOKBACK_DAYS} วันที่ผ่านมา"
        else ->
            "ไม่พบสลิปใหม่ในอัลบั้มธนาคารตั้งแต่สแกนล่าสุด"
    }
    return if (result.hasMoreCandidates) {
        "$base\nยังมีรูปในอัลบั้มเพิ่มเติม กด \"หาสลิปในอัลบั้ม\" อีกครั้งเพื่อตรวจต่อ"
    } else {
        base
    }
}
