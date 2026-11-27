// 習慣を作る・直す画面と、習慣の管理の画面(並び替え、アーカイブ、カテゴリ、達成の演出の設定)。
// 習慣を消す時は、何日分の記録とバッジが消えるかを確認の文に出す。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.modules.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.habit.Frequency
import io.github.takosasidev.dailymeter.core.habit.FrequencyType
import io.github.takosasidev.dailymeter.core.habit.HabitRule
import io.github.takosasidev.dailymeter.platform.reminder.NotificationDeniedHint
import io.github.takosasidev.dailymeter.platform.reminder.rememberNotificationAsk
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.appScope
import io.github.takosasidev.dailymeter.ui.common.ChoiceChips
import io.github.takosasidev.dailymeter.ui.common.ConfirmDialog
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.Segmented
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.theme.accentTones
import io.github.takosasidev.dailymeter.ui.common.SectionCard
import io.github.takosasidev.dailymeter.ui.common.SwitchRow
import io.github.takosasidev.dailymeter.ui.common.TimeField
import io.github.takosasidev.dailymeter.ui.theme.PaletteColors
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.DayOfWeek
import java.time.LocalTime

@Composable
fun HabitEditScreen(habitId: Long, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var loaded by remember { mutableStateOf(habitId == 0L) }
    var initial by remember { mutableStateOf<HabitEntity?>(null) }
    LaunchedEffect(habitId) {
        if (habitId != 0L) {
            initial = HabitStore.dao(context).habit(habitId)
            loaded = true
        }
    }
    ScreenScaffold(title = if (habitId == 0L) "習慣を作る" else "習慣を直す", onBack = onDone) { padding ->
        if (loaded) HabitEditForm(initial, Modifier.padding(padding), onDone)
    }
}

