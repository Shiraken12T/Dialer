package dev.shiraken.aura.telecom

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.telecom.CallAudioState
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import dev.shiraken.aura.core.design.ActionBubble
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.OverlayRoot
import dev.shiraken.aura.core.design.GlassBackdrop
import dev.shiraken.aura.core.design.glass
import dev.shiraken.aura.core.design.glassSource
import dev.shiraken.aura.core.design.rememberGlassBackdrop
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.Format
import dev.shiraken.aura.core.util.KeyFeedback
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.ui.AppThemed
import dev.shiraken.aura.ui.dialer.Keypad
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import dev.shiraken.aura.container
import dev.shiraken.aura.core.design.AuraTextField
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.Overlay
import dev.shiraken.aura.core.design.Reveal
import dev.shiraken.aura.core.design.backdropBlur
import dev.shiraken.aura.core.design.rootBackdrop
import dev.shiraken.aura.core.util.T9
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class CallActivity : ComponentActivity() {
    private var proximity: PowerManager.WakeLock? = null
    private val startTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val fromIsland = intent?.getBooleanExtra(EXTRA_FROM_ISLAND, false) == true
        handle(intent)
        setContent {
            AppThemed {
                val calls by CallManager.calls.collectAsStateWithLifecycle()
                val audio by CallManager.audio.collectAsStateWithLifecycle()
                val ended by CallManager.ended.collectAsStateWithLifecycle()
                val active = calls.any { it.phase == CallPhase.ACTIVE }
                val scope = rememberCoroutineScope()
                // 1 = full call screen, 0 = shrunk into the island pill.
                val morph = remember { Animatable(if (fromIsland) 0f else 1f) }
                LaunchedEffect(startTick.intValue) {
                    if (morph.value < 1f) morph.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 260f))
                }
                LaunchedEffect(active, audio.route) {
                    setProximity(active && audio.route == CallAudioState.ROUTE_EARPIECE)
                }
                LaunchedEffect(calls.isEmpty(), ended) {
                    if (calls.isEmpty()) {
                        delay(if (ended != null) 1400 else 300)
                        if (CallManager.calls.value.isEmpty()) {
                            CallManager.clearEnded()
                            finishAndRemoveTask()
                        }
                    }
                }
                val minimize: () -> Unit = {
                    if (CallManager.calls.value.isEmpty()) {
                        finishAndRemoveTask()
                    } else if (morph.value > 0.5f && !morph.isRunning) {
                        scope.launch {
                            minimizedByButton = true
                            morph.animateTo(0f, spring(dampingRatio = 0.92f, stiffness = 340f))
                            // Hand over to the island right away instead of waiting for onStop.
                            visible.value = false
                            moveTaskToBack(true)
                        }
                    }
                }
                BackHandler { minimize() }
                IslandMorph(morph.value) {
                    OverlayRoot {
                        dev.shiraken.aura.ui.CallerHost {
                            CallScreen(calls, audio, ended, onMinimize = minimize)
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        visible.value = true
        startTick.intValue++
    }

    override fun onStop() {
        lastStopAt = System.currentTimeMillis()
        visible.value = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.hasExtra(EXTRA_ANSWER) == true) {
            val answerId = intent.getIntExtra(EXTRA_ANSWER, 0)
            CallManager.answer(answerId)
            getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null)
            intent.removeExtra(EXTRA_ANSWER)
        }
    }

    @Suppress("DEPRECATION")
    private fun setProximity(on: Boolean) {
        if (on) {
            if (proximity == null) {
                val pm = getSystemService(PowerManager::class.java)
                if (pm?.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) == true) {
                    proximity = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "aura:proximity")
                }
            }
            proximity?.takeIf { !it.isHeld }?.acquire(4 * 60 * 60 * 1000L)
        } else {
            proximity?.takeIf { it.isHeld }?.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
        }
    }

    override fun onDestroy() {
        setProximity(false)
        super.onDestroy()
    }

    companion object {
        /** Set by Telecom's onBringToForeground(showDialpad = true); the call screen opens its keypad. */
        val keypadRequest = MutableStateFlow(false)

        const val EXTRA_ANSWER = "answer_id"
        const val EXTRA_FROM_ISLAND = "from_island"

        /** Whether the call screen is on screen; the island hides while it is. */
        val visible = MutableStateFlow(false)

        /** Set when the screen shrank into the island itself, so the island skips its swallow intro. */
        @Volatile var minimizedByButton = false
        @Volatile var lastStopAt = 0L

        fun intent(context: Context): Intent = Intent(context, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun launch(context: Context) {
            runCatching { context.startActivity(intent(context)) }
        }

        /** Opens the call screen growing out of the island pill. */
        fun launchFromIsland(context: Context) {
            runCatching {
                context.startActivity(
                    intent(context).putExtra(EXTRA_FROM_ISLAND, true),
                    android.app.ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle(),
                )
            }
        }
    }
}

/**
 * Draws the call screen's background as a shape that morphs between the full window and the
 * island pill. At 0 the screen is a black capsule exactly where the island sits, so minimising
 * reads as the call flowing into the island (and opening it as the island growing back out).
 */
