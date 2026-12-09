package dev.shiraken.aura.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as BitmapCanvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.Overlay
import dev.shiraken.aura.core.design.Reveal
import dev.shiraken.aura.core.design.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Full-screen circular cropper. Pinch to zoom, drag to move, double-tap to reset, rotate in 90°
 * steps. The circle is always fully covered by the image, so every crop is a complete avatar.
 * Calls [onDone] with a square JPEG of [outputSize] px (the avatar clips it to a circle).
 */
@Composable
fun CircleCropper(uri: Uri, onDone: (ByteArray) -> Unit, onCancel: () -> Unit, outputSize: Int = 720) {
    Overlay { CropperSurface(uri, onDone, onCancel, outputSize) }
}

@Composable
private fun CropperSurface(uri: Uri, onDone: (ByteArray) -> Unit, onCancel: () -> Unit, outputSize: Int) {
    val context = LocalContext.current
    val motion = Aura.motion
    val scope = rememberCoroutineScope()
    var rotation by remember { mutableStateOf(0) }
    val source by produceState<Bitmap?>(null, uri) { value = withContext(Dispatchers.IO) { decode(context, uri) } }
    val bitmap = remember(source, rotation) { source?.let { rotate(it, rotation) } }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }

    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var working by remember { mutableStateOf(false) }
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    val settle = remember { Animatable(0f) }

    BackHandler { onCancel() }
    LaunchedEffect(rotation, bitmap) { zoom = 1f; offset = Offset.Zero }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val w = with(density) { maxWidth.toPx() }
            val h = with(density) { maxHeight.toPx() }
            val diameter = min(w, h) * 0.8f
            val center = Offset(w / 2, h / 2)
            val bmp = bitmap
            if (bmp != null && image != null) {
                // Base scale makes the image just cover the circle.
                val base = diameter / min(bmp.width, bmp.height).toFloat()
                fun clamp(o: Offset, z: Float): Offset {
                    val halfW = bmp.width * base * z / 2 - diameter / 2
                    val halfH = bmp.height * base * z / 2 - diameter / 2
                    return Offset(o.x.coerceIn(-halfW, halfW), o.y.coerceIn(-halfH, halfH))
                }
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(bmp) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val z = (zoom * gestureZoom).coerceIn(1f, 6f)
                                zoom = z
                                offset = clamp(offset + pan, z)
                            }
                        }
                        .pointerInput(bmp) {
                            detectTapGestures(onDoubleTap = {
                                scope.launch {
                                    val startZ = zoom; val startO = offset
                                    val targetZ = if (zoom > 1.4f) 1f else 2.2f
                                    settle.snapTo(0f)
                                    settle.animateTo(1f, motion.soft()) {
                                        zoom = startZ + (targetZ - startZ) * value
                                        offset = clamp(startO * (1f - value), zoom)
                                    }
                                }
                            })
                        },
                ) {
                    val s = base * zoom
                    val dw = bmp.width * s
                    val dh = bmp.height * s
                    val topLeft = center + offset - Offset(dw / 2, dh / 2)
                    drawImage(
                        image,
                        dstOffset = IntOffset(topLeft.x.toInt(), topLeft.y.toInt()),
                        dstSize = IntSize(dw.toInt(), dh.toInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                    // Dim everything outside the circle.
                    val r = diameter / 2
                    val mask = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(Offset.Zero, size))
                        addOval(Rect(center, r))
                    }
                    drawPath(mask, Color.Black.copy(alpha = 0.62f))
                    drawCircle(Color.White.copy(alpha = 0.9f), r, center, style = Stroke(1.5.dp.toPx()))
                    // Rule-of-thirds guides inside the circle while zoomed.
                    if (zoom > 1.02f) {
                        withTransform({ clipPath(Path().apply { addOval(Rect(center, r)) }) }) {
                            val g = Color.White.copy(alpha = 0.22f)
                            val step = diameter / 3
                            for (i in 1..2) {
                                drawLine(g, Offset(center.x - r + step * i, center.y - r), Offset(center.x - r + step * i, center.y + r), 1.dp.toPx())
                                drawLine(g, Offset(center.x - r, center.y - r + step * i), Offset(center.x + r, center.y - r + step * i), 1.dp.toPx())
                            }
                        }
                    }
                }

                // Controls
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(AuraIcons.Close, onClick = onCancel, tint = Color.White)
                        Txt("Move and scale", style = Aura.type.title, color = Color.White, modifier = Modifier.weight(1f).padding(start = 8.dp))
                        IconButton(AuraIcons.Rotate, onClick = { rotation = (rotation + 90) % 360 }, tint = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    Txt(
                        "Pinch to zoom · drag to move · double-tap to reset",
                        style = Aura.type.caption,
                        color = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AuraButton("Cancel", onClick = onCancel, style = ButtonStyle.Ghost, modifier = Modifier.weight(1f))
                        AuraButton(
                            if (working) "Saving…" else "Use photo",
                            enabled = !working,
                            icon = AuraIcons.Check,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                working = true
                                val s = base * zoom
                                val r = diameter / 2
                                // Circle in bitmap coordinates.
                                val cx = bmp.width / 2f - offset.x / s
                                val cy = bmp.height / 2f - offset.y / s
                                val rr = r / s
                                scope.launch {
                                    val bytes = withContext(Dispatchers.Default) { crop(bmp, cx, cy, rr, outputSize) }
                                    working = false
                                    onDone(bytes)
                                }
                            },
                        )
                    }
                }
            } else {
                Txt("Loading photo…", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

private fun decode(context: Context, uri: Uri): Bitmap? = runCatching {
    // ImageDecoder applies EXIF orientation; cap the long side to keep memory modest.
    val src = ImageDecoder.createSource(context.contentResolver, uri)
    ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
        val maxSide = 2048
        val longSide = max(info.size.width, info.size.height)
        if (longSide > maxSide) {
            val f = maxSide.toFloat() / longSide
            decoder.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt())
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}.getOrNull()

private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
    if (degrees == 0) return bitmap
    val m = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
}

private fun crop(bitmap: Bitmap, cx: Float, cy: Float, r: Float, out: Int): ByteArray {
    val result = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
    val canvas = BitmapCanvas(result)
    canvas.drawColor(android.graphics.Color.WHITE)
    val src = RectF(cx - r, cy - r, cx + r, cy + r)
    val m = Matrix().apply { setRectToRect(src, RectF(0f, 0f, out.toFloat(), out.toFloat()), Matrix.ScaleToFit.FILL) }
    canvas.drawBitmap(bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    return ByteArrayOutputStream().use { stream ->
        result.compress(Bitmap.CompressFormat.JPEG, 90, stream)
        stream.toByteArray()
    }
}
