// 飲酒モジュールの口。画面の登録、年間の頁、ウィジェットの更新を土台に渡す。リマインダは無い。
// 量の多さをほめる演出・バッジは、このモジュールのどこにも置かない(INV-8)。
package io.github.takosasidev.dailymeter.modules.drink

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.core.drink.DrinkCalc
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.reminder.ReminderSpec
import io.github.takosasidev.dailymeter.platform.module.ReminderContent
import io.github.takosasidev.dailymeter.platform.module.TrackerModule
import io.github.takosasidev.dailymeter.platform.settings.Clock
import java.time.Instant
import java.time.LocalDate

class DrinkModule(private val context: Context) : TrackerModule {
    override val id = ModuleId.DRINK
    override val label = "飲酒"
    override val icon: ImageVector = Icons.Filled.LocalBar

    override fun entryRoute(): String = ROUTE_HOME

    override fun graph(builder: NavGraphBuilder, nav: NavHostController) {
        builder.composable(ROUTE_HOME) {
            DrinkHomeScreen(
                onEdit = { recordId, day ->
                    newRecordDay.value = day
                    nav.navigate("drink/edit/$recordId") { launchSingleTop = true }
                },
                onStats = { nav.navigate(ROUTE_STATS) { launchSingleTop = true } },
                onSettings = { nav.navigate(ROUTE_SETTINGS) { launchSingleTop = true } },
            )
        }
        builder.composable("drink/edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            DrinkEditScreen(recordId = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
        }
        builder.composable(ROUTE_STATS) { DrinkStatsScreen(onBack = { nav.popBackStack() }) }
        builder.composable(ROUTE_SETTINGS) { DrinkSettingsScreen(onBack = { nav.popBackStack() }) }
    }

    override fun routeFor(destination: String): String? = when (destination) {
        // ショートカット「飲酒を記録」: 今日の日付の新しい記録の画面を開く
        DEST_NEW -> {
            newRecordDay.value = null
            "drink/edit/0"
        }
        else -> null
    }

    override suspend fun reminders(): List<ReminderSpec> = emptyList()
    override suspend fun shouldNotify(key: String, now: Instant): Boolean = false
    override suspend fun reminderContent(key: String): ReminderContent? = null
    override suspend fun onReminderAction(key: String, action: String) = Unit

    override suspend fun heatValues(from: LocalDate, to: LocalDate): Map<LocalDate, Double> =
        DrinkStore.dao(context).all().dayGrams().filter { it.day in from..to }
            .groupBy({ it.day }, { it.value }).mapValues { it.value.sum() }

    override suspend fun annualPages(year: Int): List<AnnualPage> {
        val dao = DrinkStore.dao(context)
        val records = dao.all()
        return DrinkCalc.annualPages(
            records.dayGrams(), records.dayCost(), year, Clock.today(), DrinkStore.startDay(context, records, dao.soberDays()),
        )
    }

    override suspend fun recordCountSince(day: LocalDate): Int = DrinkStore.dao(context).countSince(day.toString())

    override suspend fun refreshWidget() = DrinkWidget.refresh(context)

    companion object {
        const val ROUTE_HOME = "drink"
        const val ROUTE_STATS = "drink/stats"
        const val ROUTE_SETTINGS = "drink/settings"
        const val DEST_NEW = "drink_new"

        /** 新しい記録の画面に渡す日付(カレンダーの日から足すとき)。null なら今日。 */
        val newRecordDay = mutableStateOf<LocalDate?>(null)
    }
}