@Composable
private fun IslandMorph(progress: Float, content: @Composable () -> Unit) {
    val c = Aura.colors
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density)
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val p = progress.coerceIn(0f, 1.05f)
                val pillW = IslandGeometry.collapsedWidth.toPx()
                val pillH = IslandGeometry.collapsedHeight.toPx()
                val pillTop = IslandGeometry.top(with(density) { statusTop.toDp() }).toPx()
                val w = androidx.compose.ui.util.lerp(pillW, size.width, p)
                val h = androidx.compose.ui.util.lerp(pillH, size.height, p)
                val top = androidx.compose.ui.util.lerp(pillTop, 0f, p)
                val radius = androidx.compose.ui.util.lerp(pillH / 2f, 0f, p.coerceIn(0f, 1f))
                drawRoundRect(
                    color = androidx.compose.ui.graphics.lerp(Color.Black, c.bg, p.coerceIn(0f, 1f)),
                    topLeft = Offset((size.width - w) / 2f, top),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                )
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = ((progress - 0.45f) / 0.55f).coerceIn(0f, 1f)
                    val s = androidx.compose.ui.util.lerp(0.82f, 1f, progress.coerceIn(0f, 1f))
                    scaleX = s; scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
        ) { content() }
    }
}

@Composable
private fun CallScreen(calls: List<CallUi>, audio: AudioUi, ended: CallUi?, onMinimize: () -> Unit) {
    val c = Aura.colors
    val motion = Aura.motion
    val context = LocalContext.current
    val primary = CallManager.primary(calls) ?: ended ?: return
    val others = calls.filter { it.id != primary.id }
    var showKeypad by remember { mutableStateOf(false) }
    val wantKeypad by CallActivity.keypadRequest.collectAsStateWithLifecycle()
    LaunchedEffect(wantKeypad) {
        if (wantKeypad) { showKeypad = true; CallActivity.keypadRequest.value = false }
    }
    var showRoutes by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var showBlock by remember { mutableStateOf(false) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) CallManager.requestVideo(primary.id, true)
        else android.widget.Toast.makeText(context, "Camera access is needed for video", android.widget.Toast.LENGTH_SHORT).show()
    }
    val onVideo: () -> Unit = {
        when {
            primary.isVideo -> CallManager.requestVideo(primary.id, false)
            !primary.canVideo -> android.widget.Toast.makeText(context, "Video isn't available on this call. Both phones need VoLTE video calling.", android.widget.Toast.LENGTH_LONG).show()
            hasCamera(context) -> CallManager.requestVideo(primary.id, true)
            else -> cameraPermission.launch(android.Manifest.permission.CAMERA)
        }
    }
    val recording by CallRecorder.state.collectAsStateWithLifecycle()
    val backdrop = rememberGlassBackdrop()
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) CallRecorder.start(context, primary)
        else android.widget.Toast.makeText(context, "Microphone access is needed to record", android.widget.Toast.LENGTH_SHORT).show()
    }
    val onRecord: () -> Unit = {
        if (recording != null) CallRecorder.stop(context)
        else if (CallRecorder.hasPermission(context)) CallRecorder.start(context, primary)
        else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg),
    ) {
        // Full-screen call photo (set per contact in the editor), fading into the background toward the buttons.
        val photos by dev.shiraken.aura.data.CallPhotos.all.collectAsStateWithLifecycle()
        val look = remember(primary.number, primary.isConference, photos) {
            if (primary.isConference) null else dev.shiraken.aura.data.CallPhotos.lookFor(context, primary.number)
        }
        val photoFile = remember(look) { dev.shiraken.aura.data.CallPhotos.fileOf(context, look) }
        val photo = dev.shiraken.aura.ui.common.rememberImage(photoFile)
        val hasPhoto = photo != null
        val nameFont = look?.font ?: dev.shiraken.aura.data.NameFont.DEFAULT
        Box(Modifier.fillMaxSize().glassSource(backdrop)) {
            AmbientGlow(primary.phase)
            androidx.compose.animation.AnimatedVisibility(hasPhoto, enter = fadeIn(motion.soft()), exit = fadeOut(motion.quick())) {
                photo?.let { img -> dev.shiraken.aura.ui.common.PlacedPhoto(img, look ?: dev.shiraken.aura.data.CallLook()) }
            }
        }
        if (primary.isVideo && primary.phase == CallPhase.ACTIVE) VideoLayer(primary)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (primary.phase != CallPhase.ENDED) {
                    IconButton(AuraIcons.ChevronDown, onClick = onMinimize, description = "Minimise", background = c.surface.copy(alpha = 0.6f), size = 40.dp, iconSize = 20.dp)
                }
                Spacer(Modifier.weight(1f))
                Reveal(recording != null && recording?.callId == primary.id) {
                    recording?.let { RecordingChip(it) }
                }
            }
            Spacer(Modifier.height(8.dp))
            AnimatedVisibility(others.isNotEmpty()) {
                others.firstOrNull()?.let { other ->
                    HeldBanner(
                        other, backdrop,
                        canMerge = primary.canMerge && other.phase != CallPhase.INCOMING,
                        onSwap = { CallManager.swap(primary.id) },
                        onMerge = { CallManager.merge(primary.id) },
                    )
                }
            }
            Spacer(Modifier.height(if (showKeypad) 4.dp else 16.dp))
            if (hasPhoto) {
                // The photo is the picture: the name sits low, on the faded part, just above the buttons.
                Spacer(Modifier.weight(1f))
                CallerHeader(primary, compact = true, tiny = showKeypad, showAvatar = false, font = nameFont)
                Spacer(Modifier.height(20.dp))
            } else {
                CallerHeader(primary, compact = showKeypad || others.isNotEmpty(), tiny = showKeypad, font = nameFont)
                // Always keep air between the caller and the controls, even on short screens.
                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.weight(1f))
            }
            AnimatedContent(
                targetState = when {
                    primary.phase == CallPhase.ENDED -> 0
                    primary.phase == CallPhase.INCOMING -> 1
                    showKeypad -> 2
                    else -> 3
                },
                transitionSpec = {
                    (fadeIn(motion.soft()) + slideInVertically(motion.soft<IntOffset>()) { it / 6 }) togetherWith
                        (fadeOut(motion.quick()) + slideOutVertically(motion.quick<IntOffset>()) { it / 8 })
                },
                label = "callBody",
            ) { mode ->
                when (mode) {
                    0 -> Txt(primary.disconnectReason ?: "Call ended", style = Aura.type.subtitle, color = c.textMuted, modifier = Modifier.padding(bottom = 80.dp))
                    1 -> IncomingControls(primary)
                    2 -> InCallKeypad(primary, onClose = { showKeypad = false })
                    else -> ActiveControls(
                        primary, audio, backdrop,
                        recording = recording?.callId == primary.id,
                        onKeypad = { showKeypad = true },
                        onAddCall = { adding = true },
                        onRecord = onRecord,
                        // One button for all audio: with only earpiece and speaker it toggles; with
                        // Bluetooth or a headset connected it opens the list.
                        onRoute = {
                            val wired = audio.supported and CallAudioState.ROUTE_WIRED_HEADSET != 0
                            if (audio.hasBluetooth || wired) showRoutes = true
                            else CallManager.setRoute(if (audio.speaker) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
                        },
                        onBlock = { showBlock = true },
                        onWhatsApp = { switchToWhatsApp(context, primary) },
                        onVideo = onVideo,
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (adding) AddCallPanel(onClose = { adding = false })

    if (showBlock) BlockSheet(primary, onDismiss = { showBlock = false })

    if (showRoutes) {
        AuraSheet(onDismiss = { showRoutes = false }, title = "Audio output") { dismiss ->
            val options = buildList {
                val wired = audio.supported and CallAudioState.ROUTE_WIRED_HEADSET != 0
                add(Triple(if (wired) "Headset" else "Phone", if (wired) AuraIcons.Headphones else AuraIcons.Earpiece, CallAudioState.ROUTE_WIRED_OR_EARPIECE))
                add(Triple("Speaker", AuraIcons.Speaker, CallAudioState.ROUTE_SPEAKER))
                if (audio.hasBluetooth) add(Triple(audio.bluetoothName ?: "Bluetooth", AuraIcons.Bluetooth, CallAudioState.ROUTE_BLUETOOTH))
            }
            options.forEach { (label, icon, route) ->
                val selected = audio.route == route || (route == CallAudioState.ROUTE_WIRED_OR_EARPIECE && (audio.route == CallAudioState.ROUTE_EARPIECE || audio.route == CallAudioState.ROUTE_WIRED_HEADSET))
                SettingRow(label, icon = icon, onClick = { CallManager.setRoute(route); dismiss() }, trailing = { if (selected) Icon(AuraIcons.Check, tint = c.accent) })
            }
        }
    }
}

@Composable
private fun AmbientGlow(phase: CallPhase, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val motion = Aura.motion
    val color = when (phase) {
        CallPhase.INCOMING -> c.success
        CallPhase.ENDED, CallPhase.ENDING -> c.danger
        else -> c.accent
    }
    // Animated values are read only in the draw phase, so the glow never recomposes.
    val driftState = if (motion.rich) {
        rememberInfiniteTransition(label = "glow")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    } else null
    Box(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .drawBehind {
                val drift = driftState?.value ?: 0.5f
                val center = Offset(size.width * (0.3f + 0.4f * drift), size.height * 0.28f)
                drawRect(Brush.radialGradient(listOf(color.copy(alpha = if (c.isDark) 0.28f else 0.18f), Color.Transparent), center, size.width * 0.9f))
                val center2 = Offset(size.width * (0.8f - 0.5f * drift), size.height * 0.85f)
                drawRect(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.12f), Color.Transparent), center2, size.width * 0.8f))
            },
    )
}

