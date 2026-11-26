// ウィジェットの共通の枠(背景・角丸・タップでアプリを開く)。中身は各モジュールが描く(FR-22)。
// 無効にしたモジュールのウィジェットには「無効」と出す。
package io.github.takosasidev.dailymeter.platform.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle

/** [loaded] が false なら読み込みの失敗、[enabled] が false ならモジュールが無効。 */
@Composable
fun WidgetFrame(title: String, enabled: Boolean, loaded: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
    GlanceTheme {
        var modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(16.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
        if (launch != null) modifier = modifier.clickable(actionStartActivity(launch))
        Column(modifier = modifier) {
            WidgetText(title, bold = true)
            when {
                !loaded -> WidgetNote("読み込めませんでした。タップしてアプリを開いてください。")
                !enabled -> WidgetNote("無効(設定でこのモジュールを有効にすると表示します)")
                else -> content()
            }
        }
    }
}

@Composable
fun WidgetText(text: String, bold: Boolean = false, large: Boolean = false) {
    Text(
        text = text,
        style = TextStyle(
            color = GlanceTheme.colors.onSurface,
            fontSize = if (large) 18.sp else 13.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        ),
        maxLines = 1,
    )
}

@Composable
fun WidgetNote(text: String) {
    Text(
        text = text,
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
        maxLines = 2,
    )
}
