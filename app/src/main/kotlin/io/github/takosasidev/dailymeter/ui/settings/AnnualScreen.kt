// 年間の振り返りの画面。有効なモジュールから頁を受け取って、横にめくって見せる(FR-8)。
// 頁の中身(何を数えるか)は各モジュールが決める。ここはめくるだけ。
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.takosasidev.dailymeter.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.takosasidev.dailymeter.core.annual.AnnualPage
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.module.ModuleRegistry
import io.github.takosasidev.dailymeter.platform.settings.Clock
import io.github.takosasidev.dailymeter.ui.common.ScreenScaffold

@Composable
fun AnnualScreen(settings: AppSettingsEntity, onBack: () -> Unit) {
    val thisYear = remember { Clock.today().year }
    var year by remember { mutableIntStateOf(thisYear) }
    var pages by remember { mutableStateOf<List<AnnualPage>?>(null) }
    LaunchedEffect(year, settings.enabledModules) {
        pages = null
        pages = ModuleRegistry.all.filter { it.id in settings.enabled }
            .flatMap { module -> runCatching { module.annualPages(year) }.getOrDefault(emptyList()) }
    }

    ScreenScaffold(title = "年間の振り返り", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                IconButton(onClick = { year-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "前の年") }
                Text("${year}年", style = MaterialTheme.typography.titleLarge)
                IconButton(enabled = year < thisYear, onClick = { year++ }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "次の年")
                }
            }
            val list = pages
            when {
                list == null -> Text("集計しています…")
                list.isEmpty() -> Text("有効なモジュールがありません。設定でモジュールを有効にしてください。")
                else -> {
                    val pagerState = rememberPagerState(pageCount = { list.size })
                    HorizontalPager(state = pagerState, modifier = Modifier.weight(1f), pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { index ->
                        val page = list[index]
                        // 頁は中身の高さだけ。大きな空の板にしない
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(32.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        ) {
                            Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(
                                    page.title,
                                    style = MaterialTheme.typography.headlineMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                page.lines.forEach {
                                    Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                    }
                    Text(
                        "${pagerState.currentPage + 1} / ${list.size}(横にめくれます)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
    }
}
