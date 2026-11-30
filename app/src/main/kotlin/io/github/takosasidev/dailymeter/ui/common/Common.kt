// どのモジュールの画面でも使う部品: 画面の枠、削除の確認、空の状態、入力の候補、日付と時刻の入力、傾向の一覧。
// 演出(紙吹雪など)はここに置かない(INV-8)。
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.insight.Insight
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * 上のバー付きの画面の枠。[onBack] があれば戻るボタン付きの細いバー。
 * 無ければ下のナビの最上位の画面なので、大きな見出し(下に [subtitle] の要約)にして、スクロールで細く縮める。
 */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    if (onBack != null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る") }
                    },
                    actions = actions,
                )
            },
            floatingActionButton = floatingActionButton,
            content = content,
        )
        return
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            if (subtitle != null) {
                LargeFlexibleTopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    subtitle = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                )
            } else {
                LargeFlexibleTopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        floatingActionButton = floatingActionButton,
        content = content,
    )
}

/** まとまったリストの 1 枚の角。端だけ大きく丸め、間は小さくする(Android 16 の設定の画面と同じ形)。 */
fun groupShape(index: Int, count: Int): Shape {
    val big = 24.dp
    val small = 6.dp
    val top = if (index == 0) big else small
    val bottom = if (index == count - 1) big else small
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** 目標などに対する割合の棒。後ろに枠を敷いて、全体の長さを見せる(数字は呼ぶ側で文字でも出す)。 */
@Composable
fun MeterBar(
    ratio: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 10.dp,
    // 板の上に置くときは白い枠。画面の地にじかに置くときは secondaryContainer を渡す(白い地に白い枠は見えない)
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
) {
    LinearProgressIndicator(
        progress = { ratio.coerceIn(0f, 1f) },
        color = color,
        trackColor = trackColor,
        gapSize = 0.dp,
        drawStopIndicator = {},
        modifier = modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)),
    )
}

/** 数を 1 つ大きく見せる小さな板。上に項目名、下に値。 */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, note: String? = null) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** まとまりの間の隙間。[groupShape] の板を並べるときに使う。 */
val GroupGap = 3.dp

/**
 * ダイアログの決める側のボタン。どのダイアログも「決める = 塗りのボタン、やめる = 文字だけ」にそろえる。
 * 消す・置き換えるなど戻せない操作は、塗りを error の色にする(文言でも何が起きるかを書く)。
 */
@Composable
private fun DialogConfirmButton(label: String, onClick: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        colors = if (destructive) {
            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
        } else {
            ButtonDefaults.buttonColors()
        },
    ) { Text(label) }
}

@Composable
private fun DialogDismissButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text("やめる") }
}

/** 確認。何が何件消えるかを [text] に書いて渡す(FR-9)。戻せない操作でなければ [destructive] を false にする。 */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String = "削除",
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { DialogConfirmButton(confirmLabel, onConfirm, destructive = destructive) },
        dismissButton = { DialogDismissButton(onDismiss) },
    )
}

/** 欄を並べる入力のダイアログ。欄の間隔とボタンの強弱を、どの入力のダイアログでもそろえる。 */
@Composable
fun InputDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content) },
        confirmButton = { DialogConfirmButton(confirmLabel, onConfirm, enabled = confirmEnabled) },
        dismissButton = { DialogDismissButton(onDismiss) },
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, hint: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
        Text(
            hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** 見出し付きの板。[shape] に [groupShape] を渡すと、隣の板とつながったまとまりに見える。 */
@Composable
fun SectionCard(
    title: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier = modifier.fillMaxWidth(), shape = shape) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

/** 設定の画面の、見出しと角の丸いまとまり。行どうしは細い隙間で区切る。 */
@Composable
fun SettingsGroup(title: String, vararg rows: @Composable () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(GroupGap)) {
        rows.forEachIndexed { i, row ->
            Surface(Modifier.fillMaxWidth(), shape = groupShape(i, rows.size), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column { row() }
            }
        }
    }
}

/** 行の頭の丸いアイコン。 */
@Composable
fun LeadingIcon(icon: ImageVector) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp)) }
}

