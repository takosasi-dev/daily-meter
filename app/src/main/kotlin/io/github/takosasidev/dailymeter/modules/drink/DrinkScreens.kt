// 飲酒の入口の画面(今週の量、飲まない日の連続、カレンダー、一覧と絞り込み)と、記録の編集の画面。
// 文と色は中立にする。量が多い日を目立たせず、飲まない日を明るい色にする。目安を超えても強い警告は出さない。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.modules.drink

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.drink.DrinkCalc
import io.github.takosasidev.dailymeter.core.heat.HeatScale
import io.github.takosasidev.dailymeter.core.streak.DayMark
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.rememberToday
import io.github.takosasidev.dailymeter.platform.settings.appScope
import io.github.takosasidev.dailymeter.ui.common.ChoiceChips
import io.github.takosasidev.dailymeter.ui.common.ConfirmDialog
import io.github.takosasidev.dailymeter.ui.common.DateField
import io.github.takosasidev.dailymeter.ui.common.EmptyState
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.HeatCell
import io.github.takosasidev.dailymeter.ui.common.MenuChip
import io.github.takosasidev.dailymeter.ui.common.MeterBar
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.theme.isDarkScheme
import io.github.takosasidev.dailymeter.ui.common.MonthHeatmap
import io.github.takosasidev.dailymeter.ui.common.MonthSwitcher
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.SectionCard
import io.github.takosasidev.dailymeter.ui.common.SuggestField
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/** 飲まない日の色(明るい緑)。量のある日は、彩度の無い落ち着いた濃淡にする。 */
private val SoberGreen = Color(0xFF7CB342)

/** 飲まない日の緑の「淡い地」と「文字・記号」の組。明るい緑のままの文字は白い地で読みにくいので、濃さを地に合わせる。 */
@Composable
private fun soberTones(): Pair<Color, Color> = if (isDarkScheme()) {
    lerp(MaterialTheme.colorScheme.surface, SoberGreen, 0.3f) to Color(0xFFAED581)
} else {
    lerp(MaterialTheme.colorScheme.surface, SoberGreen, 0.18f) to Color(0xFF33691E)
}

