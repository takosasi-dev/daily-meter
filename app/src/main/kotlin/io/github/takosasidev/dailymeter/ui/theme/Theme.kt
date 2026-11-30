// アプリ全体の配色。壁紙に合わせた配色(Android 12 以降)か、手動で選んだ色。ダークモードはアプリで 1 つ(D-17)。
package io.github.takosasidev.dailymeter.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import io.github.takosasidev.dailymeter.platform.db.AppSettingsEntity

/** 手動のテーマの色と、習慣の色の候補。一般的な色だけを並べる。 */
val PaletteColors: List<Pair<String, Color>> = listOf(
    "インディゴ" to Color(0xFF3F51B5),
    "ブルー" to Color(0xFF1976D2),
    "ティール" to Color(0xFF00796B),
    "グリーン" to Color(0xFF2E7D32),
    "ライム" to Color(0xFF7C8B00),
    "アンバー" to Color(0xFFC77700),
    "オレンジ" to Color(0xFFE07A2F),
    "レッド" to Color(0xFFC62828),
    "ローズ" to Color(0xFFB3325B),
    "パープル" to Color(0xFF6750A4),
    "ブラウン" to Color(0xFF6D4C41),
    "グレー" to Color(0xFF546E7A),
)

private val FallbackLight = lightColorScheme()
private val FallbackDark = darkColorScheme()

@Composable
fun isDark(settings: AppSettingsEntity): Boolean = when (settings.darkModeMode) {
    "LIGHT" -> false
    "DARK" -> true
    else -> isSystemInDarkTheme()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DailyMeterTheme(settings: AppSettingsEntity, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isDark(settings)
    val manual = settings.manualThemeColor
    val scheme = if (usesDynamic(settings)) {
        // Android 12 以降は壁紙に合わせた配色
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        // 色を選んでいない古い端末も、標準の紫ではなく、色の候補の先頭(設定で「色を選ぶ」にした時の最初の色)にする
        schemeFromSeed(manual?.let { Color(it) } ?: PaletteColors.first().second, dark)
    }
    MaterialExpressiveTheme(colorScheme = scheme, content = content)
}

private fun usesDynamic(settings: AppSettingsEntity) =
    settings.themeColorMode == "DYNAMIC" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * ホーム画面のウィジェット(Glance)の配色の (ライト, ダーク) の組。アプリと同じ規則で選ぶ。
 * 壁紙に合わせ、ダークも端末に合わせる時は null を返す(Glance の動的な色のほうが、壁紙を変えた時にすぐ追従する)。
 */
fun widgetSchemes(context: Context, settings: AppSettingsEntity): Pair<ColorScheme, ColorScheme>? {
    val dynamic = usesDynamic(settings)
    if (dynamic && settings.darkModeMode != "LIGHT" && settings.darkModeMode != "DARK") return null
    val seed = settings.manualThemeColor?.let { Color(it) } ?: PaletteColors.first().second
    val light = if (dynamic) dynamicLightColorScheme(context) else schemeFromSeed(seed, dark = false)
    val dark = if (dynamic) dynamicDarkColorScheme(context) else schemeFromSeed(seed, dark = true)
    return when (settings.darkModeMode) {
        "LIGHT" -> light to light
        "DARK" -> dark to dark
        else -> light to dark
    }
}

/** 画面がダークの配色かどうか(地の明るさで見る。壁紙の配色でも合う)。 */
@Composable
fun isDarkScheme(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/**
 * 色を「淡い地」と「濃い前景(アイコン・文字)」の組にする。濃いベタ塗りより落ち着いて見え、
 * 前景は地に対して読める濃さにする(ライトは黒へ、ダークは白へ寄せる)。習慣のアイコンの丸に使う。
 */
@Composable
fun accentTones(color: Color): Pair<Color, Color> {
    val surface = MaterialTheme.colorScheme.surface
    return if (surface.luminance() < 0.5f) {
        lerp(surface, color, 0.3f) to lerp(color, Color.White, 0.55f)
    } else {
        lerp(surface, color, 0.14f) to lerp(color, Color.Black, 0.35f)
    }
}

/**
 * 種の色からの配色。primary の系統に加えて、背景・カード・トーンのボタンの地にも種の色を薄く混ぜる
 * (混ぜないと標準の紫がかった灰色が残り、カードが沈んで見える)。
 * shortcut: 色相を保った正式なトーンの計算はしない。そろえたくなったら配色のライブラリを足す
 */
private fun schemeFromSeed(seed: Color, dark: Boolean): ColorScheme {
    val base = if (dark) Color(0xFF111318) else Color.White
    fun tint(f: Float) = lerp(base, seed, f)
    return if (dark) {
        FallbackDark.copy(
            primary = seed.lighten(0.4f),
            onPrimary = Color.Black,
            primaryContainer = seed.darken(0.35f),
            onPrimaryContainer = seed.lighten(0.7f),
            secondary = seed.lighten(0.25f),
            secondaryContainer = tint(0.32f),
            onSecondaryContainer = seed.lighten(0.75f),
            tertiaryContainer = tint(0.24f),
            onTertiaryContainer = seed.lighten(0.7f),
            onSurface = Color(0xFFE2E2E9),
            onBackground = Color(0xFFE2E2E9),
            onSurfaceVariant = lerp(Color(0xFFC4C6D0), seed, 0.15f),
            outline = lerp(Color(0xFF8E9099), seed, 0.2f),
            outlineVariant = tint(0.28f),
            background = tint(0.03f),
            surface = tint(0.03f),
            surfaceVariant = tint(0.16f),
            surfaceTint = seed.lighten(0.4f),
            surfaceContainerLowest = base,
            surfaceContainerLow = tint(0.06f),
            surfaceContainer = tint(0.09f),
            surfaceContainerHigh = tint(0.12f),
            surfaceContainerHighest = tint(0.16f),
        )
    } else {
        FallbackLight.copy(
            primary = seed,
            onPrimary = Color.White,
            primaryContainer = seed.lighten(0.72f),
            onPrimaryContainer = seed.darken(0.5f),
            secondary = seed.darken(0.15f),
            secondaryContainer = tint(0.2f),
            onSecondaryContainer = seed.darken(0.6f),
            tertiaryContainer = tint(0.14f),
            onTertiaryContainer = seed.darken(0.55f),
            onSurface = Color(0xFF1A1B21),
            onBackground = Color(0xFF1A1B21),
            onSurfaceVariant = lerp(Color(0xFF44464F), seed, 0.2f),
            outline = lerp(Color(0xFF757780), seed, 0.2f),
            outlineVariant = tint(0.22f),
            background = tint(0.02f),
            surface = tint(0.02f),
            surfaceVariant = tint(0.1f),
            surfaceTint = seed,
            surfaceContainerLowest = base,
            surfaceContainerLow = tint(0.04f),
            surfaceContainer = tint(0.06f),
            surfaceContainerHigh = tint(0.08f),
            surfaceContainerHighest = tint(0.1f),
        )
    }
}

fun Color.lighten(f: Float) = Color(
    red = red + (1f - red) * f,
    green = green + (1f - green) * f,
    blue = blue + (1f - blue) * f,
    alpha = alpha,
)

fun Color.darken(f: Float) = Color(red = red * (1f - f), green = green * (1f - f), blue = blue * (1f - f), alpha = alpha)
