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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.BudgetStatus
import com.chayakorn.sliptracker.domain.CategoryBudgets
import com.chayakorn.sliptracker.domain.CategoryRules
import com.chayakorn.sliptracker.domain.OWN_TRANSFER
import com.chayakorn.sliptracker.domain.UNCATEGORIZED
import com.chayakorn.sliptracker.ui.theme.SlipTrackerTheme

/**
 * หน้า "จัดการหมวด" (F4): เพิ่ม, แก้ชื่อ, ลบ (พร้อมย้ายรายการ), และเรียงลำดับหมวดหมู่
 */
@Composable
fun CategoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CategoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    CategoryContent(
        state = state,
        onBack = onBack,
        onAddCategory = viewModel::addCategory,
        onRenameCategory = viewModel::renameCategory,
        onDeleteCategory = viewModel::deleteCategory,
        onMoveUp = viewModel::moveUp,
        onMoveDown = viewModel::moveDown,
        onSetBudget = viewModel::setBudget,
        onDismissError = viewModel::dismissError,
        modifier = modifier,
    )
}

/**
 * เนื้อหาของหน้าจัดการหมวด (ส่วนวาดล้วน): แยกออกจาก ViewModel เพื่อทำ Compose UI test ได้โดยตรง
 */
@Composable
fun CategoryContent(
    state: CategoryUiState,
    onBack: () -> Unit,
    onAddCategory: (String) -> Unit,
    onRenameCategory: (oldName: String, newName: String) -> Unit,
    onDeleteCategory: (name: String, moveTo: String) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSetBudget: (name: String, budgetSatang: Long?) -> Unit = { _, _ -> },
    onDismissError: () -> Unit = {},
) {
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var renamingFrom by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingName by rememberSaveable { mutableStateOf<String?>(null) }
    var budgetEditingName by rememberSaveable { mutableStateOf<String?>(null) }

    val existingNames = state.items.map { it.name }
    val deletingItem = deletingName?.let { name -> state.items.firstOrNull { it.name == name } }
    val renamingTarget = renamingFrom?.takeIf { it in existingNames }
    val budgetEditingItem = budgetEditingName?.let { name -> state.items.firstOrNull { it.name == name && it.canEdit } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScreenHeader(
            title = "จัดการหมวด",
            onBack = onBack,
            modifier = Modifier.padding(top = 8.dp),
        )

        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "เพิ่มหมวดใหม่" },
        ) {
            Text("เพิ่มหมวด")
        }

        state.errorMessage?.let { error ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onDismissError,
                        modifier = Modifier.semantics { contentDescription = "ปิดข้อความแจ้งเตือน" },
                    ) {
                        Text("ปิด")
                    }
                }
            }
        }

        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            val movableNames = state.items.filter { !it.isUncategorized }.map { it.name }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(state.items, key = { it.name }) { item ->
                    val movableIndex = if (item.isUncategorized) -1 else movableNames.indexOf(item.name)
                    CategoryRow(
                        item = item,
                        canMoveUp = !item.isUncategorized && movableIndex > 0,
                        canMoveDown = !item.isUncategorized && movableIndex in 0 until movableNames.lastIndex,
                        onMoveUp = { onMoveUp(item.name) },
                        onMoveDown = { onMoveDown(item.name) },
                        onBudgetClick = { budgetEditingName = item.name },
                        onRenameClick = { renamingFrom = item.name },
                        onDeleteClick = { deletingName = item.name },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    if (showAddDialog) {
        CategoryNameDialog(
            title = "เพิ่มหมวด",
            initialName = "",
            existingNames = existingNames,
            renamingFrom = null,
            onConfirm = { newName ->
                showAddDialog = false
                onAddCategory(newName)
            },
            onDismiss = { showAddDialog = false },
        )
    }

    if (renamingTarget != null) {
        CategoryNameDialog(
            title = "แก้ชื่อหมวด",
            initialName = renamingTarget,
            existingNames = existingNames,
            renamingFrom = renamingTarget,
            onConfirm = { newName ->
                val old = renamingTarget
                renamingFrom = null
                onRenameCategory(old, newName)
            },
            onDismiss = { renamingFrom = null },
        )
    }

    if (deletingItem != null) {
        val otherCategories = existingNames.filter { it != deletingItem.name }
        DeleteCategoryDialog(
            item = deletingItem,
            otherCategories = otherCategories,
            onConfirm = { moveTo ->
                val name = deletingItem.name
                deletingName = null
                onDeleteCategory(name, moveTo)
            },
            onDismiss = { deletingName = null },
        )
    }

    if (budgetEditingItem != null) {
        val currentBudgets = state.items
            .mapNotNull { item ->
                item.budgetSatang?.takeIf { it > 0L && item.canEdit }?.let { item.name to it }
            }
            .toMap()
        BudgetDialog(
            currentSatang = budgetEditingItem.budgetSatang?.takeIf { it > 0L },
            title = "งบหมวด \"${budgetEditingItem.name}\"",
            description = "ใช้กับทุกเดือน แอปจะเตือนหลังบันทึกสลิปเมื่อใช้ถึง ${BudgetStatus.NEAR_PERCENT}% และเมื่อเกินงบ",
            warningMessage = { newSatang ->
                val excess = CategoryBudgets.sumExceedsTotal(
                    categoryBudgets = currentBudgets + (budgetEditingItem.name to newSatang),
                    totalBudgetSatang = state.totalBudgetSatang,
                )
                excess?.let { "รวมงบรายหมวดเกินงบรวมทั้งเดือน ${AmountInput.formatForDisplay(it)} บาท" }
            },
            onSave = { satang ->
                val name = budgetEditingItem.name
                budgetEditingName = null
                onSetBudget(name, satang)
            },
            onDismiss = { budgetEditingName = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryRow(
    item: CategoryItemUi,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onBudgetClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${item.transactionCount} รายการ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.isSystem) {
                Text(
                    text = "หมวดระบบ",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (item.canEdit) {
            val budget = item.budgetSatang?.takeIf { it > 0L }
            Text(
                text = if (budget != null) {
                    "งบ ${AmountInput.formatForDisplay(budget)} บาท/เดือน"
                } else {
                    "ยังไม่ตั้งงบ"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!item.isUncategorized || item.canEdit) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!item.isUncategorized) {
                    TextButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.semantics { contentDescription = "ย้าย ${item.name} ขึ้น" },
                    ) {
                        Text("ขึ้น")
                    }
                    TextButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.semantics { contentDescription = "ย้าย ${item.name} ลง" },
                    ) {
                        Text("ลง")
                    }
                }
                if (item.canEdit) {
                    val hasBudget = (item.budgetSatang ?: 0L) > 0L
                    TextButton(
                        onClick = onBudgetClick,
                        modifier = Modifier.semantics {
                            contentDescription = if (hasBudget) "แก้งบหมวด ${item.name}" else "ตั้งงบหมวด ${item.name}"
                        },
                    ) {
                        Text(if (hasBudget) "แก้งบ" else "ตั้งงบ")
                    }
                    TextButton(
                        onClick = onRenameClick,
                        modifier = Modifier.semantics { contentDescription = "แก้ชื่อหมวด ${item.name}" },
                    ) {
                        Text("แก้ชื่อ")
                    }
                    TextButton(
                        onClick = onDeleteClick,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.semantics { contentDescription = "ลบหมวด ${item.name}" },
                    ) {
                        Text("ลบ")
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryNameDialog(
    title: String,
    initialName: String,
    existingNames: List<String>,
    renamingFrom: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable(renamingFrom) { mutableStateOf(initialName) }
    var dirty by rememberSaveable(renamingFrom) { mutableStateOf(false) }
    val validationError = CategoryRules.validateName(text, existing = existingNames, renamingFrom = renamingFrom)
    val showError = validationError != null && (dirty || text.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    dirty = true
                },
                label = { Text("ชื่อหมวด") },
                singleLine = true,
                isError = showError,
                supportingText = {
                    Text(validationError?.takeIf { showError } ?: "ไม่เกิน ${CategoryRules.MAX_NAME_LENGTH} ตัวอักษร")
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text) },
                enabled = validationError == null,
            ) {
                Text("บันทึก")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("ยกเลิก")
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeleteCategoryDialog(
    item: CategoryItemUi,
    otherCategories: List<String>,
    onConfirm: (moveTo: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultMoveTo = if (UNCATEGORIZED in otherCategories) {
        UNCATEGORIZED
    } else {
        otherCategories.firstOrNull() ?: UNCATEGORIZED
    }

    if (item.transactionCount <= 0) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("ลบหมวด \"${item.name}\"?") },
            text = { Text("หมวดนี้ยังไม่มีรายการ สามารถลบได้ทันที") },
            confirmButton = {
                TextButton(
                    onClick = { onConfirm(defaultMoveTo) },
                    modifier = Modifier.semantics { contentDescription = "ยืนยันลบหมวด ${item.name}" },
                ) {
                    Text("ลบ", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("ยกเลิก")
                }
            },
        )
        return
    }

    var selectedMoveTo by rememberSaveable(item.name) { mutableStateOf(defaultMoveTo) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ลบหมวด \"${item.name}\"?") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("มี ${item.transactionCount} รายการในหมวดนี้ จะย้ายไปหมวดไหน?")
                Text(
                    text = "รายการทั้งหมดจะถูกย้ายไปยังหมวดที่เลือก (ไม่ได้ถูกลบ)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    otherCategories.forEach { target ->
                        FilterChip(
                            selected = selectedMoveTo == target,
                            onClick = { selectedMoveTo = target },
                            label = { Text(target) },
                            modifier = Modifier.semantics { contentDescription = "ย้ายไปหมวด $target" },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedMoveTo) },
                enabled = selectedMoveTo.isNotEmpty(),
            ) {
                Text("ย้ายและลบ", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("ยกเลิก")
            }
        },
    )
}

@Preview(showBackground = true, heightDp = 700)
@Composable
private fun CategoryContentPreview() {
    SlipTrackerTheme {
        CategoryContent(
            state = CategoryUiState(
                isLoading = false,
                totalBudgetSatang = 1_000_000L,
                items = listOf(
                    CategoryItemUi("อาหาร", isSystem = false, transactionCount = 12, budgetSatang = 300_000L),
                    CategoryItemUi("กาแฟ", isSystem = false, transactionCount = 4),
                    CategoryItemUi(OWN_TRANSFER, isSystem = true, transactionCount = 2),
                    CategoryItemUi(UNCATEGORIZED, isSystem = true, transactionCount = 1),
                ),
            ),
            onBack = {},
            onAddCategory = {},
            onRenameCategory = { _, _ -> },
            onDeleteCategory = { _, _ -> },
            onMoveUp = {},
            onMoveDown = {},
        )
    }
}
