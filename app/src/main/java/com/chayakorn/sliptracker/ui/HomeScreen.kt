package com.chayakorn.sliptracker.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * หน้าแรก (ส่วนที่เชื่อมกับ ViewModel)
 *
 * @param message ข้อความผลจากหน้าอื่น เช่น "บันทึกแล้ว ..." (Navigation ส่งกลับมาให้)
 */
@Composable
fun HomeScreen(
    message: String?,
    onAddSlipClick: () -> Unit,
    onReviewNoAmountSlips: (List<Uri>) -> Unit,
    onUncategorizedClick: () -> Unit,
    onMonthClick: () -> Unit,
    onDataClick: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onSearchClick: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val today by viewModel.todayState.collectAsStateWithLifecycle()
    val budget by viewModel.monthBudget.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val uncategorizedCount by viewModel.uncategorizedCount.collectAsStateWithLifecycle()
    val pendingReviewUris by viewModel.pendingReviewUris.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showPermissionDialog by rememberSaveable { mutableStateOf(false) }

    // สแกนอัลบั้มอัตโนมัติเมื่อเปิดหน้าแรก (ON_START) เฉพาะเมื่อเคยได้รับสิทธิ์แล้ว (ห้ามขอสิทธิ์ในจุดนี้)
    LifecycleEventEffect(
        event = Lifecycle.Event.ON_START,
        lifecycleOwner = lifecycleOwner,
    ) {
        viewModel.onAppStarted(hasAlbumReadPermission(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted || hasAlbumReadPermission(context)) {
            viewModel.scanBankAlbums()
        } else {
            viewModel.onAlbumPermissionDenied()
        }
    }

    HomeContent(
        today = today,
        budget = budget,
        message = scanState.statusMessage ?: message,
        onAddSlipClick = {
            viewModel.clearScanMessage()
            onAddSlipClick()
        },
        onMonthClick = onMonthClick,
        onDataClick = onDataClick,
        onTransactionClick = onTransactionClick,
        modifier = modifier,
        isScanningAlbums = scanState.isScanning,
        onScanAlbumsClick = {
            if (hasAlbumReadPermission(context)) {
                viewModel.scanBankAlbums()
            } else {
                showPermissionDialog = true
            }
        },
        scanProgress = scanState.progress,
        pendingReviewCount = pendingReviewUris.size,
        onPendingReviewClick = { viewModel.openPendingReview(onReviewNoAmountSlips) },
        uncategorizedCount = uncategorizedCount,
        onUncategorizedClick = {
            viewModel.clearScanMessage()
            onUncategorizedClick()
        },
        onSearchClick = {
            viewModel.clearScanMessage()
            onSearchClick()
        },
    )

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text("ขอสิทธิ์อ่านรูปในอัลบั้มสลิป") },
            text = {
                Text(
                    "แอปจะค้นหาเฉพาะรูปในโฟลเดอร์สลิปของแอปธนาคาร (เช่น K PLUS, Krungthai NEXT, MAKE by KBank, PaoTang, TrueMoney) " +
                        "และข้ามใบที่บันทึกแล้วให้อัตโนมัติ\n\n" +
                        "แอปนี้ไม่มีสิทธิ์ใช้อินเทอร์เน็ต จึงไม่สามารถส่งรูปออกไปนอกเครื่องได้ " +
                        "หากไม่อนุญาตยังใช้ปุ่ม \"เพิ่มสลิป\" เลือกเองได้ตามเดิม",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionDialog = false
                    permissionLauncher.launch(albumReadPermission())
                }) { Text("อนุญาต") }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) { Text("ยกเลิก") }
            },
        )
    }
}

private fun albumReadPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun hasAlbumReadPermission(context: Context): Boolean {
    if (ContextCompat.checkSelfPermission(context, albumReadPermission()) == PackageManager.PERMISSION_GRANTED) {
        return true
    }
    // Android 14+ รองรับสิทธิ์แบบเลือกเฉพาะบางรูป (READ_MEDIA_VISUAL_USER_SELECTED)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        ) == PackageManager.PERMISSION_GRANTED
    }
    return false
}

/**
 * หน้าแรก (ส่วนวาดล้วน): ยอดรวมวันนี้ + ปุ่ม + ชิปรอเลือกหมวด + รายการวันนี้
 *
 * @param today null = กำลังโหลด
 * @param budget งบของเดือนนี้ null = ยังไม่ได้ตั้งงบ (ไม่แสดงการ์ดงบ)
 */
