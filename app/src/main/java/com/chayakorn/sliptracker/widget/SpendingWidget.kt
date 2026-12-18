package com.chayakorn.sliptracker.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.chayakorn.sliptracker.MainActivity
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.BudgetLevel
import com.chayakorn.sliptracker.domain.BudgetStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * Widget หน้าจอหลัก (F8): ยอดใช้วันนี้ + แถบงบเดือนนี้ แตะแล้วเปิดแอป
 *
 * Jetpack Glance ให้เขียน widget ด้วยรูปแบบเหมือน Compose แต่เบื้องหลังแปลงเป็น RemoteViews
 * (หน้าตาที่ส่งไปให้แอปหน้าโฮมเป็นคนวาด) จึงต้องใช้ Text/Column ของ androidx.glance ไม่ใช่ของ Compose
 */
class SpendingWidget : GlanceAppWidget() {

    /** Responsive = เตรียมหน้าตาไว้ 2 ขนาด ระบบเลือกให้เองตามขนาดที่ผู้ใช้ย่อ/ขยาย */
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(COMPACT, REGULAR))

    /** ระบบไม่ได้สร้างคลาสนี้ผ่าน Hilt จึงขอของจาก Hilt เองผ่าน EntryPoint */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun widgetStateSource(): WidgetStateSource
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val source = EntryPointAccessors
            .fromApplication(context.applicationContext, Dependencies::class.java)
            .widgetStateSource()
        // อ่านค่าแรกให้เสร็จก่อนวาด จะได้ไม่โชว์ 0.00 แวบหนึ่ง และไม่โชว์ยอดก่อนรู้ว่าเปิดล็อกอยู่
        val initial = source.observe().first()

        provideContent {
            // Glance เปิด session ค้างไว้ช่วงสั้น ๆ หลังวาด ระหว่างนั้น update() จะไม่เรียก provideGlance ซ้ำ
            // จึงต้องฟัง Flow ในนี้ด้วย ไม่อย่างนั้นยอดจะค้างเป็นค่าเก่า
            val state by remember { source.observe() }.collectAsState(initial)
            GlanceTheme {
                SpendingWidgetContent(state)
            }
        }
    }

    companion object {
        val COMPACT = DpSize(100.dp, 40.dp)    // แถวเดียว: มีแค่ยอดวันนี้
        val REGULAR = DpSize(100.dp, 110.dp)   // 2 แถว: เพิ่มแถบงบ
    }
}

/** ตัวรับ broadcast ของ widget ที่ระบบเรียก (ลงทะเบียนใน AndroidManifest.xml) */
class SpendingWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = SpendingWidget()

    /** เรียกตอนวาง widget, หลังเปิดเครื่อง, หลังอัปเดตแอป และตามรอบ updatePeriodMillis */
    override fun onUpdate(
        context: Context,
        appWidgetManager: android.appwidget.AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetMidnightAlarm.schedule(context)
    }

    /** ผู้ใช้ลบ widget อันสุดท้ายออกแล้ว ไม่ต้องตื่นมาอัปเดตอีก */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetMidnightAlarm.cancel(context)
    }
}

@Composable
internal fun SpendingWidgetContent(state: WidgetState) {
    val context = LocalContext.current
    val showBudget = LocalSize.current.height >= SpendingWidget.REGULAR.height

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(16.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(actionStartActivity(openHomeIntent(context))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("ใช้ไปวันนี้ (บาท)", style = captionStyle(), maxLines = 1)
        when (state) {
            WidgetState.Hidden -> {
                Text(
                    HIDDEN_AMOUNT,
                    style = amountStyle(),
                    maxLines = 1,
                    // TalkBack จะได้ไม่อ่านเป็น "จุด จุด จุด"
                    modifier = GlanceModifier.semantics { contentDescription = "ซ่อนยอดเงินไว้ เพราะเปิดล็อกแอป" },
                )
                if (showBudget) Text("แตะเพื่อเปิดแอป", style = captionStyle(), maxLines = 1)
            }

            is WidgetState.Visible -> {
                Text(AmountInput.formatForDisplay(state.todaySatang), style = amountStyle(), maxLines = 1)
                if (showBudget && state.budget != null) BudgetSection(state.budget)
            }
        }
    }
}

@Composable
private fun BudgetSection(budget: BudgetStatus) {
    val isOver = budget.level == BudgetLevel.OVER
    val accent = if (isOver) GlanceTheme.colors.error else GlanceTheme.colors.primary
    Spacer(GlanceModifier.height(6.dp))
    Text("งบเดือนนี้ ${budget.percentUsed}%", style = captionStyle(), maxLines = 1)
    Spacer(GlanceModifier.height(2.dp))
    LinearProgressIndicator(
        progress = budget.fraction,
        modifier = GlanceModifier.fillMaxWidth().height(6.dp),
        color = accent,
        backgroundColor = GlanceTheme.colors.secondaryContainer,
    )
    Spacer(GlanceModifier.height(2.dp))
    Text(
        budgetCaption(budget),
        style = if (isOver) captionStyle().copy(color = GlanceTheme.colors.error) else captionStyle(),
        maxLines = 1,
    )
}

@Composable
private fun captionStyle() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)

@Composable
private fun amountStyle() =
    TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold)

/**
 * เปิดแอปที่หน้าแรก ใช้หน้าต่างเดิมถ้าแอปเปิดค้างอยู่ (CLEAR_TOP + SINGLE_TOP → MainActivity.onNewIntent)
 * ถ้าไม่ใส่ ระบบจะสร้าง MainActivity ซ้อนขึ้นมาอีกหน้า
 */
private fun openHomeIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(MainActivity.ACTION_OPEN_HOME)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal const val HIDDEN_AMOUNT = "••••"
