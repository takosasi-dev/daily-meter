// 載せるモジュールの一覧。後からモジュールを足すときは、ここに 1 行足す(仕様書 §9.7)。
// 有効か無効かは、設定(app_settings.enabledModules)で決まる。
package io.github.takosasidev.dailymeter

import android.content.Context
import io.github.takosasidev.dailymeter.modules.drink.DrinkModule
import io.github.takosasidev.dailymeter.modules.habit.HabitModule
import io.github.takosasidev.dailymeter.modules.sleep.SleepModule
import io.github.takosasidev.dailymeter.platform.module.TrackerModule

object Modules {
    fun create(context: Context): List<TrackerModule> = listOf(
        SleepModule(context),
        DrinkModule(context),
        HabitModule(context),
    )
}
