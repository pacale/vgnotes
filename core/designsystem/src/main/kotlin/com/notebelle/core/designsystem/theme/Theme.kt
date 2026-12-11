package com.notebelle.core.designsystem.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import com.notebelle.core.designsystem.locale.LocalIsItalian

val LocalNoteBelleDarkTheme = staticCompositionLocalOf { false }

@Immutable
data class VgExtendedColors(
    val tonal: Color,
    val border: Color,
    val amber: Color,
    val amberSoft: Color,
    val onAmberSoft: Color,
    val cardPaper: Color,
    val sidebarBg: Color,
    val pillBg: Color,
    val successBg: Color,
    val successFg: Color,
    val infoBg: Color,
    val infoFg: Color,
    val warningBg: Color,
    val warningFg: Color,
    val purpleBg: Color,
    val purpleFg: Color,
)

private val LightVgColors = VgExtendedColors(
    tonal = TonalLight,
    border = BorderLight,
    amber = AccentAmber,
    amberSoft = AccentAmberSoftLight,
    onAmberSoft = AccentAmberOnSoftLight,
    cardPaper = SurfaceLight,
    sidebarBg = TonalLight,
    pillBg = SurfaceLight,
    successBg = Color(0x1F2E7D32),
    successFg = Color(0xFF1B5E20),
    infoBg = Color(0x1F1B5FAA),
    infoFg = Color(0xFF1B5FAA),
    warningBg = Color(0x20E65100),
    warningFg = Color(0xFFB24000),
    purpleBg = Color(0x1F7B1FA2),
    purpleFg = Color(0xFF7B1FA2),
)

private val DarkVgColors = VgExtendedColors(
    tonal = TonalDark,
    border = BorderDark,
    amber = AccentAmber,
    amberSoft = AccentAmberSoftDark,
    onAmberSoft = AccentAmberOnSoftDark,
    cardPaper = SurfaceDark,
    sidebarBg = TonalDark,
    pillBg = SurfaceDark,
    successBg = Color(0x2E4CAF50),
    successFg = Color(0xFF81C784),
    infoBg = Color(0x2E64B5F6),
    infoFg = Color(0xFF90CAF9),
    warningBg = Color(0x2EFFB74D),
    warningFg = Color(0xFFFFCC80),
    purpleBg = Color(0x2ECE93D8),
    purpleFg = Color(0xFFCE93D8),
)

val LocalVgColors = staticCompositionLocalOf { LightVgColors }

object VgTheme {
    val colors: VgExtendedColors
        @Composable get() = LocalVgColors.current
}

private val LightColors = lightColorScheme(
    primary = InkBlue,
    onPrimary = Color.White,
    primaryContainer = InkBlueSoft,
    onPrimaryContainer = InkBlueDarkContainer,
    secondary = AccentAmber,
    onSecondary = TextPrimaryLight,
    secondaryContainer = AccentAmberSoftLight,
    onSecondaryContainer = AccentAmberOnSoftLight,
    background = PaperLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = TonalLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = SurfaceLight,
    surfaceContainerLow = PaperLight,
    surfaceContainer = TonalLight,
    surfaceContainerHigh = TonalLightHigh,
    surfaceContainerHighest = BorderLight,
    outline = OutlineLight,
    outlineVariant = BorderLight,
    error = ErrorLight,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

private val DarkColors = darkColorScheme(
    primary = InkBlueLight,
    onPrimary = Color(0xFF0C2545),
    primaryContainer = InkBlueDarkBg,
    onPrimaryContainer = InkBlueDarkOnContainer,
    secondary = AccentAmber,
    onSecondary = TextPrimaryLight,
    secondaryContainer = AccentAmberSoftDark,
    onSecondaryContainer = AccentAmberOnSoftDark,
    background = PaperDark,
    onBackground = TextPrimaryDark,
    surface = SurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = TonalDarkHigh,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = PaperDark,
    surfaceContainerLow = TonalDark,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = TonalDarkHigh,
    surfaceContainerHighest = BorderDark,
    outline = OutlineDark,
    outlineVariant = BorderDark,
    error = ErrorDark,
    onError = Color(0xFF3B0D0D),
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
)

@Composable
private fun animateThemeColor(target: Color): Color = animateColorAsState(
    targetValue = target,
    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
    label = "theme-color",
).value

@Composable
private fun animatedColorScheme(target: ColorScheme): ColorScheme = target.copy(
    primary = animateThemeColor(target.primary),
    onPrimary = animateThemeColor(target.onPrimary),
    primaryContainer = animateThemeColor(target.primaryContainer),
    onPrimaryContainer = animateThemeColor(target.onPrimaryContainer),
    background = animateThemeColor(target.background),
    onBackground = animateThemeColor(target.onBackground),
    surface = animateThemeColor(target.surface),
    onSurface = animateThemeColor(target.onSurface),
    surfaceVariant = animateThemeColor(target.surfaceVariant),
    onSurfaceVariant = animateThemeColor(target.onSurfaceVariant),
    surfaceContainerLowest = animateThemeColor(target.surfaceContainerLowest),
    surfaceContainerLow = animateThemeColor(target.surfaceContainerLow),
    surfaceContainer = animateThemeColor(target.surfaceContainer),
    surfaceContainerHigh = animateThemeColor(target.surfaceContainerHigh),
    surfaceContainerHighest = animateThemeColor(target.surfaceContainerHighest),
    outline = animateThemeColor(target.outline),
    outlineVariant = animateThemeColor(target.outlineVariant),
)

@Composable
private fun animatedVgColors(target: VgExtendedColors): VgExtendedColors = target.copy(
    tonal = animateThemeColor(target.tonal),
    border = animateThemeColor(target.border),
    cardPaper = animateThemeColor(target.cardPaper),
    sidebarBg = animateThemeColor(target.sidebarBg),
    pillBg = animateThemeColor(target.pillBg),
    successBg = animateThemeColor(target.successBg),
    successFg = animateThemeColor(target.successFg),
    infoBg = animateThemeColor(target.infoBg),
    infoFg = animateThemeColor(target.infoFg),
    warningBg = animateThemeColor(target.warningBg),
    warningFg = animateThemeColor(target.warningFg),
    purpleBg = animateThemeColor(target.purpleBg),
    purpleFg = animateThemeColor(target.purpleFg),
)

@Composable
fun NoteBelleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val config = LocalConfiguration.current
    val isItalian = config.locales[0]?.language?.equals("it", ignoreCase = true) == true
    val animatedColors = animatedColorScheme(if (darkTheme) DarkColors else LightColors)
    val animatedExtended = animatedVgColors(if (darkTheme) DarkVgColors else LightVgColors)
    CompositionLocalProvider(
        LocalNoteBelleDarkTheme provides darkTheme,
        LocalVgColors provides animatedExtended,
        LocalIsItalian provides isItalian,
    ) {
        MaterialTheme(
            colorScheme = animatedColors,
            typography = NoteBelleTypography,
            content = content,
        )
    }
}
