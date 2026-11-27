// 飲酒の集計の画面(日・週・月の量と費用、推移のグラフ、傾向)と、飲酒の設定の画面。
// 診断や断定はしない。設定の画面に、医療の専門家への相談をすすめる文を出す(FR-25)。
package io.github.takosasidev.dailymeter.modules.drink

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.takosasidev.dailymeter.core.Format
import io.github.takosasidev.dailymeter.core.Provisional
import io.github.takosasidev.dailymeter.core.aggregate.Aggregate
import io.github.takosasidev.dailymeter.core.aggregate.Bucket
import io.github.takosasidev.dailymeter.core.drink.DrinkCalc
import io.github.takosasidev.dailymeter.core.insight.InsightEngine
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.platform.settings.appScope
import io.github.takosasidev.dailymeter.ui.common.ChartPoint
import io.github.takosasidev.dailymeter.ui.common.GroupGap
import io.github.takosasidev.dailymeter.ui.common.Segmented
import io.github.takosasidev.dailymeter.ui.common.StatTile
import io.github.takosasidev.dailymeter.ui.common.groupShape
import io.github.takosasidev.dailymeter.ui.common.InsightList
import io.github.takosasidev.dailymeter.ui.common.LineChart
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold
import io.github.takosasidev.dailymeter.ui.common.SectionCard
import io.github.takosasidev.dailymeter.ui.common.SwitchRow
import io.github.takosasidev.dailymeter.ui.common.bucketFrom
import io.github.takosasidev.dailymeter.ui.common.bucketLabel
import kotlinx.coroutines.launch

@Composable
fun DrinkStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val dao = remember { DrinkStore.dao(context) }
    val records by remember { dao.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val soberDays by remember { dao.observeSoberDays() }.collectAsStateWithLifecycle(emptyList())
    val app by remember { SettingsRepo.observe(context) }.collectAsStateWithLifecycle(AppSettingsEntity())
    val today = remember { Clock.today() }
    val week = app.week
    val grams = remember(records) { records.dayGrams() }
    val cost = remember(records) { records.dayCost() }
    var bucket by remember { mutableStateOf(Bucket.DAY) }

    ScreenScaffold(title = "飲酒の集計", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            SectionCard("合計", shape = groupShape(0, 3)) {
                val monthStart = today.withDayOfMonth(1)
                val monthEnd = today.withDayOfMonth(today.lengthOfMonth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("今日", Format.grams(Aggregate.total(grams, today, today)), Modifier.weight(1f), "${Aggregate.total(cost, today, today).toLong()} 円")
                    StatTile("今週", Format.grams(DrinkCalc.weekGrams(grams, today, week)), Modifier.weight(1f), "${Aggregate.weekTotal(cost, today, week).toLong()} 円")
                    StatTile(
                        "今月", Format.grams(Aggregate.total(grams, monthStart, monthEnd)), Modifier.weight(1f),
                        "${Aggregate.total(cost, monthStart, monthEnd).toLong()} 円",
                    )
                }
            }

            SectionCard("推移", shape = groupShape(1, 3)) {
                Segmented(listOf(Bucket.DAY to "日ごと", Bucket.WEEK to "週ごと", Bucket.MONTH to "月ごと"), bucket, { bucket = it })
                val from = bucketFrom(today, bucket)
                Text("純アルコール量", style = MaterialTheme.typography.labelLarge)
                LineChart(
                    Aggregate.sum(grams, from, today, bucket, week).map { ChartPoint(bucketLabel(it.day, bucket), it.value) },
                    yLabel = { Format.grams(it) },
                )
                Text("費用", style = MaterialTheme.typography.labelLarge)
                LineChart(
                    Aggregate.sum(cost, from, today, bucket, week).map { ChartPoint(bucketLabel(it.day, bucket), it.value) },
                    yLabel = { "${it.toLong()} 円" },
                    lineColor = MaterialTheme.colorScheme.secondary,
                )
            }

            SectionCard("傾向", shape = groupShape(2, 3)) {
                val startDay = remember(records, soberDays) { DrinkStore.startDay(context, records, soberDays) }
                InsightList(
                    InsightEngine(Provisional.DRINK_INSIGHT_MIN_SAMPLES).run(DrinkCalc.insightRules(records.size, grams, today, startDay)),
                )
            }
        }
    }
}

@Composable
fun DrinkSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val stored by remember { DrinkStore.dao(context).observeSettings() }.collectAsStateWithLifecycle(null)
    val settings = stored ?: DrinkSettingsEntity()
    fun put(next: DrinkSettingsEntity) {
        appScope.launch { DrinkStore.putSettings(context, next) }
    }

    ScreenScaffold(title = "飲酒の設定", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
        ) {
            SectionCard("週の目安", shape = groupShape(0, 3)) {
                Text(
                    "1 週間の純アルコール量の目安を、自分で決められます。アプリが数字をすすめることはありません。空にすると、目安を表示しません。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                var text by remember(stored) { mutableStateOf(settings.weeklyGuidelineGrams?.let { Format.number(it) }.orEmpty()) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { input ->
                        text = input
                        val value = input.trim().toDoubleOrNull()
                        if (input.isBlank()) put(settings.copy(weeklyGuidelineGrams = null))
                        else if (value != null && value > 0) put(settings.copy(weeklyGuidelineGrams = value))
                    },
                    label = { Text("週の目安(g)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionCard("飲まない日の連続", shape = groupShape(1, 3)) {
                SwitchRow(
                    title = "飲まない日の連続を表示する",
                    subtitle = "飲酒の記録が 1 件でもある日で、連続は 0 に戻ります(量による例外はありません)。",
                    checked = settings.soberDayStreakEnabled,
                    onChange = { on -> put(settings.copy(soberDayStreakEnabled = on)) },
                )
            }

            SectionCard("このアプリの位置づけ", shape = groupShape(2, 3)) {
                Text(
                    "このアプリは、自分の飲酒を記録して見えるようにするための道具です。医療の助言や診断をする物ではありません。" +
                        "飲酒の量に不安がある時は、医療の専門家に相談してください。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "純アルコール量は「量(mL)× 度数(%)÷ 100 × 0.8」で計算しています。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
