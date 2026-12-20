package dev.shiraken.aura.telecom

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.shiraken.aura.R
import dev.shiraken.aura.container
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.Format
import dev.shiraken.aura.ui.AppThemed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Shared pill geometry, so the call screen can shrink into exactly where the island appears. */
object IslandGeometry {
    val collapsedWidth = 220.dp
    val collapsedHeight = 42.dp
    val expandedHeight = 88.dp
    val sideMargin = 10.dp

    /**
     * Top of the pill: just under the status bar. App overlays are drawn beneath the system bar
     * and receive no touches there, so anything placed inside it gets covered and can't be tapped.
     */
    fun top(statusBar: Dp): Dp = statusBar + 4.dp
}

/**
 * App-wide call surfaces: the call notification and the floating call island. Driven from
 * [CallManager] so real calls (full build) and simulated ones (demo build) behave the same.
 */
object CallSurfaces {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val notifier = CallNotifier(app)
        scope.launch {
            CallManager.calls.collect { calls ->
                val ringing = calls.firstOrNull { it.phase == CallPhase.INCOMING }
                // When the island is showing the ringing call, the notification stays quiet (no heads-up).
                notifier.update(ringing ?: CallManager.primary(calls), ringing != null, quiet = ringing != null && IslandController.handlesIncoming(app))
                CallRecorder.onCallsChanged(app, calls)
                CallGestures.onRinging(app, ringing?.id, canAnswer = calls.none { it.phase == CallPhase.ACTIVE || it.phase == CallPhase.HOLDING || it.phase == CallPhase.DIALING })
            }
        }
        scope.launch {
            // Keep the notification's Mute / Unmute label in step with the mic.
            CallManager.audio.map { it.muted }.distinctUntilChanged().collect { notifier.refresh() }
        }
        scope.launch {
            app.container.settings.settings.map { it.flipToSilence to it.raiseToAnswer }.distinctUntilChanged().collect { (flip, raise) ->
                CallGestures.flipToSilence = flip
                CallGestures.raiseToAnswer = raise
            }
        }
        scope.launch {
            app.container.settings.settings.map { it.ringFlash to it.callBuzz }.distinctUntilChanged().collect { (flash, buzz) ->
                Ringer.flash = flash
                CallBuzz.enabled = buzz
            }
        }
        scope.launch {
            // A short buzz when an outgoing call is picked up and when a call ends.
            var before = emptyMap<Int, CallPhase>()
            CallManager.calls.collect { list ->
                val now = list.associate { it.id to it.phase }
                list.forEach { c ->
                    val was = before[c.id]
                    if (c.phase == CallPhase.ACTIVE && (was == CallPhase.DIALING || was == CallPhase.CONNECTING)) CallBuzz.connected(app)
                }
                if (before.values.any { it == CallPhase.ACTIVE || it == CallPhase.HOLDING } && now.keys.size < before.keys.size) CallBuzz.ended(app)
                before = now
            }
        }
        scope.launch {
            app.container.settings.settings.map { it.spamAction }.distinctUntilChanged().collect { CallGestures.spamAction = it }
        }
        scope.launch {
            app.container.settings.settings.map { it.birthdayReminders }.distinctUntilChanged().collect {
                dev.shiraken.aura.data.Birthdays.setEnabled(app, it)
            }
        }
        scope.launch {
            app.container.settings.settings.map { it.autoRecord }.distinctUntilChanged().collect { CallRecorder.autoRecord = it }
        }
        scope.launch {
            app.container.settings.settings.map { it.island }.distinctUntilChanged().collect { IslandController.enabled = it }
        }
        scope.launch {
            app.container.settings.settings.map { it.islandStyle }.distinctUntilChanged().collect {
                IslandController.style = it
                IslandController.recheck()
            }
        }
        scope.launch {
            app.container.settings.settings.map { it.voicemailNumber }.distinctUntilChanged().collect { TelecomHelper.customVoicemail = it }
        }
        scope.launch {
            combine(
                CallManager.calls.map { list -> list.any { it.phase != CallPhase.ENDED } }.distinctUntilChanged(),
                CallActivity.visible,
                app.container.settings.settings.map { it.island }.distinctUntilChanged(),
                IslandController.permissionTick,
            ) { inCall, callVisible, enabled, _ ->
                // Everywhere except the full call screen, Aura's own pages included.
                // The phone's own island shows the call instead when that mode is on.
                inCall && !callVisible && enabled && !IslandController.usesSystem(app) && IslandController.canOverlay(app)
            }
                .distinctUntilChanged()
                .collect { show -> if (show) IslandController.show(app) else IslandController.hide() }
        }
    }
}

