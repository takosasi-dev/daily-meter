// 睡眠の計算。睡眠時間、目標に対する割合、就寝・起床の時刻のばらつき、傾向の文、年間の頁。
// 医療の診断や断定はしない。事実の傾向だけを文にする(INV-9)。
package io.github.takosasidev.dailymeter.core.sleep

import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.aggregate.AverageBase
import io.github.takosasidev.dailymeter.core.aggregate.Bucket
import io.github.takosasidev.dailymeter.core.aggregate.DayValue
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.core.annual.AnnualPeriod
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.insight.InsightRule
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 起床まで閉じた本睡眠の 1 件。[bedMinuteOfDay]・[wakeMinuteOfDay] は 1 日の中の分(0〜1439)。 */
data class Night(
    val day: LocalDate,
    val bedMinuteOfDay: Int,
    val wakeMinuteOfDay: Int,
    val durationMinutes: Int,
    val quality: Int?,
    val tags: List<String>,
)

object SleepCalc {
    /** 昼寝がこの長さ以上なら、保存の前に確かめる(止めはしない)。 */
    const val NAP_WARN_MINUTES = 360

    /** 影響した要因の、最初から出しておく候補。 */
    val PRESET_TAGS = listOf("カフェイン", "運動", "ストレス", "飲酒", "入浴", "スマホ")

    /** 睡眠時間(分)。起床が就寝より後でなければ null(保存しない)。日付をまたいでもそのまま計算できる。 */
    fun durationMinutes(bedTime: Instant, wakeTime: Instant): Int? =
        if (wakeTime.isAfter(bedTime)) Duration.between(bedTime, wakeTime).toMinutes().toInt() else null

    /** 目標に対する割合(390 分 / 420 分 → 約 0.929)。 */
    fun achievementRatio(durationMinutes: Int, targetMinutes: Int): Double =
        if (targetMinutes <= 0) 0.0 else durationMinutes.toDouble() / targetMinutes

    /**
     * 就寝のリマインダを鳴らすか。進行中の本睡眠(もう寝ている)があれば鳴らさない(D-11)。
     * 「その日の記録があれば鳴らさない」にすると、起床日で日を決めるために毎晩止まってしまう。
     */
    fun bedtimeReminderShouldNotify(ongoingMainSleepCount: Int): Boolean = ongoingMainSleepCount == 0