/** 押すと別の画面へ進む行。右に › を出す。 */
@Composable
fun NavRow(icon: ImageVector, title: String, note: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LeadingIcon(icon)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 文だけの行(説明や状態)。設定のまとまりの中に置く。 */
@Composable
fun InfoRow(icon: ImageVector?, content: @Composable ColumnScope.() -> Unit) {
    // 中身が何行にもなる(許可の案内など)ので、アイコンは真ん中でなく上にそろえる
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
        if (icon != null) LeadingIcon(icon)
        Column(
            Modifier.weight(1f).padding(start = if (icon != null) 16.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) LeadingIcon(icon)
        Column(Modifier.weight(1f).padding(start = if (icon != null) 16.dp else 0.dp, end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** 横に並べた選択肢。1 つだけ選ぶ。 */
@Composable
fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

/** 2〜4 個の選択肢を、つながったボタンで出す。1 つだけ選ぶ。選んだ物は地の色で分かる。 */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = selected == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                // チェックの印は出さない(3 つ以上並ぶと文字が欠けるため)
                icon = {},
            ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/**
 * 押すと選択肢が開く札。絞り込みの条件を 1 行にまとめる。いま選んでいる物の名前を札に書き、
 * 最初の選択肢(「全部」など)以外を選んでいる間は札を塗る。
 */
@Composable
fun <T> MenuChip(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected != options.first().first,
            onClick = { open = true },
            label = { Text(options.find { it.first == selected }?.second ?: options.first().second) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    onSelect(value)
                })
            }
        }
    }
}

/** 文字の入力と、その下の候補。候補は入力中の文字を含む物だけを、よく使う順に出す(FR-10)。 */
@Composable
fun SuggestField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    suggestions: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        val shown = suggestions.filter { it != value && it.contains(value.trim(), ignoreCase = true) }.take(8)
        if (shown.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEach { s -> SuggestionChip(onClick = { onValueChange(s) }, label = { Text(s) }) }
            }
        }
    }
}

/** 日付・時刻の入力の見た目。上に小さく項目名、下に大きく値。押すと選ぶ画面が開く。 */
@Composable
private fun PickerBox(label: String, value: String, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        // 前のボタンと同じく、読み上げでは「ボタン」と伝える
        modifier = modifier.heightIn(min = 56.dp).semantics { role = Role.Button },
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
        }
    }
}

/** 日付を選ぶボタン。[maxDate] より後の日は選べない。 */
@Composable
fun DateField(label: String, date: LocalDate, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier, maxDate: LocalDate? = null) {
    var open by remember { mutableStateOf(false) }
    PickerBox(label, date.toString(), { open = true }, modifier)
    if (open) {
        // 日付の選択の部品は、日を UTC の 0 時のミリ秒で扱う
        val maxMillis = maxDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = maxMillis == null || utcTimeMillis <= maxMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                DialogConfirmButton("決定", {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                })
            },
            dismissButton = { DialogDismissButton { open = false } },
        ) { DatePicker(state = state) }
    }
}

/** 時刻を選ぶボタン。まだ決めていなければ「未設定」と出す。 */
@Composable
fun TimeField(label: String, time: LocalTime?, onChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    PickerBox(label, time?.let { Format.clock(it.hour * 60 + it.minute) } ?: "未設定", { open = true }, modifier)
    if (open) {
        val state = rememberTimePickerState(initialHour = time?.hour ?: 22, initialMinute = time?.minute ?: 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = { TimePicker(state = state) },
            confirmButton = {
                DialogConfirmButton("決定", {
                    onChange(LocalTime.of(state.hour, state.minute))
                    open = false
                })
            },
            dismissButton = { DialogDismissButton { open = false } },
        )
    }
}

/** ルールで作った傾向の文の一覧(FR-7)。件数が足りない間は、蓄積中の案内が 1 行だけ入っている。 */
@Composable
fun InsightList(insights: List<Insight>) {
    if (insights.isEmpty()) {
        Text("いまのところ、はっきりした傾向は見つかっていません。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    insights.forEach { insight ->
        if (insight.isPlaceholder) {
            Text(insight.text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        } else {
            // 行頭の「・」は、文字の代わりに色の点で出す
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.padding(top = 8.dp, end = 10.dp).size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                )
                Text(insight.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
