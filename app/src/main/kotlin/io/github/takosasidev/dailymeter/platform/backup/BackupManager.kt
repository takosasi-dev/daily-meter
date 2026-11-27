// バックアップの書き出し・読み込み・退避・元に戻す、と保存先のフォルダの扱い(FR-13〜17)。
// zip の中身は BackupZip、検証の決まりは :core の BackupFormat。ここは Android のファイルと DB の出し入れ。
package io.github.takosasidev.dailymeter.platform.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import io.github.takosasidev.dailymeter.AppDatabase
import io.github.takosasidev.dailymeter.core.backup.AutoBackupRule
import io.github.takosasidev.dailymeter.core.backup.BackupFormat
import io.github.takosasidev.dailymeter.core.backup.BackupManifest
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object BackupManager {
    const val ZIP_MIME = "application/zip"

    private const val STAGED_DB = "restore-staged.db"
    private const val UNDO_DB = "restore-undo.db"

    // ---- 書き出し ----------------------------------------------------------

    /**
     * 今の DB を、書き込みが割り込まない状態で [target] に写す。
     * DB は WAL を使わない設定なので、書き込みのトランザクションを取っている間のファイルはそれだけで完結している。
     */
    private fun snapshotDb(context: Context, target: File) {
        val db = AppDatabase.get(context)
        db.runInTransaction { AppDatabase.file(context).copyTo(target, overwrite = true) }
    }

    /** 今の記録と設定を zip にして [uri] へ書く。[password] が空でなければ暗号化する。 */
    suspend fun exportToUri(context: Context, uri: Uri, password: String?) = withContext(Dispatchers.IO) {
        val tempDb = File.createTempFile("export", ".db", context.cacheDir)
        val tempZip = File.createTempFile("export", AutoBackupRule.ZIP_EXT, context.cacheDir)
        try {
            snapshotDb(context, tempDb)
            val manifest = BackupManifest(
                app = BackupFormat.APP,
                schemaVersion = AppDatabase.VERSION,
                appVersion = appVersionName(context),
                createdAt = Clock.now().toString(),
                modules = ModuleId.entries.filter { it in SettingsRepo.current(context).enabled }.map { it.name },
            )
            BackupZip.write(tempZip, tempDb, AppDatabase.NAME, BackupFormat.encode(manifest), password)
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("保存先を開けませんでした")
            out.use { target -> tempZip.inputStream().use { it.copyTo(target) } }
        } finally {
            tempDb.delete()
            tempZip.delete()
        }
    }

    // ---- 読み込み ----------------------------------------------------------

    private fun stagedDb(context: Context) = File(context.cacheDir, STAGED_DB)
    private fun undoDb(context: Context) = File(context.filesDir, UNDO_DB)

    /**
     * zip を検証して、中の DB を一時の置き場に取り出す。ここではまだ今の記録に触れない
     * (違うパスワード・新しい版・別のアプリの zip は、ここで止まる)。
     */
    suspend fun readBackup(context: Context, uri: Uri, password: String?): ZipReadResult = withContext(Dispatchers.IO) {
        val temp = File.createTempFile("import", AutoBackupRule.ZIP_EXT, context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext ZipReadResult.Error("ファイルを開けませんでした。選び直してください。")
            input.use { src -> FileOutputStream(temp).use { src.copyTo(it) } }
            BackupZip.read(temp, password, AppDatabase.VERSION, stagedDb(context))
        } catch (e: SecurityException) {
            ZipReadResult.Error("ファイルを読む許可がありません。もう一度ファイルを選び直してください。")
        } catch (e: Exception) {
            ZipReadResult.Error("ファイルを読み込めませんでした(${e.message ?: e.javaClass.simpleName})。")
        } finally {
            temp.delete()
        }
    }

    fun discardStaged(context: Context) {
        stagedDb(context).delete()
    }

    /**
     * [readBackup] で取り出した DB で、今の記録を全部置き換える。失敗の理由(成功なら null)を返す。
     * 置き換える前に今の DB を退避し、途中で失敗したら退避から戻す(FR-16)。
     * 成功したら、呼ぶ側がアプリを開き直す(開いている画面は古い DB を見ているため)。
     */
    suspend fun restore(context: Context): String? = withContext(Dispatchers.IO) {
        val staged = stagedDb(context)
        if (!staged.exists()) return@withContext "読み込むバックアップが見つかりません。もう一度ファイルを選んでください。"
        val undo = undoDb(context)
        try {
            snapshotDb(context, undo)
        } catch (e: Exception) {
            staged.delete()
            return@withContext "今の記録を退避できなかったので、読み込みを中止しました(${e.message})。記録は変わっていません。"
        }
        try {
            swapIn(context, staged)
            null
        } catch (e: Exception) {
            // 版が合わない・ファイルが壊れているなどで開けなかった。退避から戻す。
            // 戻すのにも失敗したら、退避は消さない(消すと元の記録がどこにも無くなる。「読み込みの前に戻す」で再び試せる)
            if (runCatching { swapIn(context, undo) }.isSuccess) {
                undo.delete()
                "読み込みに失敗したので、元の記録に戻しました(${e.message ?: e.javaClass.simpleName})。"
            } else {
                "読み込みに失敗し、元の記録にも戻せませんでした(${e.message ?: e.javaClass.simpleName})。" +
                    "元の記録は退避してあります。アプリを開き直してから「読み込みの前に戻す」を押してください。"
            }
        } finally {
            staged.delete()
        }
    }

    fun hasUndo(context: Context): Boolean = undoDb(context).exists()

    fun discardUndo(context: Context) {
        undoDb(context).delete()
    }

    /** 直前の読み込みを 1 回だけ取り消す。使ったら退避を消すので、2 回目は効かない。 */
    suspend fun undoRestore(context: Context): String? = withContext(Dispatchers.IO) {
        val undo = undoDb(context)
        if (!undo.exists()) return@withContext "戻せる退避がありません。"
        try {
            swapIn(context, undo)
            // 使ったら消す(2 回目は効かない)。失敗した時は消さない: 差し替えの途中で DB のファイルが消えていることがあり、
            // 退避だけが元の記録の残りになる
            undo.delete()
            null
        } catch (e: Exception) {
            "元に戻せませんでした(${e.message ?: e.javaClass.simpleName})。退避は残してあるので、開き直してからもう一度試せます。"
        }
    }

    /** 退避を取った時刻(読み込んだ時刻)。退避が無ければ null。 */
    fun undoTakenAt(context: Context): Long? = undoDb(context).takeIf { it.exists() }?.lastModified()

    /**
     * DB のファイルを [source] で置き換えて開き直す。古い版のファイルなら、開く時に Room が移行する。
     * 開けなければ例外を投げる。保存先のフォルダと最後に自動で保存した日時は端末ごとの物なので、今の値を引き継ぐ。
     */
    private suspend fun swapIn(context: Context, source: File) {
        val keep = runCatching { SettingsRepo.current(context) }.getOrNull()
        AppDatabase.closeAndReset()
        val dbFile = AppDatabase.file(context)
        listOf("", "-journal", "-wal", "-shm").forEach { File(dbFile.path + it).delete() }
        source.copyTo(dbFile, overwrite = true)
        try {
            // 開いてみる。版の移行と、表の形の検査がここで走る
            AppDatabase.get(context).openHelper.writableDatabase
            if (keep != null) {
                SettingsRepo.update(context) { it.copy(backupTreeUri = keep.backupTreeUri, lastAutoBackupAt = keep.lastAutoBackupAt) }
            }
        } catch (e: Exception) {
            AppDatabase.closeAndReset()
            throw e
        }
    }

    /** アプリを開き直す。DB のファイルを差し替えた後、全部の画面に新しい DB を見せるため。 */
    fun restartApp(context: Context) {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }

    // ---- 自動のバックアップの保存先のフォルダ -------------------------------
    // androidx.documentfile を足さずに済ませるため、DocumentsContract を直接使う(参照の実物と同じ)。

    /** フォルダを選んだ結果を覚えておく。以後は選び直さなくても書き込める。 */
    fun persistTree(context: Context, treeUri: Uri): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        true
    }.getOrDefault(false)

    /** 許可が生きていて、実際に中を読めるか。フォルダを動かされると、許可は残ったまま読めなくなる。 */
    fun hasTreeAccess(context: Context, treeUri: Uri): Boolean {
        val granted = context.contentResolver.persistedUriPermissions.any { it.uri == treeUri && it.isWritePermission }
        return granted && runCatching { listChildren(context, treeUri) }.isSuccess
    }

    fun treeDisplayName(context: Context, treeUri: Uri): String? = runCatching {
        context.contentResolver.query(
            DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri)),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    /** 覚えてあるフォルダに zip を作って書き出す。失敗は例外で上に投げる(黙って失敗しない)。 */
    suspend fun exportToTree(context: Context, treeUri: Uri, fileName: String, password: String?): Uri =
        withContext(Dispatchers.IO) {
            val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            val target = DocumentsContract.createDocument(context.contentResolver, parent, ZIP_MIME, fileName)
                ?: throw IllegalStateException("保存先のフォルダにファイルを作れませんでした")
            exportToUri(context, target, password)
            target
        }

    /** フォルダの中のファイルの (名前, Uri)。読めなければ例外。 */
    private fun listChildren(context: Context, treeUri: Uri): List<Pair<String, Uri>> {
        val cursor = context.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri)),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        ) ?: throw IllegalStateException("フォルダを読めませんでした")
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    add(name to DocumentsContract.buildDocumentUriUsingTree(treeUri, id))
                }
            }
        }
    }

    /** 残す数を超えた古い自動のバックアップを消す。どれを消すかは :core の AutoBackupRule が決める。 */
    fun pruneAutoBackups(context: Context, treeUri: Uri, keepCount: Int) {
        val children = runCatching { listChildren(context, treeUri) }.getOrDefault(emptyList())
        val victims = AutoBackupRule.toPrune(children.map { it.first }, keepCount).toSet()
        children.filter { it.first in victims }.forEach { (_, uri) ->
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }
    }

    fun appVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "unknown"
}
