// バックアップの zip の読み書きのテスト(端末なしで走る)。パスワードの違い・新しい版・別のアプリの zip を、
// 中の DB を取り出さずに止めることを確かめる(仕様書の AC-15 のうち、zip の層の分)。
package io.github.takosasidev.dailymeter

import io.github.takosasidev.dailymeter.core.backup.BackupFormat
import io.github.takosasidev.dailymeter.core.backup.BackupManifest
import io.github.takosasidev.dailymeter.platform.backup.BackupZip
import io.github.takosasidev.dailymeter.platform.backup.ZipReadResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupZipTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val manifest = BackupManifest("DailyMeter", 1, "0.1.0", "2026-10-01T12:00:00Z", listOf("SLEEP", "DRINK", "HABIT"))

    /** SQLite のファイルに見える中身(先頭の 100 バイトに印と版、その後ろに適当なデータ)。 */
    private fun fakeDb(userVersion: Int): File = temp.newFile().apply {
        val bytes = ByteArray(4096) { (it % 251).toByte() }
        "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(bytes)
        bytes[60] = 0
        bytes[61] = 0
        bytes[62] = 0
        bytes[63] = userVersion.toByte()
        writeBytes(bytes)
    }

    private fun zipOf(db: File, m: BackupManifest = manifest, password: String? = null): File =
        File(temp.root, "backup-${System.nanoTime()}.zip").also {
            BackupZip.write(it, db, "dailymeter.db", BackupFormat.encode(m), password)
        }

    private fun out() = File(temp.root, "out-${System.nanoTime()}.db")

    @Test
    fun roundTripWithoutPassword() {
        val db = fakeDb(1)
        val out = out()
        val result = BackupZip.read(zipOf(db), null, 1, out)
        assertEquals(ZipReadResult.Ok(manifest), result)
        assertArrayEquals(db.readBytes(), out.readBytes())
    }

    @Test
    fun roundTripWithPassword() {
        val db = fakeDb(1)
        val zip = zipOf(db, password = "ひみつ123")
        val out = out()
        assertEquals(ZipReadResult.Ok(manifest), BackupZip.read(zip, "ひみつ123", 1, out))
        assertArrayEquals(db.readBytes(), out.readBytes())
    }

    @Test
    fun encryptedZipAsksForPassword() {
        val out = out()
        assertEquals(ZipReadResult.NeedPassword, BackupZip.read(zipOf(fakeDb(1), password = "pw"), null, 1, out))
        assertFalse(out.exists())
    }

    @Test
    fun wrongPasswordIsRejectedAndNothingIsExtracted() {
        val out = out()
        assertEquals(ZipReadResult.WrongPassword, BackupZip.read(zipOf(fakeDb(1), password = "pw"), "ちがう", 1, out))
        assertFalse(out.exists())
    }

    @Test
    fun newerSchemaIsRejected() {
        val out = out()
        val result = BackupZip.read(zipOf(fakeDb(2), manifest.copy(schemaVersion = 2)), null, 1, out)
        assertEquals(ZipReadResult.Incompatible(BackupFormat.MSG_NEWER), result)
        assertFalse(out.exists())
    }

    @Test
    fun dbNewerThanManifestClaimsIsRejected() {
        // manifest は版 1 を名乗るが、中の DB は版 2
        val out = out()
        assertEquals(ZipReadResult.Incompatible(BackupFormat.MSG_NEWER), BackupZip.read(zipOf(fakeDb(2)), null, 1, out))
        assertFalse(out.exists())
    }

    @Test
    fun olderSchemaIsAccepted() {
        // 古い版の zip は読み込む(開く時に Room が移行する)
        val out = out()
        assertTrue(BackupZip.read(zipOf(fakeDb(1)), null, 3, out) is ZipReadResult.Ok)
        assertTrue(out.exists())
    }

    @Test
    fun otherAppsZipIsRejected() {
        val out = out()
        val result = BackupZip.read(zipOf(fakeDb(1), manifest.copy(app = "SomethingElse")), null, 1, out)
        assertEquals(ZipReadResult.Incompatible(BackupFormat.MSG_NOT_OURS), result)
        assertFalse(out.exists())
    }

    @Test
    fun brokenFilesAreRejected() {
        val notZip = temp.newFile().apply { writeText("zip ではないファイル") }
        assertTrue(BackupZip.read(notZip, null, 1, out()) is ZipReadResult.Error)

        val notDb = temp.newFile().apply { writeBytes(ByteArray(200)) }
        assertEquals(ZipReadResult.Incompatible(BackupFormat.MSG_BROKEN_DB), BackupZip.read(zipOf(notDb), null, 1, out()))
    }
}
