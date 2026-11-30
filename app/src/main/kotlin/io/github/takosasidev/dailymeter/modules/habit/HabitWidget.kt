// 習慣のウィジェット。今日の習慣のチェックリストを出し、行を押すとアプリを開かずに達成を記録する。
// 小さくすると、今日の達成の数だけを出す。数値目標型の行は、押すとアプリを開く(数字の入力が要るため)。
package io.github.takosasidev.dailymeter.modules.habit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.material3.ColorProviders as m3ColorProviders
import io.github.takosasidev.dailymeter.ui.theme.widgetSchemes
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.takosasidev.dailymeter.core.habit.HabitRule
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.widget.WidgetFrame
import io.github.takosasidev.dailymeter.platform.widget.WidgetNote
import io.github.takosasidev.dailymeter.platform.widget.WidgetText

class HabitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitWidget
}

private data class HabitLine(val id: Long, val name: String, val done: Boolean, val numeric: Boolean)

private data class HabitWidgetData(val enabled: Boolean, val lines: List<HabitLine>, val colors: ColorProviders?)

private val HabitIdKey = ActionParameters.Key<Long>("habitId")

/** チェックリストに出す行の数。これを超えた分は「ほか N 件」にする。 */
private const val MAX_LINES = 5

/** ウィジェットの行を押した時: その習慣の今日を達成にする(もう達成なら何もしない。押し間違いで消さないため)。 */
class HabitCheckAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val appContext = context.applicationContext
        val habit = parameters[HabitIdKey]?.let { HabitStore.dao(appContext).habit(it) } ?: return
        if (!habit.isNumeric && !habit.isArchived) HabitStore.setDone(appContext, habit, Clock.today(), done = true)
        HabitWidget.refresh(appContext)
    }
}

object HabitWidget : GlanceAppWidget() {
    // 置かれた大きさをそのまま受け取り、小さい時は達成の数だけにする
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // provideContent は戻ってこないので、DB はその前に読み、例外も握る
        val data = runCatching { load(context.applicationContext) }.getOrNull()
        provideContent {
            WidgetFrame(title = "今日の習慣", enabled = data?.enabled ?: true, loaded = data != null, colors = data?.colors) {
                HabitWidgetBody(data?.lines.orEmpty())
            }
        }
    }

    suspend fun refresh(context: Context) {
        runCatching { updateAll(context.applicationContext) }
    }

    private suspend fun load(context: Context): HabitWidgetData {
        val app = SettingsRepo.current(context)
        val dao = HabitStore.dao(context)
        val today = Clock.today()
        // 見るのは今日の行だけ。全期間の行を習慣ごとに読み直さないよう、先に今日の分へ絞る
        val todayKey = today.toString()
        val checkIns = dao.checkIns().filter { it.day == todayKey }
        val lines = dao.habits().filter { !it.isArchived }.mapNotNull { habit ->
            val def = habit.def()
            if (!HabitRule.isDue(def, today)) return@mapNotNull null
            HabitLine(habit.id, habit.name, HabitRule.isDone(def, checkIns.entriesOf(habit.id)[today]), habit.isNumeric)
        }
        return HabitWidgetData(ModuleId.HABIT in app.enabled, lines, widgetSchemes(context, app)?.let { m3ColorProviders(it.first, it.second) })
    }
}

@Composable
private fun HabitWidgetBody(lines: List<HabitLine>) {
    val doneCount = lines.count { it.done }
    if (lines.isEmpty()) {
        WidgetNote("今日やる習慣はありません。")
        return
    }
    WidgetText("$doneCount / ${lines.size} 件 達成", large = true)
    // 高さが足りない時(小さいサイズ)は、数だけ出す
    if (LocalSize.current.height < 110.dp) return
    lines.take(MAX_LINES).forEach { line ->
        val modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp)
        Row(
            // 数値目標型は押してもここでは記録しない(枠のタップでアプリが開く)
            modifier = if (line.numeric || line.done) modifier else modifier.clickable(actionRunCallback<HabitCheckAction>(actionParametersOf(HabitIdKey to line.id))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 色だけに頼らず、達成は ☑、未達は ☐ で区別する。印はテーマの色、済んだ名前は少し退かせる
            Text(
                text = if (line.done) "☑" else "☐",
                style = TextStyle(color = if (line.done) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = 16.sp),
            )
            Text(
                text = line.name,
                style = TextStyle(color = if (line.done) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 14.sp),
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 8.dp),
            )
        }
    }
    if (lines.size > MAX_LINES) WidgetNote("ほか ${lines.size - MAX_LINES} 件")
}
