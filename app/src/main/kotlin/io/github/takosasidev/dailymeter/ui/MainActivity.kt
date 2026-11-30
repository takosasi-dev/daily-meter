// 画面の入口。下のナビに「有効なモジュール + 設定」を並べ、各モジュールが登録した画面を出す(FR-1)。
// 開いた時の確かめ(自動のバックアップ、アラームの登録し直し、ウィジェットの更新)もここから投げる。
package io.github.takosasidev.dailymeter.ui

import android.view.ViewGroup
import android.os.Build
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.takosasidev.dailymeter.core.module.ModuleId
import io.github.takosasidev.dailymeter.platform.backup.AutoBackup
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity
import io.github.takosasidev.dailymeter.platform.lock.AppLockGate
import io.github.takosasidev.dailymeter.platform.module.ModuleRegistry
import io.github.takosasidev.dailymeter.platform.reminder.Notifier
import io.github.takosasidev.dailymeter.platform.reminder.ReminderScheduler
import io.github.takosasidev.dailymeter.platform.settings.SettingsRepo
import io.github.takosasidev.dailymeter.ui.settings.AnnualScreen
import io.github.takosasidev.dailymeter.ui.settings.BackupScreen
import io.github.takosasidev.dailymeter.ui.settings.SettingsScreen
import io.github.takosasidev.dailymeter.ui.theme.DailyMeterTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object Routes {
    const val SETTINGS = "settings"
    const val BACKUP = "backup"
    const val ANNUAL = "annual"
}

class MainActivity : ComponentActivity() {

    /**
     * ショートカットや通知から渡された Intent。setIntent() は画面の描き直しを起こさないので、
     * 状態として持ち、処理したら null に戻す(アプリが開いたまま押された時にも進めるように)。
     */
    private val pendingIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android 8.1(API 27)までは、OS が画面の最初の入力欄へ勝手にフォーカスを渡し、キーボードが出る。
        // 入れ物の側でフォーカスを受けて、入力欄には押した時だけ渡す
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            findViewById<ViewGroup>(android.R.id.content).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            }
        }
        // 画面の作り直し(回転・プロセスの復帰)や履歴からの再表示では、前と同じ Intent がもう一度渡される。
        // そのたびにショートカットの操作(起床を記録など)をやり直さないよう、最初の 1 回だけ処理する。
        val replayed = savedInstanceState != null || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        pendingIntent.value = if (replayed) null else intent

        // IO のスレッドに投げて、画面の表示を待たせない。失敗しても、アプリは開く。
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { AutoBackup.runIfDue(applicationContext) }
            runCatching { ReminderScheduler.syncAll(applicationContext) }
            runCatching { ModuleRegistry.refreshWidgets() }
        }

        setContent {
            val context = LocalContext.current
            val settingsFlow = remember { SettingsRepo.observe(context.applicationContext) }
            // 設定が読めるまでは何も出さない(既定の色やロック無しの画面が一瞬見えるのを防ぐ)
            val settings = settingsFlow.collectAsStateWithLifecycle(initialValue = null).value ?: return@setContent
            DailyMeterTheme(settings) {
                AppLockGate(enabled = settings.appLockEnabled) {
                    val navController = rememberNavController()
                    AppShell(settings, navController)
                    HandleLaunchIntent(navController, settings.enabled, pendingIntent.value) { pendingIntent.value = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntent.value = intent
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

/** internal なのは、PC の上で下のナビごと画像にするため(ScreenshotTest)。 */
@Composable
internal fun AppShell(settings: AppSettingsEntity, navController: NavHostController) {
    val tabs = ModuleRegistry.all.filter { it.id in settings.enabled }.map { Tab(it.entryRoute(), it.label, it.icon) } +
        Tab(Routes.SETTINGS, "設定", Icons.Filled.Settings)
    // 最初に出す画面は、開いた時点の先頭のタブ。後から設定を変えても動かさない
    val start = remember { tabs.first().route }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val onTopLevel = tabs.any { it.route == currentRoute }

    // 設定でモジュールを無効にしたあと「戻る」で、その無効のモジュールの入口に出てしまうことがある
    // (下のナビに無いので行き場が無くなる)。その画面を履歴から外して、設定へ送る。
    val onDisabledEntry = ModuleRegistry.all.any { it.id !in settings.enabled && it.entryRoute() == currentRoute }
    LaunchedEffect(onDisabledEntry) {
        val route = currentRoute
        if (onDisabledEntry && route != null) {
            navController.navigate(Routes.SETTINGS) {
                popUpTo(route) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        bottomBar = {
            // 掘り下げた先の画面では下のナビを畳む(戻る操作とタブの切り替えが混ざらないように)
            AnimatedVisibility(visible = onTopLevel, enter = expandVertically(), exit = shrinkVertically()) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(start) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        // 外側で空けた分を「使用済み」と伝えないと、各画面の Scaffold がもう一度同じ余白を足す
        NavHost(
            navController = navController,
            startDestination = start,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { fadeIn(tween(200)) },
            exitTransition = { fadeOut(tween(150)) },
            popEnterTransition = { fadeIn(tween(200)) },
            popExitTransition = { fadeOut(tween(150)) },
        ) {
            // 無効のモジュールの画面も登録はしておく(下のナビに出ないので、入口が無いだけ)
            ModuleRegistry.all.forEach { it.graph(this, navController) }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    settings,
                    onOpenBackup = { navController.navigate(Routes.BACKUP) { launchSingleTop = true } },
                    onOpenAnnual = { navController.navigate(Routes.ANNUAL) { launchSingleTop = true } },
                )
            }
            composable(Routes.BACKUP) { BackupScreen(settings, onBack = { navController.popBackStack() }) }
            composable(Routes.ANNUAL) { AnnualScreen(settings, onBack = { navController.popBackStack() }) }
        }
    }
}

/** ショートカットや通知から開かれたときの行き先を処理する。無効のモジュールの行き先には進まない。 */
@Composable
private fun HandleLaunchIntent(navController: NavHostController, enabled: Set<ModuleId>, intent: Intent?, onHandled: () -> Unit) {
    LaunchedEffect(intent) {
        if (intent == null) return@LaunchedEffect
        val destination = intent.getStringExtra(Notifier.EXTRA_DESTINATION)
        if (destination != null) {
            val route = ModuleRegistry.all.filter { it.id in enabled }.firstNotNullOfOrNull { it.routeFor(destination) }
            if (route != null) navController.navigate(route) { launchSingleTop = true }
        }
        // 同じ Intent で 2 回進まないよう、処理したら捨てる
        onHandled()
    }
}
