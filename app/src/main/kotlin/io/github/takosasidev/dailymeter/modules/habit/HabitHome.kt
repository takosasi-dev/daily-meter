// 習慣の入口の画面(今日やること)。1 タップで達成、数値目標は数字を足す、メモと気分、フリーズ。
// 達成の演出(軽い振動・チェックの弾み・節目の紙吹雪)は、このモジュールの中だけに置く(INV-8)。設定で切れる。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.modules.habit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SmokeFree
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.habit.CheckStatus
import io.github.takosasidev.dailymeter.core.habit.DayEntry
import io.github.takosasidev.dailymeter.core.habit.FrequencyType
import io.github.takosasidev.dailymeter.core.habit.HabitDef
import io.github.takosasidev.dailymeter.core.habit.HabitRule
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.rememberToday
import io.github.takosasidev.dailymeter.ui.common.ChoiceChips
import io.github.takosasidev.dailymeter.ui.common.ConfirmDialog
import io.github.takosasidev.dailymeter.ui.common.EmptyState
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.InputDialog
import io.github.takosasidev.dailymeter.ui.common.MeterBar
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.theme.accentTones
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.sin
import kotlin.random.Random

/** 習慣に付けられるアイコン。保存するのは左の名前(iconKey)。 */
val HabitIcons: List<Pair<String, ImageVector>> = listOf(
    "star" to Icons.Filled.Star,
    "fitness" to Icons.Filled.FitnessCenter,
    "study" to Icons.Filled.School,
    "water" to Icons.Filled.WaterDrop,
    "sun" to Icons.Filled.WbSunny,
    "calm" to Icons.Filled.SelfImprovement,
    "nosmoke" to Icons.Filled.SmokeFree,
    "food" to Icons.Filled.Restaurant,
    "music" to Icons.Filled.MusicNote,
    "art" to Icons.Filled.Brush,
    "heart" to Icons.Filled.Favorite,
)

/** 読み上げに渡すアイコンの名前(保存するキーは英語なので、そのまま読ませない)。 */
val HabitIconLabels: Map<String, String> = mapOf(
    "star" to "星", "fitness" to "運動", "study" to "勉強", "water" to "水", "sun" to "太陽", "calm" to "瞑想",
    "nosmoke" to "禁煙", "food" to "食事", "music" to "音符", "art" to "絵筆", "heart" to "ハート",
)

fun habitIcon(key: String): ImageVector = HabitIcons.find { it.first == key }?.second ?: Icons.Filled.Star

/** 1 つの習慣と、その達成の記録を、画面で使いやすい形にまとめた物。 */
data class HabitView(
    val habit: HabitEntity,
    val def: HabitDef,
    val entries: Map<LocalDate, DayEntry>,
    val raw: Map<LocalDate, CheckInEntity>,
) {
    fun isDone(day: LocalDate): Boolean = HabitRule.isDone(def, entries[day])
    fun streak(today: LocalDate, week: WeekRule): Int = HabitRule.currentStreak(def, today, entries, week)
}

fun buildHabitViews(habits: List<HabitEntity>, checkIns: List<CheckInEntity>): List<HabitView> {
    val byHabit = checkIns.groupBy { it.habitId }
    return habits.map { habit ->
        val rows = byHabit[habit.id].orEmpty()
        HabitView(habit, habit.def(), rows.entriesOf(habit.id), rows.associateBy { LocalDate.parse(it.day) })
    }
}

/** 一覧の 1 行の下に出す説明(頻度、連続、今週の回数、数値の進み具合)。 */
fun HabitView.summary(today: LocalDate, week: WeekRule): String = buildList {
    add(def.frequency.describe())
    if (def.frequency.type == FrequencyType.TIMES_PER_WEEK) {
        add("今週 ${HabitRule.weekDoneCount(def, today, entries, week)}/${def.frequency.timesPerWeek}")
    }
    if (habit.isNumeric) {
        add("${Format.number(entries[today]?.numericValue ?: 0.0)} / ${Format.number(def.numericTarget ?: 1.0)} ${habit.goalUnit.orEmpty()}".trim())
    }
    add("連続 ${streak(today, week)} 日")
}.joinToString("・")

