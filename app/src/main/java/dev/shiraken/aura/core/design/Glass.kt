package dev.shiraken.aura.core.design

import android.os.Build
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Liquid-glass backdrop. The content behind glass is recorded once into a GraphicsLayer
 * (a RenderNode); each glass surface draws that node through a blur RenderEffect. Because the
 * glass holds a reference to the node rather than a copy, scrolling content behind it updates on
 * the render thread every frame with no extra recomposition or re-recording.
 *
 * Rule: a glass surface must never be inside its own [glassSource] (that would be a cycle).
 */
@Stable
class GlassBackdrop {
    internal var layer: GraphicsLayer? = null
    internal var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop = remember { GlassBackdrop() }

/** Marks the content that glass surfaces blur. */
@Composable
fun Modifier.glassSource(backdrop: GlassBackdrop): Modifier {
    val layer = rememberGraphicsLayer()
    SideEffect { backdrop.layer = layer }
    return this
        .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
}

/** Whether real blur runs: Android 12+ and a device/motion level that can afford it. */
@Composable
fun glassBlurAvailable(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Aura.motion.rich

/**
 * Draws a glass surface behind this element's content: blurred backdrop, tinted fill, a soft
 * specular sheen at the top and a light-catching rim. Without a backdrop (or on weaker devices)
 * it falls back to a frosted, more opaque tint with the same sheen and rim.
 */
@Composable
fun Modifier.glass(
    backdrop: GlassBackdrop?,
    shape: Shape = CircleShape,
    tint: Color = Aura.colors.surface,
    blur: Dp = 28.dp,
    tintAlpha: Float? = null,
): Modifier {
    val c = Aura.colors
    val canBlur = backdrop != null && glassBlurAvailable()
    val blurLayer = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val fillAlpha = tintAlpha ?: when {
        canBlur && c.isDark -> 0.46f
        canBlur -> 0.58f
        c.isDark -> 0.9f
        else -> 0.94f
    }
    val sheenTop = Color.White.copy(alpha = if (c.isDark) 0.10f else 0.45f)
    val rim = listOf(
        Color.White.copy(alpha = if (c.isDark) 0.34f else 0.9f),
        Color.White.copy(alpha = if (c.isDark) 0.04f else 0.25f),
        Color.White.copy(alpha = if (c.isDark) 0.16f else 0.6f),
    )
    val shadowRim = Color.Black.copy(alpha = if (c.isDark) 0.35f else 0.06f)

    return this
        .onGloballyPositioned { position = it.positionInRoot() }
        .drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply { addOutline(outline) }
            clipPath(path) {
                val src = backdrop?.layer
                if (canBlur && src != null) {
                    val r = blur.toPx()
                    blurLayer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                    val dx = backdrop.origin.x - position.x
                    val dy = backdrop.origin.y - position.y
                    blurLayer.record { translate(dx, dy) { drawLayer(src) } }
                    drawLayer(blurLayer)
                }
                drawRect(tint.copy(alpha = fillAlpha))
                // Specular sheen: light pooling at the top edge, like curved glass.
                drawRect(Brush.verticalGradient(listOf(sheenTop, Color.Transparent), startY = 0f, endY = size.height * 0.55f))
            }
            val w = 1.dp.toPx()
            drawOutline(outline, shadowRim, style = Stroke(w * 1.5f))
            drawOutline(
                outline,
                Brush.linearGradient(rim, start = Offset.Zero, end = Offset(size.width, size.height)),
                style = Stroke(w),
            )
        }
}

/**
 * A full-bleed frosted layer: blurs everything recorded by [backdrop] behind this element and
 * washes it with [tint]. Used behind modal panels (the dial pad) so the page underneath reads as
 * depth, not as content. Without blur support it falls back to a heavier tint.
 */
@Composable
fun Modifier.backdropBlur(
    backdrop: GlassBackdrop?,
    blur: Dp = 36.dp,
    tint: Color = Aura.colors.bg,
    tintAlpha: Float = if (Aura.colors.isDark) 0.55f else 0.6f,
    fallbackAlpha: Float = 0.92f,
): Modifier {
    val canBlur = backdrop != null && glassBlurAvailable()
    val blurLayer = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { position = it.positionInRoot() }
        .drawBehind {
            val src = backdrop?.layer
            if (canBlur && src != null) {
                val r = blur.toPx()
                blurLayer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                val dx = backdrop.origin.x - position.x
                val dy = backdrop.origin.y - position.y
                blurLayer.record { translate(dx, dy) { drawLayer(src) } }
                drawLayer(blurLayer)
                drawRect(tint.copy(alpha = tintAlpha))
            } else {
                drawRect(tint.copy(alpha = fallbackAlpha))
            }
        }
}

/**
 * A pair of independently sprung edges. The leading edge (in the direction of travel) is stiff,
 * the trailing edge soft, so a moving indicator stretches like a droplet and then settles.
 */
@Stable
class LiquidSpan(val start: State<Dp>, val end: State<Dp>, val base: Dp)

@Composable
fun animateLiquidSpan(start: Dp, width: Dp, label: String): LiquidSpan {
    val motion = Aura.motion
    var previous by remember { mutableStateOf(start) }
    val forward = start >= previous
    SideEffect { previous = start }
    val lead: FiniteAnimationSpec<Dp> = if (motion.rich) spring(dampingRatio = 0.7f, stiffness = 950f) else motion.bouncy()
    val trail: FiniteAnimationSpec<Dp> = if (motion.rich) spring(dampingRatio = 0.76f, stiffness = 230f) else motion.bouncy()
    val s = animateDpAsState(start, if (forward) trail else lead, label = "${label}Start")
    val e = animateDpAsState(start + width, if (forward) lead else trail, label = "${label}End")
    return LiquidSpan(s, e, width)
}

/**
 * Lays the element out between the span's edges and squashes it vertically while stretched.
 * State is read only in the layout and draw phases, so animating never recomposes.
 */
fun Modifier.liquidIndicator(span: LiquidSpan): Modifier = this
    .layout { measurable, constraints ->
        val s = span.start.value.roundToPx()
        val e = span.end.value.roundToPx()
        val w = (e - s).coerceAtLeast(0)
        val h = constraints.maxHeight
        val placeable = measurable.measure(Constraints.fixed(w, h))
        layout(constraints.maxWidth, h) { placeable.place(s, 0) }
    }
    .graphicsLayer {
        val stretch = ((span.end.value - span.start.value) / span.base - 1f).coerceIn(0f, 2f)
        scaleY = 1f - stretch * 0.22f
    }
