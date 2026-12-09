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
    IRIS("Iris", Color(0xFF6B5BFF), Color(0xFF9D92FF)),
    OCEAN("Ocean", Color(0xFF0A84D6), Color(0xFF5CB8FF)),
    MINT("Mint", Color(0xFF0E9F7E), Color(0xFF4FD8B4)),
    CORAL("Coral", Color(0xFFE5533D), Color(0xFFFF8A75)),
    AMBER("Amber", Color(0xFFC77700), Color(0xFFFFB648)),
    ROSE("Rose", Color(0xFFD6336C), Color(0xFFFF7BA8)),
    WALLPAPER("Wallpaper", Color(0xFF6B5BFF), Color(0xFF9D92FF)),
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
    val bg = if (amoled) Color.Black else Color(0xFF0D0C14)
    AuraColors(
        isDark = true,
        bg = bg,
        surface = if (amoled) Color(0xFF0E0E12) else Color(0xFF16151F),
        surfaceHigh = if (amoled) Color(0xFF1A1A20) else Color(0xFF211F2C),
        surfaceSunken = if (amoled) Color(0xFF070709) else Color(0xFF110F18),
        stroke = Color(0x1FFFFFFF),
        text = Color(0xFFF3F1FA),
        textMuted = Color(0xFFA9A5BC),
        textFaint = Color(0xFF6E6A82),
        accent = accentColor,
        accentSoft = lerp(bg, accentColor, 0.18f),
        onAccent = Color(0xFF0D0C14),
        success = Color(0xFF34D399),
        successSoft = Color(0x2634D399),
        danger = Color(0xFFFF5C6C),
        dangerSoft = Color(0x26FF5C6C),
        warning = Color(0xFFFFC145),
        scrim = Color(0x99000000),
    )
} else {
    val bg = Color(0xFFF6F5FB)
    AuraColors(
        isDark = false,
        bg = bg,
        surface = Color(0xFFFFFFFF),
        surfaceHigh = Color(0xFFEFEDF7),
        surfaceSunken = Color(0xFFEAE8F2),
        stroke = Color(0x14000000),
        text = Color(0xFF15131F),
        textMuted = Color(0xFF5F5B70),
        textFaint = Color(0xFF9C98AC),
        accent = accentColor,
        accentSoft = lerp(Color.White, accentColor, 0.14f),
        onAccent = Color.White,
        success = Color(0xFF10A36F),
        successSoft = Color(0x1F10A36F),
        danger = Color(0xFFE5354A),
        dangerSoft = Color(0x1AE5354A),
        warning = Color(0xFFD48A00),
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