@Composable
private fun HabitEditForm(initial: HabitEntity?, modifier: Modifier, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val categories by remember { HabitStore.dao(context).observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val askNotification = rememberNotificationAsk()
    val frequency0 = remember { initial?.let { Frequency.parse(it.frequencyType, it.frequencyConfig) } ?: Frequency(FrequencyType.DAILY) }

    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var iconKey by remember { mutableStateOf(initial?.iconKey ?: HabitIcons.first().first) }
    var colorArgb by remember { mutableIntStateOf(initial?.colorArgb ?: PaletteColors[3].second.toArgb()) }
    var categoryId by remember { mutableLongStateOf(initial?.categoryId ?: 0L) }
    var frequencyType by remember { mutableStateOf(frequency0.type) }
    var weekdays by remember { mutableStateOf(frequency0.weekdays) }
    var timesPerWeek by remember { mutableIntStateOf(frequency0.timesPerWeek) }
    var intervalDays by remember { mutableIntStateOf(frequency0.intervalDays.coerceAtLeast(2)) }
    var numeric by remember { mutableStateOf(initial?.isNumeric ?: false) }
    var target by remember { mutableStateOf(initial?.goalTargetValue?.let { Format.number(it) }.orEmpty()) }
    var unit by remember { mutableStateOf(initial?.goalUnit.orEmpty()) }
    var reminderEnabled by remember { mutableStateOf(initial?.reminderEnabled ?: false) }
    var times by remember { mutableStateOf(HabitRule.parseTimes(initial?.reminderTimes)) }
    var freezes by remember { mutableIntStateOf(initial?.streakFreezeAllowedPerMonth ?: 0) }
    var archived by remember { mutableStateOf(initial?.isArchived ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleteText by remember { mutableStateOf<String?>(null) }

    fun save() {
        val targetValue = target.trim().toDoubleOrNull()
        when {
            name.isBlank() -> error = "名前を入れてください。"
            frequencyType == FrequencyType.WEEKDAYS && weekdays.isEmpty() -> error = "曜日を 1 つ以上選んでください。"
            numeric && (targetValue == null || targetValue <= 0) -> error = "目標の数字を 0 より大きい値で入れてください。"
            reminderEnabled && times.isEmpty() -> error = "リマインダの時刻を 1 つ以上足してください。"
            else -> {
                val habit = HabitEntity(
                    id = initial?.id ?: 0L,
                    name = name.trim(),
                    iconKey = iconKey,
                    colorArgb = colorArgb,
                    categoryId = categoryId.takeIf { it != 0L },
                    frequencyType = frequencyType.name,
                    frequencyConfig = Frequency(frequencyType, weekdays, timesPerWeek, intervalDays).encodeConfig(),
                    goalType = if (numeric) GOAL_NUMERIC else GOAL_CHECK_ONLY,
                    goalTargetValue = if (numeric) targetValue else null,
                    goalUnit = if (numeric) unit.trim().ifEmpty { null } else null,
                    reminderEnabled = reminderEnabled,
                    reminderTimes = HabitRule.encodeTimes(times),
                    streakFreezeAllowedPerMonth = freezes,
                    sortOrder = initial?.sortOrder ?: 0,
                    isArchived = archived,
                    createdAt = initial?.createdAt ?: Clock.now().toEpochMilli(),
                )
                scope.launch {
                    withContext(NonCancellable) { HabitStore.saveHabit(context, habit) }
                    onDone()
                }
            }
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            name, { name = it }, label = { Text("名前") }, singleLine = true,
            shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
        )

        SectionCard("アイコンと色") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HabitIcons.forEach { (key, icon) ->
                    FilterChip(
                        selected = key == iconKey,
                        onClick = { iconKey = key },
                        label = { Icon(icon, contentDescription = HabitIconLabels[key] ?: key) },
                    )
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaletteColors.forEach { (colorName, color) ->
                    val selected = colorArgb == color.toArgb()
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { colorArgb = color.toArgb() }
                            .semantics { contentDescription = if (selected) "$colorName(選択中)" else colorName },
                    )
                }
            }
        }

        if (categories.isNotEmpty()) {
            SectionCard("カテゴリ") {
                ChoiceChips(listOf(0L to "未分類") + categories.map { it.id to it.name }, categoryId, { categoryId = it })
            }
        }

        SectionCard("頻度") {
            ChoiceChips(FrequencyType.entries.map { it to it.label }, frequencyType, { frequencyType = it })
            when (frequencyType) {
                FrequencyType.DAILY -> Unit
                FrequencyType.WEEKDAYS -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = day in weekdays,
                            onClick = { weekdays = if (day in weekdays) weekdays - day else weekdays + day },
                            label = { Text(Frequency.WEEKDAY_LABELS[day.value - 1]) },
                        )
                    }
                }
                FrequencyType.TIMES_PER_WEEK -> Counter("週に", timesPerWeek, "回", 1..7) { timesPerWeek = it }
                FrequencyType.INTERVAL_DAYS -> Counter("", intervalDays, "日おき(作った日から数えます)", 2..30) { intervalDays = it }
            }
            if (initial != null) {
                Text(
                    "頻度を変えると、過去の日の判定も新しい頻度で数え直されます。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard("目標") {
            Segmented(listOf(false to "チェックだけ", true to "数字の目標"), numeric, { numeric = it })
            if (numeric) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        target, { target = it }, label = { Text("1 日の目標") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        unit, { unit = it }, label = { Text("単位(L、km など)") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f),
                    )
                }
                Text("何回かに分けて入れた数字を足して、合計が目標以上になった日を達成にします。", style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionCard("リマインダ") {
            SwitchRow(
                title = "決めた時刻に知らせる",
                subtitle = if (numeric) "通知を押すと、数字の入力を開きます。" else "通知の「達成」を押すと、アプリを開かずに記録できます。",
                checked = reminderEnabled,
                onChange = { on ->
                    if (on) askNotification()
                    reminderEnabled = on
                    if (on && times.isEmpty()) times = listOf(LocalTime.of(21, 0))
                },
            )
            if (reminderEnabled) {
                times.forEach { time ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Format.clock(time.hour * 60 + time.minute), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { times = times - time }) { Icon(Icons.Filled.Delete, contentDescription = "この時刻を消す") }
                    }
                }
                TimeField("時刻を足す", null, { t -> times = (times + t.withSecond(0).withNano(0)).distinct().sorted() })
                NotificationDeniedHint(reminderOn = true)
            }
        }

        SectionCard("フリーズ") {
            Counter("月に", freezes, "回まで、できなかった日を連続を切らずに免除できます", 0..10) { freezes = it }
            Text("使わなかった分は、次の月に繰り越しません。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (initial != null) {
            SectionCard("アーカイブ") {
                SwitchRow("一覧から隠す", "消さずに一時停止します。記録と統計は残ります。", archived) { archived = it }
            }
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = { save() },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text("保存", style = MaterialTheme.typography.titleMedium) }
        if (initial != null) {
            TextButton(modifier = Modifier.align(Alignment.CenterHorizontally), onClick = {
                scope.launch {
                    val dao = HabitStore.dao(context)
                    val days = dao.checkInsOf(initial.id).size
                    val badges = dao.achievementsOf(initial.id).size
                    deleteText = "「${initial.name}」を削除します。$days 日分の記録とバッジ $badges 個が失われます。元には戻せません。" +
                        "記録を残したい時は、削除ではなくアーカイブにしてください。"
                }
            }) { Text("この習慣を削除", color = MaterialTheme.colorScheme.error) }
        }
    }

    val text = deleteText
    if (text != null && initial != null) {
        ConfirmDialog(
            title = "習慣を削除しますか",
            text = text,
            onConfirm = {
                deleteText = null
                scope.launch {
                    withContext(NonCancellable) { HabitStore.deleteHabit(context, initial.id) }
                    onDone()
                }
            },
            onDismiss = { deleteText = null },
        )
    }
}

@Composable
private fun Counter(prefix: String, value: Int, suffix: String, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$prefix $value $suffix".trim(), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        FilledTonalIconButton(enabled = value > range.first, onClick = { onChange(value - 1) }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.Remove, contentDescription = "減らす")
        }
        FilledTonalIconButton(enabled = value < range.last, onClick = { onChange(value + 1) }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.Add, contentDescription = "増やす")
        }
    }
}