@Composable
private fun CallerHeader(call: CallUi, compact: Boolean, tiny: Boolean = false, showAvatar: Boolean = true, font: dev.shiraken.aura.data.NameFont = dev.shiraken.aura.data.NameFont.DEFAULT) {
    val c = Aura.colors
    val motion = Aura.motion
    val context = LocalContext.current
    val ringing = call.phase == CallPhase.INCOMING || call.phase == CallPhase.DIALING
    val pulseState = if (ringing && motion.enabled) {
        rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "p")
    } else null
    val avatarSize = when {
        tiny -> 56.dp
        compact -> 88.dp
        else -> 120.dp
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (showAvatar) Box(contentAlignment = Alignment.Center, modifier = Modifier.size(avatarSize + if (ringing) 64.dp else 16.dp)) {
            if (ringing) {
                listOf(0f, 0.5f).forEach { offset ->
                    Box(
                        Modifier
                            .size(avatarSize)
                            .graphicsLayer {
                                val p = ((pulseState?.value ?: 0f) + offset) % 1f
                                scaleX = 1f + p * 0.5f; scaleY = 1f + p * 0.5f; alpha = (1f - p) * 0.5f }
                            .clip(CircleShape)
                            .background(c.accent),
                    )
                }
            }
            if (call.isConference && call.members.isNotEmpty()) {
                MemberCluster(call.members, avatarSize)
            } else {
                Avatar(call.name, call.photoUri, size = avatarSize, seed = call.name ?: call.number)
            }
        }
        Spacer(Modifier.height(8.dp))
        dev.shiraken.aura.ui.common.NameText(call.title, if (call.name != null) font else dev.shiraken.aura.data.NameFont.DEFAULT, if (compact) Aura.type.title else Aura.type.headline)
        if (call.name != null && call.number.isNotBlank() && !call.isConference && !tiny) {
            Spacer(Modifier.height(4.dp))
            Txt(PhoneFormat.format(context, call.number), style = Aura.type.body, color = c.textMuted)
        }
        if (call.isConference && call.members.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            ConferenceMembers(call)
        }
        if (call.phase == CallPhase.INCOMING && !call.isConference) CallWarnings(call, compact = tiny)
        Spacer(Modifier.height(if (tiny) 8.dp else 12.dp))
        CallStatus(call)
    }
}

