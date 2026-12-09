package dev.shiraken.aura.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** How quickly a fling loses speed: lower glides further and slows down more gently. */
private const val FRICTION = 0.48f

private object FullMotion : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

private object GlideFling : FlingBehavior {
    private val decay = exponentialDecay<Float>(frictionMultiplier = FRICTION, absVelocityThreshold = 18f)

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) < 1f) return initialVelocity
        var left = initialVelocity
        // A fling is finger physics, not decoration: it must not be cut short by animator settings.
        withContext(FullMotion) {
            var last = 0f
            AnimationState(initialValue = 0f, initialVelocity = initialVelocity).animateDecay(decay) {
                val delta = value - last
                val used = scrollBy(delta)
                last = value
                left = velocity
                if (abs(delta - used) > 0.5f) cancelAnimation() // reached an end: hand over to the bounce
            }
        }
        return left
    }
}

/** Long, gently slowing fling for the app's lists. */
@Composable
fun glideFling(): FlingBehavior = GlideFling

private class Bounce(private val scope: CoroutineScope, private val horizontal: Boolean) : NestedScrollConnection {
    val offset = Animatable(0f)
    private var target = 0f

    private fun Offset.axis() = if (horizontal) x else y
    private fun Velocity.axis() = if (horizontal) x else y
    private fun offsetOf(v: Float) = if (horizontal) Offset(v, 0f) else Offset(0f, v)
    private fun velocityOf(v: Float) = if (horizontal) Velocity(v, 0f) else Velocity(0f, v)

    private fun move(to: Float) {
        target = to
        scope.launch { offset.snapTo(to) }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Dragging back while stretched: undo the stretch before the content moves.
        val d = available.axis()
        if (source != NestedScrollSource.UserInput || target == 0f || d == 0f || (d > 0f) == (target > 0f)) return Offset.Zero
        val next = target + d
        val crossed = (next > 0f) != (target > 0f)
        val used = if (crossed) -target else d
        move(if (crossed) 0f else next)
        return offsetOf(used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val d = available.axis()
        if (source != NestedScrollSource.UserInput || d == 0f) return Offset.Zero
        // The further it's pulled, the harder it pulls back, like a rubber band.
        val resistance = 0.45f / (1f + abs(target) / 220f)
        move(target + d * resistance)
        return offsetOf(d)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (target == 0f) return Velocity.Zero
        settle(0f)
        return velocityOf(available.axis())
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val v = available.axis()
        if (abs(v) < 50f && target == 0f) return Velocity.Zero
        settle(v * 0.35f)
        return velocityOf(v)
    }

    private suspend fun settle(velocity: Float) {
        target = 0f
        withContext(FullMotion) {
            offset.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 220f), initialVelocity = velocity)
        }
    }
}

/**
 * Rubber-band ends: pulling or flinging past either end stretches the content away and springs it
 * back, so scrolling never stops dead. Put it on the scrolling container itself; [horizontal] for
 * rows and pagers.
 */
@Composable
fun Modifier.bounceScroll(horizontal: Boolean = false): Modifier {
    if (!Aura.motion.enabled) return this
    val scope = rememberCoroutineScope()
    val bounce = remember(horizontal) { Bounce(scope, horizontal) }
    return this
        .clipToBounds()
        .nestedScroll(bounce)
        .graphicsLayer { if (horizontal) translationX = bounce.offset.value else translationY = bounce.offset.value }
}
