// 習慣の記録の読み書き。達成の登録・取り消し・数値の加算・フリーズ・メモと気分、節目(バッジ)の付与。
// 判定(連続日数・フリーズの残り・節目)は :core の HabitRule に任せ、ここは DB との出し入れだけ。
package io.github.takosasidev.dailymeter.modules.habit

import android.content.Context
import io.github.takosasidev.dailymeter.AppDatabase
import io.github.takosasidev.dailymeter.core.day.DayRule
import io.github.takosasidev.dailymeter.core.habit.CheckStatus
import io.github.takosasidev.dailymeter.core.habit.DayEntry
import io.github.takosasidev.dailymeter.core.habit.Frequency
import io.github.takosasidev.dailymeter.core.habit.HabitDef
import io.github.takosasidev.dailymeter.core.habit.HabitRule
import io.github.takosasidev.dailymeter.platform.reminder.ReminderScheduler
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate

val HabitEntity.isNumeric: Boolean get() = goalType == GOAL_NUMERIC

/** :core の判定に渡す形。数値目標型で目標の値が無ければ 1 とみなす。習慣を作った日より前は対象にしない。 */
fun HabitEntity.def(): HabitDef = HabitDef(
    startDay = DayRule.dayOf(Instant.ofEpochMilli(createdAt), Clock.zone()),
    frequency = Frequency.parse(frequencyType, frequencyConfig),
    numericTarget = if (isNumeric) goalTargetValue ?: 1.0 else null,
)

fun CheckInEntity.toEntry(): DayEntry =
    DayEntry(CheckStatus.entries.find { it.name == status } ?: CheckStatus.MISSED, numericValue)

/** 1 つの習慣の達成の記録を、日付で引ける形にする。 */
fun List<CheckInEntity>.entriesOf(habitId: Long): Map<LocalDate, DayEntry> =
    filter { it.habitId == habitId }.associate { LocalDate.parse(it.day) to it.toEntry() }

/** 達成を登録した結果。[newMilestones] は、この登録で新しく届いた節目(7・30・100・365 日)。 */
data class CheckResult(val done: Boolean, val streak: Int, val newMilestones: List<Int>)

object HabitStore {
    const val ERR_NO_FREEZE = "今月のフリーズは使い切りました。この日は未達のままになり、連続はここで途切れます。"

    /** 画面・通知・ウィジェットから同時に登録されても、同じ日の行を 2 つ作らないよう 1 つずつ処理する。 */
    private val mutex = Mutex()

    fun dao(context: Context): HabitDao = AppDatabase.get(context).habitDao()

    suspend fun settings(context: Context): HabitSettingsEntity = dao(context).settings() ?: HabitSettingsEntity()

    /** 達成にする・取り消す(チェックのみ型)。数値目標型で達成を消すときにも使う。 */
    suspend fun setDone(context: Context, habit: HabitEntity, day: LocalDate, done: Boolean): CheckResult = mutex.withLock {
        val dao = dao(context)
        val existing = dao.checkIn(habit.id, day.toString())
        if (done) {
            val now = Clock.now().toEpochMilli()
            dao.putCheckIn(
                (existing ?: CheckInEntity(habitId = habit.id, day = day.toString(), status = "", numericValue = null, memo = null, mood = null, completedAt = null))
                    .copy(status = CheckStatus.DONE.name, completedAt = now),
            )
        } else {
            dao.deleteCheckIn(habit.id, day.toString())
        }
        afterChange(context, habit, day)
    }

    /** 数値目標型: その日の 1 行の値に足す(何回入れても行は 1 つ。D-15)。合計が目標以上で達成。 */
    suspend fun addNumeric(context: Context, habit: HabitEntity, day: LocalDate, delta: Double): CheckResult = mutex.withLock {
        val dao = dao(context)
        val existing = dao.checkIn(habit.id, day.toString())
        val total = ((existing?.numericValue ?: 0.0) + delta).coerceAtLeast(0.0)
        dao.putCheckIn(
            (existing ?: CheckInEntity(habitId = habit.id, day = day.toString(), status = "", numericValue = null, memo = null, mood = null, completedAt = null))
                .copy(status = CheckStatus.DONE.name, numericValue = total, completedAt = Clock.now().toEpochMilli()),
        )
        afterChange(context, habit, day)
    }

    /** 未達の日をフリーズにする。その月の残りが無ければ、画面に出す文を返す(成功なら null)。 */
    suspend fun freeze(context: Context, habit: HabitEntity, day: LocalDate): String? = mutex.withLock {
        val dao = dao(context)
        val entries = dao.checkInsOf(habit.id).entriesOf(habit.id)
        if (!HabitRule.canFreeze(habit.streakFreezeAllowedPerMonth, entries, day)) return@withLock ERR_NO_FREEZE
        val existing = dao.checkIn(habit.id, day.toString())
        dao.putCheckIn(
            (existing ?: CheckInEntity(habitId = habit.id, day = day.toString(), status = "", numericValue = null, memo = null, mood = null, completedAt = null))
                .copy(status = CheckStatus.SKIPPED_FREEZE.name),
        )
        HabitWidget.refresh(context)
        null
    }

    /** 達成の記録に、メモと気分(1〜5)を付ける。その日の記録が無ければ何もしない。 */
    suspend fun setNote(context: Context, habit: HabitEntity, day: LocalDate, memo: String, mood: Int?): Unit = mutex.withLock {
        val dao = dao(context)
        val existing = dao.checkIn(habit.id, day.toString()) ?: return@withLock
        dao.putCheckIn(existing.copy(memo = memo.trim().ifEmpty { null }, mood = mood?.takeIf { it in 1..5 }))
    }

    /** 連続日数を数え直し、新しく届いた節目をバッジとして残す。 */
    private suspend fun afterChange(context: Context, habit: HabitEntity, day: LocalDate): CheckResult {
        val dao = dao(context)
        val def = habit.def()
        val entries = dao.checkInsOf(habit.id).entriesOf(habit.id)
        val streak = HabitRule.currentStreak(def, Clock.today(), entries, SettingsRepo.current(context).week)
        val earned = dao.achievementsOf(habit.id).mapNotNull { it.milestoneType.removePrefix(MILESTONE_PREFIX).toIntOrNull() }.toSet()
        val fresh = HabitRule.newMilestones(streak, earned)
        val now = Clock.now().toEpochMilli()
        fresh.forEach { dao.putAchievement(AchievementEntity(habitId = habit.id, milestoneType = MILESTONE_PREFIX + it, achievedAt = now)) }
        HabitWidget.refresh(context)
        return CheckResult(HabitRule.isDone(def, entries[day]), streak, fresh)
    }

    /** 習慣を保存する。新しい習慣は一覧の最後に置く。リマインダが変わるので、アラームを登録し直す。 */
    suspend fun saveHabit(context: Context, habit: HabitEntity): Long {
        val dao = dao(context)
        val toSave = if (habit.id == 0L) habit.copy(sortOrder = (dao.habits().maxOfOrNull { it.sortOrder } ?: -1) + 1) else habit
        val id = dao.putHabit(toSave).let { if (habit.id == 0L) it else habit.id }
        runCatching { ReminderScheduler.syncAll(context) }
        HabitWidget.refresh(context)
        return id
    }

    suspend fun deleteHabit(context: Context, habitId: Long) {
        dao(context).deleteHabit(habitId)
        runCatching { ReminderScheduler.syncAll(context) }
        HabitWidget.refresh(context)
    }

    const val MILESTONE_PREFIX = "STREAK_"
}
