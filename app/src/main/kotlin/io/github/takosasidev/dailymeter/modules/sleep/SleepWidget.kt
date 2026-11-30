// 睡眠のウィジェット。昨夜の睡眠時間(今日の分の本睡眠)と、今週の平均を出す。タップでアプリを開く。
package io.github.takosasidev.dailymeter.modules.sleep

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.color.ColorProviders
import androidx.glance.material3.ColorProviders as m3ColorProviders
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.sleep.SleepCalc
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.widget.WidgetFrame
import io.github.takosasidev.dailymeter.platform.widget.WidgetNote
import io.github.takosasidev.dailymeter.platform.widget.WidgetText
import io.github.takosasidev.dailymeter.ui.theme.widgetSchemes

class SleepWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SleepWidget
}

private data class SleepWidgetData(val enabled: Boolean, val lastNight: String, val weekAverage: String, val colors: ColorProviders?)

object SleepWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // provideContent は戻ってこないので、DB はその前に読み、例外も握る
        val data = runCatching { load(context.applicationContext) }.getOrNull()
        provideContent {
            WidgetFrame(title = "睡眠", enabled = data?.enabled ?: true, loaded = data != null, colors = data?.colors) {
                WidgetText(data?.lastNight.orEmpty(), large = true)
                WidgetNote(data?.weekAverage.orEmpty())
            }
        }
    }

    /** 記録や設定が変わったときに呼ぶ。置いてあるウィジェットを全部描き直す。 */
    suspend fun refresh(context: Context) {
        runCatching { updateAll(context.applicationContext) }
    }

    private suspend fun load(context: Context): SleepWidgetData {
        val app = SettingsRepo.current(context)
        val today = Clock.today()
        val nights = SleepStore.nights(context)
        val todayMinutes = nights.filter { it.day == today }.sumOf { it.durationMinutes }
        // 画面の「今週の平均」と同じ関数で数える(数字が食い違わないように)
        val average = SleepCalc.weekAverageMinutes(nights, today, app.week)
        return SleepWidgetData(
            enabled = ModuleId.SLEEP in app.enabled,
            // 入口の画面と同じく、0 分の記録も「記録あり」として出す
            lastNight = if (nights.any { it.day == today }) "昨夜 ${Format.duration(todayMinutes)}" else "昨夜の記録なし",
            weekAverage = "今週の平均 " + (average?.let { Format.duration(it.toInt()) } ?: "—"),
            colors = widgetSchemes(context, app)?.let { m3ColorProviders(it.first, it.second) },
        )
    }
}