object IslandController {
    /** Bumped when the user may have changed the overlay permission (on app resume). */
    val permissionTick = MutableStateFlow(0)
    /** Whether the island is currently on screen (Compose state). */
    val isShowing: Boolean get() = visible.value
    @Volatile var enabled = true

    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private val visible = mutableStateOf(false)
    private val swallow = mutableStateOf(false)

    fun canOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    @Volatile var style = dev.shiraken.aura.data.IslandStyle.AUTO

    /** Whether the given style hands calls to the phone's own island. */
    fun systemFor(context: Context, style: dev.shiraken.aura.data.IslandStyle): Boolean = when (style) {
        dev.shiraken.aura.data.IslandStyle.SYSTEM -> true
        dev.shiraken.aura.data.IslandStyle.AURA -> false
        dev.shiraken.aura.data.IslandStyle.AUTO -> SystemIsland.name(context) != null
    }

    /** Calls go to the phone's own island (Live Updates, Live Alerts, …) instead of Aura's pill. */
    fun usesSystem(context: Context): Boolean = enabled && systemFor(context, style)

    /** Whether Aura's island can appear (turned on, Aura style, allowed to draw over other apps). */
    fun canShow(context: Context): Boolean = enabled && !usesSystem(context) && canOverlay(context)

    /**
     * The phone's island takes a ringing call: unlocked and in use, so the incoming-call
     * notification shows as a heads-up the system island picks up, instead of a full screen.
     */
    fun systemHandlesIncoming(context: Context): Boolean {
        if (!usesSystem(context) || CallActivity.visible.value) return false
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        if (nm?.areNotificationsEnabled() != true) return false
        val km = context.getSystemService(android.app.KeyguardManager::class.java)
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        return km?.isKeyguardLocked == false && pm?.isInteractive == true
    }

    /** True when a ringing call should stay in the island instead of opening the full call screen. */
    fun handlesIncoming(context: Context): Boolean {
        if (!canShow(context) || CallActivity.visible.value) return false
        val km = context.getSystemService(android.app.KeyguardManager::class.java)
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        return km?.isKeyguardLocked == false && pm?.isInteractive == true
    }

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun recheck() { permissionTick.value++ }

    fun show(context: Context) {
        // Leaving the call screen any way other than the minimise button: the island swallows the app.
        swallow.value = !CallActivity.minimizedByButton && System.currentTimeMillis() - CallActivity.lastStopAt < 1500 &&
            CallManager.calls.value.none { it.phase == CallPhase.INCOMING }
        CallActivity.minimizedByButton = false
        visible.value = true
        if (view != null) return
        val app = context.applicationContext
        val wm = app.getSystemService(WindowManager::class.java) ?: return
        val themed = ContextThemeWrapper(app, R.style.Theme_Aura)
        val o = OverlayOwner().also { it.create() }
        val density = app.resources.displayMetrics.density
        val statusBar = statusBarHeight(app) / density
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (IslandGeometry.top(statusBar.dp).value * density).toInt()
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            title = "Dialer call island"
        }
        val v = ComposeView(themed).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                AppThemed {
                    val calls by CallManager.calls.collectAsStateWithLifecycle()
                    val audio by CallManager.audio.collectAsStateWithLifecycle()
                    IslandPill(
                        calls = calls,
                        audio = audio,
                        visible = visible.value,
                        swallow = swallow.value,
                        onOpen = { CallActivity.launchFromIsland(app) },
                        onGone = { remove() },
                    )
                }
            }
        }
        runCatching { wm.addView(v, lp) }.onFailure { o.destroy(); return }
        view = v; owner = o
    }

    /** Animates the island away; the window is removed when the exit animation ends. */
    fun hide() { visible.value = false }

    private fun remove() {
        if (visible.value) return
        val v = view ?: return
        val app = v.context.applicationContext
        runCatching { app.getSystemService(WindowManager::class.java)?.removeView(v) }
        owner?.destroy()
        view = null; owner = null
    }

    private fun statusBarHeight(context: Context): Int {
        @Suppress("DiscouragedApi", "InternalInsetResource")
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else (24 * context.resources.displayMetrics.density).toInt()
    }
}

private val Green = Color(0xFF34E07A)
private val Red = Color(0xFFFF4D5E)
private val Amber = Color(0xFFFFB340)
private val Mist = Color(0xFFB8BCC8)

