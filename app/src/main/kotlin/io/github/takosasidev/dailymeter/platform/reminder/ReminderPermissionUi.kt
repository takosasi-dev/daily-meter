// リマインダの許可まわりの画面の部品。通知の許可は、最初にリマインダを ON にしたときに求める(D-9)。
// 正確なアラームの許可が無いときは、時刻がずれることを知らせて、許可の画面へのボタンを出す(FR-19)。
package io.github.takosasidev.dailymeter.platform.reminder

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** 設定の画面から戻ってきたときに、許可の状態を読み直すための合図。画面が前に出るたびに 1 増える。 */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return tick
}

/**
 * リマインダを ON にしたときに呼ぶ関数を返す。通知がまだ許可されていなければ、許可のダイアログを出す
 * (Android 13 以降だけ。それより前は許可が要らない)。
 */
@Composable
fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifier.canPost(context)) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** リマインダが ON なのに通知が許可されていないとき、その横に出す(FR-20)。 */
@Composable
fun NotificationDeniedHint(reminderOn: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val denied = remember(tick, reminderOn) { reminderOn && !Notifier.canPost(context) }
    if (!denied) return
    Column(modifier) {
        Text(
            "通知が許可されていません。このままではリマインダが表示されません。",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
            modifier = Modifier.padding(top = 4.dp),
        ) { Text("通知の設定を開く") }
    }
}

/** 正確なアラームの許可の有無。設定の画面に出す(FR-19)。 */
@Composable
fun ExactAlarmStatus(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val allowed = remember(tick) { ReminderScheduler.canScheduleExact(context) }
    Column(modifier) {
        if (allowed) {
            Text("正確なアラーム: 許可されています。リマインダは決めた時刻に鳴ります。", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                "正確なアラーム: 許可されていません。リマインダの時刻がずれることがあります" +
                    "(省電力の制限が無ければ、決めた時刻から 1 時間以内に鳴ります)。",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    modifier = Modifier.padding(top = 4.dp),
                ) { Text("許可の画面を開く") }
            }
        }
    }
}
