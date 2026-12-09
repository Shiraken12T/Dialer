package dev.shiraken.aura.ui.profile

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Chip
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.Overlay
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.backdropBlur
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.design.rootBackdrop
import dev.shiraken.aura.data.Profile
import dev.shiraken.aura.ui.Actions
import dev.shiraken.aura.ui.common.SocialBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Backgrounds
// ---------------------------------------------------------------------------------------------

/** Preloaded, animated card backgrounds. "photo" is the user's own image. */
enum class CardStyle(val id: String, val label: String) {
    AURORA("aurora", "Aurora"),
    SUNSET("sunset", "Sunset"),
    OCEAN("ocean", "Ocean"),
    MESH("mesh", "Pastel"),
    GALAXY("galaxy", "Galaxy"),
    BUBBLES("bubbles", "Bubbles"),
    NEON("neon", "Neon grid"),
    LAVA("lava", "Lava"),
    ACCENT("accent", "Accent"),
    PHOTO("photo", "Your photo");

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: AURORA
        val presets get() = entries.filter { it != PHOTO }
    }
}

/** Draws [style] filling its bounds. [blur] softens it; [animate] lets it drift. */
@Composable
fun CardBackground(style: CardStyle, image: String?, blur: Boolean, animate: Boolean, modifier: Modifier = Modifier) {
    val motionOn = animate && Aura.motion.enabled
    val time = if (motionOn) {
        rememberInfiniteTransition(label = "card").animateFloat(0f, 1f, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    } else null
    val accent = Aura.colors.accent
    val blurMod = if (blur && style != CardStyle.PHOTO && Build.VERSION.SDK_INT >= 31) Modifier.blur(18.dp) else Modifier
    Box(modifier) {
        if (style == CardStyle.PHOTO && image != null) {
            PhotoBackground(image, blur)
        } else {
            Canvas(Modifier.fillMaxSize().then(blurMod)) {
                val t = time?.value ?: 0.2f
                when (style) {
                    CardStyle.AURORA -> aurora(t)
                    CardStyle.SUNSET -> sunset(t)
                    CardStyle.OCEAN -> ocean(t)
                    CardStyle.MESH -> mesh(t)
                    CardStyle.GALAXY -> galaxy(t)
                    CardStyle.BUBBLES -> bubbles(t)
                    CardStyle.NEON -> neon(t)
                    CardStyle.LAVA -> lava(t)
                    else -> accentFill(accent, t)
                }
            }
        }
        // Gentle scrim so white text always reads.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.32f)))))
    }
}

@Composable
private fun PhotoBackground(path: String, blur: Boolean) {
    // Below Android 12 there is no render blur: decode tiny and let smooth upscaling blur it.
    val small = blur && Build.VERSION.SDK_INT < 31
    val bmp by produceState<ImageBitmap?>(null, path, small) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = if (small) 24 else 1 })?.asImageBitmap()
            }.getOrNull()
        }
    }
    bmp?.let {
        Image(
            it, contentDescription = null, contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize().then(if (blur && !small) Modifier.blur(26.dp) else Modifier).graphicsLayer { if (blur) { scaleX = 1.15f; scaleY = 1.15f } },
        )
    }
}

private fun DrawScope.blob(color: Color, cx: Float, cy: Float, r: Float) =
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(cx, cy), r), r, Offset(cx, cy))

private fun wave(t: Float, phase: Float) = sin((t + phase) * 2 * PI).toFloat()

private fun DrawScope.aurora(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1026), Color(0xFF16204A))))
    val w = size.width; val h = size.height
    blob(Color(0xFF35F2A1).copy(alpha = 0.85f), w * (0.3f + 0.2f * wave(t, 0f)), h * (0.35f + 0.1f * wave(t, 0.3f)), w * 0.55f)
    blob(Color(0xFF7B5CFF).copy(alpha = 0.8f), w * (0.75f + 0.15f * wave(t, 0.5f)), h * (0.45f + 0.15f * wave(t, 0.1f)), w * 0.5f)
    blob(Color(0xFF00C2FF).copy(alpha = 0.6f), w * (0.5f + 0.3f * wave(t, 0.7f)), h * (0.9f + 0.05f * wave(t, 0.2f)), w * 0.45f)
}