/**
 * The island. Collapsed: a liquid-glass capsule with the caller, a live meter, the timer and a
 * speaker toggle. Tap to expand into a wider pill with controls; tap its body to open the call
 * screen. Ringing calls stay in the pill with answer / decline. Springs throughout.
 *
 * With [swallow] it first appears as a big rounded card the size of the app and springs down into
 * the capsule, so leaving the call screen reads as the app flowing into the island.
 */
@Composable
fun IslandPill(
    calls: List<CallUi>,
    audio: AudioUi,
    visible: Boolean,
    onOpen: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
    swallow: Boolean = false,
) {
    val call = CallManager.primary(calls)?.takeIf { it.phase != CallPhase.ENDED }
    var shown by remember { mutableStateOf(call) }
    if (call != null) shown = call
    val ringing = call?.phase == CallPhase.INCOMING
    var expanded by remember { mutableStateOf(false) }
    val appear = remember { Animatable(0f) }
    val grow = remember { Animatable(0f) }
    val gulp = remember { Animatable(0f) } // 1 = app-sized card, 0 = capsule

    LaunchedEffect(visible) {
        if (visible) {
            if (swallow) {
                gulp.snapTo(1f)
                appear.snapTo(1f)
                gulp.animateTo(0f, spring(dampingRatio = 0.58f, stiffness = 260f))
            } else {
                appear.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f))
            }
        } else {
            expanded = false
            appear.animateTo(0f, spring(dampingRatio = 1f, stiffness = 900f))
            onGone()
        }
    }
    // A ringing call opens the wide pill, and it stays wide after answering until swiped up.
    LaunchedEffect(ringing) { if (ringing) expanded = true }
    LaunchedEffect(expanded) {
        grow.animateTo(if (expanded) 1f else 0f, spring(dampingRatio = 0.56f, stiffness = 340f))
    }
    val drag = remember { Animatable(0f) }
    val dragScope = rememberCoroutineScope()
    val c = shown ?: return
    // Swiping a ringing pill away also silences it (the call keeps ringing on the other side).
    val ringingNow by androidx.compose.runtime.rememberUpdatedState(if (ringing) c.id else null)
    val accent = when (c.phase) {
        CallPhase.INCOMING, CallPhase.ACTIVE -> Green
        CallPhase.HOLDING -> Amber
        else -> Mist
    }
    val glow = rememberInfiniteTransition(label = "glow").animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "g")

    val g = gulp.value
    val maxW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - IslandGeometry.sideMargin * 2
    val baseW = lerp(IslandGeometry.collapsedWidth, minOf(380.dp, maxW), grow.value)
    val baseH = lerp(IslandGeometry.collapsedHeight, IslandGeometry.expandedHeight, grow.value)
    val width = lerp(baseW, minOf(380.dp, maxW), g)
    val height = lerp(baseH, 300.dp, g)
    val corner = lerp(height / 2, 44.dp, g)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            // Swipe up to tuck the wide pill back into the small island.
            .pointerInput(Unit) {
                val release: () -> Unit = {
                    if (drag.value < -14.dp.toPx()) {
                        expanded = false
                        ringingNow?.let { CallManager.silence(it) }
                    }
                    dragScope.launch { drag.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
                }
                detectVerticalDragGestures(onDragEnd = release, onDragCancel = release) { change, dy ->
                    change.consume()
                    dragScope.launch { drag.snapTo((drag.value + dy).coerceIn(-48.dp.toPx(), 10.dp.toPx())) }
                }
            }
            .padding(horizontal = IslandGeometry.sideMargin, vertical = 4.dp)
            .graphicsLayer {
                translationY = drag.value * 0.6f
                val a = appear.value
                scaleX = lerp(0.5f, 1f, a); scaleY = lerp(0.6f, 1f, a)
                alpha = a.coerceIn(0f, 1f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
            .size(width, height)
            .shadow(if (grow.value > 0.05f || g > 0.05f) 18.dp else 4.dp, shape, ambientColor = accent.copy(alpha = 0.4f), spotColor = Color.Black)
            .clip(shape)
            .drawBehind {
                // Liquid glass: deep body, a slow inner glow in the call's colour, a specular
                // highlight across the top and a light-catching rim.
                drawRect(Brush.verticalGradient(listOf(Color(0xFF1B1D24), Color(0xFF050507))))
                val gx = size.width * (0.2f + 0.6f * glow.value)
                drawRect(Brush.radialGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent), Offset(gx, size.height * 1.1f), size.width * 0.55f))
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), endY = size.height * 0.5f))
                val r = size.height / 2f
                drawRoundRect(
                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.25f)), Offset.Zero, Offset(size.width, size.height)),
                    cornerRadius = CornerRadius(corner.toPx().coerceAtMost(r)),
                    style = Stroke(1.dp.toPx()),
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (!expanded) expanded = true else if (!ringing) onOpen() },
                    onLongPress = { onOpen() },
                )
            },
    ) {
        if (g > 0.02f) {
            // While swallowing: the caller, large, shrinking into the capsule.
            Column(
                Modifier.fillMaxSize().graphicsLayer { alpha = ((g - 0.3f) / 0.7f).coerceIn(0f, 1f) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Avatar(c.name, c.photoUri, size = 96.dp, seed = c.name ?: c.number)
                Spacer(Modifier.height(12.dp))
                Txt(c.title, style = Aura.type.title, color = Color.White, maxLines = 1)
                StatusText(c, small = false)
            }
        }
        if (grow.value < 0.5f && g < 0.6f) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, end = 4.dp)
                    .graphicsLayer { alpha = (1f - grow.value * 2f) * (1f - g / 0.6f).coerceIn(0f, 1f) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(c.name, c.photoUri, size = 24.dp, seed = c.name ?: c.number)
                Spacer(Modifier.width(8.dp))
                CallPulse(c, accent)
                Spacer(Modifier.weight(1f))
                StatusText(c, small = true)
                Spacer(Modifier.width(6.dp))
                if (ringing) {
                    Icon(IslandIcons.Ring, tint = Green, size = 18.dp, modifier = Modifier.padding(end = 6.dp))
                } else {
                    MiniToggle(IslandIcons.Speaker, audio.speaker) { toggleSpeaker(audio) }
                }
            }
        }
        if (grow.value > 0.5f && g < 0.3f) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp).graphicsLayer { alpha = (grow.value - 0.5f) * 2f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(c.name, c.photoUri, size = 48.dp, seed = c.name ?: c.number)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Txt(c.title, style = Aura.type.subtitle, color = Color.White, maxLines = 1)
                    StatusText(c, small = false)
                }
                if (ringing) {
                    IslandButton(IslandIcons.Hangup, Red) { CallManager.decline(c.id) }
                    Spacer(Modifier.width(10.dp))
                    // Answer in place: the call stays in the island.
                    IslandButton(IslandIcons.Answer, Green) { CallManager.answer(c.id) }
                } else {
                    IslandButton(if (audio.muted) IslandIcons.MicOff else IslandIcons.Mic, if (audio.muted) Color.White else Color.White.copy(alpha = 0.14f), if (audio.muted) Color.Black else Color.White) {
                        CallManager.setMuted(!audio.muted)
                    }
                    if (c.canHold || c.phase == CallPhase.HOLDING) {
                        Spacer(Modifier.width(8.dp))
                        val held = c.phase == CallPhase.HOLDING
                        IslandButton(
                            if (held) AuraIcons.Play else AuraIcons.Pause,
                            if (held) Color(0xFFFFB020) else Color.White.copy(alpha = 0.14f),
                            if (held) Color.Black else Color.White,
                        ) { CallManager.toggleHold(c.id) }
                    }
                    Spacer(Modifier.width(8.dp))
                    IslandButton(IslandIcons.Speaker, if (audio.speaker) Color.White else Color.White.copy(alpha = 0.14f), if (audio.speaker) Color.Black else Color.White) {
                        toggleSpeaker(audio)
                    }
                    Spacer(Modifier.width(8.dp))
                    IslandButton(IslandIcons.Hangup, Red) { CallManager.hangup(c.id) }
                }
            }
        }
    }
}

