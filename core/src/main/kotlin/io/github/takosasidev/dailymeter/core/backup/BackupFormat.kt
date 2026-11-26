// バックアップの zip の中身の決まりと検証(仕様書 §9.5)。zip には DB のファイルと manifest.json が入る。
// 別のアプリの zip と、今より新しい版の zip は読み込まない。古い版は読み込み、Room のマイグレーションで上げる。
package io.github.takosasidev.dailymeter.core.backup

import io.github.takosasidev.dailymeter.core.text.MiniJson

data class BackupManifest(
    val app: String,
    val schemaVersion: Int,
    val appVersion: String,
    val createdAt: String,
    val modules: List<String>,
)

object BackupFormat {
    const val APP = "DailyMeter"
    const val ENTRY_MANIFEST = "manifest.json"
    const val ENTRY_DB_DIR = "database/"

    const val MSG_NOT_OURS = "このアプリのバックアップではありません。DailyMeter の書き出しで作った zip を選び直してください。"
    const val MSG_NEWER = "このアプリより新しい版のバックアップです。アプリを新しい版にしてから読み込んでください。"
    const val MSG_BROKEN_DB = "バックアップの中の記録のファイルが壊れています。読み込みを中止しました。"

    fun encode(m: BackupManifest): String =
        "{" +
            "${MiniJson.quote("app")}:${MiniJson.quote(m.app)}," +
            "${MiniJson.quote("schemaVersion")}:${m.schemaVersion}," +
            "${MiniJson.quote("appVersion")}:${MiniJson.quote(m.appVersion)}," +
            "${MiniJson.quote("createdAt")}:${MiniJson.quote(m.createdAt)}," +
            "${MiniJson.quote("modules")}:${MiniJson.encodeStrings(m.modules)}" +
            "}"

    /** app と schemaVersion が読めなければ null。 */
    fun decode(text: String): BackupManifest? {
        return BackupManifest(
            app = MiniJson.stringField(text, "app") ?: return null,
            schemaVersion = MiniJson.intField(text, "schemaVersion") ?: return null,
            appVersion = MiniJson.stringField(text, "appVersion").orEmpty(),
            createdAt = MiniJson.stringField(text, "createdAt").orEmpty(),
            modules = MiniJson.stringArrayField(text, "modules").orEmpty(),
        )
    }

    /** 読み込んでよければ null。駄目なら、そのまま画面に出せる文。 */
    fun validateManifest(manifestText: String?, currentSchemaVersion: Int): String? {
        val m = manifestText?.let(::decode) ?: return MSG_NOT_OURS
        return when {
            m.app != APP -> MSG_NOT_OURS
            m.schemaVersion < 1 -> MSG_NOT_OURS
            m.schemaVersion > currentSchemaVersion -> MSG_NEWER
            else -> null
        }
    }

    /**
     * SQLite のファイルの先頭 100 バイトから、スキーマの版(user_version)を読む。SQLite でなければ null。
     * manifest.json の自己申告だけに頼らず、DB のファイルそのものでも版を確かめるために使う。
     */
    fun sqliteUserVersion(header: ByteArray): Int? {
        val magic = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        if (header.size < 100 || !header.copyOfRange(0, magic.size).contentEquals(magic)) return null
        return (60..63).fold(0) { acc, i -> (acc shl 8) or (header[i].toInt() and 0xFF) }
    }

    fun validateDbHeader(header: ByteArray, currentSchemaVersion: Int): String? {
        val version = sqliteUserVersion(header) ?: return MSG_BROKEN_DB
        return when {
            version < 1 -> MSG_BROKEN_DB
            version > currentSchemaVersion -> MSG_NEWER
            else -> null
        }
    }
}
