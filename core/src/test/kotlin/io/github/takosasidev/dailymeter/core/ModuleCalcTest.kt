// 睡眠・飲酒・習慣の計算の単体テスト(仕様書の AC-9・AC-10・AC-11・AC-13・AC-20 を含む)。
package io.github.takosasidev.dailymeter.core

import io.github.takosasidev.dailymeter.core.aggregate.DayValue
import io.github.takosasidev.dailymeter.core.day.DayRule
import io.github.takosasidev.dailymeter.core.day.WeekRule
import io.github.takosasidev.dailymeter.core.drink.DrinkCalc
import io.github.takosasidev.dailymeter.core.habit.CheckStatus
import io.github.takosasidev.dailymeter.core.habit.DayEntry
import io.github.takosasidev.dailymeter.core.habit.Frequency
import io.github.takosasidev.dailymeter.core.habit.FrequencyType
import io.github.takosasidev.dailymeter.core.habit.HabitDef
import io.github.takosasidev.dailymeter.core.habit.HabitRule
import io.github.takosasidev.dailymeter.core.insight.InsightEngine
import io.github.takosasidev.dailymeter.core.sleep.Night
import io.github.takosasidev.dailymeter.core.sleep.SleepCalc
import io.github.takosasidev.dailymeter.core.streak.DayMark
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModuleCalcTest {
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val monday = WeekRule(DayOfWeek.MONDAY)
    private fun d(text: String) = LocalDate.parse(text)
    private fun at(text: String) = LocalDateTime.parse(text).atZone(tokyo).toInstant()
    private val done = DayEntry(CheckStatus.DONE, null)

    // ---- 睡眠 ----

    @Test
    fun sleepAcrossMidnightIs450MinutesOnTheWakeDay() {
        // AC-9: 23:30 就寝・翌 7:00 起床 → 450 分、日は起床日
        val bed = at("2026-11-24T23:30:00")
        val wake = at("2026-11-25T07:00:00")
        assertEquals(450, SleepCalc.durationMinutes(bed, wake))
        assertEquals(d("2026-11-25"), DayRule.sleepDay(wake, tokyo))
        assertEquals("7時間30分", Format.duration(450))
    }

    @Test
    fun wakeBeforeBedIsRejected() {
        // AC-9: 起床 < 就寝は保存しない
        assertNull(SleepCalc.durationMinutes(at("2026-11-25T07:00:00"), at("2026-11-24T23:30:00")))
        assertNull(SleepCalc.durationMinutes(at("2026-11-25T07:00:00"), at("2026-11-25T07:00:00")))
    }

    @Test
    fun achievementRatio() {
        assertEquals("92.9%", Format.percent(SleepCalc.achievementRatio(390, 420)))
        assertEquals(0.0, SleepCalc.achievementRatio(390, 0), 1e-9)
    }

    @Test
    fun bedtimeReminderIsSuppressedWhileAsleep() {
        // AC-20: 進行中の本睡眠があれば鳴らさない
        assertFalse(SleepCalc.bedtimeReminderShouldNotify(ongoingMainSleepCount = 1))
        assertTrue(SleepCalc.bedtimeReminderShouldNotify(ongoingMainSleepCount = 0))
    }

    @Test
    fun bedAxisKeepsLateNightTogether() {
        // 23:00 と 1:00 は 120 分しか離れていない
        assertEquals(120, SleepCalc.bedAxis(60) - SleepCalc.bedAxis(23 * 60))
        assertNull(SleepCalc.spreadMinutes(listOf(10)))
        assertEquals(10.0, SleepCalc.spreadMinutes(listOf(10, 30))!!, 1e-9)
    }

    @Test
    fun sleepInsightAppearsOnlyWithEnoughNights() {
        fun night(day: Int, bedHour: Int, minutes: Int) =
            Night(d("2026-11-01").plusDays(day.toLong()), bedHour * 60, 7 * 60, minutes, null, emptyList())
        val nights = (0 until 4).map { night(it, 22, 480) } + (4 until 8).map { night(it, 0, 400) }
        val engine = InsightEngine(Provisional.SLEEP_INSIGHT_MIN_SAMPLES)
        assertTrue(engine.run(SleepCalc.insightRules(nights.take(3))).single().isPlaceholder)
        val texts = engine.run(SleepCalc.insightRules(nights)).map { it.text }
        assertEquals(listOf("23 時より前に寝た日は、平均の睡眠時間が 80 分長い傾向があります。"), texts)
    }

    @Test
    fun sleepAnnualPagesSayInProgressForThisYear() {
        val nights = listOf(Night(d("2026-03-02"), 23 * 60, 7 * 60, 450, 4, emptyList()))
        val pages = SleepCalc.annualPages(nights, 2026, d("2026-11-25"))
        assertTrue(pages.first().lines.first().startsWith("集計期間(進行中)"))
        assertTrue(pages.any { p -> p.lines.any { "3月" in it } })
        assertEquals(1, SleepCalc.annualPages(emptyList(), 2025, d("2026-11-25")).size)
    }

    // ---- 飲酒 ----

    @Test
    fun pureAlcohol() {
        // AC-10: 500 mL・5% → 20.0 g
        assertEquals(20.0, DrinkCalc.pureAlcoholGrams(500, 5.0), 0.0)
        assertEquals(12.6, DrinkCalc.pureAlcoholGrams(180, 8.75), 0.0)
    }

    @Test
    fun drinkValidation() {
        assertNull(DrinkCalc.validate(350, 5.0))
        assertNotNull(DrinkCalc.validate(0, 5.0))
        assertNotNull(DrinkCalc.validate(10_000, 5.0))
        assertNotNull(DrinkCalc.validate(350, 101.0))
        assertNotNull(DrinkCalc.validate(350, null))
    }

    @Test
    fun soberStreak() {
        val today = d("2026-11-25")
        val start = d("2026-11-01")
        // AC-11: 飲酒の記録の無い日が 3 日連続 → 3(今日は 1 日が終わるまで数えない)
        assertEquals(3, DrinkCalc.soberStreak(today, setOf(d("2026-11-21")), start))
        // 今日に記録があれば 0
        assertEquals(0, DrinkCalc.soberStreak(today, setOf(today), start))
        // 使い始めた日より前は数えない
        assertEquals(2, DrinkCalc.soberStreak(today, emptySet(), d("2026-11-23")))
        assertEquals(0, DrinkCalc.soberStreak(today, emptySet(), null))
        assertEquals(DayMark.PENDING, DrinkCalc.soberMark(today, today, emptySet(), start))
    }

    @Test
    fun weekendInsight() {
        val today = d("2026-11-25")
        val weekendHeavy = (1L..56L).map { today.minusDays(it) }
            .filter { it.dayOfWeek == DayOfWeek.SATURDAY }.map { DayValue(it, 40.0) }
        val engine = InsightEngine(Provisional.DRINK_INSIGHT_MIN_SAMPLES)
        assertTrue(engine.run(DrinkCalc.insightRules(2, weekendHeavy, today, d("2026-01-01"))).single().isPlaceholder)
        val texts = engine.run(DrinkCalc.insightRules(8, weekendHeavy, today, d("2026-01-01"))).map { it.text }
        assertTrue(texts.any { "週末に量が増える傾向" in it })
        assertTrue(texts.any { "飲まなかった日は 24 日" in it })
    }

    // ---- 習慣 ----

    private fun daily(start: String) = HabitDef(d(start), Frequency(FrequencyType.DAILY), null)

    @Test
    fun dailyHabitStreak() {
        val today = d("2026-11-25")
        val def = daily("2026-11-01")
        // AC-11: 毎日型を 3 日連続で達成 → 3
        val three = mapOf(d("2026-11-23") to done, d("2026-11-24") to done, today to done)
        assertEquals(3, HabitRule.currentStreak(def, today, three, monday))
        // 今日がまだなら、昨日までの 2 日
        assertEquals(2, HabitRule.currentStreak(def, today, three - today, monday))
        // フリーズの日は連続を切らないが、日数に数えない
        val frozen = three + (d("2026-11-24") to DayEntry(CheckStatus.SKIPPED_FREEZE, null))
        assertEquals(2, HabitRule.currentStreak(def, today, frozen, monday))
        assertEquals(3, HabitRule.longestStreak(def, today, three, monday))
    }

    @Test
    fun weekdayHabitSkipsOtherDays() {
        // AC-11: 対象外の日を挟んでも切れない(月・水・金だけの習慣)
        val def = HabitDef(
            d("2026-11-01"),
            Frequency(FrequencyType.WEEKDAYS, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)),
            null,
        )
        val entries = mapOf(d("2026-11-20") to done, d("2026-11-23") to done, d("2026-11-25") to done)
        assertEquals(3, HabitRule.currentStreak(def, d("2026-11-25"), entries, monday))
        assertFalse(HabitRule.isDue(def, d("2026-11-24")))
        assertEquals(DayMark.EXEMPT, HabitRule.mark(def, d("2026-11-24"), d("2026-11-25"), entries, monday))
    }

    @Test
    fun timesPerWeekHabit() {
        val def = HabitDef(d("2026-11-01"), Frequency(FrequencyType.TIMES_PER_WEEK, timesPerWeek = 2), null)
        val today = d("2026-11-25") // 水曜
        // 前の週(11/16〜22)に 2 回、今週はまだ 1 回
        val entries = mapOf(d("2026-11-17") to done, d("2026-11-19") to done, d("2026-11-23") to done)
        assertTrue(HabitRule.weekGoalMet(def, d("2026-11-18"), entries, monday))
        assertEquals(DayMark.EXEMPT, HabitRule.mark(def, d("2026-11-18"), today, entries, monday))
        assertEquals(3, HabitRule.currentStreak(def, today, entries, monday))
        // 終わった週が目標に届いていなければ、その週の達成していない日は未達
        val short = entries - d("2026-11-19")
        assertEquals(DayMark.MISSED, HabitRule.mark(def, d("2026-11-18"), today, short, monday))
        assertEquals(1, HabitRule.currentStreak(def, today, short, monday))
    }

    @Test
    fun intervalHabit() {
        val def = HabitDef(d("2026-11-01"), Frequency(FrequencyType.INTERVAL_DAYS, intervalDays = 3), null)
        assertTrue(HabitRule.isDue(def, d("2026-11-01")))
        assertFalse(HabitRule.isDue(def, d("2026-11-02")))
        assertTrue(HabitRule.isDue(def, d("2026-11-04")))
        assertFalse(HabitRule.isDue(def, d("2026-10-29")))
    }

    @Test
    fun numericHabitNeedsTheTarget() {
        // 水を 2 L: 0.5 L を 4 回で達成
        val def = HabitDef(d("2026-11-01"), Frequency(FrequencyType.DAILY), 2.0)
        assertFalse(HabitRule.isDone(def, DayEntry(CheckStatus.DONE, 1.5)))
        assertTrue(HabitRule.isDone(def, DayEntry(CheckStatus.DONE, 0.5 * 4)))
        assertEquals(0.75, HabitRule.heatValue(def, DayEntry(CheckStatus.DONE, 1.5)), 1e-9)
    }

    @Test
    fun freezeLimitResetsEveryMonth() {
        val entries = mapOf(d("2026-11-03") to DayEntry(CheckStatus.SKIPPED_FREEZE, null))
        assertFalse(HabitRule.canFreeze(1, entries, d("2026-11-20")))
        assertTrue(HabitRule.canFreeze(2, entries, d("2026-11-20")))
        assertTrue(HabitRule.canFreeze(1, entries, d("2026-12-01")))
        assertFalse(HabitRule.canFreeze(0, emptyMap(), d("2026-12-01")))
    }

    @Test
    fun milestonesAndRate() {
        assertEquals(listOf(7, 30), HabitRule.newMilestones(30, emptySet()))
        assertEquals(listOf(30), HabitRule.newMilestones(45, setOf(7)))
        val def = daily("2026-11-21")
        val today = d("2026-11-25")
        val entries = mapOf(d("2026-11-21") to done, d("2026-11-23") to done)
        // 21 達成、22 未達、23 達成、24 未達、25 は確定前 → 2 / 4
        assertEquals(0.5, HabitRule.rate(def, d("2026-11-01"), today, today, entries, monday)!!, 1e-9)
        assertNull(HabitRule.rate(def, d("2026-10-01"), d("2026-10-31"), today, entries, monday))
    }

    @Test
    fun frequencyConfigRoundTrips() {
        val weekdays = Frequency(FrequencyType.WEEKDAYS, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY))
        assertEquals(weekdays, Frequency.parse("WEEKDAYS", weekdays.encodeConfig()))
        assertEquals("月・日", weekdays.describe())
        val times = Frequency(FrequencyType.TIMES_PER_WEEK, timesPerWeek = 3)
        assertEquals(times, Frequency.parse("TIMES_PER_WEEK", times.encodeConfig()))
        val interval = Frequency(FrequencyType.INTERVAL_DAYS, intervalDays = 2)
        assertEquals(interval, Frequency.parse("INTERVAL_DAYS", interval.encodeConfig()))
        assertEquals(FrequencyType.DAILY, Frequency.parse("知らない種別", null).type)
        val clock = listOf(LocalTime.of(21, 0), LocalTime.of(7, 5))
        assertEquals("[\"07:05\",\"21:00\"]", HabitRule.encodeTimes(clock))
        assertEquals(clock.sorted(), HabitRule.parseTimes(HabitRule.encodeTimes(clock)))
    }

    @Test
    fun habitInsightNamesTheWeakestWeekday() {
        val counts = DayOfWeek.entries.associateWith { if (it == DayOfWeek.WEDNESDAY) 1 to 4 else 4 to 1 }
        val engine = InsightEngine(Provisional.HABIT_INSIGHT_MIN_SAMPLES)
        val text = engine.run(HabitRule.insightRules(counts)).single().text
        assertTrue(text.startsWith("水曜日の達成率が低い傾向があります"))
        assertTrue(engine.run(HabitRule.insightRules(mapOf(DayOfWeek.MONDAY to (1 to 1)))).single().isPlaceholder)
    }

    // ---- 3 つのモジュールの「今週」 ----

    @Test
    fun allModulesShareTheSameWeek() {
        // AC-13: 週の始まりを変えると、3 モジュールの「今週」がそろって動く
        val sunday = d("2026-11-22")
        val today = d("2026-11-25") // 水曜
        val nights = listOf(
            Night(sunday, 23 * 60, 7 * 60, 600, null, emptyList()),
            Night(d("2026-11-24"), 23 * 60, 7 * 60, 400, null, emptyList()),
        )
        val grams = listOf(DayValue(sunday, 30.0), DayValue(d("2026-11-24"), 10.0))
        val def = HabitDef(d("2026-11-01"), Frequency(FrequencyType.TIMES_PER_WEEK, timesPerWeek = 2), null)
        val entries = mapOf(sunday to done, d("2026-11-24") to done)

        // 月曜始まり: 日曜(11/22)は前の週
        assertEquals(400.0, SleepCalc.weekAverageMinutes(nights, today, monday)!!, 1e-9)
        assertEquals(10.0, DrinkCalc.weekGrams(grams, today, monday), 1e-9)
        assertEquals(1, HabitRule.weekDoneCount(def, today, entries, monday))

        // 日曜始まり: 日曜(11/22)は今週
        val sundayStart = WeekRule(DayOfWeek.SUNDAY)
        assertEquals(500.0, SleepCalc.weekAverageMinutes(nights, today, sundayStart)!!, 1e-9)
        assertEquals(40.0, DrinkCalc.weekGrams(grams, today, sundayStart), 1e-9)
        assertEquals(2, HabitRule.weekDoneCount(def, today, entries, sundayStart))
    }
}
