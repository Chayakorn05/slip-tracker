package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chayakorn.sliptracker.data.TransactionEntity
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.DEFAULT_CATEGORIES
import com.chayakorn.sliptracker.domain.ThaiDateFormat
import com.chayakorn.sliptracker.domain.UNCATEGORIZED

/**
 * หน้า "รอเลือกหมวด" (E1): แสดงรายการที่หมวดยังเป็น "ไม่ระบุ" (ใหม่สุดอยู่บน)
 * แตะ 1 รายการ → เปิด bottom sheet เลือกหมวดได้ใน 1 แตะ หรือเปิดหน้าแก้ไขเต็มรูปแบบ
 */
@Composable
fun UncategorizedScreen(
    onBack: () -> Unit,
    onEditClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: UncategorizedViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()

    UncategorizedContent(
        items = items,
        onBack = onBack,
        onSelectCategory = viewModel::selectCategory,
        onEditClick = onEditClick,
        categories = categories,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UncategorizedContent(
    items: List<TransactionEntity>?,
    onBack: () -> Unit,
    onSelectCategory: (TransactionEntity, String) -> Unit,
    onEditClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    categories: List<String> = DEFAULT_CATEGORIES,
) {
    // เก็บเฉพาะ id เพื่อให้อยู่รอดตอนหมุนจอ (rememberSaveable) และหายเองเมื่อรายการถูกจัดหมวดแล้ว
    var selectedTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedTx = items?.firstOrNull { it.id == selectedTxId }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScreenHeader(title = "รอเลือกหมวด", onBack = onBack, modifier = Modifier.padding(top = 8.dp))

        when {
            items == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "ไม่มีรายการรอเลือกหมวดแล้ว",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                Text(
                    "แตะรายการเพื่อเลือกหมวด (${items.size} รายการ)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(items, key = { it.id }) { tx ->
                        UncategorizedRow(tx = tx, onClick = { selectedTxId = tx.id })
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (selectedTx != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedTxId = null },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("เลือกหมวด", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = buildString {
                        append(AmountInput.formatForDisplay(selectedTx.amountSatang))
                        append(" บาท · ")
                        append(ThaiDateFormat.dateTime(selectedTx.txnTime.toLocalDateTime()))
                        selectedTx.receiver?.takeIf { it.isNotBlank() }?.let {
                            append("\n")
                            append(it)
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.filter { it != UNCATEGORIZED }.forEach { category ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onSelectCategory(selectedTx, category)
                                selectedTxId = null
                            },
                            label = { Text(category) },
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        val id = selectedTx.id
                        selectedTxId = null
                        onEditClick(id)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("แก้ไขรายละเอียด")
                }
            }
        }
    }
}

@Composable
private fun UncategorizedRow(tx: TransactionEntity, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = tx.receiver?.takeIf { it.isNotBlank() } ?: "ไม่มีชื่อผู้รับ",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = listOfNotNull(
                    ThaiDateFormat.dateTime(tx.txnTime.toLocalDateTime()),
                    tx.note?.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = AmountInput.formatForDisplay(tx.amountSatang),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
        )
    }
}
