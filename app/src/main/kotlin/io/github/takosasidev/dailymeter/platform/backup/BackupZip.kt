// バックアップの zip の読み書き(Zip4j)。中身は manifest.json と database/<DB のファイル>(仕様書 §9.5)。
// Android の部品を使わないので、端末なしの単体テストで確かめられる。検証の決まりは :core の BackupFormat。
package io.github.takosasidev.dailymeter.platform.backup

import io.github.takosasidev.dailymeter.core.backup.BackupFormat
import io.github.takosasidev.dailymeter.core.backup.BackupManifest
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayInputStream
import java.io.File

/** 読み取りの結果。パスワードの違いと、読み込んではいけない中身を区別して伝える。 */
sealed interface ZipReadResult {
    data class Ok(val manifest: BackupManifest) : ZipReadResult

    /** 暗号化された zip だが、パスワードが渡されていない。 */
    data object NeedPassword : ZipReadResult
    data object WrongPassword : ZipReadResult

    /** 別のアプリの zip、今より新しい版など。message はそのまま画面に出せる。 */
    data class Incompatible(val message: String) : ZipReadResult
    data class Error(val message: String) : ZipReadResult
}

object BackupZip {
    const val MSG_WRONG_PASSWORD = "パスワードが違います"

    /** [password] が空でなければ AES-256 で暗号化する。 */
    fun write(target: File, dbFile: File, dbName: String, manifestJson: String, password: String?) {
        target.delete() // Zip4j は既にあるファイルに追記するので、必ず作り直す
        val encrypted = !password.isNullOrEmpty()
        val zip = if (encrypted) ZipFile(target, password!!.toCharArray()) else ZipFile(target)
        // 暗号化の指定はエントリごと。全部のエントリに同じ指定を付ける
        fun params(name: String) = ZipParameters().apply {
            fileNameInZip = name
            if (encrypted) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
        zip.use { z ->
            ByteArrayInputStream(manifestJson.toByteArray()).use { z.addStream(it, params(BackupFormat.ENTRY_MANIFEST)) }
            dbFile.inputStream().use { z.addStream(it, params(BackupFormat.ENTRY_DB_DIR + dbName)) }
        }
    }

    /**
     * zip を検証し、中の DB のファイルを [dbOut] に取り出す。Ok 以外のときは [dbOut] を残さない。
     * zip の中の名前をファイルのパスとして使うことは無い(外から来た zip に変な名前があっても、
     * 決めた場所にしか書かない)。
     */
    fun read(zipFile: File, password: String?, currentSchemaVersion: Int, dbOut: File): ZipReadResult {
        dbOut.delete()
        val result = readInto(zipFile, password, currentSchemaVersion, dbOut)
        if (result !is ZipReadResult.Ok) dbOut.delete()
        return result
    }

    private fun readInto(zipFile: File, password: String?, currentSchemaVersion: Int, dbOut: File): ZipReadResult {
        val encrypted = try {
            ZipFile(zipFile).use { it.isEncrypted }
        } catch (e: Exception) {
            return ZipReadResult.Error("バックアップの zip として読み取れませんでした。このアプリの書き出しで作った zip を選び直してください。")
        }
        if (encrypted && password.isNullOrEmpty()) return ZipReadResult.NeedPassword

        try {
            val zip = if (password.isNullOrEmpty()) ZipFile(zipFile) else ZipFile(zipFile, password.toCharArray())
            zip.use { z ->
                val manifestText = z.getFileHeader(BackupFormat.ENTRY_MANIFEST)
                    ?.let { h -> z.getInputStream(h).use { it.readBytes().toString(Charsets.UTF_8) } }
                BackupFormat.validateManifest(manifestText, currentSchemaVersion)?.let { return ZipReadResult.Incompatible(it) }

                val dbHeader = z.fileHeaders.firstOrNull { it.fileName.startsWith(BackupFormat.ENTRY_DB_DIR) && !it.isDirectory }
                    ?: return ZipReadResult.Incompatible(BackupFormat.MSG_BROKEN_DB)
                z.getInputStream(dbHeader).use { input -> dbOut.outputStream().use { input.copyTo(it) } }

                val head = dbOut.inputStream().use { input -> ByteArray(100).also { input.read(it) } }
                BackupFormat.validateDbHeader(head, currentSchemaVersion)?.let { return ZipReadResult.Incompatible(it) }
                return ZipReadResult.Ok(BackupFormat.decode(manifestText!!)!!)
            }
        } catch (e: ZipException) {
            // AES はパスワードの検証で止まる。違うパスワードのまま読み進めて、壊れた記録を入れない
            return if (encrypted) ZipReadResult.WrongPassword else ZipReadResult.Error("バックアップの中身を読み取れませんでした(${e.message})。")
        } catch (e: Exception) {
            return ZipReadResult.Error("バックアップの中身を読み取れませんでした(${e.message ?: e.javaClass.simpleName})。")
        }
    }
}