private fun DrawScope.sunset(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF2E1A47), Color(0xFFB0306A), Color(0xFFFF7A45), Color(0xFFFFC371))))
    val w = size.width; val h = size.height
    val sunY = h * (0.62f + 0.03f * wave(t, 0f))
    blob(Color(0xFFFFE29A), w * 0.5f, sunY, w * 0.42f)
    drawCircle(Color(0xFFFFF1C9), w * 0.16f, Offset(w * 0.5f, sunY))
    for (i in 0 until 5) {
        val y = h * 0.66f + i * h * 0.07f + (t * h * 0.07f) % (h * 0.07f)
        drawRect(Color(0xFFB0306A).copy(alpha = 0.55f), Offset(0f, y), Size(w, h * 0.012f * (1 + i)))
    }
}

private fun DrawScope.ocean(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF7FD8FF), Color(0xFF2A7FD4), Color(0xFF0B2E6B))))
    val w = size.width; val h = size.height
    listOf(Triple(0.45f, 0x6633C6FF, 0f), Triple(0.6f, 0x882A6FD4, 0.33f), Triple(0.75f, 0xAA0B3C8A, 0.66f)).forEach { (base, col, ph) ->
        val p = Path().apply {
            moveTo(0f, h)
            var x = 0f
            while (x <= w + 8f) {
                val y = h * base + h * 0.04f * sin((x / w * 2.2f + t * 2f + ph) * 2 * PI).toFloat()
                lineTo(x, y); x += 8f
            }
            lineTo(w, h); close()
        }
        drawPath(p, Color(col.toInt()))
    }
}

private fun DrawScope.mesh(t: Float) {
    drawRect(Color(0xFFF6E8FF))
    val w = size.width; val h = size.height
    blob(Color(0xFFFF9AC1), w * (0.2f + 0.1f * wave(t, 0f)), h * (0.2f + 0.1f * wave(t, 0.25f)), w * 0.6f)
    blob(Color(0xFF8EC5FF), w * (0.85f + 0.1f * wave(t, 0.4f)), h * (0.3f + 0.1f * wave(t, 0.6f)), w * 0.55f)
    blob(Color(0xFFA6F0C6), w * (0.3f + 0.15f * wave(t, 0.8f)), h * (0.9f + 0.08f * wave(t, 0.1f)), w * 0.55f)
    blob(Color(0xFFB79CFF), w * (0.8f + 0.1f * wave(t, 0.2f)), h * (0.85f + 0.1f * wave(t, 0.9f)), w * 0.5f)
}

private val stars = List(90) { i ->
    val r = kotlin.random.Random(i * 7919)
    Triple(r.nextFloat(), r.nextFloat(), r.nextFloat())
}

private fun DrawScope.galaxy(t: Float) {
    drawRect(Brush.radialGradient(listOf(Color(0xFF2B1055), Color(0xFF07051A)), Offset(size.width * 0.6f, size.height * 0.4f), size.width))
    val w = size.width; val h = size.height
    blob(Color(0xFFD53369).copy(alpha = 0.45f), w * (0.65f + 0.05f * wave(t, 0f)), h * 0.4f, w * 0.45f)
    blob(Color(0xFF4A00E0).copy(alpha = 0.5f), w * 0.3f, h * (0.6f + 0.05f * wave(t, 0.5f)), w * 0.45f)
    stars.forEach { (x, y, s) ->
        val tw = 0.35f + 0.65f * ((sin((t * 6f + s * 10f) * 2 * PI).toFloat() + 1f) / 2f)
        drawCircle(Color.White.copy(alpha = tw), (0.6f + s * 1.6f).dp.toPx(), Offset(x * w, y * h))
    }
}

private val bubbleSeeds = List(16) { i -> val r = kotlin.random.Random(i * 31 + 3); Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) }