/** Spam and fraud hints for an incoming caller, worked out on the phone (see [SpamCheck]). */
@Composable
private fun CallWarnings(call: CallUi, compact: Boolean) {
    val c = Aura.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val spam by dev.shiraken.aura.data.SpamList.numbers.collectAsStateWithLifecycle()
    val callsToday by produceState(0, call.number) {
        value = runCatching { context.container.callLog.countToday(call.number) }.getOrDefault(0) + 1
    }
    if (!call.lookedUp) return
    val warnings = remember(call.number, call.isContact, call.spoofed, spam, callsToday) {
        dev.shiraken.aura.data.SpamCheck.check(
            call.number, PhoneFormat.iso(context), call.isContact,
            reportedSpam = dev.shiraken.aura.data.SpamList.isSpam(call.number), spoofed = call.spoofed, callsToday = callsToday,
        )
    }
    if (warnings.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (if (compact) warnings.sortedByDescending { it.level }.take(1) else warnings).forEach { w ->
            val (tint, icon) = when (w.level) {
                dev.shiraken.aura.data.WarnLevel.DANGER -> c.danger to AuraIcons.Block
                dev.shiraken.aura.data.WarnLevel.CAUTION -> c.warning to AuraIcons.Shield
                dev.shiraken.aura.data.WarnLevel.SAFE -> c.success to AuraIcons.Shield
                dev.shiraken.aura.data.WarnLevel.INFO -> c.textMuted to AuraIcons.Info
            }
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(tint.copy(alpha = if (w.level == dev.shiraken.aura.data.WarnLevel.DANGER) 0.24f else 0.16f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, tint = tint, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Txt(w.text, style = Aura.type.label, color = if (w.level == dev.shiraken.aura.data.WarnLevel.INFO) c.text else tint)
            }
        }
    }
}

@Composable
private fun CallStatus(call: CallUi) {
    val c = Aura.colors
    val elapsed by produceState(0L, call.connectedAt, call.phase) {
        while (call.phase == CallPhase.ACTIVE && call.connectedAt > 0) {
            value = (System.currentTimeMillis() - call.connectedAt) / 1000
            delay(1000 - (System.currentTimeMillis() - call.connectedAt) % 1000)
        }
    }
    val (text, color) = when (call.phase) {
        CallPhase.INCOMING -> "Incoming call" to c.success
        CallPhase.DIALING -> "Calling…" to c.textMuted
        CallPhase.CONNECTING -> "Connecting…" to c.textMuted
        CallPhase.ACTIVE -> (if (call.connectedAt > 0) Format.duration(elapsed) else "Connected") to c.accent
        CallPhase.HOLDING -> "On hold" to c.warning
        CallPhase.ENDING -> "Ending…" to c.danger
        CallPhase.ENDED -> (if (call.connectedAt > 0) "Ended" else "Call ended") to c.danger
    }
    Box(
        Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) { Txt(text, style = Aura.type.label, color = color) }
}

@Composable
private fun HeldBanner(call: CallUi, backdrop: GlassBackdrop, canMerge: Boolean, onSwap: () -> Unit, onMerge: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .glass(backdrop, RoundedCornerShape(22.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(call.name, call.photoUri, size = 38.dp, seed = call.name ?: call.number)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Txt(call.title, style = Aura.type.label, maxLines = 1)
            Txt(
                when (call.phase) {
                    CallPhase.HOLDING -> "On hold"
                    CallPhase.INCOMING -> "Waiting"
                    CallPhase.DIALING, CallPhase.CONNECTING -> "Calling…"
                    else -> "Connected"
                },
                style = Aura.type.caption, color = c.textMuted,
            )
        }
        if (canMerge) {
            Chip("Merge", AuraIcons.Merge, onMerge)
            Spacer(Modifier.width(6.dp))
        }
        Chip("Swap", AuraIcons.Swap, onSwap)
    }
}

@Composable
private fun Chip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier
            .clip(CircleShape)
            .background(c.accentSoft)
            .pressable(pressedScale = 0.9f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = c.accent, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Txt(label, style = Aura.type.label, color = c.accent)
    }
}