@Composable
fun DrinkHomeScreen(onEdit: (Long, LocalDate?) -> Unit, onStats: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val dao = remember { DrinkStore.dao(context) }
    val records by remember { dao.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val soberDays by remember { dao.observeSoberDays() }.collectAsStateWithLifecycle(emptyList())
    val drinkSettings by remember { dao.observeSettings() }.collectAsStateWithLifecycle(null)
    val app by remember { SettingsRepo.observe(context) }.collectAsStateWithLifecycle(AppSettingsEntity())
    val today = rememberToday()
    val settings = drinkSettings ?: DrinkSettingsEntity()

    val grams = remember(records) { records.dayGrams() }
    val gramsByDay = remember(grams) { grams.groupBy({ it.day }, { it.value }).mapValues { it.value.sum() } }
    val drinkDays = gramsByDay.keys
    val declared = remember(soberDays) { soberDays.map { LocalDate.parse(it.day) }.toSet() }
    val startDay = remember(records, soberDays) { DrinkStore.startDay(context, records, soberDays) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    // 一覧の行の中では records をじかに読まない。外側で作った値だけを渡し、古い値と新しい値が 1 つの画面に混ざらないようにする
    val weekGrams = remember(grams, today, app.week) { DrinkCalc.weekGrams(grams, today, app.week) }
    val weekCost = remember(records, today, app.week) { Aggregate.weekTotal(records.dayCost(), today, app.week) }
    val pickedRecords = remember(records, picked) { picked?.let { day -> records.filter { it.day == day.toString() } }.orEmpty() }
    val hasRecords = records.isNotEmpty()

    // 絞り込みと並べ替え
    var query by remember { mutableStateOf("") }
    var period by remember { mutableIntStateOf(0) }
    var amount by remember { mutableStateOf("ALL") }
    var sort by remember { mutableStateOf("DATE") }
    val shown = remember(records, query, period, amount, sort, today) {
        val from = if (period == 0) null else today.minusDays(period.toLong()).toString()
        records.filter { r ->
            (query.isBlank() || r.drinkTypeName.contains(query.trim(), ignoreCase = true)) &&
                (from == null || r.day >= from) &&
                when (amount) {
                    "LOW" -> r.pureAlcoholGrams < 20.0
                    "HIGH" -> r.pureAlcoholGrams >= 20.0
                    else -> true
                }
        }.let { list -> if (sort == "AMOUNT") list.sortedByDescending { it.pureAlcoholGrams } else list }
    }

    ScreenScaffold(
        title = "飲酒",
        actions = {
            IconButton(onClick = onStats) { Icon(Icons.Filled.BarChart, contentDescription = "集計とグラフ") }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "飲酒の設定") }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onEdit(0L, null) },
                // この版の ExtendedFloatingActionButton は文字を読み上げから外すので、名前は記号の側に持たせる
                icon = { Icon(Icons.Filled.Add, contentDescription = "飲酒を記録する") },
                text = { Text("飲酒を記録する") },
            )
        },
    ) { padding ->
        val cards = if (settings.soberDayStreakEnabled) 3 else 2
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            item {
                SectionCard("今週", shape = groupShape(0, cards)) {
                    Text("純アルコール量", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Format.grams(weekGrams), style = MaterialTheme.typography.displaySmallEmphasized)
                    Text("費用 ${weekCost.toLong()} 円", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    settings.weeklyGuidelineGrams?.takeIf { it > 0 }?.let { guide ->
                        // 目安を超えても、色を少し変えるだけにする(強い警告や通知で追い詰めない)
                        val over = weekGrams > guide
                        MeterBar(
                            (weekGrams / guide).toFloat(),
                            Modifier.padding(top = 4.dp),
                            color = if (over) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            if (over) {
                                "自分で決めた目安(${Format.grams(guide)})を ${Format.grams(weekGrams - guide)} 上回っています。"
                            } else {
                                "自分で決めた目安(${Format.grams(guide)})まで、あと ${Format.grams(guide - weekGrams)}。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (settings.soberDayStreakEnabled) {
                item {
                    val streak = DrinkCalc.soberStreak(today, drinkDays, startDay)
                    SectionCard("飲まない日の連続", shape = groupShape(1, cards)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(48.dp).clip(CircleShape).background(soberTones().first),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Filled.Spa, contentDescription = null, tint = soberTones().second) }
                            Text(
                                if (streak > 0) "$streak 日 続いています" else "今日から数え直しです",
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                                color = if (streak > 0) soberTones().second else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(start = 14.dp),
                            )
                        }
                        Text(
                            "昨日までの日数です。今日は、1 日が終わってから数えます。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                SectionCard("カレンダー", shape = groupShape(cards - 1, cards)) {
                    MonthSwitcher(month, { month = it })
                    val scale = remember { HeatScale.thresholds(20.0, 40.0, 60.0) }
                    val muted = MaterialTheme.colorScheme.onSurface
                    MonthHeatmap(
                        month = month,
                        week = app.week,
                        today = today,
                        cellOf = { day ->
                            val level = scale.level(gramsByDay[day])
                            when {
                                level > 0 -> HeatCell(muted.copy(alpha = 0.08f + 0.07f * level))
                                DrinkCalc.soberMark(day, today, drinkDays, startDay) == DayMark.DONE ->
                                    HeatCell(SoberGreen.copy(alpha = 0.55f), mark = if (day in declared) "宣" else "休")
                                day in declared -> HeatCell(null, mark = "宣")
                                else -> HeatCell(null)
                            }
                        },
                        onClick = { picked = it },
                    )
                    Text(
                        "緑の「休」は飲まなかった日、「宣」は休肝日として宣言した日。灰色は飲酒の記録がある日。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    picked?.let { day ->
                        val dayRecords = pickedRecords
                        Text(
                            "$day: " + if (dayRecords.isEmpty()) "飲酒の記録なし" else "${dayRecords.size} 件・${Format.grams(dayRecords.sumOf { it.pureAlcoholGrams })}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (day in declared && dayRecords.isNotEmpty()) {
                            Text(
                                "この日は休肝日として宣言されていますが、飲酒の記録があるので「飲酒あり」として数えています。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onEdit(0L, day) }) { Text("この日に記録を足す") }
                            OutlinedButton(onClick = { appScope.launch { DrinkStore.setSober(context, day, day !in declared) } }) {
                                Text(if (day in declared) "宣言を取り消す" else "休肝日として宣言")
                            }
                        }
                    }
                }
            }
            if (!hasRecords) {
                item { EmptyState(Icons.Filled.LocalBar, "飲酒の記録はまだありません", "飲んだ時に、右下の ＋ から種別と量を入れて記録します。") }
            } else {
                item {
                    Column(Modifier.padding(top = 16.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            query, { query = it }, label = { Text("種別で探す") }, singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
                        )
                        // 絞り込みの条件は 1 行の札にまとめる(押すと選択肢が開く)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MenuChip(listOf(0 to "全部の期間", 7 to "7 日", 30 to "30 日", 90 to "90 日"), period, { period = it })
                            MenuChip(listOf("ALL" to "量を問わない", "LOW" to "20 g 未満", "HIGH" to "20 g 以上"), amount, { amount = it })
                            MenuChip(listOf("DATE" to "日付の順", "AMOUNT" to "量の順"), sort, { sort = it })
                        }
                    }
                }
                if (shown.isEmpty()) item { Text("この条件に合う記録はありません。", modifier = Modifier.padding(16.dp)) }
                itemsIndexed(shown, key = { _, it -> it.id }) { index, record ->
                    Card(onClick = { onEdit(record.id, null) }, shape = groupShape(index, shown.size), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.LocalBar, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        record.drinkTypeName, style = MaterialTheme.typography.titleMediumEmphasized,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                    )
                                    Text(Format.grams(record.pureAlcoholGrams), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
                                }
                                Text(
                                    "${record.day}・${record.volumeMl} mL・${Format.number(record.abvPercent)}%" +
                                        (record.cost?.let { "・$it 円" } ?: "") + (record.location?.let { "・$it" } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                record.memo?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DrinkEditScreen(recordId: Long, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var loaded by remember { mutableStateOf(recordId == 0L) }
    var initial by remember { mutableStateOf<DrinkRecordEntity?>(null) }
    LaunchedEffect(recordId) {
        if (recordId != 0L) {
            initial = DrinkStore.dao(context).byId(recordId)
            loaded = true
        }
    }
    ScreenScaffold(title = if (recordId == 0L) "飲酒を記録" else "飲酒の記録を直す", onBack = onDone) { padding ->
        if (loaded) DrinkEditForm(initial, Modifier.padding(padding), onDone)
    }
}

@Composable
private fun DrinkEditForm(initial: DrinkRecordEntity?, modifier: Modifier, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val today = rememberToday()
    val typeHistory by remember { SettingsRepo.suggestions(context, SUGGEST_DRINK_TYPE) }.collectAsStateWithLifecycle(emptyList())
    val locationHistory by remember { SettingsRepo.suggestions(context, SUGGEST_DRINK_LOCATION) }.collectAsStateWithLifecycle(emptyList())
    val typeDefaults by remember { DrinkStore.dao(context).observeTypeDefaults() }.collectAsStateWithLifecycle(emptyList())

    var day by remember { mutableStateOf(initial?.day?.let(LocalDate::parse) ?: DrinkModule.newRecordDay.value ?: today) }
    var type by remember { mutableStateOf(initial?.drinkTypeName.orEmpty()) }
    var volume by remember { mutableStateOf(initial?.volumeMl?.toString() ?: "350") }
    var abv by remember { mutableStateOf(initial?.abvPercent?.let { Format.number(it) } ?: "5") }
    var cost by remember { mutableStateOf(initial?.cost?.toString().orEmpty()) }
    var location by remember { mutableStateOf(initial?.location.orEmpty()) }
    var memo by remember { mutableStateOf(initial?.memo.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val volumeMl = volume.trim().toIntOrNull()
    val abvPercent = abv.trim().toDoubleOrNull()
    // 候補が無い間は、一般的な種別を出しておく
    val typeSuggestions = typeHistory.ifEmpty { PRESET_DRINK_TYPES.map { it.first } }

    /** 種別を選んだら、前に入れた度数(無ければ一般的な度数)を度数の欄に入れる。 */
    fun pickType(name: String) {
        type = name
        val known = typeDefaults.find { it.name == name }?.defaultAbvPercent ?: PRESET_DRINK_TYPES.find { it.first == name }?.second
        if (known != null) abv = Format.number(known)
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
    ) {
        val field = RoundedCornerShape(16.dp)
        SectionCard(null, shape = groupShape(0, 3)) {
            DateField("日付", day, { day = it }, maxDate = today, modifier = Modifier.fillMaxWidth())
            SuggestField(type, { pickType(it) }, "種別(ビール、ワインなど)", typeSuggestions)
        }

        val problem = DrinkCalc.validate(volumeMl, abvPercent)
        SectionCard(null, shape = groupShape(1, 3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    volume, { volume = it }, label = { Text("量(mL)") }, singleLine = true, shape = field,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { volume = ((volumeMl ?: 0) - 50).coerceAtLeast(0).toString() }) { Text("−50") }
                FilledTonalButton(onClick = { volume = ((volumeMl ?: 0) + 50).coerceAtMost(DrinkCalc.MAX_VOLUME_ML).toString() }) { Text("＋50") }
            }
            ChoiceChips(listOf(180 to "180", 350 to "350", 500 to "500", 720 to "720"), volumeMl ?: -1, { volume = it.toString() })

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    abv, { abv = it }, label = { Text("度数(%)") }, singleLine = true, shape = field,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { abv = Format.number(((abvPercent ?: 0.0) - 0.5).coerceAtLeast(0.0)) }) { Text("−0.5") }
                FilledTonalButton(onClick = { abv = Format.number(((abvPercent ?: 0.0) + 0.5).coerceAtMost(100.0)) }) { Text("＋0.5") }
            }

            Text(
                if (problem == null) "純アルコール量: ${Format.grams(DrinkCalc.pureAlcoholGrams(volumeMl!!, abvPercent!!))}" else problem,
                style = if (problem == null) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.bodyMedium,
                color = if (problem == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }

        SectionCard(null, shape = groupShape(2, 3)) {
            OutlinedTextField(
                cost, { cost = it }, label = { Text("費用(円・任意)") }, singleLine = true, shape = field,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            )
            SuggestField(location, { location = it }, "場所(自宅、外食など・任意)", locationHistory)
            OutlinedTextField(memo, { memo = it }, label = { Text("メモ・体調(任意)") }, shape = field, modifier = Modifier.fillMaxWidth(), minLines = 2)
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = {
                val costYen = cost.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                when {
                    type.isBlank() -> error = "種別を入れてください。"
                    problem != null -> error = problem
                    cost.isNotBlank() && (costYen == null || costYen < 0) -> error = "費用は 0 以上の数字で入れてください。"
                    else -> {
                        val record = DrinkRecordEntity(
                            id = initial?.id ?: 0L,
                            day = day.toString(),
                            drinkTypeName = type,
                            volumeMl = volumeMl!!,
                            abvPercent = abvPercent!!,
                            pureAlcoholGrams = 0.0, // 保存の時に計算する
                            cost = costYen,
                            location = location,
                            memo = memo,
                            createdAt = initial?.createdAt ?: Clock.now().toEpochMilli(),
                        )
                        scope.launch {
                            withContext(NonCancellable) { DrinkStore.save(context, record) }
                            onDone()
                        }
                    }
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

    if (confirmDelete && initial != null) {
        ConfirmDialog(
            title = "記録を削除しますか",
            text = "飲酒の記録 1 件(${initial.day}・${initial.drinkTypeName})を削除します。元には戻せません。",
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    withContext(NonCancellable) { DrinkStore.delete(context, initial) }
                    onDone()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
