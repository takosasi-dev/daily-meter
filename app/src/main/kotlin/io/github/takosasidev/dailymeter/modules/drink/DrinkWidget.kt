// 飲酒のウィジェット。今週の純アルコール量の合計と、飲まない日の連続を出す。タップでアプリを開く。
package io.github.takosasidev.dailymeter.modules.drink

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.color.ColorProviders
import androidx.glance.material3.ColorProviders as m3ColorProviders
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.drink.DrinkCalc
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.widget.WidgetFrame
import io.github.takosasidev.dailymeter.platform.widget.WidgetNote
import io.github.takosasidev.dailymeter.platform.widget.WidgetText
import io.github.takosasidev.dailymeter.ui.theme.widgetSchemes

class DrinkWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DrinkWidget
}

private data class DrinkWidgetData(val enabled: Boolean, val week: String, val streak: String?, val colors: ColorProviders?)

object DrinkWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // provideContent は戻ってこないので、DB はその前に読み、例外も握る
        val data = runCatching { load(context.applicationContext) }.getOrNull()
        provideContent {
            WidgetFrame(title = "飲酒", enabled = data?.enabled ?: true, loaded = data != null, colors = data?.colors) {
                WidgetText(data?.week.orEmpty(), large = true)
                data?.streak?.let { WidgetNote(it) }
            }
        }
    }

    suspend fun refresh(context: Context) {
        runCatching { updateAll(context.applicationContext) }
    }

    private suspend fun load(context: Context): DrinkWidgetData {
        val app = SettingsRepo.current(context)
        val dao = DrinkStore.dao(context)
        val records = dao.all()
        val today = Clock.today()
        // 画面の「今週」と同じ関数で数える(数字が食い違わないように)
        val weekGrams = DrinkCalc.weekGrams(records.dayGrams(), today, app.week)
        val streak = if (DrinkStore.settings(context).soberDayStreakEnabled) {
            DrinkCalc.soberStreak(today, records.drinkDays(), DrinkStore.startDay(context, records, dao.soberDays()))
        } else {
            null
        }
        return DrinkWidgetData(
            enabled = ModuleId.DRINK in app.enabled,
            week = "今週 ${Format.grams(weekGrams)}",
            streak = streak?.let { "飲まない日 $it 日連続" },
            colors = widgetSchemes(context, app)?.let { m3ColorProviders(it.first, it.second) },
        )
    }
}
