// 習慣ごとのカレンダー(月・年)と記録の画面、全体の統計の画面(達成率、連続、曜日ごと、月の推移、傾向、バッジ)。
// バッジは自分の中だけの物で、共有や順位は無い。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.modules.habit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.Provisional
import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.aggregate.Bucket
import io.github.takosasidev.dailymeter.core.aggregate.DayValue
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.habit.CheckStatus
import io.github.takosasidev.dailymeter.core.habit.Frequency
import io.github.takosasidev.dailymeter.core.habit.HabitRule
import io.github.takosasidev.dailymeter.core.insight.InsightEngine
import io.github.takosasidev.dailymeter.core.streak.DayMark
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.rememberToday
import io.github.takosasidev.dailymeter.ui.common.ChartPoint
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.HeatCell
import io.github.takosasidev.dailymeter.ui.common.MeterBar
import io.github.takosasidev.dailymeter.ui.common.Segmented
import io.github.takosasidev.dailymeter.ui.common.StatTile
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.theme.accentTones
import io.github.takosasidev.dailymeter.ui.common.InsightList
import io.github.takosasidev.dailymeter.ui.common.LineChart
import io.github.takosasidev.dailymeter.ui.common.MonthHeatmap
import io.github.takosasidev.dailymeter.ui.common.MonthSwitcher
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.SectionCard
import io.github.takosasidev.dailymeter.ui.common.bucketLabel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

private fun markLabel(mark: DayMark, frozen: Boolean): String = when {
    frozen -> "フリーズ(連続は切れません)"
    mark == DayMark.DONE -> "達成"
    mark == DayMark.MISSED -> "未達"
    mark == DayMark.EXEMPT -> "対象外の日"
    else -> "まだ(今日)"
}

