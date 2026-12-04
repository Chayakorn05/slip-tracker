package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.domain.TransactionFilter
import com.chayakorn.sliptracker.domain.TransactionFilterSummary
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** หน้าค้นหาและกรองรายการ (F2) */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    SearchContent(
        state = state,
        onBack = onBack,
        onTextChange = viewModel::onTextChange,
        onCategoryToggle = viewModel::onCategoryToggle,
        onFromDateChange = viewModel::onFromDateChange,
        onToDateChange = viewModel::onToDateChange,
        onMinAmountChange = viewModel::onMinAmountChange,
        onMaxAmountChange = viewModel::onMaxAmountChange,
        onClearFilters = viewModel::clearFilters,
        onTransactionClick = onTransactionClick,
        modifier = modifier,
    )
}

/**
 * เนื้อหาของหน้าค้นหา (ส่วนวาดล้วน): แยกออกจาก ViewModel เพื่อทำ Compose UI test ได้โดยตรง
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchContent(
    state: SearchUiState,
    onBack: () -> Unit,
    onTextChange: (String) -> Unit,
    onCategoryToggle: (String) -> Unit,
    onFromDateChange: (LocalDate?) -> Unit,
    onToDateChange: (LocalDate?) -> Unit,
    onMinAmountChange: (String) -> Unit,
    onMaxAmountChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showFilters by rememberSaveable { mutableStateOf(true) }
    var showFromDatePicker by rememberSaveable { mutableStateOf(false) }
    var showToDatePicker by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScreenHeader(title = "ค้นหารายการ", onBack = onBack, modifier = Modifier.padding(top = 8.dp))

        OutlinedTextField(
            value = state.text,
            onValueChange = onTextChange,
            label = { Text("ค้นหาผู้รับหรือหมายเหตุ") },
            singleLine = true,
            trailingIcon = if (state.text.isNotEmpty()) {
                {
                    TextButton(onClick = { onTextChange("") }) {
                        Text("ล้าง")
                    }
                }
            } else null,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = { showFilters = !showFilters }) {
                val count = state.activeFilterChipCount
                Text(
                    when {
                        showFilters -> "ซ่อนตัวกรอง"
                        count > 0 -> "แสดงตัวกรอง ($count)"
                        else -> "ตัวกรอง"
                    },
                )
            }
            if (state.hasActiveFilters) {
                TextButton(onClick = onClearFilters) {
                    Text("ล้างทั้งหมด")
                }
            }
        }

        if (!state.isLoading) {
            Text(
                text = formatSearchSummary(state.summary),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            HorizontalDivider()
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (showFilters) {
                item(key = "filters") {
                    FilterPanel(
                        state = state,
                        onCategoryToggle = onCategoryToggle,
                        onPickFromDate = { showFromDatePicker = true },
                        onClearFromDate = { onFromDateChange(null) },
                        onPickToDate = { showToDatePicker = true },
                        onClearToDate = { onToDateChange(null) },
                        onMinAmountChange = onMinAmountChange,
                        onMaxAmountChange = onMaxAmountChange,
                    )
                }
            }

            when {
                state.isLoading -> item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                state.results.isEmpty() -> item(key = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.hasActiveFilters) {
                                "ไม่พบรายการที่ตรงกับเงื่อนไข"
                            } else {
                                "ยังไม่มีรายการที่บันทึกไว้"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> items(state.results, key = { it.id }) { tx ->
                    TransactionRow(
                        tx = tx,
                        onClick = { onTransactionClick(tx.id) },
                        showDate = true,
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    if (showFromDatePicker) {
        SlipDatePickerDialog(
            initial = state.fromDate ?: LocalDate.now(),
            onConfirm = { date -> onFromDateChange(date) },
            onDismiss = { showFromDatePicker = false },
        )
    }

    if (showToDatePicker) {
        SlipDatePickerDialog(
            initial = state.toDate ?: state.fromDate ?: LocalDate.now(),
            onConfirm = { date -> onToDateChange(date) },
            onDismiss = { showToDatePicker = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterPanel(
    state: SearchUiState,
    onCategoryToggle: (String) -> Unit,
    onPickFromDate: () -> Unit,
    onClearFromDate: () -> Unit,
    onPickToDate: () -> Unit,
    onClearToDate: () -> Unit,
    onMinAmountChange: (String) -> Unit,
    onMaxAmountChange: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("หมวด", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransactionFilter.FILTER_CATEGORIES.forEach { category ->
                FilterChip(
                    selected = category in state.selectedCategories,
                    onClick = { onCategoryToggle(category) },
                    label = { Text(category) },
                )
            }
        }

        Text("ช่วงวันที่", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DateFilterButton(
                label = state.fromDate?.let(ThaiDateFormat::date) ?: "ตั้งแต่วันที่",
                hasValue = state.fromDate != null,
                onClick = onPickFromDate,
                onClear = onClearFromDate,
                modifier = Modifier.weight(1f),
            )
            DateFilterButton(
                label = state.toDate?.let(ThaiDateFormat::date) ?: "ถึงวันที่",
                hasValue = state.toDate != null,
                onClick = onPickToDate,
                onClear = onClearToDate,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.minAmountText,
                onValueChange = onMinAmountChange,
                label = { Text("ยอดขั้นต่ำ (บาท)") },
                singleLine = true,
                isError = state.minAmountInvalid,
                supportingText = if (state.minAmountInvalid) {
                    { Text("ตัวเลข > 0") }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = state.maxAmountText,
                onValueChange = onMaxAmountChange,
                label = { Text("ยอดสูงสุด (บาท)") },
                singleLine = true,
                isError = state.maxAmountInvalid,
                supportingText = if (state.maxAmountInvalid) {
                    { Text("ตัวเลข > 0") }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider()
    }
}

@Composable
private fun DateFilterButton(
    label: String,
    hasValue: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(label, maxLines = 1)
        }
        if (hasValue) {
            TextButton(
                onClick = onClear,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text("✕")
            }
        }
    }
}

/** ข้อความสรุปผลค้นหา: แยกยอดโอนเข้าบัญชีตัวเองออกจากรายจ่ายเมื่อมีรายการดังกล่าว */
fun formatSearchSummary(summary: TransactionFilterSummary): String = buildString {
    append("พบ ${summary.count} รายการ · รายจ่าย ${AmountInput.formatForDisplay(summary.spendingSatang)} บาท")
    if (summary.ownTransferSatang > 0) {
        append(" · โอนเข้าบัญชีตัวเอง ${AmountInput.formatForDisplay(summary.ownTransferSatang)} บาท")
    }
}

@Preview(showBackground = true, heightDp = 760)
@Composable
private fun SearchContentPreview() {
    fun millis(d: Int, h: Int, m: Int) =
        LocalDateTime.of(2026, 11, d, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    val items = listOf(
        TransactionEntity(id = 1, slipKey = "a", txnTime = millis(27, 13, 20), amountSatang = 54000L, category = "อาหาร", receiver = "ร้านป้าแดง"),
        TransactionEntity(id = 2, slipKey = "b", txnTime = millis(26, 9, 10), amountSatang = 100000L, category = OWN_TRANSFER, receiver = "นาย สมชาย ใจดี"),
    )
    SlipTrackerTheme {
        SearchContent(
            state = SearchUiState(
                isLoading = false,
                results = items,
                summary = TransactionFilter.summarize(items),
            ),
            onBack = {},
            onTextChange = {},
            onCategoryToggle = {},
            onFromDateChange = {},
            onToDateChange = {},
            onMinAmountChange = {},
            onMaxAmountChange = {},
            onClearFilters = {},
            onTransactionClick = {},
        )
    }
}
