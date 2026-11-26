// モジュール(睡眠・飲酒・習慣)が共通の土台に見せる口と、その登録簿。
// 土台はこの口だけを通してモジュールを呼び、モジュールの中身を知らない(INV-6)。
package io.github.takosasidev.dailymeter.platform.module

import android.content.Context
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.reminder.ReminderSpec
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import java.time.Instant
import java.time.LocalDate

/** 通知に出す文。[destination] は、通知を押したときに開く先([TrackerModule.routeFor] に渡す)。 */
data class ReminderContent(val title: String, val body: String, val destination: String?)

interface TrackerModule {
    val id: ModuleId
    val label: String
    val icon: ImageVector

    /** 下のナビの入口の画面。 */
    fun entryRoute(): String

    /** このモジュールの画面を登録する。 */
    fun graph(builder: NavGraphBuilder, nav: NavHostController)

    /** ショートカットや通知が指す行き先を、画面の経路に直す。自分の物でなければ null。 */
    fun routeFor(destination: String): String?

    /** 今 ON のリマインダの全部。 */
    suspend fun reminders(): List<ReminderSpec>

    /** 発火した時に、本当に鳴らすか(D-11)。 */
    suspend fun shouldNotify(key: String, now: Instant): Boolean

    suspend fun reminderContent(key: String): ReminderContent?

    /** 通知のアクションボタンが押された(FR-21)。 */
    suspend fun onReminderAction(key: String, action: String)

    suspend fun heatValues(from: LocalDate, to: LocalDate): Map<LocalDate, Double>

    suspend fun annualPages(year: Int): List<AnnualPage>

    /** その日から後の記録の件数。使っていないモジュールの案内に使う(R-5)。 */
    suspend fun recordCountSince(day: LocalDate): Int

    suspend fun refreshWidget()
}

object ModuleRegistry {
    /** アプリの起動の時に、組み立ての層が入れる。 */
    @Volatile
    var all: List<TrackerModule> = emptyList()

    fun of(id: ModuleId): TrackerModule? = all.find { it.id == id }

    suspend fun enabled(context: Context): List<TrackerModule> {
        val ids = SettingsRepo.current(context).enabled
        return all.filter { it.id in ids }
    }

    suspend fun isEnabled(context: Context, id: ModuleId): Boolean = id in SettingsRepo.current(context).enabled

    suspend fun refreshWidgets() {
        all.forEach { runCatching { it.refreshWidget() } }
    }
}
