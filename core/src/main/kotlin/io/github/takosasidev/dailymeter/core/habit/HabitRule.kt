// 習慣の判定。頻度の 4 種、その日の達成・対象外・未達、連続日数、フリーズ、節目、達成率、傾向の文。
// 連続日数は「対象の日」だけで数える。対象外の日とフリーズの日は連続を切らないが、日数にも数えない。
package io.github.takosasidev.dailymeter.core.habit

import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.Provisional
import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.core.annual.AnnualPeriod
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.insight.InsightRule
import io.github.takosasidev.dailymeter.core.streak.DayMark
import io.github.takosasidev.dailymeter.core.streak.Streak
import io.github.takosasidev.dailymeter.core.text.MiniJson
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class FrequencyType(val label: String) {
    DAILY("毎日"), WEEKDAYS("曜日を指定"), TIMES_PER_WEEK("週に N 回"), INTERVAL_DAYS("X 日おき")
}

enum class CheckStatus { DONE, SKIPPED_FREEZE, MISSED }

/** 頻度の設定。DB には種別の名前と JSON の文字列(frequencyConfig)で入る。 */
data class Frequency(
    val type: FrequencyType,
    val weekdays: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val timesPerWeek: Int = 1,
    val intervalDays: Int = 1,
) {
    fun encodeConfig(): String = when (type) {
        FrequencyType.DAILY -> "{}"
        FrequencyType.WEEKDAYS -> "{\"weekdays\":[${weekdays.map { it.value }.sorted().joinToString(",")}]}"
        FrequencyType.TIMES_PER_WEEK -> "{\"times\":$timesPerWeek}"
        FrequencyType.INTERVAL_DAYS -> "{\"interval\":$intervalDays}"
    }

    fun describe(): String = when (type) {
        FrequencyType.DAILY -> "毎日"
        FrequencyType.WEEKDAYS -> DayOfWeek.entries.filter { it in weekdays }.joinToString("・") { WEEKDAY_LABELS[it.value - 1] }
        FrequencyType.TIMES_PER_WEEK -> "週に $timesPerWeek 回"
        FrequencyType.INTERVAL_DAYS -> "$intervalDays 日おき"
    }

    companion object {
        val WEEKDAY_LABELS = listOf("月", "火", "水", "木", "金", "土", "日")

        /** 読めない値は「毎日」にする。 */
        fun parse(typeName: String, config: String?): Frequency {
            val type = FrequencyType.entries.find { it.name == typeName } ?: FrequencyType.DAILY
            val ints = MiniJson.ints(config)
            return when (type) {
                FrequencyType.DAILY -> Frequency(type)
                FrequencyType.WEEKDAYS -> Frequency(
                    type,
                    weekdays = ints.filter { it in 1..7 }.map { DayOfWeek.of(it) }.toSet().ifEmpty { DayOfWeek.entries.toSet() },
                )
                FrequencyType.TIMES_PER_WEEK -> Frequency(type, timesPerWeek = (ints.firstOrNull() ?: 1).coerceIn(1, 7))
                FrequencyType.INTERVAL_DAYS -> Frequency(type, intervalDays = (ints.firstOrNull() ?: 1).coerceAtLeast(1))
            }
        }
    }
}

/** 判定に要る習慣の定義。[numericTarget] が null ならチェックのみ型。 */
data class HabitDef(val startDay: LocalDate, val frequency: Frequency, val numericTarget: Double?)

data class DayEntry(val status: CheckStatus, val numericValue: Double?)

object HabitRule {
    val MILESTONES = listOf(7, 30, 100, 365)

    /** リマインダの時刻の JSON(["07:00","21:00"])を読む。読めない物は捨てる。 */
    fun parseTimes(json: String?): List<LocalTime> =
        MiniJson.decodeStrings(json).mapNotNull { runCatching { LocalTime.parse(it) }.getOrNull() }.distinct().sorted()