private fun DrawScope.bubbles(t: Float) {
    drawRect(Brush.linearGradient(listOf(Color(0xFF00C9A7), Color(0xFF845EC2)), Offset.Zero, Offset(size.width, size.height)))
    val w = size.width; val h = size.height
    bubbleSeeds.forEach { (x, phase, s) ->
        val r = w * (0.03f + s * 0.07f)
        val y = h + r - ((t * (0.6f + s) + phase) % 1f) * (h + 2 * r)
        val cx = w * x + w * 0.03f * sin((t * 4f + phase) * 2 * PI).toFloat()
        drawCircle(Color.White.copy(alpha = 0.16f), r, Offset(cx, y))
        drawCircle(Color.White.copy(alpha = 0.45f), r, Offset(cx, y), style = Stroke(1.2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.6f), r * 0.22f, Offset(cx - r * 0.35f, y - r * 0.35f))
    }
}

private fun DrawScope.neon(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF12002B), Color(0xFF3A0B5E), Color(0xFF12002B))))
    val horizon = h * 0.52f
    blob(Color(0xFFFF2E97).copy(alpha = 0.6f), w * 0.5f, horizon, w * 0.6f)
    drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFD319), Color(0xFFFF2E97)), horizon - w * 0.22f, horizon), w * 0.2f, Offset(w * 0.5f, horizon - w * 0.04f))
    drawRect(Color(0xFF12002B), Offset(0f, horizon), Size(w, h - horizon))
    val line = Color(0xFFFF2E97)
    for (i in -8..8) {
        drawLine(line.copy(alpha = 0.7f), Offset(w * 0.5f + i * w * 0.03f, horizon), Offset(w * 0.5f + i * w * 0.22f, h), 1.2.dp.toPx())
    }
    for (i in 0 until 8) {
        val f = ((i + t * 8f) % 8f) / 8f
        val y = horizon + (h - horizon) * f * f
        drawLine(line.copy(alpha = 0.25f + 0.6f * f), Offset(0f, y), Offset(w, y), 1.2.dp.toPx())
    }
    drawLine(Color(0xFF00F0FF), Offset(0f, horizon), Offset(w, horizon), 2.dp.toPx(), cap = StrokeCap.Round)
}

private fun DrawScope.lava(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3A0000), Color(0xFF8A1C00))))
    val w = size.width; val h = size.height
    for (i in 0 until 6) {
        val ph = i / 6f
        val cx = w * (0.15f + 0.7f * ((i * 0.37f) % 1f)) + w * 0.06f * wave(t * 2, ph)
        val cy = h * (0.5f + 0.45f * wave(t, ph))
        blob(Color(0xFFFF8A00).copy(alpha = 0.85f), cx, cy, w * (0.16f + 0.06f * ((i % 3) / 2f)))
        blob(Color(0xFFFFD000).copy(alpha = 0.5f), cx, cy, w * 0.08f)
    }
}

private fun DrawScope.accentFill(accent: Color, t: Float) {
    drawRect(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.55f)), Offset.Zero, Offset(size.width, size.height)))
    val x = size.width * (-0.4f + 1.8f * t)
    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.18f), Color.Transparent), Offset(x - 120f, 0f), Offset(x + 120f, size.height)))
}

