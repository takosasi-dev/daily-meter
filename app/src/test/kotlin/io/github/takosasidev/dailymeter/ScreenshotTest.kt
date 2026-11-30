package io.github.takosasidev.dailymeter

import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.navigation.compose.rememberNavController
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.takosasidev.dailymeter.ui.AppShell
import org.robolectric.shadows.ShadowAlarmManager
import io.github.takosasidev.dailymeter.core.drink.DrinkCalc
import io.github.takosasidev.dailymeter.core.habit.CheckStatus
import io.github.takosasidev.dailymeter.core.text.MiniJson
import io.github.takosasidev.dailymeter.modules.drink.DrinkEditScreen
import io.github.takosasidev.dailymeter.modules.drink.DrinkHomeScreen
import io.github.takosasidev.dailymeter.modules.drink.DrinkRecordEntity
import io.github.takosasidev.dailymeter.modules.drink.DrinkSettingsEntity
import io.github.takosasidev.dailymeter.modules.drink.DrinkSettingsScreen
import io.github.takosasidev.dailymeter.modules.drink.DrinkStatsScreen
import io.github.takosasidev.dailymeter.modules.drink.SoberDayEntity
import io.github.takosasidev.dailymeter.modules.habit.AchievementEntity
import io.github.takosasidev.dailymeter.modules.habit.CheckInEntity
import io.github.takosasidev.dailymeter.modules.habit.GOAL_CHECK_ONLY
import io.github.takosasidev.dailymeter.modules.habit.GOAL_NUMERIC
import io.github.takosasidev.dailymeter.modules.habit.HabitCategoryEntity
import io.github.takosasidev.dailymeter.modules.habit.HabitDetailScreen
import io.github.takosasidev.dailymeter.modules.habit.HabitEditScreen
import io.github.takosasidev.dailymeter.modules.habit.HabitEntity
import io.github.takosasidev.dailymeter.modules.habit.HabitHomeScreen
import io.github.takosasidev.dailymeter.modules.habit.HabitManageScreen
import io.github.takosasidev.dailymeter.modules.habit.HabitStatsScreen
import io.github.takosasidev.dailymeter.modules.sleep.SLEEP_MAIN
import io.github.takosasidev.dailymeter.modules.sleep.SLEEP_NAP
import io.github.takosasidev.dailymeter.modules.sleep.SleepEditScreen
import io.github.takosasidev.dailymeter.modules.sleep.SleepHomeScreen
import io.github.takosasidev.dailymeter.modules.sleep.SleepRecordEntity
import io.github.takosasidev.dailymeter.modules.sleep.SleepSettingsEntity
import io.github.takosasidev.dailymeter.modules.sleep.SleepSettingsScreen
import io.github.takosasidev.dailymeter.modules.sleep.SleepStatsScreen
import io.github.takosasidev.dailymeter.modules.sleep.SleepStore
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.ui.settings.AnnualScreen
import io.github.takosasidev.dailymeter.ui.settings.BackupScreen
import io.github.takosasidev.dailymeter.ui.settings.SettingsScreen
import io.github.takosasidev.dailymeter.ui.theme.DailyMeterTheme
import io.github.takosasidev.dailymeter.ui.theme.PaletteColors
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 画面を PC の上で画像にする(端末が無くても見た目を確かめるため)。
 * `gradlew testDebugUnitTest -Pshots` のときだけ app/build/outputs/roborazzi/ に PNG を書く。
 * 画像は比べない(合否を見ない)。見るのは人。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class ScreenshotTest {

    // テスト用の空の Activity を、マニフェストに書かずに登録する(debug の APK に物を足さないため)
    @get:Rule(order = 0)
    val registerActivity = object : TestWatcher() {
        override fun starting(description: Description?) {
            val app = ApplicationProvider.getApplicationContext<Application>()
            shadowOf(app.packageManager)
                .addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Ids(val sleep: Long, val drink: Long, val habit: Long)

    /**
     * 数か月使った状態を DAO で直接入れる(Store の書き込みはウィジェットの更新を呼ぶので通さない)。
     * 長い名前・目安を超えた週・フリーズ・アーカイブ・バッジなど、見た目が崩れやすい物を混ぜる。
     */
    private fun seed(app: Application): Ids = runBlocking {
        // テストごとに Application とファイルの置き場が変わる。前のテストの DB を開いたままにしない
        AppDatabase.closeAndReset()
        val db = AppDatabase.get(app)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        // ---- 睡眠: 直近 45 日の本睡眠と、昼寝 2 回 ----
        val sleep = db.sleepDao()
        db.sleepDao().putSettings(SleepSettingsEntity(targetSleepMinutes = 450, bedtimeReminderEnabled = true, bedtimeReminderTime = "23:30"))
        val tagSets = listOf(listOf("カフェイン"), emptyList(), listOf("運動", "入浴"), listOf("飲酒"), emptyList(), listOf("夜ふかし", "スマホ"))
        var sleepId = 0L
        for (i in 0L..44L) {
            val wakeDay = today.minusDays(i)
            val bed = wakeDay.minusDays(1).atTime(LocalTime.of(22, 40)).plusMinutes((i * 37 % 110)).atZone(zone).toInstant()
            val wake = wakeDay.atTime(LocalTime.of(6, 10)).plusMinutes((i * 23 % 70)).atZone(zone).toInstant()
            val draft = SleepRecordEntity(
                sleepType = SLEEP_MAIN, bedTime = bed.toEpochMilli(), wakeTime = null, durationMinutes = null,
                qualityRating = (2 + (i % 4)).toInt(), factorTags = tagSets[(i % tagSets.size).toInt()].takeIf { it.isNotEmpty() }?.let { MiniJson.encodeStrings(it) },
                memo = if (i == 1L) "夜中に一度目が覚めた。寝る前に読書をしたら寝つきはよかった。" else null,
                createdAt = bed.toEpochMilli(), day = null,
            )
            val id = sleep.put(SleepStore.closed(draft, wake)!!)
            if (i == 1L) sleepId = id
        }
        for (i in listOf(2L, 9L)) {
            val start = today.minusDays(i).atTime(13, 20).atZone(zone).toInstant()
            val nap = SleepRecordEntity(
                sleepType = SLEEP_NAP, bedTime = start.toEpochMilli(), wakeTime = null, durationMinutes = null, qualityRating = null,
                factorTags = null, memo = null, createdAt = start.toEpochMilli(), day = null,
            )
            sleep.put(SleepStore.closed(nap, start.plusSeconds(25 * 60))!!)
        }

        // ---- 飲酒: 直近 70 日。直近 3 日は飲まない(連続を見せる) ----
        val drink = db.drinkDao()
        drink.putSettings(DrinkSettingsEntity(weeklyGuidelineGrams = 100.0))
        val kinds = listOf(
            Triple("ビール", 500, 5.0), Triple("ハイボール", 350, 7.0), Triple("赤ワイン", 180, 12.0),
            Triple("日本酒(純米吟醸・冷や)", 180, 15.0),
        )
        var drinkId = 0L
        for (i in 3L..70L) {
            // 3 日前(今週に入る日)は必ず飲んだ日にして、飲まない日の連続を 2 日にする
            if (i > 3L && (i % 3 == 0L || i % 7 == 5L)) continue
            val (name, ml, abv) = kinds[(i % kinds.size).toInt()]
            val day = today.minusDays(i)
            val id = drink.put(
                DrinkRecordEntity(
                    day = day.toString(), drinkTypeName = name, volumeMl = ml, abvPercent = abv,
                    pureAlcoholGrams = DrinkCalc.pureAlcoholGrams(ml, abv), cost = if (i % 2 == 0L) 280 else 900,
                    location = if (i % 4 == 0L) "外食" else "自宅", memo = if (i == 4L) "友人と。翌朝は少しだるかった。" else null,
                    createdAt = day.atTime(20, 0).atZone(zone).toInstant().toEpochMilli(),
                ),
            )
            if (drinkId == 0L) drinkId = id
            if (i % 5 == 1L) {
                drink.put(
                    DrinkRecordEntity(
                        day = day.toString(), drinkTypeName = "ビール", volumeMl = 350, abvPercent = 5.0,
                        pureAlcoholGrams = DrinkCalc.pureAlcoholGrams(350, 5.0), cost = 230, location = "自宅", memo = null,
                        createdAt = day.atTime(21, 0).atZone(zone).toInstant().toEpochMilli(),
                    ),
                )
            }
        }
        listOf(1L, 2L, 9L).forEach { drink.putSoberDay(SoberDayEntity(today.minusDays(it).toString(), null)) }

        // ---- 習慣: 4 か月前から ----
        val habit = db.habitDao()
        val created = today.minusDays(120).atStartOfDay(zone).toInstant().toEpochMilli()
        val morning = habit.putCategory(HabitCategoryEntity(name = "朝", sortOrder = 0))
        val health = habit.putCategory(HabitCategoryEntity(name = "健康", sortOrder = 1))
        fun h(name: String, icon: String, color: Int, cat: Long?, type: String, config: String, order: Int, numeric: Double? = null, unit: String? = null, freeze: Int = 0, archived: Boolean = false) =
            HabitEntity(
                name = name, iconKey = icon, colorArgb = PaletteColors[color].second.toArgb(), categoryId = cat,
                frequencyType = type, frequencyConfig = config, goalType = if (numeric != null) GOAL_NUMERIC else GOAL_CHECK_ONLY,
                goalTargetValue = numeric, goalUnit = unit, reminderEnabled = order == 0, reminderTimes = if (order == 0) "[\"07:00\"]" else "[]",
                streakFreezeAllowedPerMonth = freeze, sortOrder = order, isArchived = archived, createdAt = created,
            )
        val stretch = habit.putHabit(h("朝のストレッチ", "fitness", 3, morning, "DAILY", "{}", 0, freeze = 2))
        val water = habit.putHabit(h("水を飲む", "water", 1, health, "DAILY", "{}", 1, numeric = 2.0, unit = "L"))
        val phone = habit.putHabit(h("寝る前にスマートフォンを見ない(ベッドに持ち込まない)", "calm", 9, health, "DAILY", "{}", 2))
        val study = habit.putHabit(h("英単語を 20 個覚える", "study", 6, null, "WEEKDAYS", "{\"weekdays\":[1,2,3,4,5]}", 3))
        val run = habit.putHabit(h("ジョギング", "heart", 8, health, "TIMES_PER_WEEK", "{\"times\":3}", 4))
        habit.putHabit(h("日記を書く", "art", 10, null, "DAILY", "{}", 5, archived = true))
        for (i in 0L..119L) {
            val day = today.minusDays(i)
            suspend fun put(id: Long, status: CheckStatus = CheckStatus.DONE, value: Double? = null, memo: String? = null, mood: Int? = null) {
                habit.putCheckIn(
                    CheckInEntity(
                        habitId = id, day = day.toString(), status = status.name, numericValue = value,
                        memo = memo, mood = mood, completedAt = day.atTime(7, 30).atZone(zone).toInstant().toEpochMilli(),
                    ),
                )
            }
            if (i == 9L) put(stretch, CheckStatus.SKIPPED_FREEZE) else if (i % 13 != 6L) put(stretch, memo = if (i == 0L) "肩が軽い" else null, mood = if (i % 4 == 0L) 4 else null)
            put(water, value = if (i == 0L) 1.2 else if (i % 5 == 0L) 1.5 else 2.0)
            if (i > 0 && i % 4 != 0L) put(phone)
            if (day.dayOfWeek.value <= 5 && i % 6 != 2L) put(study)
            if (i > 0 && i % 7 in listOf(1L, 3L, 5L)) put(run)
        }
        habit.putAchievement(AchievementEntity(habitId = stretch, milestoneType = "STREAK_7", achievedAt = today.minusDays(40).atStartOfDay(zone).toInstant().toEpochMilli()))
        habit.putAchievement(AchievementEntity(habitId = stretch, milestoneType = "STREAK_30", achievedAt = today.minusDays(17).atStartOfDay(zone).toInstant().toEpochMilli()))
        habit.putAchievement(AchievementEntity(habitId = study, milestoneType = "STREAK_7", achievedAt = today.minusDays(60).atStartOfDay(zone).toInstant().toEpochMilli()))
        println("SEED sleep=${sleep.all().size} drink=${drink.all().size} habits=${habit.habits().size} checkIns=${habit.checkIns().size}")
        Ids(sleepId, drinkId, stretch)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun 画面を撮る() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val ids = seed(app)
        var settings by mutableStateOf(AppSettingsEntity(themeColorMode = "MANUAL", manualThemeColor = PaletteColors[0].second.toArgb()))
        fun has(text: String, exact: Boolean = false) =
            compose.onAllNodesWithText(text, substring = !exact, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        // 画面ごとの「データが届いた」目印(空の状態や、読み込み前の 0 を撮らないため)
        val screens = linkedMapOf<String, Pair<(() -> Boolean)?, @Composable () -> Unit>>(
            "sleep" to ({ has("本睡眠") } to { SleepHomeScreen({}, {}, {}) }),
            "sleep-edit" to ({ has("夜中に一度") } to { SleepEditScreen(ids.sleep) {} }),
            "sleep-stats" to ({ has("最大") && !has("最大 0分", exact = true) } to { SleepStatsScreen {} }),
            "sleep-settings" to ({ has("7時間30分") } to { SleepSettingsScreen {} }),
            // 連続の日数は「62 日」などにも部分一致するので、文全体で比べる
            "drink" to ({ has("2 日 続いています", exact = true) } to { DrinkHomeScreen({ _, _ -> }, {}, {}) }),
            "drink-edit" to ({ has("純アルコール量") } to { DrinkEditScreen(ids.drink) {} }),
            "drink-stats" to ({ has("最大") && !has("最大 0.0 g", exact = true) } to { DrinkStatsScreen {} }),
            "drink-settings" to ({ has("100") } to { DrinkSettingsScreen {} }),
            "habit" to ({ has("朝のストレッチ") } to { HabitHomeScreen({}, {}, {}, {}) }),
            "habit-detail" to ({ has("朝のストレッチ") } to { HabitDetailScreen(ids.habit, {}, {}) }),
            "habit-edit" to ({ has("朝のストレッチ") } to { HabitEditScreen(ids.habit) {} }),
            "habit-stats" to ({ has("ジョギング") } to { HabitStatsScreen {} }),
            "habit-manage" to ({ has("ジョギング") } to { HabitManageScreen({}, {}) }),
            "settings" to (null to { SettingsScreen(settings, {}, {}) }),
            "backup" to (null to { BackupScreen(settings) {} }),
            "annual" to ({ has("記録した日") } to { AnnualScreen(settings) {} }),
        )
        val long = setOf("sleep", "sleep-edit", "sleep-stats", "drink", "drink-edit", "drink-stats", "habit", "habit-detail", "habit-edit", "habit-stats", "settings", "backup")
        var name by mutableStateOf("")
        compose.setContent {
            DailyMeterTheme(settings) {
                // key で画面ごとに状態を作り直す(前の画面の remember を持ち越さない)
                key(name, settings.themeColorMode, settings.manualThemeColor, settings.darkModeMode) { screens[name]?.second?.invoke() }
            }
        }
        fun shoot(file: String, wait: Boolean = true) {
            val ready = screens[name]?.first
            if (ready != null && wait) {
                // Room は別のスレッドで読むので、その画面の記録が描かれるまで待つ
                runCatching { compose.waitUntil(20_000) { ready() } }.onFailure {
                    // 描かれる前の絵を撮ると、記録 0 件の値(連続 3659 日など)が写った画像が残る。撮る時は止める
                    if (System.getProperty("roborazzi.test.record") == "true") throw AssertionError("SHOT $file: 記録が描かれないので撮らない", it)
                    println("SHOT $file: 記録が描かれない")
                }
            }
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/$file.png")
        }
        val base = settings
        for (n in screens.keys) for (dark in listOf(false, true)) {
            settings = base.copy(darkModeMode = if (dark) "DARK" else "LIGHT")
            name = n
            val suffix = if (dark) "dark" else "light"
            shoot("$n-$suffix")
            if (n in long) {
                repeat(4) { compose.onRoot().performTouchInput { swipeUp() } }
                // 送った後は目印が画面の外に出ることがある(データはもう届いている)
                shoot("$n-$suffix-bottom", wait = false)
            }
        }
        // 習慣の詳しい画面の、年の表示と、日を押した後の欄
        settings = base
        name = "habit-detail"
        shoot("habit-detail-light")
        runCatching {
            compose.onAllNodesWithText("20")[0].performClick()
            compose.onRoot().performTouchInput { swipeUp() }
            shoot("habit-detail-picked-light", wait = false)
            compose.onNodeWithText("年").performScrollTo().performClick()
            shoot("habit-detail-year-light")
        }.onFailure { println("SHOT habit-detail の操作に失敗: $it") }
        // 寝ている途中(進行中)の睡眠の入口
        runBlocking {
            val bed = java.time.Instant.now().minusSeconds(2 * 3600)
            AppDatabase.get(app).sleepDao().put(
                SleepRecordEntity(
                    sleepType = SLEEP_MAIN, bedTime = bed.toEpochMilli(), wakeTime = null, durationMinutes = null, qualityRating = null,
                    factorTags = null, memo = null, createdAt = bed.toEpochMilli(), day = null,
                ),
            )
        }
        name = "sleep"
        runCatching { compose.waitUntil(20_000) { has("起床を記録") } }
        shoot("sleep-ongoing-light", wait = false)

        // 既定の設定(壁紙の色に合わせる)。依頼者の端末(Android 12 以上)ではこちらの見た目になる
        for (n in listOf("habit", "drink")) for (dark in listOf(false, true)) {
            settings = AppSettingsEntity(darkModeMode = if (dark) "DARK" else "LIGHT")
            name = n
            shoot("$n-dynamic-${if (dark) "dark" else "light"}")
        }
        // 色の候補ごとの見え方。赤は error と、ライムは飲まない日の緑とぶつからないか。null は色を選んでいない古い端末
        for ((label, c) in listOf("red" to PaletteColors[7].second.toArgb(), "lime" to PaletteColors[4].second.toArgb(), "fallback" to null)) {
            for (n in listOf("habit", "drink")) {
                settings = AppSettingsEntity(themeColorMode = "MANUAL", manualThemeColor = c, darkModeMode = "LIGHT")
                name = n
                shoot("$n-$label-light")
            }
        }

        // ---- ダイアログ(別の窓に出るので、画面全体を撮る) ----
        fun dialog(file: String, iconButton: Boolean = true, open: () -> Unit) {
            // 前のダイアログを閉じるために画面を作り直した直後は、記録がまだ届いていない。届くまで待ってから押す
            screens[name]?.first?.let { ready -> runCatching { compose.waitUntil(20_000) { ready() } } }
            // 一覧の中の IconButton を押すと、Robolectric では波紋の動きが終わらず「止まらない」と判定される。
            // その時だけ時計を手で進めて、止まるのを待たずに撮る(送りの動きがある操作は、手で進めると長く待たされる)
            compose.mainClock.autoAdvance = !iconButton
            runCatching {
                open()
                // ダイアログの窓は次のフレームで描かれるので、時計とメインのループを交互に進めてから撮る
                repeat(3) {
                    compose.mainClock.advanceTimeBy(500)
                    shadowOf(Looper.getMainLooper()).idle()
                }
                captureScreenRoboImage("build/outputs/roborazzi/$file.png")
            }.onFailure { println("SHOT $file の操作に失敗: $it") }
            // ダイアログの中を押すのは時計を止めていると失敗するので、画面ごと作り直して閉じる
            val current = name
            name = ""
            repeat(3) {
                compose.mainClock.advanceTimeBy(500)
                shadowOf(Looper.getMainLooper()).idle()
            }
            compose.mainClock.autoAdvance = true
            name = current
        }
        for (dark in listOf(false, true)) {
            val suffix = if (dark) "dark" else "light"
            settings = base.copy(darkModeMode = if (dark) "DARK" else "LIGHT")
            name = "habit"
            shoot("habit-$suffix", wait = true)
            dialog("dialog-numeric-$suffix") { compose.onNodeWithContentDescription("数字を足す").performClick() }
            dialog("dialog-undo-$suffix") { compose.onAllNodesWithContentDescription("達成済み(押すと取り消し)")[0].performClick() }
            dialog("dialog-note-$suffix") {
                compose.onAllNodesWithContentDescription("そのほかの操作")[0].performClick()
                // メニューも別の窓なので、出るまで進めてから押す
                repeat(3) {
                    compose.mainClock.advanceTimeBy(500)
                    shadowOf(Looper.getMainLooper()).idle()
                }
                compose.onNodeWithText("メモと気分").performClick()
            }
            name = "drink-edit"
            shoot("drink-edit-$suffix")
            dialog("dialog-delete-$suffix", iconButton = false) { compose.onNodeWithText("この記録を削除").performScrollTo().performClick() }
            name = "sleep-edit"
            shoot("sleep-edit-$suffix")
            dialog("dialog-time-$suffix", iconButton = false) { compose.onAllNodesWithText("時刻")[0].performClick() }
            name = "habit-manage"
            shoot("habit-manage-$suffix")
            dialog("dialog-rename-$suffix") { compose.onNodeWithContentDescription("朝の名前を変える").performClick() }
        }

        // ---- 通知と正確なアラームが許可されていない時の案内 ----
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        for (dark in listOf(false, true)) {
            val suffix = if (dark) "dark" else "light"
            settings = base.copy(darkModeMode = if (dark) "DARK" else "LIGHT")
            name = "sleep-settings"
            shoot("sleep-settings-denied-$suffix")
            name = "settings"
            shoot("settings-denied-$suffix", wait = false)
            runCatching {
                compose.onNodeWithText("リマインダの時刻は", substring = true).performScrollTo()
                shoot("settings-denied-$suffix-reminder", wait = false)
            }.onFailure { println("SHOT settings-denied の操作に失敗: $it") }
        }
    }

    /**
     * 右下の大きなボタンに、読み上げの名前があること(撮影と違い、毎回の testDebugUnitTest で合否を見る)。
     * material3 1.5.0-alpha12 の ExtendedFloatingActionButton は表示の文字を読み上げから外すので、記号の側の名前が要る。
     */
    @Test
    fun 右下のボタンに読み上げの名前がある() {
        AppDatabase.closeAndReset()
        val names = listOf("時刻を入れて記録", "飲酒を記録する", "習慣を作る")
        var index by mutableIntStateOf(0)
        compose.setContent {
            DailyMeterTheme(AppSettingsEntity()) {
                key(index) {
                    when (index) {
                        0 -> SleepHomeScreen({}, {}, {})
                        1 -> DrinkHomeScreen({ _, _ -> }, {}, {})
                        else -> HabitHomeScreen({}, {}, {}, {})
                    }
                }
            }
        }
        names.forEachIndexed { i, label ->
            index = i
            compose.waitForIdle()
            compose.onNode(hasContentDescription(label) and hasClickAction()).assertExists("「$label」の名前を持つ押せる要素が無い")
        }
    }

    /** 記録が 1 件も無い時の各画面を、下のナビごと撮る(入れた直後の見た目)。 */
    @Test
    fun 空の画面と下のナビを撮る() {
        AppDatabase.closeAndReset()
        var settings by mutableStateOf(AppSettingsEntity(themeColorMode = "MANUAL", manualThemeColor = PaletteColors[0].second.toArgb()))
        var round by mutableStateOf(0)
        compose.setContent {
            DailyMeterTheme(settings) {
                // 明暗を替えるたびに入口の画面から作り直す
                key(round) { AppShell(settings, rememberNavController()) }
            }
        }
        for (dark in listOf(false, true)) {
            val suffix = if (dark) "dark" else "light"
            settings = settings.copy(darkModeMode = if (dark) "DARK" else "LIGHT")
            round++
            for ((tab, file) in listOf("睡眠" to "sleep", "飲酒" to "drink", "習慣" to "habit", "設定" to "settings")) {
                runCatching {
                    // 下のナビの札と画面の見出しが同じ文字なので、タブの役の物だけを押す
                    compose.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
                    compose.mainClock.advanceTimeBy(1_500)
                    compose.waitForIdle()
                    compose.onRoot().captureRoboImage("build/outputs/roborazzi/empty-$file-$suffix.png")
                }.onFailure { println("SHOT empty-$file の操作に失敗: $it") }
            }
        }
    }
}