@Composable
private fun RecordingChip(rec: CallRecorder.Active) {
    val c = Aura.colors
    val elapsed by produceState(0L, rec.startedAt) {
        while (true) {
            value = (System.currentTimeMillis() - rec.startedAt) / 1000
            delay(1000)
        }
    }
    val blink = rememberInfiniteTransition(label = "rec").animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "blink")
    Row(
        Modifier
            .clip(CircleShape)
            .background(c.dangerSoft)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { alpha = blink.value }.clip(CircleShape).background(c.danger))
        Spacer(Modifier.width(8.dp))
        Txt("REC ${Format.duration(elapsed)}", style = Aura.type.label, color = c.danger)
    }
}

@Composable
private fun IncomingControls(call: CallUi) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Null until the saved choice loads, so the wrong control never flashes up.
    val settings by remember { context.container.settings.settings }.collectAsStateWithLifecycle(initialValue = null)
    val s = settings ?: return
    var replying by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (s.answerStyle) {
            dev.shiraken.aura.data.AnswerStyle.SWIPE_UP -> SwipeUpToAnswer(onAnswer = { CallManager.answer(call.id) }, onDecline = { CallManager.decline(call.id) })
            dev.shiraken.aura.data.AnswerStyle.SWIPE_SIDE -> SlideToAnswer(onAnswer = { CallManager.answer(call.id) }, onDecline = { CallManager.decline(call.id) })
            dev.shiraken.aura.data.AnswerStyle.BUTTONS -> AnswerButtons(call)
        }
        // Decline with a text, look the number up, or decline and report it as spam.
        if (call.number.isNotBlank()) {
            val spamList by dev.shiraken.aura.data.SpamList.numbers.collectAsStateWithLifecycle()
            val reported = remember(spamList, call.number) { dev.shiraken.aura.data.SpamList.isSpam(call.number) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReplyChip(AuraIcons.Message, if (call.isContact) "Reply with message" else "Reply") { replying = true }
                if (!call.isContact) {
                    ReplyChip(AuraIcons.Search, "Look up") { lookUpNumber(context, call.number) }
                    if (!reported) ReplyChip(AuraIcons.Block, "Spam", danger = true) {
                        dev.shiraken.aura.data.SpamList.report(call.number, true)
                        CallManager.decline(call.id)
                        android.widget.Toast.makeText(context, "Reported as spam and declined", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
    if (replying) QuickReplySheet(call, s.quickReplies) { replying = false }
}

@Composable
private fun ReplyChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = Aura.colors
    val tint = if (danger) c.danger else c.text
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (danger) c.danger.copy(alpha = 0.16f) else c.surfaceHigh)
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = tint, size = 18.dp)
        Spacer(Modifier.width(7.dp))
        Txt(label, style = Aura.type.label, color = tint)
    }
}

/**
 * Searches the web for a number (in the browser, only when tapped). From the lock screen the
 * phone asks to unlock first.
 */
fun lookUpNumber(context: android.content.Context, number: String) {
    val q = PhoneFormat.format(context, number).ifBlank { number }
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode("\"$q\"")))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    fun open() = runCatching { context.startActivity(intent) }.onFailure {
        android.widget.Toast.makeText(context, "No browser found", android.widget.Toast.LENGTH_SHORT).show()
    }
    val activity = context as? android.app.Activity
    val km = context.getSystemService(android.app.KeyguardManager::class.java)
    if (activity != null && km?.isKeyguardLocked == true) {
        km.requestDismissKeyguard(activity, object : android.app.KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { open() }
        })
    } else open()
}

/**
 * Pick a reply to decline with: sent as SMS by the phone, or on WhatsApp (which needs the phone
 * unlocked). "Write your own" opens a text field.
 */
