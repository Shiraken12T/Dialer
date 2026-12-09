package dev.shiraken.aura.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shiraken.aura.container
import dev.shiraken.aura.core.design.AuraTheme
import dev.shiraken.aura.core.design.ThemeMode
import dev.shiraken.aura.core.perf.DisplayTuner
import dev.shiraken.aura.core.perf.resolveMotion
import dev.shiraken.aura.data.Settings

/**
 * Applies the user's theme, accent, motion level and refresh-rate choice. Renders nothing until
 * settings have loaded (a few ms) so there is no theme flash on start.
 */
@Composable
fun AppThemed(content: @Composable (Settings) -> Unit) {
    val context = LocalContext.current
    val repo = remember { context.container.settings }
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = null)
    val s = settings ?: return
    val perf = remember { context.container.performance }
    val motion = remember(s.motion) { resolveMotion(s.motion, perf, context) }
    val dark = when (s.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val activity = context as? Activity
    LaunchedEffect(s.refresh, activity) { activity?.let { DisplayTuner.apply(it, s.refresh) } }
    LaunchedEffect(dark, activity) {
        activity?.window?.let { w ->
            WindowCompat.getInsetsController(w, w.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    AuraTheme(mode = s.theme, amoled = s.amoled, accent = s.accent, motionLevel = motion) {
        content(s)
    }
}

