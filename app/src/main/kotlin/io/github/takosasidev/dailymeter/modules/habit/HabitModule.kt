// 習慣モジュールの口。画面の登録、習慣ごとのリマインダ、通知からの達成の登録、年間の頁、ウィジェットの更新。
// 通知から達成を登録できるのはチェックのみ型だけ。数値目標型は、通知を押すと入力の画面を開く(D-16)。
package io.github.takosasidev.dailymeter.modules.habit

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.core.annual.AnnualPeriod
import io.github.takosasidev.dailymeter.core.habit.FrequencyType
import io.github.takosasidev.dailymeter.core.habit.HabitRule
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.reminder.ReminderSpec
import io.github.takosasidev.dailymeter.core.streak.DayMark
import io.github.takosasidev.dailymeter.core.streak.Streak
import io.github.takosasidev.dailymeter.platform.module.ReminderContent
import io.github.takosasidev.dailymeter.platform.module.TrackerModule
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

class HabitModule(private val context: Context) : TrackerModule {
    override val id = ModuleId.HABIT
    override val label = "習慣"
    override val icon: ImageVector = Icons.Filled.CheckCircle

    override fun entryRoute(): String = ROUTE_HOME

    override fun graph(builder: NavGraphBuilder, nav: NavHostController) {
        fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
        builder.composable(ROUTE_HOME) {
            HabitHomeScreen(
                onEdit = { habitId -> go("habit/edit/$habitId") },
                onDetail = { habitId -> go("habit/detail/$habitId") },
                onStats = { go(ROUTE_STATS) },
                onManage = { go(ROUTE_MANAGE) },
            )
        }
        builder.composable("habit/edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            HabitEditScreen(habitId = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
        }
        builder.composable("habit/detail/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val habitId = entry.arguments?.getLong("id") ?: 0L
            HabitDetailScreen(habitId = habitId, onEdit = { go("habit/edit/$habitId") }, onBack = { nav.popBackStack() })
        }
        builder.composable(ROUTE_STATS) { HabitStatsScreen(onBack = { nav.popBackStack() }) }
        builder.composable(ROUTE_MANAGE) { HabitManageScreen(onEdit = { habitId -> go("habit/edit/$habitId") }, onBack = { nav.popBackStack() }) }
    }

    override fun routeFor(destination: String): String? {
        if (!destination.startsWith(DEST_PREFIX)) return null
        // 通知から開いた: 入口の画面で、その習慣の入力(数値目標型なら数字の入力)を出す
        pendingHabitId.value = destination.removePrefix(DEST_PREFIX).toLongOrNull()
        return ROUTE_HOME
    }

    override suspend fun reminders(): List<ReminderSpec> =
        HabitStore.dao(context).habits().filter { it.reminderEnabled && !it.isArchived }.flatMap { habit ->
            val frequency = habit.def().frequency
            // 曜日を指定した習慣は、その曜日だけ鳴らす。ほかの頻度は毎日登録して、鳴らすかは発火の時に決める
            val days = if (frequency.type == FrequencyType.WEEKDAYS) frequency.weekdays else DayOfWeek.entries.toSet()
            HabitRule.parseTimes(habit.reminderTimes).map { time ->
                ReminderSpec(
                    key = "$KEY_PREFIX${habit.id}:$time",
                    module = ModuleId.HABIT,
                    time = time,
                    days = days,
                    actionLabels = if (habit.isNumeric) emptyList() else listOf(ACTION_DONE),
                )
            }
        }

    private suspend fun habitOf(key: String): HabitEntity? =
        key.removePrefix(KEY_PREFIX).substringBefore(":").toLongOrNull()?.let { HabitStore.dao(context).habit(it) }

    /** その日が「やる日」なら鳴らす。もう達成していても鳴らす(鳴らさないかどうかは未決: Q-7)。 */
    override suspend fun shouldNotify(key: String, now: Instant): Boolean {
        val habit = habitOf(key) ?: return false
        return !habit.isArchived && HabitRule.isDue(habit.def(), Clock.today())
    }

    override suspend fun reminderContent(key: String): ReminderContent? {
        val habit = habitOf(key) ?: return null
        val body = if (habit.isNumeric) "タップして、今日の分を入力します。" else "「$ACTION_DONE」を押すと、アプリを開かずに記録できます。"
        return ReminderContent(habit.name, body, DEST_PREFIX + habit.id)
    }

    override suspend fun onReminderAction(key: String, action: String) {
        val habit = habitOf(key) ?: return
        if (action == ACTION_DONE && !habit.isNumeric && !habit.isArchived) HabitStore.setDone(context, habit, Clock.today(), done = true)
    }

    /** 日ごとの、達成した習慣の数。 */
    override suspend fun heatValues(from: LocalDate, to: LocalDate): Map<LocalDate, Double> {
        val dao = HabitStore.dao(context)
        val checkIns = dao.checkIns()
        return dao.habits().flatMap { habit ->
            val def = habit.def()
            checkIns.entriesOf(habit.id).filter { (day, entry) -> day in from..to && HabitRule.isDone(def, entry) }.keys
        }.groupingBy { it }.eachCount().mapValues { it.value.toDouble() }
    }

    override suspend fun annualPages(year: Int): List<AnnualPage> {
        val dao = HabitStore.dao(context)
        val checkIns = dao.checkIns()
        val today = Clock.today()
        val week = SettingsRepo.current(context).week
        val from = LocalDate.of(year, 1, 1)
        val to = AnnualPeriod.lastDay(year, today)
        val rows = dao.habits().map { habit ->
            val def = habit.def()
            val marks = HabitRule.marks(def, from, to, today, checkIns.entriesOf(habit.id), week)
            Triple(habit.name, marks.count { it.second == DayMark.DONE }, Streak.longest(marks))
        }
        return HabitRule.annualPages(rows, year, today)
    }

    override suspend fun recordCountSince(day: LocalDate): Int = HabitStore.dao(context).countSince(day.toString())

    override suspend fun refreshWidget() = HabitWidget.refresh(context)

    companion object {
        const val ROUTE_HOME = "habit"
        const val ROUTE_STATS = "habit/stats"
        const val ROUTE_MANAGE = "habit/manage"
        const val DEST_PREFIX = "habit:"
        const val KEY_PREFIX = "habit:"
        const val ACTION_DONE = "達成"

        /** 通知から開いたときに、入口の画面で入力を出す習慣。画面が読んで null に戻す。 */
        val pendingHabitId = mutableStateOf<Long?>(null)
    }
}
