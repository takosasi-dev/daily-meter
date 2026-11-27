// 睡眠の記録の読み書き。「今すぐ就寝」「起床を記録」と、手で入れた記録の保存・検証・削除。
// 計算(睡眠時間・日)は :core に任せ、ここは DB との出し入れと、書いた後のウィジェットの更新だけ。
package io.github.takosasidev.dailymeter.modules.sleep

import android.content.Context
import io.github.takosasidev.dailymeter.AppDatabase
import io.github.takosasidev.dailymeter.core.day.DayRule
import io.github.takosasidev.dailymeter.core.sleep.Night
import io.github.takosasidev.dailymeter.core.sleep.SleepCalc
import io.github.takosasidev.dailymeter.core.text.MiniJson
import io.github.takosasidev.dailymeter.platform.reminder.ReminderScheduler
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

const val SUGGEST_SLEEP_FACTOR = "sleep.factor"

fun SleepRecordEntity.tags(): List<String> = MiniJson.decodeStrings(factorTags)

/** 起床まで閉じた本睡眠だけを、集計用の形にする。進行中と昼寝は null。 */
fun SleepRecordEntity.toNight(zone: ZoneId): Night? {
    if (sleepType != SLEEP_MAIN || wakeTime == null || durationMinutes == null || day == null) return null
    return Night(
        day = LocalDate.parse(day),
        bedMinuteOfDay = SleepCalc.minuteOfDay(Instant.ofEpochMilli(bedTime), zone),
        wakeMinuteOfDay = SleepCalc.minuteOfDay(Instant.ofEpochMilli(wakeTime), zone),
        durationMinutes = durationMinutes,
        quality = qualityRating,
        tags = tags(),
    )
}

object SleepStore {
    const val ERR_WAKE_BEFORE_BED = "起床の時刻が就寝の時刻より後になるように入れてください。"

    fun dao(context: Context): SleepDao = AppDatabase.get(context).sleepDao()

    suspend fun settings(context: Context): SleepSettingsEntity = dao(context).settings() ?: SleepSettingsEntity()

    suspend fun nights(context: Context): List<Night> = dao(context).all().mapNotNull { it.toNight(Clock.zone()) }

    /**
     * 今の時刻で就寝を始める。進行中の本睡眠がもうあれば 2 件目を作らず、それを返す(D-12)。
     * 戻り値の 2 つ目は、新しく作ったかどうか。
     */
    suspend fun startNow(context: Context): Pair<SleepRecordEntity, Boolean> = oneTap.withLock {
        val dao = dao(context)
        dao.ongoingMain()?.let { return@withLock it to false }
        val now = Clock.now().toEpochMilli()
        val draft = SleepRecordEntity(
            sleepType = SLEEP_MAIN, bedTime = now, wakeTime = null, durationMinutes = null,
            qualityRating = null, factorTags = null, memo = null, createdAt = now, day = null,
        )
        val saved = draft.copy(id = dao.put(draft))
        SleepWidget.refresh(context)
        saved to true
    }

    /** 進行中の本睡眠を、今の時刻で閉じる。進行中が無ければ null。 */
    suspend fun wakeNow(context: Context): SleepRecordEntity? = oneTap.withLock {
        val ongoing = dao(context).ongoingMain() ?: return@withLock null
        val closed = closed(ongoing, Clock.now()) ?: return@withLock null
        dao(context).put(closed)
        SleepWidget.refresh(context)
        closed
    }

    /**
     * 「今すぐ就寝」の 2 度押しや、ショートカットとの重なりを 1 つずつ処理する。
     * 確かめてから書くまでの間に DB の待ちがあるので、重なると両方が「進行中なし」と見て 2 件作る(D-12 に反する)。
     */
    private val oneTap = Mutex()

    /** 起床の時刻を入れて閉じた形にする。起床が就寝より後でなければ null。日は起床の時刻の暦日。 */
    fun closed(record: SleepRecordEntity, wake: Instant): SleepRecordEntity? {
        val minutes = SleepCalc.durationMinutes(Instant.ofEpochMilli(record.bedTime), wake) ?: return null
        return record.copy(
            wakeTime = wake.toEpochMilli(),
            durationMinutes = minutes,
            day = DayRule.sleepDay(wake, Clock.zone()).toString(),
        )
    }

    /**
     * 手で入れた記録を保存する。保存できなければ、画面に出す文を返す(成功なら null)。
     * [wake] が null なら進行中として保存する(本睡眠で、ほかに進行中が無いときだけ)。
     */
    suspend fun save(context: Context, record: SleepRecordEntity, wake: Instant?, tags: List<String>): String? {
        val dao = dao(context)
        val cleanTags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val base = record.copy(
            factorTags = if (cleanTags.isEmpty()) null else MiniJson.encodeStrings(cleanTags),
            memo = record.memo?.trim()?.ifEmpty { null },
        )
        val toSave = if (wake == null) {
            if (base.sleepType != SLEEP_MAIN) return "昼寝は、起きた時刻も入れてください。"
            val other = dao.ongoingMain()
            if (other != null && other.id != base.id) return "進行中の睡眠がもう 1 件あります。先にそちらの起床を記録してください。"
            base.copy(wakeTime = null, durationMinutes = null, day = null)
        } else {
            closed(base, wake) ?: return ERR_WAKE_BEFORE_BED
        }
        dao.put(toSave)
        cleanTags.forEach { SettingsRepo.touchSuggestion(context, SUGGEST_SLEEP_FACTOR, it) }
        SleepWidget.refresh(context)
        return null
    }

    suspend fun delete(context: Context, record: SleepRecordEntity) {
        dao(context).delete(record)
        SleepWidget.refresh(context)
    }

    suspend fun putSettings(context: Context, settings: SleepSettingsEntity) {
        dao(context).putSettings(settings.copy(id = 1))
        // リマインダの ON/OFF や時刻が変わったので、アラームを登録し直す
        runCatching { ReminderScheduler.syncAll(context) }
    }
}