private fun toggleSpeaker(audio: AudioUi) =
    CallManager.setRoute(if (audio.speaker) android.telecom.CallAudioState.ROUTE_WIRED_OR_EARPIECE else android.telecom.CallAudioState.ROUTE_SPEAKER)

@Composable
private fun MiniToggle(icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (on) Color.White else Color.White.copy(alpha = 0.12f), label = "mini")
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(bg)
            .pressable(pressedScale = 0.8f, haptic = true, overlay = false, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, tint = if (on) Color.Black else Color.White, size = 19.dp) }
}

@Composable
private fun StatusText(call: CallUi, small: Boolean) {
    val elapsed by produceState(0L, call.connectedAt, call.phase) {
        while (call.phase == CallPhase.ACTIVE && call.connectedAt > 0) {
            value = (System.currentTimeMillis() - call.connectedAt) / 1000
            delay(1000 - (System.currentTimeMillis() - call.connectedAt) % 1000)
        }
    }
    val (text, color) = when (call.phase) {
        CallPhase.INCOMING -> (if (small) "Incoming" else "Incoming call") to Green
        CallPhase.DIALING, CallPhase.CONNECTING -> "Calling…" to Mist
        CallPhase.HOLDING -> "On hold" to Amber
        CallPhase.ACTIVE -> Format.duration(elapsed) to Green
        else -> "Ended" to Red
    }
    Txt(
        text,
        style = (if (small) Aura.type.label else Aura.type.body).copy(fontWeight = FontWeight.SemiBold, fontSize = if (small) 13.sp else 14.sp),
        color = color,
        maxLines = 1,
    )
}