    fun encodeTimes(times: List<LocalTime>): String =
        MiniJson.encodeStrings(times.distinct().sorted().map { Format.clock(it.hour * 60 + it.minute) })

    /** 数値目標型は、その日の合計が目標以上で達成。 */
    fun isDone(def: HabitDef, entry: DayEntry?): Boolean = when {
        entry == null || entry.status != CheckStatus.DONE -> false
        def.numericTarget == null -> true
        else -> (entry.numericValue ?: 0.0) >= def.numericTarget
    }

    /** その日が「やる日」か。週に N 回は、どの日にやってもよいので毎日が候補。 */
    fun isDue(def: HabitDef, day: LocalDate): Boolean = when {
        day < def.startDay -> false
        def.frequency.type == FrequencyType.WEEKDAYS -> day.dayOfWeek in def.frequency.weekdays
        def.frequency.type == FrequencyType.INTERVAL_DAYS ->
            ChronoUnit.DAYS.between(def.startDay, day) % def.frequency.intervalDays == 0L
        else -> true
    }

    /** その日が入る週の、達成した日の数。 */
    fun weekDoneCount(def: HabitDef, day: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule): Int =
        Aggregate.days(week.weekStart(day), week.weekEnd(day)).count { isDone(def, entries[it]) }

    /** 週に N 回の習慣で、その週の目標を満たしたか。超えた分も記録には残るが、週の達成は変わらない。 */
    fun weekGoalMet(def: HabitDef, day: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule): Boolean =
        weekDoneCount(def, day, entries, week) >= def.frequency.timesPerWeek

    fun mark(def: HabitDef, day: LocalDate, today: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule): DayMark {
        val entry = entries[day]
        return when {
            isDone(def, entry) -> DayMark.DONE
            entry?.status == CheckStatus.SKIPPED_FREEZE -> DayMark.EXEMPT
            day > today -> DayMark.PENDING
            !isDue(def, day) -> DayMark.EXEMPT
            def.frequency.type == FrequencyType.TIMES_PER_WEEK -> when {
                weekGoalMet(def, day, entries, week) -> DayMark.EXEMPT
                day == today -> DayMark.PENDING
                // 週がまだ終わっていなければ、残りの日で取り返せるので未達にしない
                today <= week.weekEnd(day) -> DayMark.EXEMPT
                else -> DayMark.MISSED
            }
            day == today -> DayMark.PENDING
            else -> DayMark.MISSED
        }
    }

    fun currentStreak(def: HabitDef, today: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule): Int {
        val span = ChronoUnit.DAYS.between(def.startDay, today).toInt() + 1
        if (span <= 0) return 0
        return Streak.current(today, { mark(def, it, today, entries, week) }, minOf(span, Provisional.STREAK_MAX_DAYS))
    }

    fun longestStreak(def: HabitDef, today: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule): Int {
        if (def.startDay > today) return 0
        return Streak.longest(Aggregate.days(def.startDay, today).map { it to mark(def, it, today, entries, week) })
    }

    fun freezesUsed(entries: Map<LocalDate, DayEntry>, month: YearMonth): Int =
        entries.count { (day, e) -> YearMonth.from(day) == month && e.status == CheckStatus.SKIPPED_FREEZE }

    /** その月のフリーズがまだ残っているか。使った回数は月が変われば 0 に戻る(繰り越さない)。 */
    fun canFreeze(allowedPerMonth: Int, entries: Map<LocalDate, DayEntry>, day: LocalDate): Boolean =
        freezesUsed(entries, YearMonth.from(day)) < allowedPerMonth

    /** 連続日数が届いた節目のうち、まだ持っていない物。 */
    fun newMilestones(streak: Int, alreadyEarned: Set<Int>): List<Int> = MILESTONES.filter { streak >= it && it !in alreadyEarned }

