package dev.shiraken.aura.ui.onboarding

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.telecom.IslandController
import dev.shiraken.aura.telecom.TelecomHelper

private val corePermissions = arrayOf(
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.READ_CALL_LOG,
    Manifest.permission.CALL_PHONE,
)

private val allPermissions: Array<String> = buildList {
    addAll(corePermissions)
    add(Manifest.permission.WRITE_CONTACTS)
    add(Manifest.permission.WRITE_CALL_LOG)
    add(Manifest.permission.READ_PHONE_STATE)
    add(Manifest.permission.READ_PHONE_NUMBERS)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
}.toTypedArray()

fun hasCorePermissions(context: Context): Boolean = corePermissions.all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val c = Aura.colors
    val motion = Aura.motion
    var tick by remember { mutableIntStateOf(0) }
    var isDefault by remember { mutableStateOf(TelecomHelper.isDefaultDialer(context)) }
    val granted = remember(tick) { hasCorePermissions(context) }

    val requestDefault = dev.shiraken.aura.ui.common.rememberDefaultDialerRequest { ok ->
        isDefault = ok
        tick++
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
    }
    // The overlay permission is granted in system settings, so re-check whenever we come back.
    var overlay by remember { mutableStateOf(IslandController.canOverlay(context)) }
    // Android 14+: showing the call screen over the lock screen needs "full-screen notifications".
    fun canFullScreen() = Build.VERSION.SDK_INT < 34 ||
        context.getSystemService(android.app.NotificationManager::class.java)?.canUseFullScreenIntent() != false
    var fullScreen by remember { mutableStateOf(canFullScreen()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                overlay = IslandController.canOverlay(context)
                fullScreen = canFullScreen()
                isDefault = TelecomHelper.isDefaultDialer(context)
                tick++
                IslandController.recheck()
            }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(c.accentSoft, c.bg, c.bg))),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .bounceScroll()
                .verticalScroll(rememberScrollState(), flingBehavior = glideFling())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            Spacer(Modifier.height(48.dp))
            AnimatedVisibility(appear, enter = fadeIn(motion.slow()) + slideInVertically(motion.slow<IntOffset>()) { it / 3 }) {
                Column {
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(c.accent),
                        contentAlignment = Alignment.Center,
                    ) { Icon(AuraIcons.PhoneFilled, tint = c.onAccent, size = 34.dp) }
                    Spacer(Modifier.height(28.dp))
                    Txt("Dialer", style = Aura.type.display)
                    Spacer(Modifier.height(8.dp))
                    Txt("Calls, contacts and recents — fast, private and beautiful.", style = Aura.type.subtitle, color = c.textMuted)
                }
            }
            Spacer(Modifier.height(36.dp))
            Card {
                SettingRow(
                    "Set as default phone app",
                    subtitle = if (isDefault) "Done — Dialer handles your calls" else "Required to show the call screen and block numbers",
                    icon = AuraIcons.Shield,
                    iconTint = if (isDefault) c.success else c.accent,
                    onClick = if (isDefault) null else requestDefault,
                    trailing = { if (isDefault) Icon(AuraIcons.Check, tint = c.success) else Icon(AuraIcons.ChevronRight, tint = c.textFaint) },
                )
                SettingRow(
                    "Contacts, call log & calling",
                    subtitle = if (granted) "Granted" else "Needed to show your contacts and recents",
                    icon = AuraIcons.Users,
                    iconTint = if (granted) c.success else c.accent,
                    onClick = { permLauncher.launch(allPermissions) },
                    trailing = { if (granted) Icon(AuraIcons.Check, tint = c.success) else Icon(AuraIcons.ChevronRight, tint = c.textFaint) },
                )
                if (Build.VERSION.SDK_INT >= 34) SettingRow(
                    "Full-screen incoming calls",
                    subtitle = if (fullScreen) "Allowed — calls ring full screen, even when locked" else "Allow full-screen notifications so calls show over the lock screen",
                    icon = AuraIcons.Monitor,
                    iconTint = if (fullScreen) c.success else c.accent,
                    onClick = if (fullScreen) null else ({
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:${context.packageName}")),
                            )
                        }
                    }),
                    trailing = { if (fullScreen) Icon(AuraIcons.Check, tint = c.success) else Icon(AuraIcons.ChevronRight, tint = c.textFaint) },
                )
                SettingRow(
                    "Call island",
                    subtitle = if (overlay) "Allowed — calls show as a pill over other apps" else "Allow “display over other apps” to keep calls in a small pill",
                    icon = AuraIcons.Layers,
                    iconTint = if (overlay) c.success else c.accent,
                    onClick = if (overlay) null else ({ runCatching { context.startActivity(IslandController.permissionIntent(context)) } }),
                    trailing = { if (overlay) Icon(AuraIcons.Check, tint = c.success) else Icon(AuraIcons.ChevronRight, tint = c.textFaint) },
                )
            }
            Spacer(Modifier.height(16.dp))
            Txt(
                "Everything stays on your device. Dialer never uploads your contacts or call history.",
                style = Aura.type.caption,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.height(32.dp))
            AuraButton(
                if (granted) "Get started" else "Allow access",
                onClick = { if (granted) onDone() else permLauncher.launch(allPermissions) },
                modifier = Modifier.fillMaxWidth(),
                style = ButtonStyle.Primary,
            )
        }
    }
}
