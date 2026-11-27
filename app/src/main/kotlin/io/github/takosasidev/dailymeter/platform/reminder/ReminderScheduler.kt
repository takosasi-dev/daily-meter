// リマインダのアラームの登録と取り消し。AlarmManager を呼ぶのは、アプリの中でここだけ(INV-11)。
// 起動・再起動・許可の変化・設定の変更のたびに、有効なモジュールのリマインダを全件登録し直す(FR-18)。
package io.github.takosasidev.dailymeter.platform.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import io.github.takosasidev.dailymeter.core.reminder.AlarmPort
import io.github.takosasidev.dailymeter.core.reminder.ReminderSpec
import io.github.takosasidev.dailymeter.core.reminder.ReminderSync
import io.github.takosasidev.dailymeter.platform.module.ModuleRegistry
import io.github.takosasidev.dailymeter.platform.settings.Clock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object ReminderScheduler {
    const val ACTION_FIRE = "io.github.takosasidev.dailymeter.action.REMINDER_FIRE"
    const val ACTION_BUTTON = "io.github.takosasidev.dailymeter.action.REMINDER_BUTTON"
    const val EXTRA_KEY = "key"
    const val EXTRA_ACTION = "action"

    private const val PREFS = "reminder_state"
    private const val KEY_REGISTERED = "registeredKeys"

    /** 設定の保存とアラームの発火が重なっても、片方ずつ処理する。 */
    private val mutex = Mutex()

    /** 今 ON のリマインダ(有効なモジュールの分だけ)。 */
    suspend fun currentSpecs(context: Context): List<ReminderSpec> =
        ModuleRegistry.enabled(context).flatMap { module -> runCatching { module.reminders() }.getOrDefault(emptyList()) }

    /** 全件を登録し直す。無効にしたモジュールや、OFF にしたリマインダのアラームと、出ている通知を取り消す。 */
    suspend fun syncAll(context: Context) = mutex.withLock {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getStringSet(KEY_REGISTERED, emptySet()).orEmpty().toSet()
        val port = AndroidAlarmPort(appContext)
        val registered = ReminderSync.sync(port, currentSpecs(appContext), previous, Clock.now(), Clock.zone())
        // 取り消したリマインダの、もう出ている通知も消す(無効にしたモジュールの通知が残り、「達成」を押しても何も起きないのを防ぐ)
        (previous - registered).forEach { Notifier.cancel(appContext, it) }
        prefs.edit().putStringSet(KEY_REGISTERED, registered).apply()
    }

    /** 正確な時刻のアラームを使えるか。Android 12 以降は、利用者が設定で許可しているときだけ。 */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }

    /**
     * 同じ key は同じ PendingIntent になる。PendingIntent の同一性は Intent の action・data・クラスで決まるので、
     * key を data の URI に入れて区別する(extra の違いは同一性に効かない)。
     */
    fun firePendingIntent(context: Context, key: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_FIRE)
                .setData(Uri.Builder().scheme("dailymeter").authority("reminder").appendPath(key).build())
                .putExtra(EXTRA_KEY, key),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

private class AndroidAlarmPort(private val context: Context) : AlarmPort {
    private val alarmManager: AlarmManager? = context.getSystemService(AlarmManager::class.java)

    override fun canScheduleExactAlarms(): Boolean = ReminderScheduler.canScheduleExact(context)

    override fun setExact(key: String, triggerAtMillis: Long) {
        val manager = alarmManager ?: return
        val pending = ReminderScheduler.firePendingIntent(context, key)
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        try {
            if (allowed) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            }
        } catch (e: SecurityException) {
            // 確かめた直後に許可を外された場合。おおよその時刻へ落とす
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    override fun setInexact(key: String, triggerAtMillis: Long) {
        alarmManager?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, ReminderScheduler.firePendingIntent(context, key))
    }

    override fun cancel(key: String) {
        alarmManager?.cancel(ReminderScheduler.firePendingIntent(context, key))
    }
}