@Composable
private fun QuickReplySheet(call: CallUi, replies: List<String>, onDismiss: () -> Unit) {
    val c = Aura.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val hasWhatsApp = remember {
        dev.shiraken.aura.data.SocialActions.isInstalled(context, "com.whatsapp") ||
            dev.shiraken.aura.data.SocialActions.isInstalled(context, "com.whatsapp.w4b")
    }
    var viaWhatsApp by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf("") }
    fun send(text: String) {
        if (text.isBlank()) return
        if (viaWhatsApp) {
            CallManager.decline(call.id)
            dev.shiraken.aura.data.SocialActions.openWhatsApp(context, call.number, text)
        } else {
            CallManager.declineWithMessage(call.id, text)
        }
        onDismiss()
    }
    AuraSheet(onDismiss = onDismiss, title = "Decline with a message") { _ ->
        if (hasWhatsApp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                dev.shiraken.aura.core.design.Chip("SMS", !viaWhatsApp, { viaWhatsApp = false })
                dev.shiraken.aura.core.design.Chip("WhatsApp", viaWhatsApp, { viaWhatsApp = true })
            }
            Spacer(Modifier.height(4.dp))
        }
        if (writing) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                AuraTextField(custom, { custom = it }, "Your message", leading = AuraIcons.Message)
                Spacer(Modifier.height(12.dp))
                dev.shiraken.aura.core.design.AuraButton(
                    "Decline and send", icon = AuraIcons.ArrowOut, modifier = Modifier.fillMaxWidth(),
                    enabled = custom.isNotBlank(), onClick = { send(custom.trim()) },
                )
            }
        } else {
            replies.forEach { r ->
                SettingRow(r, icon = AuraIcons.Message, onClick = { send(r) })
            }
            SettingRow("Write your own…", icon = AuraIcons.Edit, onClick = { writing = true })
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AnswerButtons(call: CallUi) {
    val c = Aura.colors
    val motion = Aura.motion
    val bob = if (motion.enabled) {
        rememberInfiniteTransition(label = "bob").animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "b")
    } else null
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 32.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        BigCallButton(AuraIcons.PhoneHangup, "Decline", c.danger) { CallManager.decline(call.id) }
        BigCallButton(AuraIcons.PhoneFilled, "Answer", c.success, Modifier.graphicsLayer { translationY = -(bob?.value ?: 0f) * 10f }) { CallManager.answer(call.id) }
    }
}

@Composable
private fun BigCallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(color)
                .pressable(pressedScale = 0.88f, haptic = true, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, tint = Color.White, size = 32.dp) }
        Spacer(Modifier.height(10.dp))
        Txt(label, style = Aura.type.label, color = Aura.colors.textMuted)
    }
}