@Composable
fun HabitHomeScreen(onEdit: (Long) -> Unit, onDetail: (Long) -> Unit, onStats: () -> Unit, onManage: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val dao = remember { HabitStore.dao(context) }
    val habits by remember { dao.observeHabits() }.collectAsStateWithLifecycle(emptyList())
    val checkIns by remember { dao.observeCheckIns() }.collectAsStateWithLifecycle(emptyList())
    val categories by remember { dao.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val habitSettings by remember { dao.observeSettings() }.collectAsStateWithLifecycle(null)
    val app by remember { SettingsRepo.observe(context) }.collectAsStateWithLifecycle(AppSettingsEntity())
    val celebrate = habitSettings?.celebrationEnabled ?: true
    val today = rememberToday()
    val week = app.week
    val views = remember(habits, checkIns) { buildHabitViews(habits.filter { !it.isArchived }, checkIns) }

    var query by remember { mutableStateOf("") }
    // 絞り込むカテゴリ。-1 は全部、0 は未分類
    var categoryFilter by remember { mutableLongStateOf(-1L) }
    val collapsed = remember { mutableStateMapOf<Long, Boolean>() }
    var notice by remember { mutableStateOf<String?>(null) }
    var celebration by remember { mutableStateOf<String?>(null) }
    var numericFor by remember { mutableStateOf<HabitView?>(null) }
    var noteFor by remember { mutableStateOf<HabitView?>(null) }
    var undoFor by remember { mutableStateOf<HabitView?>(null) }

    fun afterCheck(view: HabitView, result: CheckResult) {
        if (!celebrate) return
        if (result.newMilestones.isNotEmpty()) {
            // 節目は、ふだんの達成より強めに知らせる
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            celebration = "${view.habit.name}: ${result.newMilestones.max()} 日連続のバッジを獲得しました"
        } else if (result.done) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun check(view: HabitView) {
        when {
            view.habit.isNumeric -> numericFor = view
            // 同じ日の 2 回目のタップは、取り消しの確認にする
            view.isDone(today) -> undoFor = view
            else -> scope.launch {
                afterCheck(view, withContext(NonCancellable) { HabitStore.setDone(context, view.habit, today, done = true) })
            }
        }
    }

    // 通知から開いたとき: 数値目標型なら、数字の入力を出す
    val pending = HabitModule.pendingHabitId.value
    LaunchedEffect(pending, views) {
        if (pending == null || views.isEmpty()) return@LaunchedEffect
        views.find { it.habit.id == pending }?.takeIf { it.habit.isNumeric }?.let { numericFor = it }
        HabitModule.pendingHabitId.value = null
    }

    // 並べ替え・絞り込みと、行ごとの連続の数え上げは、元の記録か条件が変わった時だけやり直す
    // (検索の 1 文字ごとや、メニューの開け閉めで全部の習慣の連続を数え直さない)。0 時をまたいだ時は today が変わってやり直す
    val due = remember(views, today) { views.filter { HabitRule.isDue(it.def, today) } }
    val shown = remember(due, query, categoryFilter) {
        due.filter { v ->
            (query.isBlank() || v.habit.name.contains(query.trim(), ignoreCase = true)) &&
                (categoryFilter == -1L || (v.habit.categoryId ?: 0L) == categoryFilter)
        }
    }
    val summaries = remember(due, today, week) { due.associate { it.habit.id to it.summary(today, week) } }
    val groups = remember(categories, shown) {
        (categories.map { it.id to it.name } + (0L to "未分類"))
            .map { (id, name) -> Triple(id, name, shown.filter { (it.habit.categoryId ?: 0L) == id }) }
            .filter { it.third.isNotEmpty() }
    }

    Box(Modifier.fillMaxSize()) {
        val doneCount = due.count { it.isDone(today) }
        ScreenScaffold(
            title = "今日の習慣",
            // 達成の数は大きな見出しの下に出す(スクロールすると見出しごと縮む)
            subtitle = if (views.isEmpty()) null else "今日は $doneCount / ${due.size} 件 達成",
            actions = {
                IconButton(onClick = onStats) { Icon(Icons.Filled.BarChart, contentDescription = "統計とバッジ") }
                IconButton(onClick = onManage) { Icon(Icons.Filled.Tune, contentDescription = "習慣の管理") }
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { onEdit(0L) },
                    // この版の ExtendedFloatingActionButton は文字を読み上げから外すので、名前は記号の側に持たせる
                    icon = { Icon(Icons.Filled.Add, contentDescription = "習慣を作る") },
                    text = { Text("習慣を作る") },
                )
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(GroupGap),
            ) {
                if (views.isEmpty()) {
                    item { EmptyState(Icons.Filled.CheckCircle, "習慣はまだありません", "右下の ＋ から、続けたい事を 1 つ作ってみましょう。") }
                    return@LazyColumn
                }
                item {
                    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MeterBar(
                            if (due.isEmpty()) 0f else doneCount.toFloat() / due.size,
                            height = 12.dp,
                            trackColor = MaterialTheme.colorScheme.secondaryContainer,
                        )
                        if (views.size > due.size) {
                            Text(
                                "今日は対象外の習慣が ${views.size - due.size} 件あります。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
                item {
                    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            query, { query = it }, label = { Text("名前で探す") }, singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
                        )
                        if (categories.isNotEmpty()) {
                            ChoiceChips(
                                listOf(-1L to "全部") + categories.map { it.id to it.name } + (0L to "未分類"),
                                categoryFilter,
                                { categoryFilter = it },
                            )
                        }
                    }
                }
                if (shown.isEmpty()) item { Text("この条件に合う、今日の習慣はありません。", modifier = Modifier.padding(16.dp)) }
                // カテゴリごとにまとめる。見出しを押すと畳める
                groups.forEach { (groupId, name, members) ->
                    val folded = collapsed[groupId] == true
                    if (categories.isNotEmpty()) {
                        item(key = "group-$groupId") {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp))
                                    .heightIn(min = 48.dp).clickable { collapsed[groupId] = !folded }.padding(start = 16.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "$name(${members.count { it.isDone(today) }}/${members.size})",
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    if (folded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                                    contentDescription = if (folded) "開く" else "畳む",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (!folded) {
                        itemsIndexed(members, key = { _, it -> it.habit.id }) { index, view ->
                            HabitRow(
                                view = view,
                                today = today,
                                shape = groupShape(index, members.size),
                                summary = summaries.getValue(view.habit.id),
                                done = view.isDone(today),
                                frozen = view.entries[today]?.status == CheckStatus.SKIPPED_FREEZE,
                                animate = celebrate,
                                onCheck = { check(view) },
                                onNote = { noteFor = view },
                                onFreeze = {
                                    scope.launch {
                                        val failure = withContext(NonCancellable) { HabitStore.freeze(context, view.habit, today) }
                                        notice = failure ?: "${view.habit.name}: 今日をフリーズにしました。連続は切れません(日数には数えません)。"
                                    }
                                },
                                onDetail = { onDetail(view.habit.id) },
                                onEdit = { onEdit(view.habit.id) },
                            )
                        }
                    }
                }
            }
        }

        celebration?.let { text ->
            LaunchedEffect(text) {
                delay(2600)
                celebration = null
            }
            ConfettiOverlay()
            Card(Modifier.align(Alignment.Center).padding(32.dp)) {
                Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(24.dp))
            }
        }
    }

    numericFor?.let { view ->
        NumericDialog(
            view = view,
            today = today,
            onAdd = { delta ->
                numericFor = null
                scope.launch { afterCheck(view, withContext(NonCancellable) { HabitStore.addNumeric(context, view.habit, today, delta) }) }
            },
            onDismiss = { numericFor = null },
        )
    }
    noteFor?.let { view ->
        NoteDialog(
            initialMemo = view.raw[today]?.memo.orEmpty(),
            initialMood = view.raw[today]?.mood ?: 0,
            onSave = { memo, mood ->
                noteFor = null
                scope.launch { withContext(NonCancellable) { HabitStore.setNote(context, view.habit, today, memo, mood.takeIf { it > 0 }) } }
            },
            onDismiss = { noteFor = null },
        )
    }
    undoFor?.let { view ->
        ConfirmDialog(
            title = "達成を取り消しますか",
            text = "「${view.habit.name}」の今日の達成を取り消します。付けたメモと気分も消えます。",
            confirmLabel = "取り消す",
            onConfirm = {
                undoFor = null
                scope.launch { withContext(NonCancellable) { HabitStore.setDone(context, view.habit, today, done = false) } }
            },
            onDismiss = { undoFor = null },
        )
    }
}

@Composable
private fun HabitRow(
    view: HabitView,
    // 行の中も、画面と同じ「今日」で見る(時計をじかに読むと、0 時をまたいだ時に画面と食い違う)
    today: LocalDate,
    shape: Shape,
    summary: String,
    done: Boolean,
    frozen: Boolean,
    animate: Boolean,
    onCheck: () -> Unit,
    onNote: () -> Unit,
    onFreeze: () -> Unit,
    onDetail: () -> Unit,
    onEdit: () -> Unit,
) {
    val accent = Color(view.habit.colorArgb)
    var menu by remember { mutableStateOf(false) }
    // 達成した時に、チェックの印を少し弾ませる
    val scale by animateFloatAsState(
        targetValue = if (done && animate) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "check",
    )
    val (tileColor, markColor) = accentTones(accent)
    Card(shape = shape, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tileColor), contentAlignment = Alignment.Center) {
                Icon(habitIcon(view.habit.iconKey), contentDescription = null, tint = markColor, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    view.habit.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    // 済んだ物は少し退かせる(済んだことは右の印と文字でも分かる)
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (frozen) "今日はフリーズ・$summary" else summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (view.habit.isNumeric && !done) {
                    val target = view.def.numericTarget ?: 1.0
                    MeterBar(((view.entries[today]?.numericValue ?: 0.0) / target).toFloat(), Modifier.padding(top = 4.dp), color = markColor, height = 6.dp)
                }
            }
            // 色だけに頼らず、達成は塗りの丸にチェック、未達は空の丸で区別する
            IconButton(onClick = onCheck, modifier = Modifier.scale(scale)) {
                when {
                    done -> Icon(Icons.Filled.CheckCircle, contentDescription = "達成済み(押すと取り消し)", tint = markColor, modifier = Modifier.size(34.dp))
                    view.habit.isNumeric -> Icon(Icons.Filled.AddCircle, contentDescription = "数字を足す", tint = markColor, modifier = Modifier.size(34.dp))
                    else -> Icon(
                        Icons.Filled.RadioButtonUnchecked, contentDescription = "達成にする",
                        tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(34.dp),
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "そのほかの操作") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (view.habit.isNumeric && done) {
                        DropdownMenuItem(text = { Text("数字を足す") }, onClick = { menu = false; onCheck() })
                    }
                    if (view.raw.containsKey(today) && !frozen) {
                        DropdownMenuItem(text = { Text("メモと気分") }, onClick = { menu = false; onNote() })
                    }
                    if (!done && !frozen) {
                        DropdownMenuItem(text = { Text("今日をフリーズにする") }, onClick = { menu = false; onFreeze() })
                    }
                    DropdownMenuItem(text = { Text("カレンダーと記録") }, onClick = { menu = false; onDetail() })
                    DropdownMenuItem(text = { Text("編集") }, onClick = { menu = false; onEdit() })
                }
            }
        }
    }
}

@Composable
fun NumericDialog(view: HabitView, today: LocalDate, onAdd: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val value = text.trim().toDoubleOrNull()
    val current = view.entries[today]?.numericValue ?: 0.0
    val target = view.def.numericTarget ?: 1.0
    InputDialog(
        title = view.habit.name,
        confirmLabel = "足す",
        confirmEnabled = value != null && value > 0,
        onConfirm = { onAdd(value ?: 0.0) },
        onDismiss = onDismiss,
    ) {
        Text("$today の合計", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "${Format.number(current)} / ${Format.number(target)} ${view.habit.goalUnit.orEmpty()}".trim(),
            style = MaterialTheme.typography.titleLargeEmphasized,
        )
        MeterBar((current / target).toFloat(), trackColor = MaterialTheme.colorScheme.secondaryContainer)
        OutlinedTextField(
            text, { text = it }, label = { Text("足す数字") }, singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

@Composable
fun NoteDialog(initialMemo: String, initialMood: Int, onSave: (String, Int) -> Unit, onDismiss: () -> Unit) {
    var memo by remember { mutableStateOf(initialMemo) }
    var mood by remember { mutableIntStateOf(initialMood) }
    InputDialog(title = "メモと気分", confirmLabel = "保存", onConfirm = { onSave(memo, mood) }, onDismiss = onDismiss) {
        OutlinedTextField(
            memo, { memo = it }, label = { Text("メモ(任意)") }, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(), minLines = 2,
        )
        Text("気分(1 = よくない 〜 5 = とてもよい)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(listOf(0 to "なし") + (1..5).map { it to "$it" }, mood, { mood = it })
    }
}

private class ConfettiPiece(val x: Float, val speed: Float, val phase: Float, val width: Float, val color: Color)

/** 節目に届いた時の紙吹雪。2 秒ほどで落ちきる。押しても何も起きない(下の画面の操作を邪魔しない)。 */
@Composable
fun ConfettiOverlay(modifier: Modifier = Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMillis = 2400, easing = LinearEasing)) }
    val palette = listOf(Color(0xFFFFC107), Color(0xFF4CAF50), Color(0xFF03A9F4), Color(0xFFE91E63), Color(0xFFFF7043))
    val pieces = remember {
        List(70) {
            ConfettiPiece(
                x = Random.nextFloat(),
                speed = 0.7f + Random.nextFloat() * 0.8f,
                phase = Random.nextFloat() * 6.28f,
                width = 10f + Random.nextFloat() * 14f,
                color = palette[it % palette.size],
            )
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val t = progress.value
        pieces.forEach { p ->
            val y = (t * p.speed * 1.4f - 0.1f) * size.height
            val x = p.x * size.width + sin(t * 8f + p.phase) * 24f
            drawRect(p.color.copy(alpha = (1f - t).coerceIn(0f, 1f)), topLeft = Offset(x, y), size = Size(p.width, p.width * 0.6f))
        }
    }
}