@Composable
fun HabitManageScreen(onEdit: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val dao = remember { HabitStore.dao(context) }
    val habits by remember { dao.observeHabits() }.collectAsStateWithLifecycle(emptyList())
    val categories by remember { dao.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val stored by remember { dao.observeSettings() }.collectAsStateWithLifecycle(null)
    var showArchived by remember { mutableStateOf(true) }
    var newCategory by remember { mutableStateOf("") }
    var renameFor by remember { mutableStateOf<HabitCategoryEntity?>(null) }
    var deleteFor by remember { mutableStateOf<HabitCategoryEntity?>(null) }

    // ドラッグの間に DB からの再供給で並びが揺れないよう、順序は手元に持つ
    var order by remember { mutableStateOf(emptyList<HabitEntity>()) }
    LaunchedEffect(habits, showArchived) { order = habits.filter { showArchived || !it.isArchived } }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        // 一覧には習慣のほかの行もあるので、位置ではなく行の key(習慣の id)で入れ替える
        val fromIndex = order.indexOfFirst { it.id == from.key }
        val toIndex = order.indexOfFirst { it.id == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            order = order.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            val hidden = habits.filter { h -> order.none { it.id == h.id } }
            appScope.launch {
                dao.reorder(order.map { it.id } + hidden.map { it.id })
                HabitWidget.refresh(context)
            }
        }
    }

    ScreenScaffold(title = "習慣の管理", onBack = onBack) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            item(key = "settings") {
                SectionCard("達成の演出", shape = groupShape(0, 2)) {
                    SwitchRow(
                        title = "達成した時の軽い振動と、節目の紙吹雪",
                        checked = stored?.celebrationEnabled ?: true,
                        onChange = { on -> appScope.launch { dao.putSettings(HabitSettingsEntity(celebrationEnabled = on)) } },
                    )
                }
            }
            item(key = "categories") {
                SectionCard("カテゴリ", shape = groupShape(1, 2)) {
                    categories.forEach { category ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(category.name, modifier = Modifier.weight(1f))
                            IconButton(onClick = { renameFor = category }) { Icon(Icons.Filled.Edit, contentDescription = "${category.name}の名前を変える") }
                            IconButton(onClick = { deleteFor = category }) { Icon(Icons.Filled.Delete, contentDescription = "${category.name}を削除") }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            newCategory, { newCategory = it }, label = { Text("新しいカテゴリ") }, singleLine = true,
                            shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            enabled = newCategory.isNotBlank(),
                            onClick = {
                                val category = HabitCategoryEntity(name = newCategory.trim(), sortOrder = categories.size)
                                newCategory = ""
                                appScope.launch { dao.putCategory(category) }
                            },
                        ) { Text("足す") }
                    }
                }
            }
            item(key = "header") {
                Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 20.dp, bottom = 6.dp)) {
                    Text("習慣の並び順", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "右の持ち手をドラッグして並び替えます。変更はその場で保存されます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SwitchRow("アーカイブした習慣も表示する", checked = showArchived, onChange = { showArchived = it })
                }
            }
            itemsIndexed(order, key = { _, it -> it.id }) { index, habit ->
                ReorderableItem(reorderState, key = habit.id) { isDragging ->
                    Surface(
                        shape = groupShape(index, order.size),
                        color = if (isDragging) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = if (isDragging) 6.dp else 0.dp,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val (tile, mark) = accentTones(Color(habit.colorArgb))
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(tile), contentAlignment = Alignment.Center) {
                                Icon(habitIcon(habit.iconKey), contentDescription = null, tint = mark, modifier = Modifier.size(20.dp))
                            }
                            Text(
                                habit.name + if (habit.isArchived) "(アーカイブ)" else "",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            )
                            TextButton(onClick = {
                                appScope.launch { HabitStore.saveHabit(context, habit.copy(isArchived = !habit.isArchived)) }
                            }) { Text(if (habit.isArchived) "戻す" else "隠す") }
                            IconButton(onClick = { onEdit(habit.id) }) { Icon(Icons.Filled.Edit, contentDescription = "${habit.name}を編集") }
                            Icon(
                                Icons.Filled.DragHandle,
                                contentDescription = "${habit.name}を並び替え",
                                modifier = Modifier.draggableHandle().size(32.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    renameFor?.let { category ->
        var text by remember(category.id) { mutableStateOf(category.name) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text("カテゴリの名前") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    renameFor = null
                    appScope.launch { dao.putCategory(category.copy(name = text.trim())) }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameFor = null }) { Text("やめる") } },
        )
    }
    deleteFor?.let { category ->
        val members = habits.count { it.categoryId == category.id }
        ConfirmDialog(
            title = "カテゴリを削除しますか",
            text = if (members == 0) {
                "「${category.name}」を削除します。"
            } else {
                "「${category.name}」には習慣が $members 件あります。削除すると、その習慣は「未分類」に移ります(習慣と記録は消えません)。"
            },
            confirmLabel = if (members == 0) "削除" else "未分類に移して削除",
            onConfirm = {
                deleteFor = null
                appScope.launch { dao.deleteCategory(category.id) }
            },
            onDismiss = { deleteFor = null },
        )
    }
}
