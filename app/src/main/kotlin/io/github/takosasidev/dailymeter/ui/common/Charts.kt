// 月のカレンダーのヒートマップと、折れ線グラフ。どちらも自前の描画(グラフのライブラリは足さない)。
// 色と段階はモジュールが決めて渡す。色だけに頼らないよう、印(文字)も一緒に出せる。未来の日は押せない(FR-6)。
package io.github.takosasidev.dailymeter.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.takosasidev.dailymeter.core.aggregate.Bucket
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.habit.Frequency
import java.time.LocalDate
import java.time.YearMonth

/** カレンダーの 1 日分の見た目。[mark] は色のほかに出す短い印(「休」「✓」など)。 */
data class HeatCell(val color: Color?, val mark: String? = null)

@Composable
fun MonthSwitcher(month: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "前の月")
        }
        Text("${month.year}年${month.monthValue}月", style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onChange(month.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "次の月")
        }
    }
}

@Composable
fun MonthHeatmap(
    month: YearMonth,
    week: WeekRule,
    today: LocalDate,
    cellOf: (LocalDate) -> HeatCell,
    onClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = month.atDay(1)
    val gridStart = week.weekStart(first)
    val rows = generateSequence(gridStart) { it.plusDays(7) }.takeWhile { !it.isAfter(month.atEndOfMonth()) }.toList()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0L..6L).forEach { i ->
                Text(
                    Frequency.WEEKDAY_LABELS[gridStart.plusDays(i).dayOfWeek.value - 1],
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        rows.forEach { rowStart ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0L..6L).forEach { i ->
                    val day = rowStart.plusDays(i)
                    if (YearMonth.from(day) != month) {
                        Box(Modifier.weight(1f).aspectRatio(1f))
                    } else {
                        val cell = cellOf(day)
                        val future = day.isAfter(today)
                        val shape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(shape)
                                .background(
                                    if (future) MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.surfaceContainerLowest,
                                )
                                .background(cell.color ?: Color.Transparent)
                                // 今日の枠。色の上に重ねても見えるよう、線で囲む
                                .then(if (day == today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                                .clickable(enabled = !future) { onClick(day) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    day.dayOfMonth.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (future) 0.4f else 1f),
                                )
                                if (cell.mark != null) {
                                    Text(cell.mark, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

data class ChartPoint(val label: String, val value: Double)

/** グラフの横軸の文字。日は「11/25」、週は「11/23〜」、月は「11月」。 */
fun bucketLabel(day: LocalDate, bucket: Bucket): String = when (bucket) {
    Bucket.DAY -> "${day.monthValue}/${day.dayOfMonth}"
    Bucket.WEEK -> "${day.monthValue}/${day.dayOfMonth}〜"
    Bucket.MONTH -> "${day.monthValue}月"
}

/** グラフに出す期間の先頭。日は 14 日、週は 8 週、月は 6 か月。 */
fun bucketFrom(today: LocalDate, bucket: Bucket): LocalDate = when (bucket) {
    Bucket.DAY -> today.minusDays(13)
    Bucket.WEEK -> today.minusWeeks(7)
    Bucket.MONTH -> today.minusMonths(5).withDayOfMonth(1)
}

/** 折れ線グラフ。縦軸は 0 から最大の値まで。[yLabel] は値を単位付きの文字にする。 */
@Composable
fun LineChart(points: List<ChartPoint>, yLabel: (Double) -> String, modifier: Modifier = Modifier, lineColor: Color = MaterialTheme.colorScheme.primary) {
    if (points.isEmpty()) {
        Text("まだグラフにできる記録がありません。", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
        return
    }
    val max = points.maxOf { it.value }.coerceAtLeast(1e-9)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val dotFill = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier) {
        Text("最大 ${yLabel(max)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(150.dp).padding(vertical = 8.dp, horizontal = 6.dp)) {
            val w = size.width
            val h = size.height
            // 横の目盛りは 4 等分の点線。0 の線だけ実線
            (0..3).forEach { i ->
                val y = h * i / 4
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            }
            drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = 3f)
            fun at(i: Int): Offset {
                val x = if (points.size == 1) w / 2 else w * i / (points.size - 1)
                return Offset(x, h - (points[i].value / max).toFloat() * h)
            }
            val path = Path()
            points.indices.forEach { i -> if (i == 0) path.moveTo(at(i).x, at(i).y) else path.lineTo(at(i).x, at(i).y) }
            // 線の下を薄く塗って、量の多い所を面で見せる
            if (points.size > 1) {
                val area = Path().apply {
                    addPath(path)
                    lineTo(at(points.lastIndex).x, h)
                    lineTo(at(0).x, h)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0.02f))))
            }
            drawPath(path, lineColor, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            points.indices.forEach { i ->
                drawCircle(lineColor, radius = 8f, center = at(i))
                drawCircle(dotFill, radius = 4f, center = at(i))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(points.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (points.size > 1) {
                Text(points.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