/** Bars that breathe while connected, like a live audio meter. */
@Composable
private fun CallPulse(call: CallUi, tint: Color) {
    val live = call.phase == CallPhase.ACTIVE || call.phase == CallPhase.INCOMING
    val t = rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "t")
    Row(Modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(0.2f, 0.7f, 0.45f, 0.9f, 0.3f).forEachIndexed { i, phase ->
            Box(
                Modifier
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val v = if (live) ((t.value + phase) % 1f) else 0.3f
                        scaleY = 0.25f + 0.75f * kotlin.math.abs(v * 2 - 1) * (if (i % 2 == 0) 1f else 0.8f)
                    }
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(tint, tint.copy(alpha = 0.5f)))),
            )
        }
    }
}

@Composable
private fun IslandButton(icon: androidx.compose.ui.graphics.vector.ImageVector, bg: Color, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .drawBehind {
                drawCircle(bg)
                drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), endY = size.height * 0.6f))
                drawCircle(Color.White.copy(alpha = 0.22f), style = Stroke(1.dp.toPx()))
            }
            .pressable(pressedScale = 0.82f, haptic = true, overlay = false, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, tint = tint, size = 20.dp) }
}

/** Island-only glyphs: filled, rounder shapes that read at tiny sizes on black. */
object IslandIcons {
    private fun build(name: String, vararg fills: String, strokes: List<String> = emptyList()): androidx.compose.ui.graphics.vector.ImageVector {
        val b = androidx.compose.ui.graphics.vector.ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        fills.forEach { b.addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(it).toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.Black)) }
        strokes.forEach {
            b.addPath(
                androidx.compose.ui.graphics.vector.PathParser().parsePathString(it).toNodes(), fill = null,
                stroke = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineWidth = 2.2f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
            )
        }
        return b.build()
    }

    private const val HANDSET = "M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.25 11.4 11.4 0 0 0 3.6.57 1 1 0 0 1 1 1V20a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1z"
    val Answer = build("islandAnswer", HANDSET)
    val Ring = build("islandRing", HANDSET, strokes = listOf("M15 3.5a6 6 0 0 1 5.5 5.5", "M15 7a2.6 2.6 0 0 1 2 2"))
    val Hangup: androidx.compose.ui.graphics.vector.ImageVector = androidx.compose.ui.graphics.vector.ImageVector.Builder("islandHangup", 24.dp, 24.dp, 24f, 24f)
        .addGroup(rotate = 135f, pivotX = 12f, pivotY = 12f)
        .addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(HANDSET).toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.Black))
        .clearGroup().build()
    val Mic = build("islandMic", "M12 2.5a3.5 3.5 0 0 0-3.5 3.5v6a3.5 3.5 0 0 0 7 0V6A3.5 3.5 0 0 0 12 2.5z", strokes = listOf("M18.5 11.5a6.5 6.5 0 0 1-13 0", "M12 18v3.5"))
    val MicOff = build("islandMicOff", "M12 2.5a3.5 3.5 0 0 0-3.5 3.5v6a3.5 3.5 0 0 0 7 0V6A3.5 3.5 0 0 0 12 2.5z", strokes = listOf("M18.5 11.5a6.5 6.5 0 0 1-13 0", "M12 18v3.5", "M3 3l18 18"))
    /** Full-volume loudspeaker; the button's white fill shows when it is on. */
    val Speaker = build("islandSpeaker", "M3 9.5h3.5L11 5v14l-4.5-4.5H3z", strokes = listOf("M15 9a4 4 0 0 1 0 6", "M18 6.5a8 8 0 0 1 0 11"))
}

/** Minimal lifecycle + saved-state owner so Compose can run in a WindowManager overlay. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun create() {
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}