    /** 達成率 = 達成の日 /(達成の日 + 未達の日)。対象外と確定前は分母に入れない。対象の日が無ければ null。 */
    fun rate(def: HabitDef, from: LocalDate, to: LocalDate, today: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule): Double? =
        rateOf(marks(def, from, to, today, entries, week).map { it.second })

    fun weekdayRates(
        def: HabitDef, from: LocalDate, to: LocalDate, today: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule,
    ): Map<DayOfWeek, Double?> {
        val byDow = marks(def, from, to, today, entries, week).groupBy({ it.first.dayOfWeek }, { it.second })
        return DayOfWeek.entries.associateWith { rateOf(byDow[it].orEmpty()) }
    }

    /** ヒートマップ用の値。達成 1.0、数値目標の途中は 0〜1、フリーズ 0。記録の無い日は入らない。 */
    fun heatValue(def: HabitDef, entry: DayEntry): Double = when {
        entry.status != CheckStatus.DONE -> 0.0
        def.numericTarget == null || def.numericTarget <= 0.0 -> 1.0
        else -> ((entry.numericValue ?: 0.0) / def.numericTarget).coerceIn(0.0, 1.0)
    }

    /** 全部の習慣をまとめた曜日ごとの達成・未達の数から、達成率がいちばん低い曜日を文にする。 */
    fun insightRules(weekdayCounts: Map<DayOfWeek, Pair<Int, Int>>): List<InsightRule> {
        val samples = weekdayCounts.values.sumOf { it.first + it.second }
        return listOf(
            InsightRule(samples) {
                val rates = weekdayCounts.filter { it.value.first + it.value.second >= 2 }
                    .mapValues { (_, c) -> c.first.toDouble() / (c.first + c.second) }
                val low = rates.minByOrNull { it.value } ?: return@InsightRule null
                val high = rates.maxByOrNull { it.value } ?: return@InsightRule null
                if (high.value - low.value < 0.2) return@InsightRule null
                "${Frequency.WEEKDAY_LABELS[low.key.value - 1]}曜日の達成率が低い傾向があります" +
                    "(${Format.percent(low.value)}。いちばん高いのは${Frequency.WEEKDAY_LABELS[high.key.value - 1]}曜日の ${Format.percent(high.value)})。"
            },
        )
    }

    /** [habits] は (名前, その年の達成の日数, 最長の連続日数)。 */
    fun annualPages(habits: List<Triple<String, Int, Int>>, year: Int, today: LocalDate): List<AnnualPage> {
        val period = AnnualPeriod.label(year, today)
        if (habits.isEmpty() || habits.all { it.second == 0 }) {
            return listOf(AnnualPage("習慣", listOf(period, "この年の達成の記録はありません。")))
        }
        val most = habits.maxByOrNull { it.second }!!
        val longest = habits.maxByOrNull { it.third }!!
        return listOf(
            AnnualPage("習慣: 1 年のまとめ", listOf(period, "達成した回数の合計: ${habits.sumOf { it.second }} 回")),
            AnnualPage(
                "習慣: 続いた物",
                listOf(
                    "いちばん多く達成した習慣: ${most.first}(${most.second} 回)",
                    "いちばん長く続いた習慣: ${longest.first}(${longest.third} 日連続)",
                ),
            ),
        )
    }

    fun marks(
        def: HabitDef, from: LocalDate, to: LocalDate, today: LocalDate, entries: Map<LocalDate, DayEntry>, week: WeekRule,
    ): List<Pair<LocalDate, DayMark>> {
        val start = maxOf(from, def.startDay)
        if (start > to) return emptyList()
        return Aggregate.days(start, to).map { it to mark(def, it, today, entries, week) }
    }

    private fun rateOf(marks: List<DayMark>): Double? {
        val done = marks.count { it == DayMark.DONE }
        val missed = marks.count { it == DayMark.MISSED }
        return if (done + missed == 0) null else done.toDouble() / (done + missed)
    }
}
