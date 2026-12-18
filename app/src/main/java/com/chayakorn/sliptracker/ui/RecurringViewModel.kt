package com.chayakorn.sliptracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chayakorn.sliptracker.data.RecurringSource
import com.chayakorn.sliptracker.data.SettingsRepository
import com.chayakorn.sliptracker.domain.HiddenRecurring
import com.chayakorn.sliptracker.domain.RecurringExpense
import com.chayakorn.sliptracker.domain.RecurringReport
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** ViewModel ของหน้ารายจ่ายประจำ (F9) */
@HiltViewModel
class RecurringViewModel @Inject constructor(
    recurringSource: RecurringSource,
    private val settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<RecurringReport?> = recurringSource.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** ซ่อนรายการนี้จากรายจ่ายประจำ (ผูกกับยอดเฉลี่ยด้วย เพื่อไม่ซ่อนบิลอื่นของผู้รับคนเดียวกัน) */
    fun hide(expense: RecurringExpense) {
        viewModelScope.launch {
            settings.hideRecurring(HiddenRecurring(key = expense.key, amountSatang = expense.averageSatang))
        }
    }

    /** นำรายการที่ซ่อนไว้กลับมาแสดงเป็นรายจ่ายประจำ */
    fun unhide(expense: RecurringExpense) {
        viewModelScope.launch {
            settings.unhideRecurring(expense)
        }
    }
}