/** Horizontal strip of live previews, plus the user's own photo. */
@Composable
fun CardStylePicker(profile: Profile, onPick: (CardStyle) -> Unit, onPickPhoto: () -> Unit) {
    val c = Aura.colors
    LazyRow(modifier = Modifier.fillMaxWidth().bounceScroll(horizontal = true), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
        item(key = "photo") {
            StyleTile("Photo", selected = profile.cardStyle == "photo", onClick = { if (profile.cardImage != null && profile.cardStyle != "photo") onPick(CardStyle.PHOTO) else onPickPhoto() }) {
                if (profile.cardImage != null) {
                    CardBackground(CardStyle.PHOTO, profile.cardImage, profile.cardBlur, false, Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(Color.White).pressable(pressedScale = 0.8f, onClick = onPickPhoto), contentAlignment = Alignment.Center) {
                        Icon(AuraIcons.Edit, tint = Color.Black, size = 12.dp)
                    }
                } else {
                    Box(Modifier.fillMaxSize().background(c.surfaceHigh), contentAlignment = Alignment.Center) { Icon(AuraIcons.Camera, tint = c.accent, size = 24.dp) }
                }
            }
        }
        items(CardStyle.presets, key = { it.id }) { s ->
            StyleTile(s.label, selected = profile.cardStyle == s.id, onClick = { onPick(s) }) {
                CardBackground(s, null, blur = false, animate = profile.cardMotion, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun StyleTile(label: String, selected: Boolean, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val c = Aura.colors
    val sel = remember { Animatable(if (selected) 1f else 0f) }
    LaunchedEffect(selected) { sel.animateTo(if (selected) 1f else 0f, spring(dampingRatio = 0.4f, stiffness = 500f)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .graphicsLayer { val s = 1f + 0.06f * sel.value; scaleX = s; scaleY = s }
                .size(width = 76.dp, height = 100.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(if (selected) 2.5.dp else 0.dp, if (selected) c.accent else Color.Transparent, RoundedCornerShape(18.dp))
                .pressable(pressedScale = 0.9f, haptic = true, overlay = false, onClick = onClick),
            content = content,
        )
        Spacer(Modifier.height(6.dp))
        Txt(label, style = Aura.type.caption, color = if (selected) c.accent else c.textMuted, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// QR popup
// ---------------------------------------------------------------------------------------------

private class QrCode(val n: Int, val bits: BooleanArray) { operator fun get(x: Int, y: Int) = bits[y * n + x] }

private fun encodeQr(text: String): QrCode? = runCatching {
    val m = QRCodeWriter().encode(
        text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H),
    )
    val n = m.width
    QrCode(n, BooleanArray(n * n) { m[it % n, it / n] })
}.getOrNull()

/**
 * Full-screen QR card in the app theme: the app blurs behind, the card flips up with a bounce and
 * the code's dots ripple out from the centre. Tabs switch between the contact card and each social.
 */
@Composable
fun QrPopup(
    profile: Profile,
    /** Contact card to encode; defaults to your own profile's. */
    card: String = profile.toVCard(),
    caption: String = "Point any camera here to save my contact",
    seed: String = "me",
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch { appear.animateTo(0f, spring(dampingRatio = 1f, stiffness = 700f)); onDismiss() }
    }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f)) }

    val tabs = remember(profile, card) { listOf<Pair<String, String>>("Contact" to card) + profile.socials.map { it.network.label to it.network.urlFor(it.handle) } }
    var tab by remember { mutableStateOf(0) }
    val (tabLabel, payload) = tabs[tab.coerceIn(0, tabs.lastIndex)]
    val social = if (tab > 0) profile.socials.getOrNull(tab - 1) else null
    val c = Aura.colors

    Overlay {
        BackHandler { close() }
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
                    .backdropBlur(rootBackdrop(), blur = 30.dp, tintAlpha = 0.45f)
                    .pointerInput(Unit) { detectTapGestures { close() } },
            )
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .graphicsLayer {
                        val a = appear.value
                        alpha = a.coerceIn(0f, 1f)
                        scaleX = 0.7f + 0.3f * a; scaleY = 0.7f + 0.3f * a
                        rotationX = (1f - a) * 55f
                        translationY = (1f - a) * 240f
                        cameraDistance = 14f * density
                    }
                    .clip(RoundedCornerShape(36.dp))
                    .background(c.surface)
                    .border(1.dp, c.stroke, RoundedCornerShape(36.dp))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tabs.size > 1) {
                    LazyRow(modifier = Modifier.fillMaxWidth().bounceScroll(horizontal = true), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(tabs.size) { i -> Chip(tabs[i].first, selected = i == tab, onClick = { tab = i }) }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                AnimatedQr(payload, profile, social, seed)
                Spacer(Modifier.height(16.dp))
                Txt(profile.name.ifBlank { "My contact" }, style = Aura.type.title, align = TextAlign.Center)
                Txt(
                    if (social != null) "@${social.handle} on ${social.network.label}" else caption,
                    style = Aura.type.caption, color = c.textMuted, align = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                val context = LocalContext.current
                // Centred under the code; tap outside the card (or Back) to close.
                AuraButton("Share", icon = AuraIcons.Share, modifier = Modifier.width(220.dp), onClick = {
                    if (social == null) Actions.shareVCard(context, card, profile.name)
                    else Actions.shareText(context, payload, "Share $tabLabel")
                })
            }
        }
    }
}

@Composable
private fun AnimatedQr(payload: String, profile: Profile, social: dev.shiraken.aura.data.SocialProfile?, seed: String) {
    val accent = Aura.colors.accent
    val ink = Aura.colors.text
    val badgeBg = Aura.colors.surface
    val qr by produceState<QrCode?>(null, payload) { value = withContext(Dispatchers.Default) { encodeQr(payload) } }
    val reveal = remember(payload) { Animatable(0f) }
    LaunchedEffect(payload, qr) {
        if (qr == null) return@LaunchedEffect
        reveal.snapTo(0f)
        delay(120)
        reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    val logo = remember(payload) { Animatable(0f) }
    LaunchedEffect(payload) { logo.snapTo(0f); delay(700); logo.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 380f)) }

    Box(Modifier.size(264.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val code = qr ?: return@Canvas
            val pad = 18.dp.toPx()
            val area = size.width - pad * 2
            val cell = area / code.n
            val center = code.n / 2f
            val maxD = hypot(center, center)
            val hole = (code.n * 0.24f).toInt().let { if (it % 2 == code.n % 2) it else it + 1 }
            val holeStart = (code.n - hole) / 2
            fun finder(x: Int, y: Int) = (x < 7 && y < 7) || (x >= code.n - 7 && y < 7) || (x < 7 && y >= code.n - 7)
            val p = reveal.value
            for (y in 0 until code.n) for (x in 0 until code.n) {
                if (!code[x, y] || finder(x, y)) continue
                if (x in holeStart until holeStart + hole && y in holeStart until holeStart + hole) continue
                val d = hypot(x - center, y - center) / maxD
                val local = ((p * 1.35f - d) / 0.35f).coerceIn(0f, 1f)
                if (local <= 0f) continue
                // Ease-out-back: dots overshoot then settle, so the ripple has a bounce to it.
                val s = 1f + 2.2f * (local - 1f).let { it * it * it } + 1.2f * (local - 1f).let { it * it }
                val r = cell * 0.46f * s.coerceAtLeast(0f)
                val col = androidx.compose.ui.graphics.lerp(accent, ink, (d * 1.4f).coerceIn(0f, 1f))
                drawCircle(col, r, Offset(pad + (x + 0.5f) * cell, pad + (y + 0.5f) * cell))
            }
            // Finder eyes: rounded rings with a solid pupil, popping in first.
            val eye = (p * 3f).coerceIn(0f, 1f)
            listOf(0 to 0, code.n - 7 to 0, 0 to code.n - 7).forEach { (fx, fy) ->
                val o = Offset(pad + fx * cell, pad + fy * cell)
                val sz = cell * 7
                val sc = 0.6f + 0.4f * eye
                val inset = sz * (1 - sc) / 2
                drawRoundRect(ink, Offset(o.x + inset + cell * 0.5f * sc, o.y + inset + cell * 0.5f * sc), Size((sz - cell) * sc, (sz - cell) * sc), CornerRadius(cell * 2.2f), style = Stroke(cell * sc), alpha = eye)
                drawRoundRect(Brush.linearGradient(listOf(accent, ink), o, Offset(o.x + sz, o.y + sz)), Offset(o.x + cell * 2, o.y + cell * 2), Size(cell * 3, cell * 3), CornerRadius(cell * 1.1f), alpha = eye)
            }
        }
        // Centre badge: your photo, or the network's logo.
        Box(Modifier.graphicsLayer { scaleX = logo.value; scaleY = logo.value }.size(58.dp).clip(CircleShape).background(badgeBg).padding(4.dp), contentAlignment = Alignment.Center) {
            if (social != null) SocialBadge(social.network, size = 50.dp)
            else Avatar(profile.name.ifBlank { null }, profile.photoPath, size = 50.dp, seed = seed)
        }
    }
}

/** Small helper so the card's social badges sit in a tidy wrap. */
@Composable
fun SocialStrip(profile: Profile, tint: Color = Color.White) {
    val context = LocalContext.current
    if (profile.socials.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        profile.socials.take(6).forEach { s ->
            Box(Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).pressable(pressedScale = 0.85f, haptic = true) { dev.shiraken.aura.data.SocialActions.open(context, s) }) {
                SocialBadge(s.network, size = 32.dp)
            }
        }
    }
}