@Composable
private fun ActiveControls(
    call: CallUi,
    audio: AudioUi,
    backdrop: GlassBackdrop,
    recording: Boolean,
    onKeypad: () -> Unit,
    onAddCall: () -> Unit,
    onRecord: () -> Unit,
    onRoute: () -> Unit,
    onBlock: () -> Unit,
    onWhatsApp: () -> Unit,
    onVideo: () -> Unit,
) {
    val c = Aura.colors
    val routeIcon = when (audio.route) {
        CallAudioState.ROUTE_BLUETOOTH -> AuraIcons.Bluetooth
        CallAudioState.ROUTE_WIRED_HEADSET -> AuraIcons.Headphones
        else -> AuraIcons.Speaker
    }
    val routeLabel = when (audio.route) {
        CallAudioState.ROUTE_BLUETOOTH -> audio.bluetoothName?.takeIf { it.length <= 12 } ?: "Bluetooth"
        CallAudioState.ROUTE_WIRED_HEADSET -> "Headset"
        else -> "Speaker"
    }
    val connected = call.phase == CallPhase.ACTIVE || call.phase == CallPhase.HOLDING
    val context = LocalContext.current
    val settings by remember { context.container.settings.settings }.collectAsStateWithLifecycle(initialValue = null)
    val layout = settings?.callButtons ?: dev.shiraken.aura.data.CallButtonLayout.DEFAULT
    val held = call.phase == CallPhase.HOLDING
    val bubble = if (layout.cols > 3) 60.dp else 68.dp
    @Composable
    fun Button(b: dev.shiraken.aura.data.CallButton) = when (b) {
        dev.shiraken.aura.data.CallButton.MUTE ->
            ActionBubble(if (audio.muted) AuraIcons.MicOff else AuraIcons.Mic, if (audio.muted) "Unmute" else "Mute", { CallManager.setMuted(!audio.muted) }, active = audio.muted, size = bubble, backdrop = backdrop)
        dev.shiraken.aura.data.CallButton.KEYPAD ->
            ActionBubble(AuraIcons.Keypad, "Keypad", onKeypad, size = bubble, backdrop = backdrop)
        dev.shiraken.aura.data.CallButton.SPEAKER ->
            ActionBubble(routeIcon, routeLabel, onRoute, active = audio.route == CallAudioState.ROUTE_SPEAKER || audio.route == CallAudioState.ROUTE_BLUETOOTH || audio.route == CallAudioState.ROUTE_WIRED_HEADSET, size = bubble, backdrop = backdrop)
        dev.shiraken.aura.data.CallButton.HOLD ->
            ActionBubble(
                if (held) AuraIcons.Play else AuraIcons.Pause,
                if (held) "Resume" else "Hold",
                { CallManager.toggleHold(call.id) },
                active = held,
                enabled = call.canHold || held,
                size = bubble,
                activeColor = c.warning,
                backdrop = backdrop,
            )
        dev.shiraken.aura.data.CallButton.ADD_CALL ->
            ActionBubble(AuraIcons.UserPlus, "Add call", onAddCall, enabled = connected, size = bubble, backdrop = backdrop)
        dev.shiraken.aura.data.CallButton.RECORD ->
            ActionBubble(AuraIcons.Record, if (recording) "Stop" else "Record", onRecord, active = recording, enabled = connected, size = bubble, activeColor = c.danger, backdrop = backdrop)
        dev.shiraken.aura.data.CallButton.BLOCK ->
            ActionBubble(AuraIcons.Block, "Block", onBlock, enabled = call.number.isNotBlank() && !call.isConference, size = bubble, backdrop = backdrop)
        dev.shiraken.aura.data.CallButton.WHATSAPP ->
            ActionBubble(AuraIcons.ChatCall, "WhatsApp", onWhatsApp, enabled = call.number.isNotBlank() && !call.isConference, size = bubble, activeColor = Color(0xFF25D366), backdrop = backdrop)
        dev.shiraken.aura.data.CallButton.VIDEO ->
            ActionBubble(
                if (call.isVideo) AuraIcons.VideoOff else AuraIcons.Video,
                if (call.isVideo) "Stop video" else "Video",
                onVideo,
                active = call.isVideo,
                enabled = connected,
                size = bubble,
                backdrop = backdrop,
            )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Laid out from Settings > Call screen buttons: every spot keeps its column, so empty spots stay empty.
        layout.usedRows().forEachIndexed { i, r ->
            if (i > 0) Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                for (col in 0 until layout.cols) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { layout.at(r, col)?.let { Button(it) } }
                }
            }
        }
        Spacer(Modifier.height(36.dp))
        EndButton { CallManager.hangup(call.id) }
    }
}

@Composable
private fun EndButton(onClick: () -> Unit) {
    val c = Aura.colors
    Box(
        Modifier
            .size(width = 120.dp, height = 68.dp)
            .clip(CircleShape)
            .background(c.danger)
            .pressable(pressedScale = 0.9f, haptic = true, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(AuraIcons.PhoneHangup, tint = Color.White, size = 30.dp) }
}

@Composable
private fun InCallKeypad(call: CallUi, onClose: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val feedback = remember { KeyFeedback(context) }
    var typed by remember { mutableStateOf("") }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Txt(
            typed.ifEmpty { " " },
            style = Aura.type.dialNumber.copy(fontSize = 30.sp, letterSpacing = 2.sp),
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        Keypad(
            onKey = { key ->
                typed = (typed + key).takeLast(24)
                feedback.play(key, sound = false, haptic = true)
                CallManager.dtmf(call.id, key)
            },
            onLongKey = null,
            compact = true,
        )
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(76.dp))
            EndButton { CallManager.hangup(call.id) }
            Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) {
                Txt("Hide", style = Aura.type.label, color = c.accent, modifier = Modifier.pressable(onClick = onClose).padding(12.dp))
            }
        }
    }
}

/**
 * Dial a second call without leaving the call: search contacts or type a number. The current
 * call is put on hold by the system (or the simulator) when the new one starts.
 */
