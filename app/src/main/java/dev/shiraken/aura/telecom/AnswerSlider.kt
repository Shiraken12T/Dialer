package dev.shiraken.aura.telecom

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.Txt
import kotlinx.coroutines.launch
import kotlin.math.abs

private val Knob = 72.dp
private val KnobLarge = 88.dp

/** Small round end marker inside a track: soft tinted circle with the action's icon. */
@Composable
private fun EndMark(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, soft: Color, strength: Float) {
    Box(
        Modifier
            .size(48.dp)
            .graphicsLayer { val s = 1f + strength * 0.12f; scaleX = s; scaleY = s }
            .clip(CircleShape)
            .background(soft),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, tint = tint, size = 22.dp) }
}

/** The draggable phone knob, tinting toward green (answer) or red (decline). */
@Composable
private fun KnobFace(p: Float, answerIsPositive: Boolean, modifier: Modifier) {
    val c = Aura.colors
    val toAnswer = (if (answerIsPositive) p else -p).coerceIn(0f, 1f)
    val toDecline = (if (answerIsPositive) -p else p).coerceIn(0f, 1f)
    val tint = if (toAnswer >= toDecline) lerp(c.accent, c.success, toAnswer) else lerp(c.accent, c.danger, toDecline)
    Box(
        modifier
            .size(Knob)
            .graphicsLayer {
                val s = 1f + maxOf(toAnswer, toDecline) * 0.06f
                scaleX = s; scaleY = s
                shadowElevation = 10.dp.toPx()
                shape = CircleShape
                clip = true
            }
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            AuraIcons.PhoneFilled, tint = Color.White, size = 30.dp,
            modifier = Modifier.graphicsLayer { rotationZ = toDecline * 135f },
        )
    }
}

/**
 * One frosted knob floating in the middle, no track: drag it up to answer, down to decline.
 * Idle, it breathes a soft ring and lifts slightly to hint the gesture. Released short of the
 * threshold, it springs back.
 */
