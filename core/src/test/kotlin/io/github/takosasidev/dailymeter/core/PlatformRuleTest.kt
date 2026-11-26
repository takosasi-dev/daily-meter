// リマインダの登録の決め方(AC-19)と、バックアップの検証・自動バックアップの判定の単体テスト。
package io.github.takosasidev.dailymeter.core

import io.github.takosasidev.dailymeter.core.backup.AutoBackupRule
import io.github.takosasidev.dailymeter.core.backup.BackupFormat
import io.github.takosasidev.dailymeter.core.backup.BackupManifest
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.reminder.AlarmPort
import io.github.takosasidev.dailymeter.core.reminder.ReminderSpec
import io.github.takosasidev.dailymeter.core.reminder.ReminderSync
import io.github.takosasidev.dailymeter.core.text.MiniJson
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlatformRuleTest {
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(tokyo).toInstant()

    private class FakeAlarmPort(private val exactAllowed: Boolean) : AlarmPort {
        val exact = mutableMapOf<String, Long>()
        val inexact = mutableMapOf<String, Long>()
        val cancelled = mutableListOf<String>()
        override fun canScheduleExactAlarms() = exactAllowed
        override fun setExact(key: String, triggerAtMillis: Long) { exact[key] = triggerAtMillis }
        override fun setInexact(key: String, triggerAtMillis: Long) { inexact[key] = triggerAtMillis }
        override fun cancel(key: String) { cancelled += key }
    }

    private val everyDay = DayOfWeek.entries.toSet()
    private val specs = listOf(
        ReminderSpec("sleep:bedtime", ModuleId.SLEEP, LocalTime.of(23, 0), everyDay, emptyList()),
        ReminderSpec("habit:1:07:00", ModuleId.HABIT, LocalTime.of(7, 0), everyDay, listOf("達成")),
    )

    @Test
    fun withoutPermissionNeverCallsExact() {
        // AC-19: 許可が無いとき、正確なアラームの登録を 1 回も呼ばない
        val port = FakeAlarmPort(exactAllowed = false)
        val keys = ReminderSync.sync(port, specs, emptySet(), at("2026-11-25T12:00:00"), tokyo)
        assertTrue(port.exact.isEmpty())
        assertEquals(specs.map { it.key }.toSet(), port.inexact.keys)
        assertEquals(specs.map { it.key }.toSet(), keys)
    }

    @Test
    fun withPermissionRegistersEverySpecAsExact() {
        // AC-19: 許可があるとき、全部を正確なアラームで登録する
        val port = FakeAlarmPort(exactAllowed = true)
        ReminderSync.sync(port, specs, emptySet(), at("2026-11-25T12:00:00"), tokyo)
        assertTrue(port.inexact.isEmpty())
        assertEquals(at("2026-11-25T23:00:00").toEpochMilli(), port.exact["sleep:bedtime"])
        // 7:00 はもう過ぎているので、明日の 7:00
        assertEquals(at("2026-11-26T07:00:00").toEpochMilli(), port.exact["habit:1:07:00"])
    }

    @Test
    fun removedSpecsAreCancelled() {
        val port = FakeAlarmPort(exactAllowed = true)
        val keys = ReminderSync.sync(port, specs.take(1), setOf("sleep:bedtime", "habit:9:21:00"), at("2026-11-25T12:00:00"), tokyo)
        assertEquals(listOf("habit:9:21:00"), port.cancelled)
        assertEquals(setOf("sleep:bedtime"), keys)
    }

    @Test
    fun nextTriggerRespectsWeekdays() {
        // 2026-11-25 は水曜。月曜だけのリマインダは、次の月曜(11/30)
        val mondayOnly = ReminderSpec("k", ModuleId.HABIT, LocalTime.of(8, 0), setOf(DayOfWeek.MONDAY), emptyList())
        assertEquals(at("2026-11-30T08:00:00"), ReminderSync.nextTrigger(mondayOnly, at("2026-11-25T12:00:00"), tokyo))
        // ちょうどその時刻なら、次の回
        val wed = mondayOnly.copy(days = setOf(DayOfWeek.WEDNESDAY))
        assertEquals(at("2026-12-02T08:00:00"), ReminderSync.nextTrigger(wed, at("2026-11-25T08:00:00"), tokyo))
        assertNull(ReminderSync.nextTrigger(mondayOnly.copy(days = emptySet()), at("2026-11-25T12:00:00"), tokyo))
    }

    // ---- バックアップ ----

    private val manifest = BackupManifest("DailyMeter", 1, "0.1.0", "2026-10-01T12:00:00Z", listOf("SLEEP", "HABIT"))

    @Test
    fun manifestRoundTrips() {
        val text = BackupFormat.encode(manifest)
        assertEquals(
            "{\"app\":\"DailyMeter\",\"schemaVersion\":1,\"appVersion\":\"0.1.0\"," +
                "\"createdAt\":\"2026-10-01T12:00:00Z\",\"modules\":[\"SLEEP\",\"HABIT\"]}",
            text,
        )
        assertEquals(manifest, BackupFormat.decode(text))
        // 空白や改行が入っていても読める
        assertEquals(manifest, BackupFormat.decode(text.replace("\":", "\" : ").replace(",", ",\n")))
    }

    @Test
    fun manifestValidation() {
        assertNull(BackupFormat.validateManifest(BackupFormat.encode(manifest), 1))
        // 古い版は読み込む(Room のマイグレーションで上げる)
        assertNull(BackupFormat.validateManifest(BackupFormat.encode(manifest), 3))
        // 今より新しい版は中止
        assertEquals(BackupFormat.MSG_NEWER, BackupFormat.validateManifest(BackupFormat.encode(manifest.copy(schemaVersion = 2)), 1))
        // 別のアプリ・manifest が無い・壊れている
        assertEquals(BackupFormat.MSG_NOT_OURS, BackupFormat.validateManifest(BackupFormat.encode(manifest.copy(app = "Other")), 1))
        assertEquals(BackupFormat.MSG_NOT_OURS, BackupFormat.validateManifest(null, 1))
        assertEquals(BackupFormat.MSG_NOT_OURS, BackupFormat.validateManifest("こわれた文字列", 1))
    }

    private fun sqliteHeader(userVersion: Int): ByteArray = ByteArray(100).also { h ->
        "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(h)
        h[60] = (userVersion ushr 24).toByte()
        h[61] = (userVersion ushr 16).toByte()
        h[62] = (userVersion ushr 8).toByte()
        h[63] = userVersion.toByte()
    }

    @Test
    fun dbHeaderValidation() {
        assertEquals(258, BackupFormat.sqliteUserVersion(sqliteHeader(258)))
        assertNull(BackupFormat.sqliteUserVersion(ByteArray(100)))
        assertNull(BackupFormat.sqliteUserVersion(ByteArray(10)))
        assertNull(BackupFormat.validateDbHeader(sqliteHeader(1), 1))
        // manifest が古い版を名乗っていても、DB のファイルが新しければ中止
        assertEquals(BackupFormat.MSG_NEWER, BackupFormat.validateDbHeader(sqliteHeader(2), 1))
        assertEquals(BackupFormat.MSG_BROKEN_DB, BackupFormat.validateDbHeader(ByteArray(100), 1))
        assertEquals(BackupFormat.MSG_BROKEN_DB, BackupFormat.validateDbHeader(sqliteHeader(0), 1))
    }

    @Test
    fun miniJsonHandlesQuotes() {
        val list = listOf("カフェイン", "a\"b", "c\\d", "")
        assertEquals(list, MiniJson.decodeStrings(MiniJson.encodeStrings(list)))
        assertTrue(MiniJson.decodeStrings(null).isEmpty())
        assertEquals(listOf(1, 3, 5), MiniJson.ints("{\"weekdays\":[1,3,5]}"))
    }

    @Test
    fun autoBackupRule() {
        val now = Instant.parse("2026-11-25T03:00:00Z")
        assertTrue(AutoBackupRule.isDue(true, null, 7, now))
        assertTrue(AutoBackupRule.isDue(true, Instant.parse("2026-11-18T03:00:00Z"), 7, now))
        assertTrue(!AutoBackupRule.isDue(true, Instant.parse("2026-11-18T03:00:01Z"), 7, now))
        assertTrue(!AutoBackupRule.isDue(false, null, 7, now))
        assertEquals("dailymeter_20261125_120000.zip", AutoBackupRule.fileName(AutoBackupRule.MANUAL_PREFIX, now, tokyo))

        val names = listOf(
            "dailymeter_auto_20261101_000000.zip",
            "dailymeter_auto_20261103_000000.zip",
            "dailymeter_auto_20261102_000000.zip",
            "dailymeter_20261001_000000.zip", // 手動の物には触らない
            "写真.jpg",
        )
        assertEquals(listOf("dailymeter_auto_20261101_000000.zip"), AutoBackupRule.toPrune(names, 2))
        assertTrue(AutoBackupRule.toPrune(names, 5).isEmpty())
    }
}