@Composable
fun HabitDetailScreen(habitId: Long, onEdit: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val dao = remember { HabitStore.dao(context) }
    val habits by remember { dao.observeHabits() }.collectAsStateWithLifecycle(emptyList())
    val checkIns by remember { dao.observeCheckIns() }.collectAsStateWithLifecycle(emptyList())
    val achievements by remember { dao.observeAchievements() }.collectAsStateWithLifecycle(emptyList())
    val app by remember { SettingsRepo.observe(context) }.collectAsStateWithLifecycle(AppSettingsEntity())
    val today = rememberToday()
    val week = app.week
    val view = remember(habits, checkIns) { buildHabitViews(habits.filter { it.id == habitId }, checkIns).firstOrNull() }

    var yearMode by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var numericDay by remember { mutableStateOf<LocalDate?>(null) }
    var noteDay by remember { mutableStateOf<LocalDate?>(null) }

    ScreenScaffold(
        title = view?.habit?.name ?: "習慣",
        onBack = onBack,
        actions = { IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "編集") } },
    ) { padding ->
        if (view == null) return@ScreenScaffold
        val accent = Color(view.habit.colorArgb)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            val badges = achievements.filter { it.habitId == habitId }
            val cards = if (badges.isNotEmpty()) 3 else 2
            SectionCard("カレンダー", shape = groupShape(0, cards)) {
                Segmented(listOf(false to "月", true to "年"), yearMode, { yearMode = it })
                if (yearMode) {
                    YearGrid(view, today, accent)
                    Text("左が 1 年前、右が今週。色が濃いほど達成に近い日。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    MonthSwitcher(month, { month = it })
                    MonthHeatmap(
                        month = month,
                        week = week,
                        today = today,
                        cellOf = { day ->
                            val entry = view.entries[day]
                            when {
                                entry?.status == CheckStatus.SKIPPED_FREEZE -> HeatCell(accent.copy(alpha = 0.15f), mark = "凍")
                                entry != null -> {
                                    val value = HabitRule.heatValue(view.def, entry)
                                    HeatCell(accent.copy(alpha = 0.2f + 0.6f * value.toFloat()), mark = if (view.isDone(day)) "✓" else null)
                                }
                                HabitRule.mark(view.def, day, today, view.entries, week) == DayMark.MISSED -> HeatCell(null, mark = "×")
                                else -> HeatCell(null)
                            }
                        },
                        onClick = { picked = it },
                    )
                    Text("✓ 達成　凍 フリーズ　× 未達。日を押すと、その日の記録を見られます。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                picked?.let { day ->
                    val entry = view.entries[day]
                    val raw = view.raw[day]
                    val frozen = entry?.status == CheckStatus.SKIPPED_FREEZE
                    val done = view.isDone(day)
                    Text("$day: ${markLabel(HabitRule.mark(view.def, day, today, view.entries, week), frozen)}", style = MaterialTheme.typography.titleSmall)
                    if (view.habit.isNumeric && entry != null && !frozen) {
                        Text(
                            "${Format.number(entry.numericValue ?: 0.0)} / ${Format.number(view.def.numericTarget ?: 1.0)} ${view.habit.goalUnit.orEmpty()}" +
                                "(${Format.percent(HabitRule.heatValue(view.def, entry))} 達成)",
                        )
                    }
                    raw?.mood?.let { Text("気分: $it / 5") }
                    raw?.memo?.let { Text("メモ: $it") }
                    if (day < view.def.startDay) {
                        Text("この習慣を作った日(${view.def.startDay})より前の日です。", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (view.habit.isNumeric) {
                                OutlinedButton(onClick = { numericDay = day }) { Text("数字を足す") }
                            } else if (!done) {
                                OutlinedButton(onClick = {
                                    scope.launch { withContext(NonCancellable) { HabitStore.setDone(context, view.habit, day, done = true) } }
                                }) { Text("達成にする") }
                            }
                            if (raw != null) {
                                OutlinedButton(onClick = {
                                    scope.launch { withContext(NonCancellable) { HabitStore.setDone(context, view.habit, day, done = false) } }
                                }) { Text("記録を消す") }
                            }
                            if (!done && !frozen) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        notice = withContext(NonCancellable) { HabitStore.freeze(context, view.habit, day) } ?: "$day をフリーズにしました。"
                                    }
                                }) { Text("フリーズ") }
                            }
                        }
                        if (raw != null && !frozen) OutlinedButton(onClick = { noteDay = day }) { Text("メモと気分") }
                    }
                }
            }

            SectionCard("この習慣の統計", shape = groupShape(1, cards)) {
                val rate = HabitRule.rate(view.def, today.minusDays(29), today, today, view.entries, week)
                // 2 枚の高さをそろえる
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(
                        "連続", "${view.streak(today, week)} 日", Modifier.weight(1f).fillMaxHeight(),
                        "最長 ${HabitRule.longestStreak(view.def, today, view.entries, week)} 日",
                    )
                    StatTile(
                        "この 30 日の達成率", rate?.let { Format.percent(it) } ?: "—", Modifier.weight(1f).fillMaxHeight(),
                        if (rate == null) "対象の日がまだありません" else null,
                    )
                }
                if (view.habit.streakFreezeAllowedPerMonth > 0) {
                    Text("今月のフリーズ: ${HabitRule.freezesUsed(view.entries, YearMonth.from(today))} / ${view.habit.streakFreezeAllowedPerMonth} 回")
                }
                WeekdayBars(HabitRule.weekdayRates(view.def, today.minusDays(55), today, today, view.entries, week), accent)
            }

            if (badges.isNotEmpty()) {
                SectionCard("バッジ", shape = groupShape(2, cards)) { badges.forEach { BadgeRow(badgeLabel(it, null)) } }
            }
        }
    }

    val current = view
    numericDay?.let { day ->
        if (current != null) {
            NumericDialog(
                view = current,
                today = day,
                onAdd = { delta ->
                    numericDay = null
                    scope.launch { withContext(NonCancellable) { HabitStore.addNumeric(context, current.habit, day, delta) } }
                },
                onDismiss = { numericDay = null },
            )
        }
    }
    noteDay?.let { day ->
        if (current != null) {
            NoteDialog(
                initialMemo = current.raw[day]?.memo.orEmpty(),
                initialMood = current.raw[day]?.mood ?: 0,
                onSave = { memo, mood ->
                    noteDay = null
                    scope.launch { withContext(NonCancellable) { HabitStore.setNote(context, current.habit, day, memo, mood.takeIf { it > 0 }) } }
                },
                onDismiss = { noteDay = null },
            )
        }
    }
}

private fun badgeLabel(badge: AchievementEntity, habitName: String?): String {
    val days = badge.milestoneType.removePrefix(HabitStore.MILESTONE_PREFIX)
    val date = Instant.ofEpochMilli(badge.achievedAt).atZone(Clock.zone()).toLocalDate()
    return "$days 日連続" + (habitName?.let { "・$it" } ?: "") + "($date)"
}

/** バッジの 1 行。頭に勲章の印を置く。 */
@Composable
private fun BadgeRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
    }
}

