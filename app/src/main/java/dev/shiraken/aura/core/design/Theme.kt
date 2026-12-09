package dev.shiraken.aura.core.design

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class Accent(val label: String, val light: Color, val dark: Color) {
    IRIS("Iris", Color(0xFF5640FF), Color(0xFF8E7DFF)),
    OCEAN("Ocean", Color(0xFF0070D1), Color(0xFF3DA9FF)),
    MINT("Mint", Color(0xFF008A66), Color(0xFF26D6A4)),
    CORAL("Coral", Color(0xFFDC3B22), Color(0xFFFF6B52)),
    AMBER("Amber", Color(0xFFB36600), Color(0xFFFFA91A)),
    ROSE("Rose", Color(0xFFCC1A5A), Color(0xFFFF5A92)),
    WALLPAPER("Wallpaper", Color(0xFF5640FF), Color(0xFF8E7DFF)),
}

@Immutable
data class AuraColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val surfaceSunken: Color,
    val stroke: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val success: Color,
    val successSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warning: Color,
    val scrim: Color,
)

private fun wallpaperAccent(context: Context, dark: Boolean): Color? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val res = if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
    return Color(context.getColor(res))
}

fun auraColors(dark: Boolean, amoled: Boolean, accentColor: Color): AuraColors = if (dark) {
    val bg = if (amoled) Color.Black else Color(0xFF0B0A11)
    AuraColors(
        isDark = true,
        bg = bg,
        surface = if (amoled) Color(0xFF121217) else Color(0xFF1A1925),
        surfaceHigh = if (amoled) Color(0xFF202027) else Color(0xFF282637),
        surfaceSunken = if (amoled) Color(0xFF08080A) else Color(0xFF110F19),
        stroke = Color(0x2BFFFFFF),
        text = Color(0xFFFCFBFF),
        textMuted = Color(0xFFC9C5DA),
        textFaint = Color(0xFF8E8AA3),
        accent = accentColor,
        accentSoft = lerp(bg, accentColor, 0.26f),
        onAccent = Color(0xFF0D0C14),
        success = Color(0xFF2EE59D),
        successSoft = Color(0x382EE59D),
        danger = Color(0xFFFF4D5F),
        dangerSoft = Color(0x38FF4D5F),
        warning = Color(0xFFFFB81F),
        scrim = Color(0x99000000),
    )
} else {
    val bg = Color(0xFFF1F0F7)
    AuraColors(
        isDark = false,
        bg = bg,
        surface = Color(0xFFFFFFFF),
        surfaceHigh = Color(0xFFE5E3EF),
        surfaceSunken = Color(0xFFE2E0EC),
        stroke = Color(0x21000000),
        text = Color(0xFF0C0A16),
        textMuted = Color(0xFF433F57),
        textFaint = Color(0xFF75718A),
        accent = accentColor,
        accentSoft = lerp(Color.White, accentColor, 0.2f),
        onAccent = Color.White,
        success = Color(0xFF048F5A),
        successSoft = Color(0x2B048F5A),
        danger = Color(0xFFDB2238),
        dangerSoft = Color(0x26DB2238),
        warning = Color(0xFFC07800),
        scrim = Color(0x66000000),
    )
}

val LocalAuraColors = staticCompositionLocalOf { auraColors(false, false, Accent.IRIS.light) }
val LocalAuraType = staticCompositionLocalOf { AuraType() }
val LocalAuraMotion = staticCompositionLocalOf { AuraMotion(MotionLevel.FULL) }

object Aura {
    val colors: AuraColors
        @Composable @ReadOnlyComposable get() = LocalAuraColors.current
    val type: AuraType
        @Composable @ReadOnlyComposable get() = LocalAuraType.current
    val motion: AuraMotion
        @Composable @ReadOnlyComposable get() = LocalAuraMotion.current
}

@Composable
fun AuraTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    amoled: Boolean = false,
    accent: Accent = Accent.IRIS,
    motionLevel: MotionLevel = MotionLevel.FULL,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = remember(dark, amoled, accent) {
        val accentColor = if (accent == Accent.WALLPAPER) {
            wallpaperAccent(context, dark) ?: if (dark) accent.dark else accent.light
        } else if (dark) accent.dark else accent.light
        auraColors(dark, amoled, accentColor)
    }
    val motion = remember(motionLevel) { AuraMotion(motionLevel) }
    val selection = remember(colors) {
        TextSelectionColors(handleColor = colors.accent, backgroundColor = colors.accent.copy(alpha = 0.3f))
    }
    CompositionLocalProvider(
        LocalAuraColors provides colors,
        LocalAuraType provides AuraType(),
        LocalAuraMotion provides motion,
        LocalTextSelectionColors provides selection,
        content = content,
    )
}
