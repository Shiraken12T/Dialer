package dev.shiraken.aura.telecom

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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

private val Knob = 76.dp

/**
 * One phone knob in the middle: drag it up to answer, down to decline. Lets go short of the
 * threshold and it springs back.
 */
@Composable
fun SwipeUpToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val c = Aura.colors
    val motion = Aura.motion
    val reach = with(LocalDensity.current) { 120.dp.toPx() }
    val drag = rememberSlide(reach, onPositive = onDecline, onNegative = onAnswer)
    val p = drag.offset.value / reach // -1 = answer (up), +1 = decline (down)
    val hint = if (motion.enabled) rememberInfiniteTransition(label = "hint")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Restart), label = "h").value else 0f

    Column(
        Modifier.fillMaxWidth().padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt("Answer", style = Aura.type.label, color = c.success.copy(alpha = 0.5f + (-p).coerceIn(0f, 1f) * 0.5f))
        Spacer(Modifier.height(6.dp))
        // Chevrons drifting up, inviting the swipe.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            for (i in 2 downTo 0) {
                // Top chevron lights last, so the glow travels upward.
                val a = if (drag.dragging) 0.15f else 0.2f + 0.6f * ((hint + (2 - i) / 3f) % 1f)
                Icon(AuraIcons.ChevronDown, tint = c.success.copy(alpha = a), size = 20.dp, modifier = Modifier.graphicsLayer { rotationZ = 180f })
            }
        }
        Spacer(Modifier.height(12.dp))
        val tint = when {
            p < 0 -> lerp(c.accent, c.success, (-p).coerceIn(0f, 1f))
            else -> lerp(c.accent, c.danger, p.coerceIn(0f, 1f))
        }
        Box(
            Modifier
                .graphicsLayer {
                    translationY = drag.offset.value
                    val s = 1f + abs(p).coerceIn(0f, 1f) * 0.08f
                    scaleX = s; scaleY = s
                }
                .size(Knob)
                .clip(CircleShape)
                .background(tint)
                .then(drag.modifier(true)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (p > 0.5f) AuraIcons.PhoneHangup else AuraIcons.PhoneFilled,
                tint = Color.White, size = 32.dp,
                modifier = Modifier.graphicsLayer { rotationZ = p.coerceIn(0f, 1f) * 135f },
            )
        }
        Spacer(Modifier.height(12.dp))
        Icon(AuraIcons.ChevronDown, tint = c.danger.copy(alpha = 0.35f), size = 20.dp)
        Spacer(Modifier.height(6.dp))
        Txt("Decline", style = Aura.type.label, color = c.danger.copy(alpha = 0.5f + p.coerceIn(0f, 1f) * 0.5f))
    }
}

/** A track with a knob in the middle: slide right to answer, left to decline. */
@Composable
fun SlideToAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val c = Aura.colors
    var width by remember { mutableStateOf(0) }
    val knobPx = with(LocalDensity.current) { Knob.toPx() }
    val reach = ((width - knobPx) / 2f).coerceAtLeast(1f) * 0.8f
    val drag = rememberSlide(reach, onPositive = onAnswer, onNegative = onDecline)
    val p = drag.offset.value / reach // +1 = answer (right), -1 = decline (left)
    val track = when {
        p > 0 -> lerp(c.surfaceHigh, c.success.copy(alpha = 0.35f), p.coerceIn(0f, 1f))
        else -> lerp(c.surfaceHigh, c.danger.copy(alpha = 0.35f), (-p).coerceIn(0f, 1f))
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 40.dp)
            .height(Knob + 12.dp)
            .clip(CircleShape)
            .background(track)
            .onSizeChanged { width = it.width },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AuraIcons.PhoneHangup, tint = c.danger, size = 24.dp)
                Spacer(Modifier.size(6.dp))
                Txt("Decline", style = Aura.type.label, color = c.danger.copy(alpha = 0.6f + (-p).coerceIn(0f, 1f) * 0.4f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt("Answer", style = Aura.type.label, color = c.success.copy(alpha = 0.6f + p.coerceIn(0f, 1f) * 0.4f))
                Spacer(Modifier.size(6.dp))
                Icon(AuraIcons.PhoneFilled, tint = c.success, size = 24.dp)
            }
        }
        val tint = when {
            p > 0 -> lerp(c.accent, c.success, p.coerceIn(0f, 1f))
            else -> lerp(c.accent, c.danger, (-p).coerceIn(0f, 1f))
        }
        Box(
            Modifier
                .graphicsLayer { translationX = drag.offset.value }
                .size(Knob)
                .clip(CircleShape)
                .background(tint)
                .then(drag.modifier(false)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                AuraIcons.PhoneFilled, tint = Color.White, size = 30.dp,
                modifier = Modifier.graphicsLayer { rotationZ = (-p).coerceIn(0f, 1f) * 135f },
            )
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
