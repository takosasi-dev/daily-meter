// 飲酒の計算。純アルコール量、入力の検証、飲まない日の連続、傾向の文、年間の頁。
// 量の多さをほめる文は作らない(INV-8)。診断や断定もしない(INV-9)。
package io.github.takosasidev.dailymeter.core.drink

import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.Provisional
import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.aggregate.DayValue
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.core.annual.AnnualPeriod
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.insight.InsightRule
import io.github.takosasidev.dailymeter.core.streak.DayMark
import io.github.takosasidev.dailymeter.core.streak.Streak
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToLong

object DrinkCalc {
    /** アルコールの比重。設定では変えられない(Q-14: 統合では固定)。 */
    const val ALCOHOL_DENSITY = 0.8
    const val MAX_VOLUME_ML = 5000

    /** 純アルコール量(g)= 量(mL)× 度数(%)/ 100 × 0.8。小数 1 桁に丸める。500 mL・5% → 20.0 g */
    fun pureAlcoholGrams(volumeMl: Int, abvPercent: Double): Double =
        (volumeMl * abvPercent / 100.0 * ALCOHOL_DENSITY * 10).roundToLong() / 10.0

    /** 保存してよければ null。駄目なら画面に出す文。 */
    fun validate(volumeMl: Int?, abvPercent: Double?): String? = when {
        volumeMl == null || volumeMl < 1 -> "量(mL)を 1 以上の数字で入れてください。"
        volumeMl > MAX_VOLUME_ML -> "量は $MAX_VOLUME_ML mL までにしてください。"
        abvPercent == null || abvPercent <= 0.0 -> "度数(%)を 0 より大きい数字で入れてください。"
        abvPercent > 100.0 -> "度数は 100% までにしてください。"
        else -> null
    }

    /**
     * 飲まない日の判定。
     * - 飲酒の記録が 1 件でもある日は未達(量による例外は無い)
     * - 今日は、記録が無くても 1 日が終わるまで数えない(確定前)
     * - [startDay](使い始めた日)より前は数えない
     */
    fun soberMark(day: LocalDate, today: LocalDate, drinkDays: Set<LocalDate>, startDay: LocalDate?): DayMark = when {
        startDay == null || day < startDay -> DayMark.MISSED
        day in drinkDays -> DayMark.MISSED
        day >= today -> DayMark.PENDING
        else -> DayMark.DONE
    }

    fun soberStreak(today: LocalDate, drinkDays: Set<LocalDate>, startDay: LocalDate?): Int =
        Streak.current(today, { soberMark(it, today, drinkDays, startDay) }, Provisional.STREAK_MAX_DAYS)

    /** その日が入る週の純アルコール量の合計。ウィジェットも画面もこれを使う。 */
    fun weekGrams(dayGrams: List<DayValue>, day: LocalDate, week: WeekRule): Double = Aggregate.weekTotal(dayGrams, day, week)

    /** [recordCount] は飲酒の記録の件数。[dayGrams] は日ごとの純アルコール量。 */
    fun insightRules(recordCount: Int, dayGrams: List<DayValue>, today: LocalDate, startDay: LocalDate?): List<InsightRule> = listOf(
        InsightRule(recordCount) { weekendInsight(dayGrams, today) },
        InsightRule(recordCount) { soberFrequencyInsight(dayGrams, today, startDay) },
    )

    /** 過去 8 週間(昨日まで)で、土日の 1 日あたりの量が平日の 1.5 倍以上なら文にする。 */
    private fun weekendInsight(dayGrams: List<DayValue>, today: LocalDate): String? {
        val from = today.minusDays(56)
        val to = today.minusDays(1)
        val byDay = dayGrams.filter { it.day in from..to }.groupBy({ it.day }, { it.value }).mapValues { it.value.sum() }
        val (weekend, weekday) = Aggregate.days(from, to).partition { it.dayOfWeek == DayOfWeek.SATURDAY || it.dayOfWeek == DayOfWeek.SUNDAY }
        val weekendAvg = weekend.sumOf { byDay[it] ?: 0.0 } / weekend.size
        val weekdayAvg = weekday.sumOf { byDay[it] ?: 0.0 } / weekday.size
        if (weekendAvg <= 0.0 || weekendAvg < weekdayAvg * 1.5) return null
        return "この 8 週間は、週末に量が増える傾向があります(土日は 1 日あたり ${Format.grams(weekendAvg)}、平日は ${Format.grams(weekdayAvg)})。"
    }

    private fun soberFrequencyInsight(dayGrams: List<DayValue>, today: LocalDate, startDay: LocalDate?): String? {
        val from = maxOf(today.minusDays(28), startDay ?: return null)
        val to = today.minusDays(1)
        if (from > to) return null
        val drinkDays = dayGrams.map { it.day }.toSet()
        val days = Aggregate.days(from, to)
        val sober = days.count { it !in drinkDays }
        return "直近の ${days.size} 日のうち、飲まなかった日は $sober 日でした。"
    }

    /** [dayCost] は日ごとの費用(円)。 */
    fun annualPages(
        dayGrams: List<DayValue>,
        dayCost: List<DayValue>,
        year: Int,
        today: LocalDate,
        startDay: LocalDate?,
    ): List<AnnualPage> {
        val from = LocalDate.of(year, 1, 1)
        val to = AnnualPeriod.lastDay(year, today)
        val grams = dayGrams.filter { it.day in from..to }
        val period = AnnualPeriod.label(year, today)
        val countFrom = maxOf(from, startDay ?: to.plusDays(1))
        // 今日はまだ終わっていないので、飲まない日には数えない
        val countTo = if (to == today) today.minusDays(1) else to
        val drinkDays = grams.map { it.day }.toSet()
        val soberDays = if (countFrom > countTo) 0 else Aggregate.days(countFrom, countTo).count { it !in drinkDays }
        val pages = mutableListOf(
            AnnualPage(
                "飲酒: 1 年のまとめ",
                listOf(
                    period,
                    "飲まなかった日: $soberDays 日",
                    "費用の合計: ${Aggregate.total(dayCost, from, to).toLong()} 円",
                    "純アルコール量の合計: ${Format.grams(grams.sumOf { it.value })}",
                ),
            ),
        )
        grams.groupBy { it.day.monthValue }.mapValues { (_, v) -> v.sumOf { it.value } }.maxByOrNull { it.value }?.let { top ->
            pages += AnnualPage("飲酒: 月ごと", listOf("量がいちばん多かった月: ${top.key}月(${Format.grams(top.value)})"))
        }
        return pages
    }
}
