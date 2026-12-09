package dev.shiraken.aura.core.design

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable

enum class MotionLevel { FULL, REDUCED, OFF }

/**
 * All motion in the app is spring-based. Springs are driven by the frame clock, so they run at
 * whatever refresh rate the display is in (60/90/120/144 Hz) with no fixed-step tweening.
 */
@Immutable
class AuraMotion(val level: MotionLevel) {
    val enabled: Boolean get() = level != MotionLevel.OFF
    /** Staggered list entrances and decorative effects only on capable devices. */
    val rich: Boolean get() = level == MotionLevel.FULL

    fun <T> soft(): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.FULL -> spring(dampingRatio = 0.72f, stiffness = 400f)
        MotionLevel.REDUCED -> spring(dampingRatio = 1f, stiffness = 900f)
        MotionLevel.OFF -> snap()
    }

    fun <T> bouncy(): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.FULL -> spring(dampingRatio = 0.4f, stiffness = 480f)
        MotionLevel.REDUCED -> spring(dampingRatio = 1f, stiffness = 900f)
        MotionLevel.OFF -> snap()
    }

    /** Extra-springy wobble for presses and pops: overshoots and settles like jelly. */
    fun <T> jelly(): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.FULL -> spring(dampingRatio = 0.3f, stiffness = 520f)
        MotionLevel.REDUCED -> spring(dampingRatio = 0.8f, stiffness = 900f)
        MotionLevel.OFF -> snap()
    }

    fun <T> quick(): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.FULL -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1400f)
        MotionLevel.REDUCED -> spring(dampingRatio = 1f, stiffness = 2200f)
        MotionLevel.OFF -> snap()
    }

    fun <T> slow(): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.FULL -> spring(dampingRatio = 0.78f, stiffness = 200f)
        MotionLevel.REDUCED -> spring(dampingRatio = 1f, stiffness = 600f)
        MotionLevel.OFF -> snap()
    }
}

/**
 * Scope-free AnimatedVisibility. Inside nested Row/Column lambdas the scoped overloads shadow the
 * plain one and can't be called implicitly; this always resolves to the plain one.
 */
@androidx.compose.runtime.Composable
fun Reveal(
    visible: Boolean,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    enter: androidx.compose.animation.EnterTransition = androidx.compose.animation.fadeIn(),
    exit: androidx.compose.animation.ExitTransition = androidx.compose.animation.fadeOut(),
    content: @androidx.compose.runtime.Composable androidx.compose.animation.AnimatedVisibilityScope.() -> Unit,
) = androidx.compose.animation.AnimatedVisibility(visible = visible, modifier = modifier, enter = enter, exit = exit, content = content)
