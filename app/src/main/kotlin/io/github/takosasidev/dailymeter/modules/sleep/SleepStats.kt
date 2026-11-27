// 睡眠の集計の画面(推移のグラフ、目標に対する割合、時刻のばらつき、カレンダー、傾向)と、睡眠の設定の画面。
// 診断や断定はしない。数字と、事実の傾向だけを出す(INV-9)。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.modules.sleep

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.Provisional
import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.aggregate.AverageBase
import io.github.takosasidev.dailymeter.core.aggregate.Bucket
import io.github.takosasidev.dailymeter.core.aggregate.DayValue
import io.github.takosasidev.dailymeter.core.heat.HeatScale
import io.github.takosasidev.dailymeter.core.insight.InsightEngine
import io.github.takosasidev.dailymeter.core.sleep.Night
import io.github.takosasidev.dailymeter.core.sleep.SleepCalc
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.reminder.NotificationDeniedHint
import io.github.takosasidev.dailymeter.platform.reminder.rememberNotificationAsk
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.rememberToday
import io.github.takosasidev.dailymeter.platform.settings.appScope
import io.github.takosasidev.dailymeter.ui.common.ChartPoint
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.Segmented
import io.github.takosasidev.dailymeter.ui.common.StatTile
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.common.HeatCell
import io.github.takosasidev.dailymeter.ui.common.InsightList
import io.github.takosasidev.dailymeter.ui.common.LineChart
import io.github.takosasidev.dailymeter.ui.common.MonthHeatmap
import io.github.takosasidev.dailymeter.ui.common.MonthSwitcher
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.SectionCard
import io.github.takosasidev.dailymeter.ui.common.SwitchRow
import io.github.takosasidev.dailymeter.ui.common.TimeField
import io.github.takosasidev.dailymeter.ui.common.bucketFrom
import io.github.takosasidev.dailymeter.ui.common.bucketLabel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun SleepStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val dao = remember { SleepStore.dao(context) }
    val records by remember { dao.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val sleepSettings by remember { dao.observeSettings() }.collectAsStateWithLifecycle(null)
    val app by remember { SettingsRepo.observe(context) }.collectAsStateWithLifecycle(AppSettingsEntity())
    val zone = remember { Clock.zone() }
    val today = rememberToday()
    val target = sleepSettings?.targetSleepMinutes ?: 420
    val week = app.week
    val nights = remember(records) { records.mapNotNull { it.toNight(zone) } }
    val daily = remember(nights) { SleepCalc.dailyMinutes(nights) }
    var bucket by remember { mutableStateOf(Bucket.DAY) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf<LocalDate?>(null) }

    ScreenScaffold(title = "睡眠の集計", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            SectionCard("睡眠時間の推移", shape = groupShape(0, 6)) {
                Segmented(listOf(Bucket.DAY to "日ごと", Bucket.WEEK to "週の平均", Bucket.MONTH to "月の平均"), bucket, { bucket = it })
                // 記録のある日だけで平均する(記録の無い日を 0 時間として混ぜない)
                val points = Aggregate.average(daily, bucketFrom(today, bucket), today, bucket, week, AverageBase.DAYS_WITH_VALUE)
                    .map { ChartPoint(bucketLabel(it.day, bucket), it.value) }
                LineChart(points, yLabel = { Format.duration(it.toInt()) })
            }

            SectionCard("目標(${Format.duration(target)})に対する割合", shape = groupShape(1, 6)) {
                val todayMinutes = nights.filter { it.day == today }.sumOf { it.durationMinutes }
                val weekAverage = SleepCalc.weekAverageMinutes(nights, today, week)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile(
                        "今日",
                        // 入口の画面と同じく、0 分の記録も「記録あり」として出す
                        if (nights.any { it.day == today }) Format.percent(SleepCalc.achievementRatio(todayMinutes, target)) else "記録なし",
                        Modifier.weight(1f),
                    )
                    StatTile(
                        "今週の平均",
                        weekAverage?.let { Format.percent(SleepCalc.achievementRatio(it.toInt(), target)) } ?: "記録なし",
                        Modifier.weight(1f),
                    )
                }
                val naps = records.filter {
                    it.sleepType == SLEEP_NAP && it.day != null && LocalDate.parse(it.day) in week.weekStart(today)..week.weekEnd(today)
                }
                Text(
                    "今週の昼寝: ${naps.size} 回・合計 ${Format.duration(naps.sumOf { it.durationMinutes ?: 0 })}(上の数字には入れていません)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("睡眠の質の推移", shape = groupShape(2, 6)) {
                val quality = nights.filter { it.quality != null && it.day >= today.minusDays(29) }
                    .groupBy { it.day }.toSortedMap()
                    .map { (day, list) -> ChartPoint(bucketLabel(day, Bucket.DAY), list.map { it.quality!! }.average()) }
                LineChart(quality, yLabel = { Format.oneDecimal(it) + " / 5" })
            }

            SectionCard("就寝と起床の時刻のばらつき", shape = groupShape(3, 6)) {
                val recent = nights.sortedBy { it.day }.takeLast(30)
                ConsistencyChart(recent)
                val bedSpread = SleepCalc.spreadMinutes(recent.map { SleepCalc.bedAxis(it.bedMinuteOfDay) })
                val wakeSpread = SleepCalc.spreadMinutes(recent.map { it.wakeMinuteOfDay })
                Text(
                    if (bedSpread == null || wakeSpread == null) {
                        "2 件以上の記録がたまると、ばらつきを表示します。"
                    } else {
                        "直近 ${recent.size} 件のばらつき(標準偏差): 就寝 ±${bedSpread.toInt()} 分、起床 ±${wakeSpread.toInt()} 分"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            SectionCard("カレンダー", shape = groupShape(4, 6)) {
                MonthSwitcher(month, { month = it })
                val byDay = remember(daily) { daily.associate { it.day to it.value } }
                // 目標の 75% と 100% で 3 段階に分ける
                val scale = remember(target) { HeatScale.thresholds(target * 0.75, target.toDouble()) }
                val base = MaterialTheme.colorScheme.primary
                MonthHeatmap(
                    month = month,
                    week = week,
                    today = today,
                    cellOf = { day ->
                        when (scale.level(byDay[day])) {
                            0 -> HeatCell(null)
                            1 -> HeatCell(base.copy(alpha = 0.2f))
                            2 -> HeatCell(base.copy(alpha = 0.45f))
                            else -> HeatCell(base.copy(alpha = 0.75f), mark = "◎") // 目標に届いた日は、色のほかに印も出す
                        }
                    },
                    onClick = { picked = it },
                )
                picked?.let { day ->
                    val minutes = byDay[day]
                    Text("$day: " + if (minutes != null) Format.duration(minutes.toInt()) else "記録なし")
                }
                Text("色が濃いほど長く眠った日。◎ は目標に届いた日。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SectionCard("傾向", shape = groupShape(5, 6)) {
                InsightList(InsightEngine(Provisional.SLEEP_INSIGHT_MIN_SAMPLES).run(SleepCalc.insightRules(nights)))
            }
        }
    }
}

/** 就寝(●)と起床(○)の時刻を、日の順に点で並べる。縦軸は正午から翌日の正午まで。 */
@Composable
private fun ConsistencyChart(nights: List<Night>) {
    if (nights.isEmpty()) {
        Text("まだ記録がありません。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val bedColor = MaterialTheme.colorScheme.primary
    val wakeColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.height(160.dp), verticalArrangement = Arrangement.SpaceBetween) {
            listOf("12時", "18時", "0時", "6時", "12時").forEach { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
        Canvas(Modifier.fillMaxWidth().height(160.dp).padding(start = 8.dp, top = 6.dp, bottom = 6.dp)) {
            (0..4).forEach { i ->
                val y = size.height * i / 4
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            nights.forEachIndexed { i, night ->
                val x = if (nights.size == 1) size.width / 2 else size.width * i / (nights.size - 1)
                drawCircle(bedColor, radius = 6f, center = Offset(x, size.height * SleepCalc.bedAxis(night.bedMinuteOfDay) / 1440f))
                drawCircle(
                    wakeColor,
                    radius = 6f,
                    center = Offset(x, size.height * SleepCalc.bedAxis(night.wakeMinuteOfDay) / 1440f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
                )
            }
        }
    }
    Text("● 就寝　○ 起床(左が古く、右が新しい)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SleepSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val stored by remember { SleepStore.dao(context).observeSettings() }.collectAsStateWithLifecycle(null)
    val settings = stored ?: SleepSettingsEntity()
    val askNotification = rememberNotificationAsk()
    fun put(next: SleepSettingsEntity) {
        appScope.launch { SleepStore.putSettings(context, next) }
    }

    ScreenScaffold(title = "睡眠の設定", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            SectionCard("目標の睡眠時間", shape = groupShape(0, 3)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(Format.duration(settings.targetSleepMinutes), style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.weight(1f))
                    FilledTonalButton(
                        enabled = settings.targetSleepMinutes > 60,
                        onClick = { put(settings.copy(targetSleepMinutes = settings.targetSleepMinutes - 15)) },
                    ) { Text("−15 分") }
                    FilledTonalButton(
                        enabled = settings.targetSleepMinutes < 720,
                        onClick = { put(settings.copy(targetSleepMinutes = settings.targetSleepMinutes + 15)) },
                    ) { Text("＋15 分") }
                }
            }

            SectionCard("就寝のリマインダ", shape = groupShape(1, 3)) {
                SwitchRow(
                    title = "決めた時刻に「そろそろ寝る時間です」と知らせる",
                    subtitle = "もう就寝を記録してある時(進行中の睡眠がある時)は鳴らしません。",
                    checked = settings.bedtimeReminderEnabled,
                    onChange = { on ->
                        if (on) askNotification()
                        put(settings.copy(bedtimeReminderEnabled = on, bedtimeReminderTime = settings.bedtimeReminderTime ?: "23:00"))
                    },
                )
                if (settings.bedtimeReminderEnabled) {
                    TimeField("時刻", SleepModule.parseTime(settings.bedtimeReminderTime), { t ->
                        put(settings.copy(bedtimeReminderTime = Format.clock(t.hour * 60 + t.minute)))
                    })
                }
            }

            SectionCard("起床の後の記録の促し", shape = groupShape(2, 3)) {
                SwitchRow(
                    title = "決めた時刻に、睡眠の記録を促す",
                    subtitle = "1 日 1 回だけ知らせます。その日の睡眠をもう記録してあれば鳴らしません。",
                    checked = settings.wakeRecordPromptEnabled,
                    onChange = { on ->
                        if (on) askNotification()
                        put(settings.copy(wakeRecordPromptEnabled = on, wakeRecordPromptTime = settings.wakeRecordPromptTime ?: "08:00"))
                    },
                )
                if (settings.wakeRecordPromptEnabled) {
                    TimeField("時刻", SleepModule.parseTime(settings.wakeRecordPromptTime), { t ->
                        put(settings.copy(wakeRecordPromptTime = Format.clock(t.hour * 60 + t.minute)))
                    })
                }
            }

            NotificationDeniedHint(
                reminderOn = settings.bedtimeReminderEnabled || settings.wakeRecordPromptEnabled,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
            Text(
                "この記録は、睡眠の状態を診断する物ではありません。眠りに不安がある時は、医療の専門家に相談してください。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
        }
    }
}
