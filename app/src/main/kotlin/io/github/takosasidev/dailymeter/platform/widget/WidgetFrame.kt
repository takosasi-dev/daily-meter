// ウィジェットの共通の枠(背景・角丸・タップでアプリを開く)。中身は各モジュールが描く(FR-22)。
// 無効にしたモジュールのウィジェットには「無効」と出す。
package io.github.takosasidev.dailymeter.platform.widget

import android.os.Build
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
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle

/**
 * [loaded] が false なら読み込みの失敗、[enabled] が false ならモジュールが無効。
 * [colors] はアプリと同じ配色(null なら Glance の、壁紙に合わせた色)。
 */
@Composable
fun WidgetFrame(title: String, enabled: Boolean, loaded: Boolean, colors: ColorProviders?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
    GlanceTheme(colors = colors ?: GlanceTheme.colors) {
        var modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .padding(horizontal = 16.dp, vertical = 10.dp)
        // 角は、ホーム画面のほかのウィジェットと同じ丸み(Android 12 以降。それより前は角丸そのものが効かない)
        modifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            modifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
        } else {
            modifier.cornerRadius(16.dp)
        }
        if (launch != null) modifier = modifier.clickable(actionStartActivity(launch))
        // 高く置かれた時も上に寄せず、中ほどに置く
        Column(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            WidgetTitle(title)
            when {
                !loaded -> WidgetNote("読み込めませんでした。タップしてアプリを開いてください。")
                !enabled -> WidgetNote("無効(設定でこのモジュールを有効にすると表示します)")
                else -> content()
            }
        }
    }
}

/** 枠の上の小さな見出し。テーマの色で、何のウィジェットかを示す。 */
@Composable
private fun WidgetTitle(text: String) {
    Text(
        text = text,
        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
}

@Composable
fun WidgetText(text: String, bold: Boolean = false, large: Boolean = false) {
    Text(
        text = text,
        style = TextStyle(
            color = GlanceTheme.colors.onSurface,
            fontSize = if (large) 20.sp else 13.sp,
            fontWeight = if (bold || large) FontWeight.Bold else FontWeight.Normal,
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
