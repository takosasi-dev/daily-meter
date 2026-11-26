// アプリの入口。モジュールを登録簿に入れる。画面より先に、通知やウィジェットの受け口から起こされることもあるので、
// 登録は Activity でなくここで行う。
package io.github.takosasidev.dailymeter

import android.app.Application
import io.github.takosasidev.dailymeter.platform.module.ModuleRegistry

class DailyMeterApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ModuleRegistry.all = Modules.create(this)
    }
}
