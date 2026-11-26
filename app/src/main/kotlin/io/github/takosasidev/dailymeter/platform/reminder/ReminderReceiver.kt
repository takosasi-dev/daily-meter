// アラームの発火と通知のアクションボタンの受け口、再起動の後の登録し直し、正確なアラームの許可の変化の受け口。
// 受け口の中から画面は開かない(Android 12 以降はできない。画面を開く通知は Activity の PendingIntent で作る。INV-10)。
package io.github.takosasidev.dailymeter.platform.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.takosasidev.dailymeter.platform.module.ModuleRegistry
import io.github.takosasidev.dailymeter.platform.settings.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** onReceive は同期の関数だが DB を読むので、goAsync() で猶予をもらって IO のスレッドで処理する。 */
private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        runCatching { block() }
        pending.finish()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val key = intent.getStringExtra(ReminderScheduler.EXTRA_KEY) ?: return
        when (intent.action) {
            ReminderScheduler.ACTION_FIRE -> async {
                // 鳴らすかどうかは、発火した今の時点でモジュールに聞く(D-11)
                val spec = ReminderScheduler.currentSpecs(appContext).find { it.key == key }
                val module = spec?.let { ModuleRegistry.of(it.module) }
                if (spec != null && module != null && module.shouldNotify(key, Clock.now())) {
                    module.reminderContent(key)?.let { Notifier.post(appContext, spec, it) }
                }
                // 鳴らしても鳴らさなくても、次の 1 回分を登録する
                ReminderScheduler.syncAll(appContext)
            }
            ReminderScheduler.ACTION_BUTTON -> async {
                val action = intent.getStringExtra(ReminderScheduler.EXTRA_ACTION).orEmpty()
                val module = ModuleRegistry.all.find { m -> m.reminders().any { it.key == key } }
                if (module != null && ModuleRegistry.isEnabled(appContext, module.id)) {
                    module.onReminderAction(key, action)
                    module.refreshWidget()
                }
                Notifier.cancel(appContext, key)
            }
        }
    }
}

/** 再起動・時計や時間帯の変更・アプリの更新のあと。端末の電源を切るとアラームは全部消える。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED) return
        val appContext = context.applicationContext
        async {
            ReminderScheduler.syncAll(appContext)
            ModuleRegistry.refreshWidgets()
        }
    }

    private companion object {
        val HANDLED = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}

/** 正確なアラームの許可が与えられたとき。全件を正確なアラームで登録し直す。 */
class ExactAlarmPermissionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED") return
        val appContext = context.applicationContext
        async { ReminderScheduler.syncAll(appContext) }
    }
}
