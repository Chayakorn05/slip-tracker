package com.chayakorn.sliptracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.chayakorn.sliptracker.domain.AmountInput
import com.chayakorn.sliptracker.domain.ChartMath
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE dd/MM", Locale.forLanguageTag("th"))

/**
 * กราฟแท่งยอดใช้จ่ายรายวันของ 1 เดือน (C2) วาดเองด้วย Canvas
 *
 * หลักการออกแบบ (จาก guideline การทำกราฟ):
 * - ข้อมูลชุดเดียว → สีเดียว (primary) ไม่ต้องมี legend เพราะหัวข้อบอกอยู่แล้ว
 * - แท่งบาง (≤ 24dp) มุมบนมน 4dp ฐานเหลี่ยม เว้นช่องระหว่างแท่งอย่างน้อย 2dp
 * - เส้นแกน/เส้นตารางบาง 1px สีจาง ให้ข้อมูลเด่นที่สุด
 * - ใส่ตัวเลขบนแท่งเฉพาะวันที่ใช้มากที่สุด (ไม่ใส่ทุกแท่ง จะรกจนอ่านไม่ออก)
 * - แตะแท่ง (หรือพื้นที่เหนือแท่ง) เพื่อดูยอดของวันนั้น แท่งอื่นจะจางลง
 * - ตัวอักษรใช้สีข้อความ ไม่ใช้สีของแท่ง
 *
 * @param series ยอดรายวันหน่วยสตางค์ index 0 = วันที่ 1 (จาก ChartMath.dailySeries)
 * @param selectedDay วันที่ที่เลือก (1–31) null = ยังไม่ได้เลือก
 */
