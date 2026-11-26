// 自動のバックアップ。アプリを開いたときに 1 回だけ確かめる方式(裏で定期的に動く仕組みは使わない。FR-15)。
// 失敗は黙って捨てず、理由を残してバックアップの画面に出す。自動の物にはパスワードを付けない。
package io.github.takosasidev.dailymeter.platform.backup

import android.content.Context
import android.net.Uri
import io.github.takosasidev.dailymeter.core.backup.AutoBackupRule
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

object AutoBackup {
    const val ERR_NO_FOLDER = "自動バックアップに失敗しました。保存先のフォルダが決まっていません。フォルダを選んでください。"
    const val ERR_NO_ACCESS =
        "自動バックアップに失敗しました。保存先のフォルダを読み書きできません(動かしたか消した可能性があります)。" +
            "フォルダを選び直してください。"

    private const val PREFS = "backup_state"
    private const val KEY_LAST_ERROR = "lastAutoBackupError"

    /** 直近の失敗の理由。設定の表に列が無いので、端末ごとの小さな置き場に持つ(バックアップには入れない)。 */
    fun lastError(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_ERROR, null)

    fun setLastError(context: Context, message: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (message == null) remove(KEY_LAST_ERROR) else putString(KEY_LAST_ERROR, message)
        }.apply()
    }

    suspend fun runIfDue(context: Context) = withContext(Dispatchers.IO) {
        val settings = SettingsRepo.current(context)
        val now = Clock.now()
        val last = settings.lastAutoBackupAt?.let(Instant::ofEpochMilli)
        if (!AutoBackupRule.isDue(settings.autoBackupEnabled, last, settings.autoBackupIntervalDays, now)) return@withContext

        val treeUri = settings.backupTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (treeUri == null) {
            setLastError(context, ERR_NO_FOLDER)
            return@withContext
        }
        if (!BackupManager.hasTreeAccess(context, treeUri)) {
            setLastError(context, ERR_NO_ACCESS)
            return@withContext
        }
        try {
            val name = AutoBackupRule.fileName(AutoBackupRule.AUTO_PREFIX, now, Clock.zone())
            BackupManager.exportToTree(context, treeUri, name, password = null)
            // 間隔を何回分も過ぎていても、次の基準は今の時刻。開くたびに何本も取り続けない
            SettingsRepo.update(context) { it.copy(lastAutoBackupAt = now.toEpochMilli()) }
            BackupManager.pruneAutoBackups(context, treeUri, settings.autoBackupKeepCount)
            setLastError(context, null)
        } catch (e: Exception) {
            setLastError(context, "自動バックアップに失敗しました(${e.message ?: e.javaClass.simpleName})。保存先を確かめてください。")
        }
    }
}
