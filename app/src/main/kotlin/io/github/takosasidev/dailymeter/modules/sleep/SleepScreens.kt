// 睡眠の入口の画面(今すぐ就寝・起床を記録、一覧、絞り込み)と、記録の編集の画面。
// 演出は控えめにする(記録できた時の軽い振動だけ。就寝の前後に強い刺激を出さない)。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.modules.sleep

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.sleep.SleepCalc
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.rememberToday
import io.github.takosasidev.dailymeter.ui.common.ChoiceChips
import io.github.takosasidev.dailymeter.ui.common.ConfirmDialog
import io.github.takosasidev.dailymeter.ui.common.DateField
import io.github.takosasidev.dailymeter.ui.common.EmptyState
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.MenuChip
import io.github.takosasidev.dailymeter.ui.common.MeterBar
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.Segmented
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.common.SectionCard
import io.github.takosasidev.dailymeter.ui.common.SwitchRow
import io.github.takosasidev.dailymeter.ui.common.TimeField
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private fun stamp(epochMilli: Long, zone: ZoneId): String {
    val t = Instant.ofEpochMilli(epochMilli).atZone(zone)
    return "${t.monthValue}/${t.dayOfMonth} ${Format.clock(t.hour * 60 + t.minute)}"
}

@Composable
fun SleepHomeScreen(onEdit: (Long) -> Unit, onStats: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val dao = remember { SleepStore.dao(context) }
    val records by remember { dao.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val sleepSettings by remember { dao.observeSettings() }.collectAsStateWithLifecycle(null)
    val app by remember { SettingsRepo.observe(context) }.collectAsStateWithLifecycle(AppSettingsEntity())
    val target = sleepSettings?.targetSleepMinutes ?: 420
    val zone = remember { Clock.zone() }
    val today = rememberToday()
    var notice by remember { mutableStateOf<String?>(null) }

    val ongoing = records.firstOrNull { it.isOngoing && it.sleepType == SLEEP_MAIN }
    val nights = remember(records) { records.mapNotNull { it.toNight(zone) } }

    fun bedNow() {
        scope.launch {
            val (record, created) = withContext(NonCancellable) { SleepStore.startNow(context) }
            if (created) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                notice = "就寝を記録しました。おやすみなさい。"
            } else {
                // 進行中の睡眠がもうある。2 件目は作らず、その記録を開く
                onEdit(record.id)
            }
        }
    }

    fun wakeNow() {
        scope.launch {
            val closed = withContext(NonCancellable) { SleepStore.wakeNow(context) }
            notice = if (closed?.durationMinutes != null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                "起床を記録しました。睡眠時間は ${Format.duration(closed.durationMinutes)} でした。"
            } else {
                "進行中の睡眠がありません。右下の ＋ から、時刻を入れて記録できます。"
            }
        }
    }

    // ショートカットから頼まれた操作を 1 回だけ実行する
    val pending = SleepModule.pendingAction.value
    LaunchedEffect(pending) {
        when (pending) {
            SleepModule.DEST_BED -> bedNow()
            SleepModule.DEST_WAKE -> wakeNow()
        }
        if (pending != null) SleepModule.pendingAction.value = null
    }

    // 絞り込みと並べ替え
    var period by remember { mutableIntStateOf(0) }
    var length by remember { mutableStateOf("ALL") }
    var minQuality by remember { mutableIntStateOf(0) }
    var sort by remember { mutableStateOf("NEW") }
    val shown = remember(records, period, length, minQuality, sort, today) {
        val from = if (period == 0) null else today.minusDays(period.toLong()).toString()
        records.filter { r ->
            (from == null || r.day == null || r.day >= from) &&
                when (length) {
                    "SHORT" -> r.durationMinutes != null && r.durationMinutes < 360
                    "LONG" -> r.durationMinutes != null && r.durationMinutes >= 360
                    else -> true
                } &&
                (minQuality == 0 || (r.qualityRating ?: 0) >= minQuality)
        }.let { list ->
            when (sort) {
                "LONGEST" -> list.sortedByDescending { it.durationMinutes ?: -1 }
                "SHORTEST" -> list.sortedBy { it.durationMinutes ?: Int.MAX_VALUE }
                else -> list
            }
        }
    }

    ScreenScaffold(
        title = "睡眠",
        actions = {
            IconButton(onClick = onStats) { Icon(Icons.Filled.BarChart, contentDescription = "集計とグラフ") }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "睡眠の設定") }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onEdit(0L) },
                // この版の ExtendedFloatingActionButton は文字を読み上げから外すので、名前は記号の側に持たせる
                icon = { Icon(Icons.Filled.Add, contentDescription = "時刻を入れて記録") },
                text = { Text("時刻を入れて記録") },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            item {
                // 今すぐの操作は、色の付いた板で目立たせる
                Card(
                    shape = groupShape(0, 2),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (ongoing == null) {
                            Button(
                                onClick = { bedNow() },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                            ) {
                                Icon(Icons.Filled.Bedtime, contentDescription = null)
                                Text("今すぐ就寝", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp))
                            }
                        } else {
                            Text(
                                "${stamp(ongoing.bedTime, zone)} に就寝(進行中)",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Button(
                                onClick = { wakeNow() },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                            ) {
                                Icon(Icons.Filled.WbSunny, contentDescription = null)
                                Text("起床を記録", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp))
                            }
                            TextButton(onClick = { onEdit(ongoing.id) }) { Text("時刻を手で直す") }
                        }
                        notice?.let { Text(it, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            item {
                SectionCard("今日と今週", shape = groupShape(1, 2)) {
                    val todayMinutes = nights.filter { it.day == today }.sumOf { it.durationMinutes }
                    // 0 分の記録(就寝してすぐ起床)も「記録あり」として出す。長さで見ると「まだありません」と食い違う
                    if (nights.any { it.day == today }) {
                        val ratio = SleepCalc.achievementRatio(todayMinutes, target)
                        Text("昨夜の睡眠", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Format.duration(todayMinutes), style = MaterialTheme.typography.displaySmallEmphasized)
                        MeterBar(ratio.toFloat())
                        Text(
                            "目標(${Format.duration(target)})に対して ${Format.percent(ratio)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text("今日の分の記録は、まだありません。")
                    }
                    val weekAverage = SleepCalc.weekAverageMinutes(nights, today, app.week)
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("今週の平均", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(weekAverage?.let { Format.duration(it.toInt()) } ?: "記録なし", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }
            if (records.isEmpty()) {
                item { EmptyState(Icons.Filled.Bedtime, "睡眠の記録はまだありません", "寝る時に「今すぐ就寝」を押すか、右下の ＋ から時刻を入れて記録します。") }
            } else {
                item {
                    // 絞り込みの条件は 1 行の札にまとめる(押すと選択肢が開く)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MenuChip(listOf(0 to "全部の期間", 7 to "7 日", 30 to "30 日", 90 to "90 日"), period, { period = it })
                        MenuChip(listOf("ALL" to "長さを問わない", "LONG" to "6 時間以上", "SHORT" to "6 時間未満"), length, { length = it })
                        MenuChip(listOf(0 to "質を問わない", 3 to "質 3 以上", 4 to "質 4 以上"), minQuality, { minQuality = it })
                        MenuChip(listOf("NEW" to "新しい順", "LONGEST" to "長い順", "SHORTEST" to "短い順"), sort, { sort = it })
                    }
                }
                if (shown.isEmpty()) item { Text("この条件に合う記録はありません。", modifier = Modifier.padding(16.dp)) }
                itemsIndexed(shown, key = { _, it -> it.id }) { index, record ->
                    SleepRow(record, zone, groupShape(index, shown.size), onClick = { onEdit(record.id) })
                }
            }
        }
    }
}

@Composable
private fun SleepRow(record: SleepRecordEntity, zone: ZoneId, shape: Shape, onClick: () -> Unit) {
    val nap = record.sleepType == SLEEP_NAP
    Card(onClick = onClick, shape = shape, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(
                    if (nap) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (nap) Icons.Filled.WbSunny else Icons.Filled.Bedtime,
                    contentDescription = null,
                    tint = if (nap) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val kind = if (nap) "昼寝" else "本睡眠"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (record.durationMinutes != null) Format.duration(record.durationMinutes) else "進行中",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        kind + (record.qualityRating?.let { "・質 $it/5" } ?: ""),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stamp(record.bedTime, zone) + " 〜 " + (record.wakeTime?.let { stamp(it, zone) } ?: "(まだ起きていません)"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val tags = record.tags()
                if (tags.isNotEmpty()) {
                    Text(tags.joinToString("・"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                record.memo?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
fun SleepEditScreen(recordId: Long, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var loaded by remember { mutableStateOf(recordId == 0L) }
    var initial by remember { mutableStateOf<SleepRecordEntity?>(null) }
    LaunchedEffect(recordId) {
        if (recordId != 0L) {
            initial = SleepStore.dao(context).byId(recordId)
            loaded = true
        }
    }
    ScreenScaffold(title = if (recordId == 0L) "睡眠を記録" else "睡眠の記録を直す", onBack = onDone) { padding ->
        if (loaded) SleepEditForm(initial, Modifier.padding(padding), onDone)
    }
}

@Composable
private fun SleepEditForm(initial: SleepRecordEntity?, modifier: Modifier, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val zone = remember { Clock.zone() }
    val today = rememberToday()
    val history by remember { SettingsRepo.suggestions(context, SUGGEST_SLEEP_FACTOR) }.collectAsStateWithLifecycle(emptyList())
    val allRecords by remember { SleepStore.dao(context).observeAll() }.collectAsStateWithLifecycle(emptyList())

    val bedInitial = initial?.let { Instant.ofEpochMilli(it.bedTime).atZone(zone) }
    val wakeInitial = initial?.wakeTime?.let { Instant.ofEpochMilli(it).atZone(zone) }
    var type by remember { mutableStateOf(initial?.sleepType ?: SLEEP_MAIN) }
    var bedDate by remember { mutableStateOf(bedInitial?.toLocalDate() ?: today.minusDays(1)) }
    var bedClock by remember { mutableStateOf(bedInitial?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.of(23, 0)) }
    var ongoing by remember { mutableStateOf(initial != null && initial.wakeTime == null) }
    var wakeDate by remember { mutableStateOf(wakeInitial?.toLocalDate() ?: today) }
    var wakeClock by remember { mutableStateOf(wakeInitial?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.of(7, 0)) }
    var quality by remember { mutableIntStateOf(initial?.qualityRating ?: 0) }
    var tags by remember { mutableStateOf(initial?.tags().orEmpty()) }
    var newTag by remember { mutableStateOf("") }
    var memo by remember { mutableStateOf(initial?.memo.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmLongNap by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val bed = bedDate.atTime(bedClock).atZone(zone).toInstant()
    // 「進行中」にできるのは本睡眠だけ。昼寝に切り替えたら、スイッチの値が残っていても起床の時刻を使う
    val wake = if (ongoing && type == SLEEP_MAIN) null else wakeDate.atTime(wakeClock).atZone(zone).toInstant()
    val minutes = wake?.let { SleepCalc.durationMinutes(bed, it) }

    fun save() {
        val record = (initial ?: SleepRecordEntity(
            sleepType = type, bedTime = 0, wakeTime = null, durationMinutes = null, qualityRating = null,
            factorTags = null, memo = null, createdAt = Clock.now().toEpochMilli(), day = null,
        )).copy(sleepType = type, bedTime = bed.toEpochMilli(), qualityRating = quality.takeIf { it in 1..5 }, memo = memo)
        scope.launch {
            val failure = withContext(NonCancellable) { SleepStore.save(context, record, wake, tags) }
            if (failure == null) onDone() else error = failure
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
    ) {
        Segmented(listOf(SLEEP_MAIN to "本睡眠", SLEEP_NAP to "昼寝"), type, { type = it }, Modifier.padding(bottom = 10.dp))

        SectionCard("就寝", shape = groupShape(0, 4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("日付", bedDate, { bedDate = it }, maxDate = today, modifier = Modifier.weight(1.4f))
                TimeField("時刻", bedClock, { bedClock = it }, modifier = Modifier.weight(1f))
            }
        }
        SectionCard("起床", shape = groupShape(1, 4)) {
            if (type == SLEEP_MAIN) {
                SwitchRow("まだ起きていない(進行中)", "起きた時に、入口の画面の「起床を記録」を押します。", ongoing) { ongoing = it }
            }
            if (!ongoing || type != SLEEP_MAIN) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField("日付", wakeDate, { wakeDate = it }, maxDate = today, modifier = Modifier.weight(1.4f))
                    TimeField("時刻", wakeClock, { wakeClock = it }, modifier = Modifier.weight(1f))
                }
                Text(
                    if (minutes != null) "睡眠時間: ${Format.duration(minutes)}(${wakeDate} の記録になります)" else SleepStore.ERR_WAKE_BEFORE_BED,
                    style = if (minutes != null) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodyMedium,
                    color = if (minutes != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
                val sameDay = type == SLEEP_MAIN &&
                    allRecords.any { it.sleepType == SLEEP_MAIN && it.day == wakeDate.toString() && it.id != (initial?.id ?: 0L) }
                if (sameDay) {
                    Text(
                        "この日には、ほかにも本睡眠の記録があります(ふつうは 1 日 1 件です)。日ごとの集計では足し合わせます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SectionCard("睡眠の質(任意)", shape = groupShape(2, 4)) {
            ChoiceChips(listOf(0 to "付けない") + (1..5).map { it to "$it" }, quality, { quality = it })
        }

        SectionCard("影響した要因(任意)", shape = groupShape(3, 4)) {
            val candidates = (SleepCalc.PRESET_TAGS + history + tags).distinct()
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                candidates.forEach { tag ->
                    FilterChip(
                        selected = tag in tags,
                        onClick = { tags = if (tag in tags) tags - tag else tags + tag },
                        label = { Text(tag) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    newTag, { newTag = it }, label = { Text("ほかの要因") }, singleLine = true,
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    enabled = newTag.isNotBlank(),
                    onClick = {
                        tags = (tags + newTag.trim()).distinct()
                        newTag = ""
                    },
                ) { Text("足す") }
            }
        }

        OutlinedTextField(
            memo, { memo = it }, label = { Text("メモ(任意)") }, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp), minLines = 2,
        )

        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = {
                val effectiveOngoing = ongoing && type == SLEEP_MAIN
                when {
                    !effectiveOngoing && minutes == null -> error = SleepStore.ERR_WAKE_BEFORE_BED
                    type == SLEEP_NAP && (minutes ?: 0) >= SleepCalc.NAP_WARN_MINUTES -> confirmLongNap = true
                    else -> save()
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp),
        ) { Text("保存", style = MaterialTheme.typography.titleMedium) }
        if (initial != null) {
            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)) {
                Text("この記録を削除", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmLongNap) {
        ConfirmDialog(
            title = "長い昼寝です",
            text = "昼寝としては長い記録です(${Format.duration(minutes ?: 0)})。このまま保存しますか。",
            confirmLabel = "保存する",
            destructive = false,
            onConfirm = {
                confirmLongNap = false
                save()
            },
            onDismiss = { confirmLongNap = false },
        )
    }
    if (confirmDelete && initial != null) {
        ConfirmDialog(
            title = "記録を削除しますか",
            text = "睡眠の記録 1 件(${stamp(initial.bedTime, zone)} 就寝)を削除します。元には戻せません。",
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    withContext(NonCancellable) { SleepStore.delete(context, initial) }
                    onDone()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