/** 曜日ごとの達成率を、横の棒と数字で出す(色だけに頼らない)。 */
@Composable
private fun WeekdayBars(rates: Map<DayOfWeek, Double?>, color: Color) {
    Text("曜日ごとの達成率(直近 8 週間)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
    DayOfWeek.entries.forEach { day ->
        val rate = rates[day]
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Frequency.WEEKDAY_LABELS[day.value - 1], modifier = Modifier.width(24.dp), style = MaterialTheme.typography.labelLarge)
            MeterBar((rate ?: 0.0).toFloat(), Modifier.weight(1f), color = color)
            Text(rate?.let { Format.percent(it) } ?: "—", modifier = Modifier.width(56.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** 直近の 53 週を、週を列・曜日を行にして並べた図(年の表示)。 */
@Composable
private fun YearGrid(view: HabitView, today: LocalDate, accent: Color) {
    val empty = MaterialTheme.colorScheme.surfaceContainerLowest
    // 列の先頭は月曜に固定する(図の形を保つため。週の始まりの設定とは別)
    val lastColumnStart = WeekRule(DayOfWeek.MONDAY).weekStart(today)
    Canvas(Modifier.fillMaxWidth().aspectRatio(53f / 7f)) {
        val cell = size.width / 53f
        for (column in 0 until 53) {
            for (row in 0 until 7) {
                val day = lastColumnStart.minusWeeks((52 - column).toLong()).plusDays(row.toLong())
                if (day.isAfter(today)) continue
                val entry = view.entries[day]
                val color = when {
                    entry == null || entry.status != CheckStatus.DONE -> empty
                    else -> accent.copy(alpha = 0.25f + 0.75f * HabitRule.heatValue(view.def, entry).toFloat())
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(column * cell + 1f, row * cell + 1f),
                    size = Size(cell - 2f, cell - 2f),
                    cornerRadius = CornerRadius(2f, 2f),
                )
            }
        }
    }
}

@Composable
fun HabitStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val dao = remember { HabitStore.dao(context) }
    val habits by remember { dao.observeHabits() }.collectAsStateWithLifecycle(emptyList())
    val checkIns by remember { dao.observeCheckIns() }.collectAsStateWithLifecycle(emptyList())
    val achievements by remember { dao.observeAchievements() }.collectAsStateWithLifecycle(emptyList())
    val app by remember { SettingsRepo.observe(context) }.collectAsStateWithLifecycle(AppSettingsEntity())
    val today = rememberToday()
    val week = app.week
    // アーカイブした習慣も、統計には入れる(過去の記録を見られるように)
    val views = remember(habits, checkIns) { buildHabitViews(habits, checkIns) }

    ScreenScaffold(title = "習慣の統計", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            // 直近 8 週間の、曜日ごとの(達成, 未達)の数。全部の習慣を足す
            val weekdayCounts = remember(views, week, today) {
                val marks = views.flatMap { HabitRule.marks(it.def, today.minusDays(55), today, today, it.entries, week) }
                DayOfWeek.entries.associateWith { dow ->
                    val ofDay = marks.filter { it.first.dayOfWeek == dow }.map { it.second }
                    ofDay.count { it == DayMark.DONE } to ofDay.count { it == DayMark.MISSED }
                }
            }

            SectionCard("全部の習慣", shape = groupShape(0, 5)) {
                val recent = views.flatMap { HabitRule.marks(it.def, today.minusDays(29), today, today, it.entries, week) }.map { it.second }
                val done = recent.count { it == DayMark.DONE }
                val missed = recent.count { it == DayMark.MISSED }
                Text("この 30 日の達成率", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (done + missed == 0) "対象の日がまだありません" else Format.percent(done.toDouble() / (done + missed)),
                    style = if (done + missed == 0) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.displaySmallEmphasized,
                )
                WeekdayBars(
                    weekdayCounts.mapValues { (_, c) -> if (c.first + c.second == 0) null else c.first.toDouble() / (c.first + c.second) },
                    MaterialTheme.colorScheme.primary,
                )
            }

            SectionCard("月ごとの達成の回数", shape = groupShape(1, 5)) {
                val doneDays = views.flatMap { v -> v.entries.filter { (day, _) -> v.isDone(day) }.keys.map { DayValue(it, 1.0) } }
                val from = today.minusMonths(5).withDayOfMonth(1)
                LineChart(
                    Aggregate.sum(doneDays, from, today, Bucket.MONTH, week).map { ChartPoint(bucketLabel(it.day, Bucket.MONTH), it.value) },
                    yLabel = { "${it.toInt()} 回" },
                )
            }

            SectionCard("習慣ごと", shape = groupShape(2, 5)) {
                if (views.isEmpty()) Text("習慣はまだありません。")
                views.forEach { v ->
                    val rate = HabitRule.rate(v.def, today.minusDays(29), today, today, v.entries, week)
                    val (tile, mark) = accentTones(Color(v.habit.colorArgb))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(tile), contentAlignment = Alignment.Center) {
                            Icon(habitIcon(v.habit.iconKey), contentDescription = null, tint = mark, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                v.habit.name + if (v.habit.isArchived) "(アーカイブ)" else "",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "達成率 ${rate?.let { Format.percent(it) } ?: "—"}・連続 ${v.streak(today, week)} 日・最長 ${HabitRule.longestStreak(v.def, today, v.entries, week)} 日",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            SectionCard("傾向", shape = groupShape(3, 5)) {
                InsightList(InsightEngine(Provisional.HABIT_INSIGHT_MIN_SAMPLES).run(HabitRule.insightRules(weekdayCounts)))
            }

            SectionCard("バッジ", shape = groupShape(4, 5)) {
                if (achievements.isEmpty()) {
                    Text("7 日・30 日・100 日・365 日の連続に届くと、ここにバッジが並びます。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                achievements.forEach { badge -> BadgeRow(badgeLabel(badge, habits.find { it.id == badge.habitId }?.name)) }
            }
        }
    }
}
