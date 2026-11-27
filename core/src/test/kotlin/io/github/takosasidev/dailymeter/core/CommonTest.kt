// 共通の部品(日・週・集計・連続日数・ヒートマップの段階・インサイト・書式)の単体テスト。
package io.github.takosasidev.dailymeter.core

import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.aggregate.AverageBase
import io.github.takosasidev.dailymeter.core.aggregate.Bucket
import io.github.takosasidev.dailymeter.core.aggregate.CumulativeOrigin
import io.github.takosasidev.dailymeter.core.aggregate.DayValue
import io.github.takosasidev.dailymeter.core.day.DayRule
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.heat.HeatScale
import io.github.takosasidev.dailymeter.core.insight.InsightEngine
import io.github.takosasidev.dailymeter.core.insight.InsightRule
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.core.streak.DayMark
import io.github.takosasidev.dailymeter.core.streak.Streak
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommonTest {
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val monday = WeekRule(DayOfWeek.MONDAY)
    private fun d(text: String) = LocalDate.parse(text)

    @Test
    fun dayIsCalendarDayInTheGivenZone() {
        // UTC の 15:30 は、東京では翌日の 0:30
        val instant = Instant.parse("2026-11-01T15:30:00Z")
        assertEquals(d("2026-11-02"), DayRule.dayOf(instant, tokyo))
        assertEquals(d("2026-11-01"), DayRule.dayOf(instant, ZoneId.of("UTC")))
    }

    @Test
    fun untilNextDayEndsAtLocalMidnight() {
        // 開いたままの画面は、この長さだけ待ってから「今日」を読み直す
        assertEquals(Duration.ofSeconds(30), DayRule.untilNextDay(Instant.parse("2026-11-26T14:59:30Z"), tokyo))
        // ちょうど 0 時なら、次の日の 0 時まで(すぐに読み直し続けない)
        assertEquals(Duration.ofHours(24), DayRule.untilNextDay(Instant.parse("2026-11-26T15:00:00Z"), tokyo))
        // 夏時間に入る日は 23 時間で日が変わる
        val newYork = ZoneId.of("America/New_York")
        assertEquals(Duration.ofHours(23), DayRule.untilNextDay(Instant.parse("2026-03-08T05:00:00Z"), newYork))
    }

    @Test
    fun weekStartFollowsTheFirstDay() {
        val wed = d("2026-11-25") // 水曜
        assertEquals(d("2026-11-23"), monday.weekStart(wed))
        assertEquals(d("2026-11-29"), monday.weekEnd(wed))
        assertEquals(d("2026-11-22"), WeekRule(DayOfWeek.SUNDAY).weekStart(wed))
        assertEquals(d("2026-11-23"), monday.weekStart(d("2026-11-23")))
        assertEquals(DayOfWeek.MONDAY, WeekRule.parse("こわれた値").firstDay)
        assertEquals(DayOfWeek.SUNDAY, WeekRule.parse("SUNDAY").firstDay)
    }

    @Test
    fun sumFillsEmptyBucketsWithZero() {
        val values = listOf(DayValue(d("2026-11-23"), 2.0), DayValue(d("2026-11-23"), 3.0), DayValue(d("2026-11-25"), 1.0))
        val daily = Aggregate.sum(values, d("2026-11-23"), d("2026-11-25"), Bucket.DAY, monday)
        assertEquals(listOf(5.0, 0.0, 1.0), daily.map { it.value })
        val monthly = Aggregate.sum(values, d("2026-10-30"), d("2026-11-30"), Bucket.MONTH, monday)
        assertEquals(listOf(d("2026-10-01") to 0.0, d("2026-11-01") to 6.0), monthly.map { it.day to it.value })
    }

    @Test
    fun averageDependsOnTheBase() {
        val values = listOf(DayValue(d("2026-11-23"), 6.0), DayValue(d("2026-11-24"), 8.0))
        val from = d("2026-11-23")
        val to = d("2026-11-29")
        val withValue = Aggregate.average(values, from, to, Bucket.WEEK, monday, AverageBase.DAYS_WITH_VALUE)
        val allDays = Aggregate.average(values, from, to, Bucket.WEEK, monday, AverageBase.ALL_DAYS)
        assertEquals(7.0, withValue.single().value, 1e-9)
        assertEquals(2.0, allDays.single().value, 1e-9)
        // 値が 1 つも無い区切りは、値のある日で割る平均では返さない
        assertTrue(Aggregate.average(emptyList(), from, to, Bucket.WEEK, monday, AverageBase.DAYS_WITH_VALUE).isEmpty())
    }

    @Test
    fun cumulativeDependsOnTheOrigin() {
        val values = listOf(DayValue(d("2026-11-01"), 10.0), DayValue(d("2026-11-23"), 1.0), DayValue(d("2026-11-24"), 2.0))
        val fromZero = Aggregate.cumulative(values, d("2026-11-23"), d("2026-11-25"), CumulativeOrigin.RANGE_START_ZERO)
        val allTime = Aggregate.cumulative(values, d("2026-11-23"), d("2026-11-25"), CumulativeOrigin.ALL_TIME)
        assertEquals(listOf(1.0, 3.0, 3.0), fromZero.map { it.value })
        assertEquals(listOf(11.0, 13.0, 13.0), allTime.map { it.value })
        // 期間の先頭を 0 にした累積の最後は、期間の合計と一致する(通算と取り違えない)
        assertEquals(Aggregate.total(values, d("2026-11-23"), d("2026-11-25")), fromZero.last().value, 1e-9)
    }

    @Test
    fun widgetWeekTotalEqualsStatsWeekTotal() {
        // AC-12: ウィジェット用の今週の合計と、集計の画面の今週の合計が同じ数字になる
        val values = listOf(
            DayValue(d("2026-11-22"), 100.0), // 前の週の日曜
            DayValue(d("2026-11-23"), 1.0),
            DayValue(d("2026-11-29"), 2.0),
            DayValue(d("2026-11-30"), 100.0), // 次の週の月曜
        )
        val today = d("2026-11-25")
        val widget = Aggregate.weekTotal(values, today, monday)
        val stats = Aggregate.sum(values, d("2026-11-01"), d("2026-11-30"), Bucket.WEEK, monday)
            .single { it.day == monday.weekStart(today) }.value
        assertEquals(3.0, widget, 1e-9)
        assertEquals(widget, stats, 1e-9)
    }

    @Test
    fun streakCountsOnlyDoneDays() {
        val today = d("2026-11-25")
        fun streak(vararg marks: DayMark): Int {
            // marks[0] が今日、marks[1] が昨日…。足りない分は未達
            val byDay = marks.mapIndexed { i, m -> today.minusDays(i.toLong()) to m }.toMap()
            return Streak.current(today, { byDay[it] ?: DayMark.MISSED }, 100)
        }
        assertEquals(3, streak(DayMark.DONE, DayMark.DONE, DayMark.DONE))
        // 今日がまだ済んでいない間は連続を切らず、昨日までの日数を出す
        assertEquals(2, streak(DayMark.PENDING, DayMark.DONE, DayMark.DONE))
        // 対象外・フリーズの日は連続を切らないが、日数に数えない
        assertEquals(2, streak(DayMark.DONE, DayMark.EXEMPT, DayMark.DONE))
        assertEquals(0, streak(DayMark.MISSED, DayMark.DONE))
        assertEquals(1, streak(DayMark.DONE, DayMark.MISSED, DayMark.DONE))
        // 上限より前は見ない
        assertEquals(2, Streak.current(today, { DayMark.DONE }, 2))
    }

    @Test
    fun longestStreakIgnoresExemptDays() {
        val start = d("2026-11-01")
        val marks = listOf(
            DayMark.DONE, DayMark.DONE, DayMark.MISSED, DayMark.DONE, DayMark.EXEMPT, DayMark.DONE, DayMark.DONE, DayMark.PENDING,
        ).mapIndexed { i, m -> start.plusDays(i.toLong()) to m }
        assertEquals(3, Streak.longest(marks.shuffled()))
        assertEquals(0, Streak.longest(emptyList()))
    }

    @Test
    fun heatScaleLevels() {
        val scale = HeatScale.thresholds(300.0, 420.0)
        assertEquals(0, scale.level(null))
        assertEquals(1, scale.level(120.0))
        assertEquals(2, scale.level(300.0))
        assertEquals(3, scale.level(480.0))
    }

    @Test
    fun insightEngineWaitsForEnoughSamples() {
        val engine = InsightEngine(minSamples = 5)
        val few = engine.run(listOf(InsightRule(4) { "まだ出ない" }))
        assertEquals(InsightEngine.ACCUMULATING, few.single().text)
        assertTrue(few.single().isPlaceholder)
        val enough = engine.run(listOf(InsightRule(5) { "傾向" }, InsightRule(5) { null }, InsightRule(1) { "足りない" }))
        assertEquals(listOf("傾向"), enough.map { it.text })
    }

    @Test
    fun moduleIdSetRoundTrips() {
        assertEquals(setOf(ModuleId.SLEEP, ModuleId.HABIT), ModuleId.parseSet("HABIT, SLEEP,むかしの名前"))
        assertEquals("SLEEP,HABIT", ModuleId.encodeSet(setOf(ModuleId.HABIT, ModuleId.SLEEP)))
        assertTrue(ModuleId.parseSet(null).isEmpty())
    }

    @Test
    fun formats() {
        assertEquals("7時間30分", Format.duration(450))
        assertEquals("8時間", Format.duration(480))
        assertEquals("45分", Format.duration(45))
        assertEquals("23:05", Format.clock(23 * 60 + 5))
        assertEquals("20.0 g", Format.grams(20.0))
        assertEquals("92.9%", Format.percent(390.0 / 420.0))
        assertEquals("2", Format.number(2.0))
        assertEquals("0.5", Format.number(0.5))
    }
}
