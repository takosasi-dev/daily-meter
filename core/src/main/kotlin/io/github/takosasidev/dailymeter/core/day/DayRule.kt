// 記録の「日」と「週」の決め方。全モジュールがこの 1 つの日と 1 つの週で数える(D-5・D-6)。
// 日は暦日(0 時区切り)。睡眠は起床の時刻の暦日。保存した後は計算し直さない。
package io.github.takosasidev.dailymeter.core.day

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

object DayRule {
    fun dayOf(instant: Instant, zone: ZoneId): LocalDate = instant.atZone(zone).toLocalDate()

    /** 睡眠は起きた日の記録として数える(23:30 に寝て翌 7:00 に起きたら、翌日の睡眠)。 */
    fun sleepDay(wakeTime: Instant, zone: ZoneId): LocalDate = dayOf(wakeTime, zone)
}

data class WeekRule(val firstDay: DayOfWeek) {
    fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(firstDay))
    fun weekEnd(day: LocalDate): LocalDate = weekStart(day).plusDays(6)

    companion object {
        /** 保存してある名前から作る。読めない値は月曜にする。 */
        fun parse(name: String?): WeekRule =
            WeekRule(runCatching { DayOfWeek.valueOf(name.orEmpty()) }.getOrDefault(DayOfWeek.MONDAY))
    }
}