@Composable
private fun AddCallPanel(onClose: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val caller = dev.shiraken.aura.ui.LocalCaller.current
    val contacts by remember { context.container.contacts.observeContacts() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var query by remember { mutableStateOf("") }
    var pad by remember { mutableStateOf(false) }
    val feedback = remember { KeyFeedback(context) }
    DisposableEffect(Unit) { onDispose { feedback.release() } }
    val results = remember(query, contacts) {
        val q = query.trim()
        val digits = q.filter { it.isDigit() }
        if (q.isEmpty()) contacts.filter { it.phones.isNotEmpty() }.sortedByDescending { it.starred }.take(40)
        else contacts.filter { ct ->
            ct.phones.isNotEmpty() && (ct.name.contains(q, ignoreCase = true) ||
                (digits.length >= 2 && ct.phones.any { it.number.filter(Char::isDigit).contains(digits) }) ||
                (digits.length >= 2 && digits.length == q.length && T9.matchName(ct.name, digits) != null))
        }.take(40)
    }
    val place: (String) -> Unit = { n -> if (n.isNotBlank()) { caller.call(n); onClose() } }

    Overlay {
        val appear = remember { MutableTransitionState(false).apply { targetState = true } }
        BackHandler { onClose() }
        Box(Modifier.fillMaxSize().backdropBlur(rootBackdrop(), tintAlpha = if (c.isDark) 0.72f else 0.78f)) {
            AnimatedVisibility(
                appear,
                enter = fadeIn(Aura.motion.quick()) + slideInVertically(Aura.motion.soft<IntOffset>()) { it / 5 },
            ) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(AuraIcons.Close, onClick = onClose, description = "Close")
                        Txt("Add call", style = Aura.type.title, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        IconButton(if (pad) AuraIcons.Search else AuraIcons.Keypad, onClick = { pad = !pad }, description = if (pad) "Search" else "Keypad")
                    }
                    AuraTextField(
                        query, { query = it.take(40) },
                        if (pad) "Number" else "Search contacts or type a number",
                        leading = if (pad) AuraIcons.Hash else AuraIcons.Search,
                        modifier = Modifier.padding(horizontal = 16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { place(query) }),
                        trailing = if (query.isNotEmpty()) ({ IconButton(AuraIcons.Close, onClick = { query = "" }, size = 32.dp, iconSize = 16.dp, tint = c.textMuted) }) else null,
                    )
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().bounceScroll(), contentPadding = PaddingValues(vertical = 8.dp), flingBehavior = glideFling()) {
                        val typed = query.filter { it.isDigit() || it == '+' }
                        if (typed.length >= 3 && typed.length >= query.trim().length - 1) {
                            item(key = "raw") {
                                PickRow(
                                    title = "Call ${PhoneFormat.format(context, typed)}",
                                    subtitle = "New number",
                                    avatar = { Box(Modifier.size(40.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) { Icon(AuraIcons.Phone, tint = c.accent, size = 18.dp) } },
                                    onClick = { place(typed) },
                                )
                            }
                        }
                        items(results, key = { it.id }) { ct ->
                            val num = ct.primaryNumber.orEmpty()
                            PickRow(
                                title = ct.name,
                                subtitle = PhoneFormat.format(context, num),
                                avatar = { Avatar(ct.name, ct.photoUri, size = 40.dp, seed = ct.name) },
                                onClick = { place(num) },
                            )
                        }
                    }
                    Reveal(pad) {
                        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Keypad(
                                onKey = { k -> query = (query + k).take(40); feedback.play(k, sound = true, haptic = true) },
                                onLongKey = { k -> if (k == '0') { query = (query.dropLast(1) + "+").take(40); true } else false },
                                compact = true,
                            )
                            Spacer(Modifier.height(14.dp))
                            Box(
                                Modifier
                                    .size(width = 120.dp, height = 60.dp)
                                    .clip(CircleShape)
                                    .background(c.success)
                                    .pressable(pressedScale = 0.9f, haptic = true) { place(query.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }) },
                                contentAlignment = Alignment.Center,
                            ) { Icon(AuraIcons.PhoneFilled, tint = Color.White, size = 26.dp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickRow(title: String, subtitle: String, avatar: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatar()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Txt(title, style = Aura.type.subtitle, maxLines = 1)
            Txt(subtitle, style = Aura.type.caption, color = Aura.colors.textMuted, maxLines = 1)
        }
        Icon(AuraIcons.PhoneFilled, tint = Aura.colors.success, size = 18.dp)
    }
}

/** Overlapping avatars and names of everyone in a conference. */
@Composable
private fun ConferenceMembers(call: CallUi) {
    val c = Aura.colors
    Txt(
        call.members.joinToString(" · ") { it.title.substringBefore(' ') },
        style = Aura.type.caption, color = c.textMuted, maxLines = 2, align = TextAlign.Center,
    )
}

/** Conference avatar: every member's photo arranged in a ring, each popping in with a bounce. */
@Composable
private fun MemberCluster(members: List<Member>, size: androidx.compose.ui.unit.Dp) {
    val shown = members.take(5)
    val n = shown.size
    val each = when (n) { 1 -> size; 2 -> size * 0.62f; 3 -> size * 0.56f; else -> size * 0.5f }
    val radius = if (n == 1) 0f else (size - each).value / 2f
    val ring = Aura.colors.bg
    Box(Modifier.size(size)) {
        shown.forEachIndexed { i, m ->
            val pop = remember(m.number) { Animatable(0f) }
            LaunchedEffect(m.number) {
                delay(i * 70L)
                pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 420f))
            }
            val angle = Math.toRadians(-90.0 + i * 360.0 / n.coerceAtLeast(1))
            val dx = (radius * kotlin.math.cos(angle)).toFloat()
            val dy = (radius * kotlin.math.sin(angle)).toFloat()
            Box(
                Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        translationX = dx.dp.toPx(); translationY = dy.dp.toPx()
                        scaleX = pop.value; scaleY = pop.value
                    }
                    .size(each)
                    .clip(CircleShape)
                    .background(ring)
                    .padding(2.dp),
            ) { Avatar(m.name, m.photoUri, size = each - 4.dp, seed = m.name ?: m.number) }
        }
    }
}
