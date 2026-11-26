// 日・週・月の合計、平均、累積。単位は持たない(単位と丸めは各モジュールが決める。D-7)。
// 平均の割り方と累積の起点は、呼ぶ側が必ず渡す。既定値を付けない(INV-7。取り違えを防ぐため)。
package io.github.takosasidev.dailymeter.core.aggregate

import io.github.takosasidev.dailymeter.core.day.WeekRule
import java.time.LocalDate

enum class Bucket { DAY, WEEK, MONTH }

/** 平均の割り方。値のある日だけで割るか、期間の全部の日で割るか。 */
enum class AverageBase { DAYS_WITH_VALUE, ALL_DAYS }

/** 累積の起点。期間の先頭を 0 にするか、期間より前の分も含めた通算か。 */
enum class CumulativeOrigin { RANGE_START_ZERO, ALL_TIME }

data class DayValue(val day: LocalDate, val value: Double)

object Aggregate {
    /** その日が入る区切りの先頭の日。 */
    fun bucketStart(day: LocalDate, bucket: Bucket, week: WeekRule): LocalDate = when (bucket) {
        Bucket.DAY -> day
        Bucket.WEEK -> week.weekStart(day)
        Bucket.MONTH -> day.withDayOfMonth(1)
    }

    /** from〜to(両端を含む)の合計。 */
    fun total(values: List<DayValue>, from: LocalDate, to: LocalDate): Double =
        values.filter { it.day in from..to }.sumOf { it.value }

    /**
     * その日が入る週の合計。ウィジェットと集計の画面が同じ数字になるよう、[sum] と同じ区切り方で数える。
     */
    fun weekTotal(values: List<DayValue>, day: LocalDate, week: WeekRule): Double =
        total(values, week.weekStart(day), week.weekEnd(day))

    /** 区切りごとの合計。値が無い区切りも 0 で入る。返す日付は区切りの先頭の日。 */
    fun sum(values: List<DayValue>, from: LocalDate, to: LocalDate, bucket: Bucket, week: WeekRule): List<DayValue> {
        val sums = buckets(from, to, bucket, week).associateWithTo(LinkedHashMap()) { 0.0 }
        values.filter { it.day in from..to }.forEach { v ->
            val key = bucketStart(v.day, bucket, week)
            sums[key] = (sums[key] ?: 0.0) + v.value
        }
        return sums.map { DayValue(it.key, it.value) }
    }

    /** 区切りごとの 1 日あたりの平均。割る日数が 0 の区切りは返さない。 */
    fun average(
        values: List<DayValue>,
        from: LocalDate,
        to: LocalDate,
        bucket: Bucket,
        week: WeekRule,
        base: AverageBase,
    ): List<DayValue> {
        val inRange = values.filter { it.day in from..to }
        val daysWithValue = inRange.map { it.day }.distinct().groupingBy { bucketStart(it, bucket, week) }.eachCount()
        val allDays = days(from, to).groupingBy { bucketStart(it, bucket, week) }.eachCount()
        return sum(values, from, to, bucket, week).mapNotNull { s ->
            val divisor = when (base) {
                AverageBase.DAYS_WITH_VALUE -> daysWithValue[s.day] ?: 0
                AverageBase.ALL_DAYS -> allDays[s.day] ?: 0
            }
            if (divisor == 0) null else DayValue(s.day, s.value / divisor)
        }
    }

    /** 日ごとの累積。from〜to の毎日に 1 点ずつ返す。 */
    fun cumulative(values: List<DayValue>, from: LocalDate, to: LocalDate, origin: CumulativeOrigin): List<DayValue> {
        var running = when (origin) {
            CumulativeOrigin.RANGE_START_ZERO -> 0.0
            CumulativeOrigin.ALL_TIME -> values.filter { it.day < from }.sumOf { it.value }
        }
        val byDay = values.filter { it.day in from..to }.groupBy({ it.day }, { it.value })
        return days(from, to).map { day ->
            running += byDay[day]?.sum() ?: 0.0
            DayValue(day, running)
        }
    }

    fun days(from: LocalDate, to: LocalDate): List<LocalDate> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()

    private fun buckets(from: LocalDate, to: LocalDate, bucket: Bucket, week: WeekRule): List<LocalDate> =
        days(from, to).map { bucketStart(it, bucket, week) }.distinct()
}