@Composable
fun SwipeUpToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val c = Aura.colors
    val motion = Aura.motion
    val reach = with(LocalDensity.current) { 110.dp.toPx() }
    val drag = rememberSlide(reach, onPositive = onDecline, onNegative = onAnswer)
    val p = drag.offset.value / reach // -1 = answer (up), +1 = decline (down)
    val up = (-p).coerceIn(0f, 1f)
    val down = p.coerceIn(0f, 1f)
    val idle = !drag.dragging && abs(p) < 0.01f
    val pulse = if (motion.enabled) rememberInfiniteTransition(label = "pulse")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Restart), label = "p").value else 0f

    // Frosted white knob that turns green or red as it travels.
    val glass = Color.White.copy(alpha = if (c.isDark) 0.88f else 0.96f)
    val face = when {
        up > 0f -> lerp(glass, c.success, up)
        else -> lerp(glass, c.danger, down)
    }
    val iconTint = lerp(Color(0xFF111111), Color.White, maxOf(up, down))

    Column(
        Modifier.fillMaxWidth().padding(bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(KnobLarge * 1.9f), contentAlignment = Alignment.Center) {
            // Breathing ring behind the knob while it waits.
            if (idle) {
                Box(
                    Modifier
                        .size(KnobLarge)
                        .graphicsLayer {
                            val s = 1f + pulse * 0.8f
                            scaleX = s; scaleY = s
                            alpha = (1f - pulse) * 0.35f
                        }
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
            Box(
                Modifier
                    .graphicsLayer {
                        // Small lift at the start of each breath, hinting "up".
                        val lift = if (idle) (1f - abs(pulse * 2f - 1f)).coerceIn(0f, 1f) * 8.dp.toPx() else 0f
                        translationY = drag.offset.value - lift
                        val s = 1f + maxOf(up, down) * 0.06f
                        scaleX = s; scaleY = s
                        shadowElevation = 14.dp.toPx()
                        shape = CircleShape
                        clip = true
                    }
                    .size(KnobLarge)
                    .background(face)
                    .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    .then(drag.modifier(true)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    AuraIcons.PhoneFilled, tint = iconTint, size = 34.dp,
                    modifier = Modifier.graphicsLayer { rotationZ = down * 135f },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Txt(
            when {
                up > 0.05f -> "Release to answer".takeIf { up >= 1f } ?: "Answer"
                down > 0.05f -> "Release to decline".takeIf { down >= 1f } ?: "Decline"
                else -> "Swipe up to answer, down to decline"
            },
            style = Aura.type.label,
            color = when {
                up > 0.05f -> c.success
                down > 0.05f -> c.danger
                else -> c.textMuted
            },
        )
    }
}

/** A wide track with the phone knob in the middle: slide right to answer, left to decline. */
@Composable
fun SlideToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val c = Aura.colors
    var width by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val inset = with(density) { 10.dp.toPx() }
    val knobPx = with(density) { Knob.toPx() }
    // The knob travels from the centre to just over an end marker.
    val reach = ((width - knobPx) / 2f - inset).coerceAtLeast(1f)
    val drag = rememberSlide(reach, onPositive = onAnswer, onNegative = onDecline)
    val p = drag.offset.value / reach // +1 = answer (right), -1 = decline (left)
    val right = p.coerceIn(0f, 1f)
    val left = (-p).coerceIn(0f, 1f)

    Column(
        Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(Knob + 20.dp)
                .clip(CircleShape)
                .background(
                    when {
                        right > 0f -> lerp(c.surfaceHigh, c.successSoft, right)
                        else -> lerp(c.surfaceHigh, c.dangerSoft, left)
                    },
                )
                .onSizeChanged { width = it.width },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.align(Alignment.CenterStart).padding(start = 10.dp + (Knob - 48.dp) / 2)) {
                EndMark(AuraIcons.PhoneHangup, c.danger, c.dangerSoft, left)
            }
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp + (Knob - 48.dp) / 2)) {
                EndMark(AuraIcons.PhoneFilled, c.success, c.successSoft, right)
            }
            KnobFace(
                p, answerIsPositive = true,
                modifier = Modifier
                    .graphicsLayer { translationX = drag.offset.value }
                    .then(drag.modifier(false)),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Txt("Decline", style = Aura.type.label, color = c.danger.copy(alpha = 0.55f + left * 0.45f))
            Txt("Slide to answer", style = Aura.type.label, color = c.textMuted.copy(alpha = 1f - maxOf(left, right) * 0.7f))
            Txt("Answer", style = Aura.type.label, color = c.success.copy(alpha = 0.55f + right * 0.45f))
        }
    }
}

private class SlideState(
    val offset: Animatable<Float, *>,
    val modifier: (vertical: Boolean) -> Modifier,
    val dragging: Boolean,
)

/** Shared drag logic: past [reach] in either direction fires that side's action. */
@Composable
private fun rememberSlide(reach: Float, onPositive: () -> Unit, onNegative: () -> Unit): SlideState {
    val motion = Aura.motion
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var armed by remember { mutableStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }

    fun move(delta: Float) {
        if (done) return
        val next = (offset.targetValue + delta).coerceIn(-reach * 1.1f, reach * 1.1f)
        scope.launch { offset.snapTo(next) }
        val now = when {
            next >= reach -> 1
            next <= -reach -> -1
            else -> 0
        }
        if (now != armed) {
            armed = now
            if (now != 0) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    fun release() {
        dragging = false
        if (done) return
        when (armed) {
            1 -> { done = true; scope.launch { offset.animateTo(reach * 1.1f, motion.quick()) }; onPositive() }
            -1 -> { done = true; scope.launch { offset.animateTo(-reach * 1.1f, motion.quick()) }; onNegative() }
            else -> scope.launch { offset.animateTo(0f, motion.bouncy()) }
        }
    }
    val mod: (Boolean) -> Modifier = { vertical ->
        Modifier.pointerInput(vertical, reach) {
            if (vertical) {
                detectVerticalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, d -> change.consume(); move(d) }
            } else {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, d -> change.consume(); move(d) }
            }
        }
    }
    return SlideState(offset, mod, dragging)
}
