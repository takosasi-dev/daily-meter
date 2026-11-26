// リマインダの登録の決め方。次に鳴らす時刻と、正確なアラームを使うかどうかをここで決める(D-8)。
// 実際の AlarmManager は :app が AlarmPort として渡す。テストでは偽物を渡す(AC-19)。
package io.github.takosasidev.dailymeter.core.reminder

import io.github.takosasidev.dailymeter.core.module.ModuleId
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** [key] はアプリの中で一意。同じ key は同じアラームを指す。 */
data class ReminderSpec(
    val key: String,
    val module: ModuleId,
    val time: LocalTime,
    val days: Set<DayOfWeek>,
    val actionLabels: List<String>,
)

interface AlarmPort {
    fun canScheduleExactAlarms(): Boolean
    fun setExact(key: String, triggerAtMillis: Long)
    fun setInexact(key: String, triggerAtMillis: Long)
    fun cancel(key: String)
}

object ReminderSync {
    /** [now] より後で、いちばん近い発火の時刻。曜日が 1 つも無ければ null。 */
    fun nextTrigger(spec: ReminderSpec, now: Instant, zone: ZoneId): Instant? {
        if (spec.days.isEmpty()) return null
        val today = now.atZone(zone).toLocalDate()
        return (0L..7L).asSequence()
            .map { today.plusDays(it) }
            .filter { it.dayOfWeek in spec.days }
            .map { it.atTime(spec.time).atZone(zone).toInstant() }
            .firstOrNull { it.isAfter(now) }
    }

    /**
     * 全件を登録し直す。前に登録して今は無い物は取り消す。戻り値は、今登録してある key の集合。
     * 正確なアラームの許可が無いときは、正確なアラームの登録を 1 回も呼ばない
     * (許可なしで呼んだときの動きを確かめていないため)。
     */
    fun sync(
        port: AlarmPort,
        specs: List<ReminderSpec>,
        previousKeys: Set<String>,
        now: Instant,
        zone: ZoneId,
    ): Set<String> {
        val exact = port.canScheduleExactAlarms()
        val registered = mutableSetOf<String>()
        specs.forEach { spec ->
            val at = nextTrigger(spec, now, zone) ?: return@forEach
            if (exact) port.setExact(spec.key, at.toEpochMilli()) else port.setInexact(spec.key, at.toEpochMilli())
            registered += spec.key
        }
        (previousKeys - registered).forEach(port::cancel)
        return registered
    }
}
