// 睡眠モジュールの口。画面の登録、リマインダ(就寝・起床後の促し)、年間の頁、ウィジェットの更新を土台に渡す。
package io.github.takosasidev.dailymeter.modules.sleep

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.reminder.ReminderSpec
import io.github.takosasidev.dailymeter.core.sleep.SleepCalc
import io.github.takosasidev.dailymeter.platform.module.ReminderContent
import io.github.takosasidev.dailymeter.platform.module.TrackerModule
import io.github.takosasidev.dailymeter.platform.settings.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class SleepModule(private val context: Context) : TrackerModule {
    override val id = ModuleId.SLEEP
    override val label = "睡眠"
    override val icon: ImageVector = Icons.Filled.Bedtime

    override fun entryRoute(): String = ROUTE_HOME

    override fun graph(builder: NavGraphBuilder, nav: NavHostController) {
        builder.composable(ROUTE_HOME) {
            SleepHomeScreen(
                onEdit = { recordId -> nav.navigate("sleep/edit/$recordId") { launchSingleTop = true } },
                onStats = { nav.navigate(ROUTE_STATS) { launchSingleTop = true } },
                onSettings = { nav.navigate(ROUTE_SETTINGS) { launchSingleTop = true } },
            )
        }
        builder.composable("sleep/edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            SleepEditScreen(recordId = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
        }
        builder.composable(ROUTE_STATS) { SleepStatsScreen(onBack = { nav.popBackStack() }) }
        builder.composable(ROUTE_SETTINGS) { SleepSettingsScreen(onBack = { nav.popBackStack() }) }
    }

    override fun routeFor(destination: String): String? = when (destination) {
        DEST_HOME -> ROUTE_HOME
        // ショートカット: 入口の画面を開き、そこで「今すぐ就寝」「起床を記録」を 1 回だけ実行する
        DEST_BED, DEST_WAKE -> {
            pendingAction.value = destination
            ROUTE_HOME
        }
        else -> null
    }

    override suspend fun reminders(): List<ReminderSpec> {
        val s = SleepStore.settings(context)
        val everyDay = DayOfWeek.entries.toSet()
        return buildList {
            parseTime(s.bedtimeReminderTime)?.takeIf { s.bedtimeReminderEnabled }
                ?.let { add(ReminderSpec(KEY_BEDTIME, ModuleId.SLEEP, it, everyDay, emptyList())) }
            parseTime(s.wakeRecordPromptTime)?.takeIf { s.wakeRecordPromptEnabled }
                ?.let { add(ReminderSpec(KEY_WAKE, ModuleId.SLEEP, it, everyDay, emptyList())) }
        }
    }

    override suspend fun shouldNotify(key: String, now: Instant): Boolean {
        val dao = SleepStore.dao(context)
        return when (key) {
            // もう寝ている(進行中の本睡眠がある)なら鳴らさない(D-11)
            KEY_BEDTIME -> SleepCalc.bedtimeReminderShouldNotify(dao.ongoingMainCount())
            // 起床後の促し: まだ起床を記録していないか、今日の分の本睡眠が無いときだけ。くり返しては鳴らさない
            KEY_WAKE -> dao.ongoingMainCount() > 0 ||
                dao.all().none { it.sleepType == SLEEP_MAIN && it.day == Clock.today().toString() }
            else -> false
        }
    }

    override suspend fun reminderContent(key: String): ReminderContent? = when (key) {
        KEY_BEDTIME -> ReminderContent("そろそろ寝る時間です", "タップして、就寝を記録できます。", DEST_HOME)
        KEY_WAKE -> ReminderContent("睡眠の記録", "昨夜の睡眠を記録しましょう。", DEST_HOME)
        else -> null
    }

    override suspend fun onReminderAction(key: String, action: String) = Unit // 睡眠の通知にボタンは無い

    override suspend fun heatValues(from: LocalDate, to: LocalDate): Map<LocalDate, Double> =
        SleepCalc.dailyMinutes(SleepStore.nights(context)).filter { it.day in from..to }.associate { it.day to it.value }

    override suspend fun annualPages(year: Int): List<AnnualPage> =
        SleepCalc.annualPages(SleepStore.nights(context), year, Clock.today())

    override suspend fun recordCountSince(day: LocalDate): Int = SleepStore.dao(context).countSince(day.toString())

    override suspend fun refreshWidget() = SleepWidget.refresh(context)

    companion object {
        const val ROUTE_HOME = "sleep"
        const val ROUTE_STATS = "sleep/stats"
        const val ROUTE_SETTINGS = "sleep/settings"
        const val DEST_HOME = "sleep"
        const val DEST_BED = "sleep_bed"
        const val DEST_WAKE = "sleep_wake"
        const val KEY_BEDTIME = "sleep:bedtime"
        const val KEY_WAKE = "sleep:wake"

        /** ショートカットから頼まれた操作。入口の画面が読んで実行し、null に戻す。 */
        val pendingAction = mutableStateOf<String?>(null)

        fun parseTime(text: String?): LocalTime? = text?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    }
}
