// リマインダの通知を出す所。チャネルはリマインダを持つモジュールごとに 1 つ(D-10)。
// チャネルの重要度は作った後に変えられないので、仮の値を :core の Provisional にまとめてある。
package io.github.takosasidev.dailymeter.platform.reminder

import android.os.Build
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.takosasidev.dailymeter.R
import io.github.takosasidev.dailymeter.core.Provisional
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.reminder.ReminderSpec
import io.github.takosasidev.dailymeter.platform.module.ReminderContent

object Notifier {
    /** ショートカットと通知が Intent に付ける行き先。MainActivity が読んで、モジュールに経路を聞く。 */
    const val EXTRA_DESTINATION = "io.github.takosasidev.dailymeter.DESTINATION"

    private const val CHANNEL_SLEEP = "reminder_sleep"
    private const val CHANNEL_HABIT = "reminder_habit"

    fun canPost(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun channelOf(module: ModuleId): String? = when (module) {
        ModuleId.SLEEP -> CHANNEL_SLEEP
        ModuleId.HABIT -> CHANNEL_HABIT
        ModuleId.DRINK -> null // 飲酒にはリマインダが無い
    }

    /** 同じ key の通知は、前の物を置き換える。 */
    private fun idOf(key: String): Int = key.hashCode()

    @SuppressLint("MissingPermission") // areNotificationsEnabled() で確かめ、失敗も握っている
    fun post(context: Context, spec: ReminderSpec, content: ReminderContent): Boolean = runCatching {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val channel = channelOf(spec.module) ?: return false
        ensureChannels(context)

        // 通知を押して開く画面は、Activity の PendingIntent で作る
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launch.data = Uri.Builder().scheme("dailymeter").authority("open").appendPath(spec.key).build()
        content.destination?.let { launch.putExtra(EXTRA_DESTINATION, it) }
        val open = PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.body))
            .setContentIntent(open)
            .setAutoCancel(true)

        spec.actionLabels.forEach { label ->
            val button = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ReminderReceiver::class.java)
                    .setAction(ReminderScheduler.ACTION_BUTTON)
                    .setData(Uri.Builder().scheme("dailymeter").authority("button").appendPath(spec.key).appendPath(label).build())
                    .putExtra(ReminderScheduler.EXTRA_KEY, spec.key)
                    .putExtra(ReminderScheduler.EXTRA_ACTION, label),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, label, button)
        }

        // 権限が無い端末では SecurityException が飛ぶので、runCatching の内側で呼ぶ
        manager.notify(idOf(spec.key), builder.build())
        true
    }.getOrDefault(false)

    fun cancel(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(idOf(key))
    }

    /** 通知のチャネル。同じ id で作り直しても、利用者が変えた設定は壊れない。 */
    fun ensureChannels(context: Context) {
        // チャネルは Android 8.0(API 26)から。それより前の版には無いので何もしない
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        listOf(
            NotificationChannel(CHANNEL_SLEEP, context.getString(R.string.channel_sleep), importance(Provisional.SLEEP_CHANNEL_IMPORTANCE)),
            NotificationChannel(CHANNEL_HABIT, context.getString(R.string.channel_habit), importance(Provisional.HABIT_CHANNEL_IMPORTANCE)),
        ).forEach(manager::createNotificationChannel)
    }

    private fun importance(value: Provisional.ChannelImportance): Int = when (value) {
        Provisional.ChannelImportance.LOW -> NotificationManager.IMPORTANCE_LOW
        Provisional.ChannelImportance.DEFAULT -> NotificationManager.IMPORTANCE_DEFAULT
        Provisional.ChannelImportance.HIGH -> NotificationManager.IMPORTANCE_HIGH
    }
}