@Composable
fun HomeContent(
    today: TodayUiState?,
    budget: BudgetStatus?,
    message: String?,
    onAddSlipClick: () -> Unit,
    onMonthClick: () -> Unit,
    onDataClick: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isScanningAlbums: Boolean = false,
    onScanAlbumsClick: () -> Unit = {},
    scanProgress: Pair<Int, Int>? = null,
    pendingReviewCount: Int = 0,
    onPendingReviewClick: () -> Unit = {},
    uncategorizedCount: Int = 0,
    onUncategorizedClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Slip Tracker",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSearchClick) {
                Text("ค้นหา")
            }
        }

        TodayTotalCard(today)

        if (budget != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                BudgetProgress(budget, title = "งบเดือนนี้", modifier = Modifier.padding(16.dp))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onAddSlipClick, modifier = Modifier.weight(1f)) { Text("เพิ่มสลิป") }
            OutlinedButton(onClick = onMonthClick, modifier = Modifier.weight(1f)) { Text("สรุปเดือน") }
        }
        OutlinedButton(
            onClick = onScanAlbumsClick,
            enabled = !isScanningAlbums,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                when {
                    !isScanningAlbums -> "หาสลิปในอัลบั้ม"
                    scanProgress != null -> "กำลังอ่านและบันทึก ${scanProgress.first}/${scanProgress.second}…"
                    else -> "กำลังค้นหาสลิปในอัลบั้ม..."
                },
            )
        }
        if (scanProgress != null && scanProgress.second > 0) {
            LinearProgressIndicator(
                progress = { scanProgress.first.toFloat() / scanProgress.second.toFloat() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TextButton(onClick = onDataClick) { Text("สำรอง / ส่งออกข้อมูล") }

        if (uncategorizedCount > 0) {
            AssistChip(
                onClick = onUncategorizedClick,
                label = { Text("รอเลือกหมวด ($uncategorizedCount)") },
            )
        }

        if (message != null) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

        if (pendingReviewCount > 0) {
            OutlinedButton(
                onClick = onPendingReviewClick,
                enabled = !isScanningAlbums,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("อ่านยอดไม่ได้ ($pendingReviewCount) — ตรวจเอง")
            }
        }

        Text("รายการวันนี้", style = MaterialTheme.typography.titleMedium)

        when {
            today == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            today.items.isEmpty() -> Text(
                "วันนี้ยังไม่มีรายการ กด \"เพิ่มสลิป\" เพื่อเริ่ม",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> TransactionList(
                items = today.items,
                onTransactionClick = onTransactionClick,
                // weight(1f) = ให้รายการกินพื้นที่ที่เหลือทั้งหมด แล้วเลื่อนในตัวเอง
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** การ์ดยอดรวมวันนี้ ตัวเลขใหญ่ ๆ */
@Composable
private fun TodayTotalCard(today: TodayUiState?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "ใช้ไปวันนี้" + (today?.let { " (${ThaiDateFormat.date(it.date)})" } ?: ""),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = today?.let { "${AmountInput.formatForDisplay(it.totalSatang)} บาท" } ?: "-",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${today?.spendingCount ?: 0} รายการ",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (today != null && today.ownTransferSatang > 0) {
                Text(
                    text = "ไม่นับโอนเข้าบัญชีตัวเอง ${AmountInput.formatForDisplay(today.ownTransferSatang)} บาท",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/**
 * รายการแบบ LazyColumn
 */
@Composable
private fun TransactionList(
    items: List<TransactionEntity>,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        items(items, key = { it.id }) { tx ->
            TransactionRow(tx, onClick = { onTransactionClick(tx.id) })
            HorizontalDivider()
        }
    }
}

@Preview(showBackground = true, heightDp = 700)
@Composable
private fun HomeContentPreview() {
    val today = LocalDate.of(2026, 11, 21)
    fun millis(h: Int, m: Int) =
        LocalDateTime.of(2026, 11, 21, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    SlipTrackerTheme {
        HomeContent(
            today = TodayUiState(
                date = today,
                items = listOf(
                    TransactionEntity(id = 2, slipKey = "b", txnTime = millis(17, 45), amountSatang = 125000L, category = "เดินทาง"),
                    TransactionEntity(id = 1, slipKey = "a", txnTime = millis(13, 20), amountSatang = 4500L, category = "อาหาร", note = "ข้าวมันไก่"),
                ),
            ),
            budget = BudgetStatus(spentSatang = 852_000, budgetSatang = 1_000_000),
            message = null,
            onAddSlipClick = {},
            onMonthClick = {},
            onDataClick = {},
            onTransactionClick = {},
            uncategorizedCount = 3,
        )
    }
}