@Composable
fun DailySpendingChart(
    series: List<Long>,
    month: YearMonth,
    selectedDay: Int?,
    onSelectDay: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val barColor = colors.primary
    val dimBarColor = colors.primary.copy(alpha = 0.35f)
    val gridColor = colors.outlineVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val valueStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurface, fontWeight = FontWeight.SemiBold)
    // TextMeasurer = วัดขนาดตัวอักษรก่อนวาด จะได้จัดตำแหน่งป้ายไม่ให้ชนหรือล้นขอบ
    val textMeasurer = rememberTextMeasurer()

    val maxValue = series.maxOrNull() ?: 0L
    val maxIndex = if (maxValue > 0) series.indexOf(maxValue) else -1
    val axisMax = ChartMath.niceAxisMaxSatang(maxValue)

    // คำอธิบายสำหรับ screen reader (TalkBack) คนที่มองไม่เห็นกราฟก็ได้ใจความสำคัญ
    val summary = if (maxIndex >= 0) {
        "กราฟยอดใช้จ่ายรายวัน วันที่ใช้มากที่สุดคือ " +
            "${month.atDay(maxIndex + 1).format(DAY_LABEL)} ${AmountInput.formatForDisplay(maxValue)} บาท"
    } else {
        "กราฟยอดใช้จ่ายรายวัน ยังไม่มีรายการ"
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // แถบแสดงค่า (ทำหน้าที่แทน tooltip บนมือถือที่ไม่มี hover): ตัวเลขเด่น ชื่อวันเป็นรอง
        val selectedValue = selectedDay?.let { series.getOrNull(it - 1) }
        if (selectedDay != null && selectedValue != null) {
            Text(
                text = "${AmountInput.formatForDisplay(selectedValue)} บาท",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(month.atDay(selectedDay).format(DAY_LABEL), style = labelStyle)
        } else {
            Text("แตะแท่งเพื่อดูยอดของวันนั้น", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .semantics { contentDescription = summary }
                // pointerInput(key) = รับการแตะ ถ้า key เปลี่ยน (ข้อมูลเปลี่ยน) จะเริ่มรับใหม่
                .pointerInput(series, selectedDay) {
                    detectTapGestures { tap ->
                        val axisWidth = measureAxisWidth(textMeasurer, labelStyle, axisMax, 10.dp.toPx())
                        val slot = (size.width - axisWidth) / series.size
                        val index = ((tap.x - axisWidth) / slot).toInt()
                        if (tap.x >= axisWidth && index in series.indices) {
                            val day = index + 1
                            onSelectDay(if (day == selectedDay) null else day)  // แตะซ้ำ = ยกเลิกการเลือก
                        }
                    }
                },
        ) {
            val axisWidth = measureAxisWidth(textMeasurer, labelStyle, axisMax, 10.dp.toPx())
            val topPad = 18.dp.toPx()       // ที่ว่างด้านบนสำหรับตัวเลขบนแท่งที่สูงที่สุด
            val bottomPad = 18.dp.toPx()    // ที่ว่างด้านล่างสำหรับเลขวันที่
            val plotLeft = axisWidth
            val plotTop = topPad
            val plotBottom = size.height - bottomPad
            val plotHeight = plotBottom - plotTop
            val slot = (size.width - plotLeft) / series.size

            // ----- เส้นตาราง 3 เส้น (0, ครึ่ง, สูงสุด) + ป้ายแกน Y -----
            listOf(0L, axisMax / 2, axisMax).forEach { value ->
                val y = plotBottom - plotHeight * (value.toFloat() / axisMax)
                drawLine(gridColor, Offset(plotLeft, y), Offset(size.width, y), strokeWidth = 1f)
                val label = textMeasurer.measure(ChartMath.axisLabel(value), labelStyle)
                drawText(label, topLeft = Offset(plotLeft - label.size.width - 6.dp.toPx(), y - label.size.height / 2))
            }

            // ----- แท่งของแต่ละวัน -----
            val barWidth = minOf(slot - 2.dp.toPx(), 24.dp.toPx()).coerceAtLeast(1f)
            val corner = 4.dp.toPx()
            series.forEachIndexed { index, value ->
                if (value <= 0) return@forEachIndexed  // วันที่ไม่ได้ใช้เงิน ไม่วาดอะไร
                val height = plotHeight * (value.toFloat() / axisMax)
                val left = plotLeft + slot * index + (slot - barWidth) / 2
                val rect = Rect(left, plotBottom - height, left + barWidth, plotBottom)
                val r = minOf(corner, barWidth / 2, height)
                val path = Path().apply {
                    // มุมบนมน มุมล่างเหลี่ยม (แท่ง "งอก" ขึ้นจากเส้นฐาน)
                    addRoundRect(
                        RoundRect(rect, topLeft = CornerRadius(r), topRight = CornerRadius(r),
                            bottomLeft = CornerRadius.Zero, bottomRight = CornerRadius.Zero),
                    )
                }
                val isDimmed = selectedDay != null && selectedDay != index + 1
                drawPath(path, if (isDimmed) dimBarColor else barColor)
            }

            // ----- ตัวเลขเหนือแท่งที่สูงที่สุด (ป้ายเดียว) -----
            if (maxIndex >= 0) {
                val label = textMeasurer.measure(ChartMath.axisLabel(maxValue), valueStyle)
                val centerX = plotLeft + slot * maxIndex + slot / 2
                val barTop = plotBottom - plotHeight * (maxValue.toFloat() / axisMax)
                // กันป้ายล้นขอบซ้าย/ขวา
                val x = (centerX - label.size.width / 2).coerceIn(plotLeft, size.width - label.size.width)
                drawText(label, topLeft = Offset(x, barTop - label.size.height - 2.dp.toPx()))
            }

            // ----- เลขวันที่ใต้แกน: วันแรก, 10, 20, วันสุดท้าย -----
            listOf(1, 10, 20, series.size).distinct().forEach { day ->
                val label = textMeasurer.measure(day.toString(), labelStyle)
                val centerX = plotLeft + slot * (day - 1) + slot / 2
                val x = (centerX - label.size.width / 2).coerceIn(plotLeft, size.width - label.size.width)
                drawText(label, topLeft = Offset(x, plotBottom + 3.dp.toPx()))
            }
        }
    }
}

/**
 * ความกว้างที่ต้องเว้นด้านซ้ายสำหรับป้ายแกน Y = ป้ายที่ยาวที่สุด + ระยะห่าง
 * (ใช้ทั้งตอนวาดและตอนคำนวณว่าแตะโดนแท่งไหน ค่าจึงต้องตรงกัน)
 */
private fun measureAxisWidth(
    textMeasurer: TextMeasurer,
    style: TextStyle,
    axisMax: Long,
    paddingPx: Float,
): Float = textMeasurer.measure(ChartMath.axisLabel(axisMax), style).size.width + paddingPx

/**
 * แท่งสัดส่วนแนวนอน (meter) สำหรับแถวหมวด: แท่งบาง 8dp ปลายมน
 * ส่วนที่ไม่เต็มเป็นสีเดียวกันแต่จางกว่า (track) เพื่อให้อ่านได้ว่า "เต็ม = ทั้งเดือน"
 */
@Composable
fun ShareBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,  // แถบงบที่เกินแล้วใช้สี error (C6)
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.15f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color),
        )
    }
}
