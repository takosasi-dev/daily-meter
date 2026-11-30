// 共通の設定の画面: モジュールの有効/無効、テーマ、ダークモード、週の始まり、リマインダの許可の状態、アプリロック(FR-11)。
// モジュールごとの設定は、各モジュールの画面にある。
package io.github.takosasidev.dailymeter.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.takosasidev.dailymeter.core.Provisional
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.platform.backup.AutoBackup
import io.github.takosasidev.dailymeter.platform.backup.BackupManager
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.module.ModuleRegistry
import io.github.takosasidev.dailymeter.platform.reminder.ExactAlarmStatus
import io.github.takosasidev.dailymeter.platform.reminder.NotificationDeniedHint
import io.github.takosasidev.dailymeter.platform.reminder.ReminderScheduler
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.appScope
import io.github.takosasidev.dailymeter.ui.common.InfoRow
import io.github.takosasidev.dailymeter.ui.common.NavRow
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.Segmented
import io.github.takosasidev.dailymeter.ui.common.SettingsGroup
import io.github.takosasidev.dailymeter.ui.common.SwitchRow
import io.github.takosasidev.dailymeter.ui.theme.PaletteColors
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(settings: AppSettingsEntity, onOpenBackup: () -> Unit, onOpenAnnual: () -> Unit) {
    val context = LocalContext.current.applicationContext
    fun update(change: (AppSettingsEntity) -> AppSettingsEntity) {
        appScope.launch { SettingsRepo.update(context, change) }
    }
    // テーマの色とダークモードはウィジェットの配色にも効くので、変えたら描き直す
    fun updateLook(change: (AppSettingsEntity) -> AppSettingsEntity) {
        appScope.launch {
            SettingsRepo.update(context, change)
            ModuleRegistry.refreshWidgets()
        }
    }

    // この日数のあいだ記録が無いモジュールと、いま ON のリマインダの有無
    var unused by remember { mutableStateOf(emptySet<ModuleId>()) }
    var anyReminder by remember { mutableStateOf(false) }
    LaunchedEffect(settings.enabledModules) {
        val since = Clock.today().minusDays(Provisional.DISUSE_PERIOD_DAYS.toLong())
        unused = ModuleRegistry.all.filter { runCatching { it.recordCountSince(since) }.getOrDefault(1) == 0 }.map { it.id }.toSet()
        anyReminder = runCatching { ReminderScheduler.currentSpecs(context) }.getOrDefault(emptyList()).isNotEmpty()
    }

    ScreenScaffold(title = "設定") { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
        ) {
            val modules = ModuleRegistry.all
            SettingsGroup(
                "使うモジュール",
                {
                    Text(
                        "無効にしても記録は消えません。有効に戻せば、そのまま続きから使えます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                },
                *modules.map { module ->
                    @Composable {
                        val on = module.id in settings.enabled
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            SwitchRow(
                                title = module.label,
                                subtitle = if (on && module.id in unused) "この ${Provisional.DISUSE_PERIOD_DAYS} 日、記録がありません" else null,
                                checked = on,
                                icon = module.icon,
                                onChange = { checked ->
                                    appScope.launch {
                                        SettingsRepo.update(context) { s ->
                                            val ids = if (checked) s.enabled + module.id else s.enabled - module.id
                                            s.copy(enabledModules = ModuleId.encodeSet(ids))
                                        }
                                        // 無効にしたモジュールのリマインダを取り消し、ウィジェットを「無効」にする
                                        runCatching { ReminderScheduler.syncAll(context) }
                                        ModuleRegistry.refreshWidgets()
                                    }
                                },
                            )
                        }
                    }
                }.toTypedArray(),
            )

            SettingsGroup(
                "表示",
                {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("テーマの色", style = MaterialTheme.typography.bodyLarge)
                        Segmented(
                            options = listOf("DYNAMIC" to "壁紙に合わせる", "MANUAL" to "色を選ぶ"),
                            selected = settings.themeColorMode,
                            onSelect = { mode ->
                                updateLook { it.copy(themeColorMode = mode, manualThemeColor = it.manualThemeColor ?: PaletteColors.first().second.toArgb()) }
                            },
                        )
                        if (settings.themeColorMode == "MANUAL") {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaletteColors.forEach { (name, color) ->
                                    val selected = settings.manualThemeColor == color.toArgb()
                                    // 選んだ色は、外側の輪とチェックの印で示す(色だけに頼らない)
                                    Box(
                                        Modifier
                                            .size(48.dp)
                                            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            .padding(if (selected) 5.dp else 0.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .clickable { updateLook { it.copy(manualThemeColor = color.toArgb()) } }
                                            .semantics { contentDescription = if (selected) "$name(選択中)" else name },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        } else {
                            Text(
                                "壁紙に合わせた配色は Android 12 以降で使えます。それより前の端末では標準の配色になります。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("ダークモード", style = MaterialTheme.typography.bodyLarge)
                        Segmented(
                            options = listOf("SYSTEM" to "端末と同じ", "LIGHT" to "ライト", "DARK" to "ダーク"),
                            selected = settings.darkModeMode,
                            onSelect = { mode -> updateLook { it.copy(darkModeMode = mode) } },
                        )
                    }
                },
                {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("週の始まり", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "睡眠の週の平均、飲酒の週の合計、習慣の「週に N 回」が、同じ週で数えられます。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Segmented(
                            options = listOf("MONDAY" to "月曜日", "SUNDAY" to "日曜日", "SATURDAY" to "土曜日"),
                            selected = settings.weekStart,
                            onSelect = { day ->
                                appScope.launch {
                                    SettingsRepo.update(context) { it.copy(weekStart = day) }
                                    ModuleRegistry.refreshWidgets()
                                }
                            },
                        )
                    }
                },
            )

            SettingsGroup("リマインダ", {
                InfoRow(Icons.Outlined.Alarm) {
                    ExactAlarmStatus()
                    NotificationDeniedHint(reminderOn = anyReminder)
                    Text(
                        "リマインダの時刻は、睡眠と習慣のそれぞれの画面で決めます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            })

            SettingsGroup("アプリのロック", {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchRow(
                        title = "開く時に端末のロックの解除を求める",
                        subtitle = "指紋・顔・PIN など、端末に設定してある方法で解除します。端末に画面ロックが無いと働きません。",
                        checked = settings.appLockEnabled,
                        icon = Icons.Outlined.Lock,
                        onChange = { on -> update { it.copy(appLockEnabled = on) } },
                    )
                    if (ModuleId.DRINK in settings.enabled && !settings.appLockEnabled) {
                        Text(
                            "飲酒の記録は人に見られたくない内容になりやすいので、ロックを有効にすることをおすすめします。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 56.dp),
                        )
                    }
                }
            })

            // 自動のバックアップの失敗は、バックアップの画面を開かなくても気づけるよう、ここにも出す
            val backupError = remember(settings.lastAutoBackupAt, settings.backupTreeUri) { AutoBackup.lastError(context) }
            val showError = settings.autoBackupEnabled && backupError != null
            SettingsGroup(
                "記録を守る・振り返る",
                *listOfNotNull<@Composable () -> Unit>(
                    if (showError) {
                        { InfoRow(Icons.Outlined.ErrorOutline) { Text(backupError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }
                    } else {
                        null
                    },
                    { NavRow(Icons.Outlined.Backup, "バックアップ(書き出し・読み込み)", onClick = onOpenBackup) },
                    { NavRow(Icons.Outlined.Insights, "年間の振り返り", onClick = onOpenAnnual) },
                ).toTypedArray(),
            )

            SettingsGroup("このアプリについて", {
                InfoRow(Icons.Outlined.Info) {
                    Text("DailyMeter ${BackupManager.appVersionName(context)}", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "記録はこの端末の中だけに保存されます。通信はしません(通信の権限を持っていません)。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            })
        }
    }
}