    fun minuteOfDay(instant: Instant, zone: ZoneId): Int = instant.atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }

    /** 就寝の時刻を「正午からの分」に直す。夜の 23 時と深夜 1 時が離れた値にならないようにするため。 */
    fun bedAxis(minuteOfDay: Int): Int = (minuteOfDay - 720 + 1440) % 1440

    /** ばらつき(標準偏差、分)。2 件未満なら null。 */
    fun spreadMinutes(values: List<Int>): Double? {
        if (values.size < 2) return null
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
    }

    /** 日ごとの本睡眠の合計(同じ日に 2 件あれば足す)。 */
    fun dailyMinutes(nights: List<Night>): List<DayValue> =
        nights.groupBy { it.day }.map { (day, list) -> DayValue(day, list.sumOf { it.durationMinutes }.toDouble()) }

    /** その日が入る週の、1 日あたりの平均の睡眠時間(記録のある日だけで割る)。記録が無ければ null。 */
    fun weekAverageMinutes(nights: List<Night>, day: LocalDate, week: WeekRule): Double? =
        Aggregate.average(
            dailyMinutes(nights), week.weekStart(day), week.weekEnd(day), Bucket.WEEK, week, AverageBase.DAYS_WITH_VALUE,
        ).firstOrNull()?.value

    fun insightRules(nights: List<Night>): List<InsightRule> = listOf(
        InsightRule(nights.size) { earlyBedInsight(nights) },
        InsightRule(nights.size) { qualityInsight(nights) },
        InsightRule(nights.size) { tagInsight(nights) },
    )

    private fun earlyBedInsight(nights: List<Night>): String? {
        // 23:00 は、正午から 660 分後
        val (early, late) = nights.partition { bedAxis(it.bedMinuteOfDay) < 660 }
        if (early.size < MIN_GROUP || late.size < MIN_GROUP) return null
        val diff = (early.map { it.durationMinutes }.average() - late.map { it.durationMinutes }.average()).roundToInt()
        if (abs(diff) < MIN_DIFF_MINUTES) return null
        return "23 時より前に寝た日は、平均の睡眠時間が ${abs(diff)} 分${if (diff > 0) "長い" else "短い"}傾向があります。"
    }

    private fun qualityInsight(nights: List<Night>): String? {
        val high = nights.filter { (it.quality ?: 0) >= 4 }
        val low = nights.filter { it.quality != null && it.quality <= 2 }
        if (high.size < MIN_GROUP || low.size < MIN_GROUP) return null
        val diff = (high.map { it.durationMinutes }.average() - low.map { it.durationMinutes }.average()).roundToInt()
        if (abs(diff) < MIN_DIFF_MINUTES) return null
        return "質の評価が高かった日は、低かった日より平均の睡眠時間が ${abs(diff)} 分${if (diff > 0) "長い" else "短い"}傾向があります。"
    }

    private fun tagInsight(nights: List<Night>): String? =
        nights.flatMap { it.tags }.distinct().mapNotNull { tag ->
            val (with, without) = nights.partition { tag in it.tags }
            if (with.size < MIN_GROUP || without.size < MIN_GROUP) return@mapNotNull null
            val diff = (with.map { it.durationMinutes }.average() - without.map { it.durationMinutes }.average()).roundToInt()
            if (abs(diff) < MIN_DIFF_MINUTES) null else tag to diff
        }.maxByOrNull { abs(it.second) }?.let { (tag, diff) ->
            "「$tag」を付けた日は、平均の睡眠時間が ${abs(diff)} 分${if (diff > 0) "長い" else "短い"}傾向があります。"
        }

    /** 年間の振り返りの頁。記録が無ければ、その旨の 1 頁だけ。 */
    fun annualPages(nights: List<Night>, year: Int, today: LocalDate): List<AnnualPage> {
        val inYear = nights.filter { it.day.year == year && !it.day.isAfter(today) }
        val period = AnnualPeriod.label(year, today)
        if (inYear.isEmpty()) return listOf(AnnualPage("睡眠", listOf(period, "この年の睡眠の記録はありません。")))
        val daily = dailyMinutes(inYear)
        val byMonth = daily.groupBy { it.day.monthValue }.mapValues { (_, v) -> v.map { it.value }.average() }
        val longest = byMonth.maxByOrNull { it.value }!!
        val shortest = byMonth.minByOrNull { it.value }!!
        val pages = mutableListOf(
            AnnualPage(
                "睡眠: 1 年の平均",
                listOf(
                    period,
                    "記録した日: ${daily.size} 日",
                    "1 日の平均: ${Format.duration(daily.map { it.value }.average().roundToInt())}",
                ),
            ),
            AnnualPage(
                "睡眠: 月ごと",
                listOf(
                    "いちばん長かった月: ${longest.key}月(平均 ${Format.duration(longest.value.roundToInt())})",
                    "いちばん短かった月: ${shortest.key}月(平均 ${Format.duration(shortest.value.roundToInt())})",
                ),
            ),
        )
        val qualityByMonth = inYear.filter { it.quality != null }.groupBy { it.day.monthValue }
            .mapValues { (_, v) -> v.map { it.quality!! }.average() }
        qualityByMonth.maxByOrNull { it.value }?.let { best ->
            pages += AnnualPage("睡眠: 質の評価", listOf("質の評価の平均が高かった月: ${best.key}月(${Format.oneDecimal(best.value)} / 5)"))
        }
        return pages
    }

    private const val MIN_GROUP = 3
    private const val MIN_DIFF_MINUTES = 15
}
