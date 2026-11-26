// アプリの設定(app_settings の 1 行)の読み書きと、入力の候補の読み書き。
// 画面を離れても書き込みが途中で止まらないよう、書き込みはアプリの寿命のスコープで行う。
package io.github.takosasidev.dailymeter.platform.settings

import android.content.Context
import io.github.takosasidev.dailymeter.AppDatabase
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 画面の寿命に縛られない書き込み用のスコープ(保存してすぐ画面を閉じても、保存は最後まで走る)。 */
val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** 今の時刻と時間帯。記録の「日」は、保存の時点のこの時間帯で決める(D-5)。 */
object Clock {
    fun now(): Instant = Instant.now()
    fun zone(): ZoneId = ZoneId.systemDefault()
    fun today(): LocalDate = LocalDate.now(zone())
}

object SettingsRepo {
    private val mutex = Mutex()

    fun observe(context: Context): Flow<AppSettingsEntity> =
        AppDatabase.get(context).settingsDao().observe().map { it ?: AppSettingsEntity() }

    suspend fun current(context: Context): AppSettingsEntity =
        AppDatabase.get(context).settingsDao().get() ?: AppSettingsEntity()

    /** 読んで書くまでを 1 つずつ行う(2 つの変更が重なって片方が消えないように)。 */
    suspend fun update(context: Context, change: (AppSettingsEntity) -> AppSettingsEntity) = mutex.withLock {
        val dao = AppDatabase.get(context).settingsDao()
        dao.put(change(dao.get() ?: AppSettingsEntity()).copy(id = 1))
    }

    fun suggestions(context: Context, kind: String): Flow<List<String>> =
        AppDatabase.get(context).suggestionDao().observe(kind)

    suspend fun touchSuggestion(context: Context, kind: String, text: String) =
        AppDatabase.get(context).suggestionDao().touch(kind, text, Clock.now().toEpochMilli())
}
