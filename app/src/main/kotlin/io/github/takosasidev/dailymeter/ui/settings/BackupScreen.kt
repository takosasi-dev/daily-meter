// バックアップの画面: 書き出し、読み込み(確認 → 置き換え → 1 回だけ元に戻せる)、自動のバックアップの設定(FR-13〜17)。
// 違うパスワード・新しい版・別のアプリの zip は、今の記録に触れる前に止まる。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.takosasidev.dailymeter.core.backup.AutoBackupRule
import io.github.takosasidev.dailymeter.core.backup.BackupManifest
import io.github.takosasidev.dailymeter.platform.backup.AutoBackup
import io.github.takosasidev.dailymeter.platform.backup.BackupManager
import io.github.takosasidev.dailymeter.platform.backup.BackupZip
import io.github.takosasidev.dailymeter.platform.backup.ZipReadResult
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.module.ModuleRegistry
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.appScope
import io.github.takosasidev.dailymeter.ui.common.ConfirmDialog
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.common.SectionCard
import io.github.takosasidev.dailymeter.ui.common.SwitchRow
import io.github.takosasidev.dailymeter.ui.common.InputDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

@Composable
fun BackupScreen(settings: AppSettingsEntity, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var needRestart by remember { mutableStateOf(false) }
    // 退避や失敗の記録が変わったときに、表示を読み直すための合図
    var refresh by remember { mutableIntStateOf(0) }

    // ---- 書き出し ----
    var exportPassword by rememberSaveable { mutableStateOf("") }
    val createZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupManager.ZIP_MIME)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        // 画面を離れても最後まで書くよう、アプリの寿命のスコープで走らせる
        appScope.launch {
            message = runCatching { BackupManager.exportToUri(context, uri, exportPassword.ifEmpty { null }) }
                .fold({ "書き出しました。" }, { "書き出しに失敗しました(${it.message ?: it.javaClass.simpleName})。" })
            busy = false
        }
    }

    // ---- 読み込み ----
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var askPassword by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<BackupManifest?>(null) }
    var confirmUndo by remember { mutableStateOf(false) }

    fun read(uri: Uri, password: String?) {
        busy = true
        scope.launch {
            when (val result = BackupManager.readBackup(context, uri, password)) {
                is ZipReadResult.Ok -> {
                    askPassword = false
                    confirm = result.manifest
                }
                ZipReadResult.NeedPassword -> {
                    passwordError = null
                    askPassword = true
                }
                ZipReadResult.WrongPassword -> {
                    passwordError = BackupZip.MSG_WRONG_PASSWORD
                    askPassword = true
                }
                is ZipReadResult.Incompatible -> {
                    askPassword = false
                    message = result.message + " 記録は変わっていません。"
                }
                is ZipReadResult.Error -> {
                    askPassword = false
                    message = result.message + " 記録は変わっていません。"
                }
            }
            busy = false
        }
    }

    val openZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importUri = uri
            read(uri, null)
        }
    }

    // ---- 自動のバックアップの保存先 ----
    val openTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (BackupManager.persistTree(context, uri)) {
            appScope.launch { SettingsRepo.update(context) { it.copy(backupTreeUri = uri.toString()) } }
            AutoBackup.setLastError(context, null)
            refresh++
        } else {
            message = "このフォルダを覚えられませんでした。別のフォルダを選んでください。"
        }
    }

    ScreenScaffold(title = "バックアップ", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            if (needRestart) {
                // DB のファイルを差し替えようとした後は、開いている画面が古い DB を見たままになる
                Button(onClick = { BackupManager.restartApp(context) }) { Text("アプリを開き直す") }
            }

            SectionCard("書き出す", shape = groupShape(0, 3)) {
                Text(
                    "睡眠・飲酒・習慣の全部の記録と設定を、1 つの zip にまとめます。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = exportPassword,
                    onValueChange = { exportPassword = it },
                    label = { Text("パスワード(空なら暗号化しない)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (exportPassword.isNotEmpty()) {
                    Text(
                        "パスワードを忘れると、この zip は読み込めなくなります。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    enabled = !busy,
                    onClick = { createZip.launch(AutoBackupRule.fileName(AutoBackupRule.MANUAL_PREFIX, Clock.now(), Clock.zone())) },
                ) { Text("保存先を選んで書き出す") }
            }

            SectionCard("読み込む", shape = groupShape(1, 3)) {
                Text(
                    "今の記録は、バックアップの中身で全部置き換わります。置き換える前に今の記録を退避するので、" +
                        "直後なら 1 回だけ元に戻せます。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    enabled = !busy,
                    onClick = { openZip.launch(arrayOf(BackupManager.ZIP_MIME, "application/octet-stream", "application/x-zip-compressed")) },
                ) { Text("zip を選んで読み込む") }
                val hasUndo = remember(refresh) { BackupManager.hasUndo(context) }
                if (hasUndo) {
                    Text("前の読み込みの直前の記録を退避してあります。", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        // 退避は消すまで残るので、何日も後に押すとその間の記録が消える。押す前に確かめる
                        OutlinedButton(enabled = !busy, onClick = { confirmUndo = true }) { Text("読み込みの前に戻す") }
                        TextButton(onClick = {
                            BackupManager.discardUndo(context)
                            refresh++
                        }) { Text("退避を消す") }
                    }
                }
            }

            SectionCard("自動のバックアップ", shape = groupShape(2, 3)) {
                SwitchRow(
                    title = "アプリを開いた時に自動で取る",
                    subtitle = "前回から決めた日数がたっていれば、開いた時に 1 回だけ取ります。パスワードは付きません。",
                    checked = settings.autoBackupEnabled,
                    onChange = { on -> appScope.launch { SettingsRepo.update(context) { it.copy(autoBackupEnabled = on) } } },
                )
                val treeUri = settings.backupTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                // フォルダの名前は ContentResolver への問い合わせなので、画面のスレッドで待たない。
                // 読み終わるまでは「…」(null だと「読めません」と出てしまう)
                val folder by produceState<String?>("…", settings.backupTreeUri, refresh) {
                    value = treeUri?.let { withContext(Dispatchers.IO) { BackupManager.treeDisplayName(context, it) } }
                }
                Text("保存先: ${folder ?: if (treeUri == null) "決まっていません" else "読めません(選び直してください)"}")
                OutlinedButton(onClick = { openTree.launch(treeUri) }) { Text("保存先のフォルダを選ぶ") }
                Stepper("間隔", settings.autoBackupIntervalDays, "日", 1..90) { v ->
                    appScope.launch { SettingsRepo.update(context) { it.copy(autoBackupIntervalDays = v) } }
                }
                Stepper("残す数", settings.autoBackupKeepCount, "個", 1..30) { v ->
                    appScope.launch { SettingsRepo.update(context) { it.copy(autoBackupKeepCount = v) } }
                }
                Text(
                    "最後に自動で取った日時: " +
                        (settings.lastAutoBackupAt?.let { Instant.ofEpochMilli(it).atZone(Clock.zone()).toLocalDateTime().withNano(0).toString().replace("T", " ") } ?: "まだありません"),
                    style = MaterialTheme.typography.bodySmall,
                )
                val lastError = remember(refresh, settings.lastAutoBackupAt) { AutoBackup.lastError(context) }
                if (settings.autoBackupEnabled && lastError != null) {
                    Text(lastError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (askPassword) {
        var password by remember { mutableStateOf("") }
        InputDialog(
            title = "パスワード",
            confirmLabel = "読み込む",
            confirmEnabled = password.isNotEmpty() && !busy,
            onConfirm = { importUri?.let { read(it, password) } },
            onDismiss = { askPassword = false },
        ) {
            Text("この zip は暗号化されています。書き出した時のパスワードを入れてください。", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("パスワード") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                isError = passwordError != null,
                supportingText = { passwordError?.let { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    confirm?.let { manifest ->
        ConfirmDialog(
            title = "今の記録を置き換えますか",
            // manifest の日時は UTC の ISO の文字。端末の時刻に直して見せる(読めない形ならそのまま出す)
            text = "バックアップの日時: ${
                runCatching {
                    java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
                        .format(Instant.parse(manifest.createdAt).atZone(java.time.ZoneId.systemDefault()))
                }.getOrDefault(manifest.createdAt)
            }\n" +
                "作ったアプリの版: ${manifest.appVersion}(データの形式 v${manifest.schemaVersion})\n" +
                // manifest には SLEEP などの ID で入っている。画面の言葉(睡眠など)に直す。知らない ID はそのまま出す
                "有効だったモジュール: ${
                    manifest.modules.map { id -> ModuleRegistry.all.find { it.id.name == id }?.label ?: id }.joinToString("、").ifEmpty { "なし" }
                }\n\n" +
                "今の記録は全部、このバックアップの中身に置き換わります。置き換えた後、アプリを開き直します。",
            confirmLabel = "置き換える",
            onConfirm = {
                confirm = null
                busy = true
                appScope.launch {
                    val error = BackupManager.restore(context)
                    if (error == null) {
                        BackupManager.restartApp(context)
                    } else {
                        message = "$error 下のボタンで、アプリを開き直してください。"
                        needRestart = true
                    }
                    busy = false
                    refresh++
                }
            },
            onDismiss = {
                confirm = null
                BackupManager.discardStaged(context)
            },
        )
    }

    if (confirmUndo) {
        val takenAt = remember { BackupManager.undoTakenAt(context) }
        ConfirmDialog(
            title = "読み込みの前に戻しますか",
            text = "今の記録を、${
                takenAt?.let {
                    java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm").format(Instant.ofEpochMilli(it).atZone(Clock.zone()))
                } ?: "前の読み込み"
            } に読み込む直前の記録に戻します。それより後に付けた記録は消えます。戻した後、アプリを開き直します。",
            confirmLabel = "戻す",
            onConfirm = {
                confirmUndo = false
                busy = true
                appScope.launch {
                    val error = BackupManager.undoRestore(context)
                    if (error == null) {
                        BackupManager.restartApp(context)
                    } else {
                        message = "$error 下のボタンで、アプリを開き直してください。"
                        needRestart = true
                    }
                    busy = false
                    refresh++
                }
            },
            onDismiss = { confirmUndo = false },
        )
    }
}

@Composable
private fun Stepper(label: String, value: Int, unit: String, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$label: $value $unit", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        // 押したときに形が変わる丸いボタン(大きさは M3 の既定。タップの領域は 48dp を保つ)
        FilledTonalIconButton(enabled = value > range.first, onClick = { onChange(value - 1) }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.Remove, contentDescription = "$label を減らす")
        }
        FilledTonalIconButton(enabled = value < range.last, onClick = { onChange(value + 1) }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.Add, contentDescription = "$label を増やす")
        }
    }
}
