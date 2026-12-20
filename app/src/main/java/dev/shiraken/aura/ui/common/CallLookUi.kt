package dev.shiraken.aura.ui.common

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shiraken.aura.R
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.data.CallLook
import dev.shiraken.aura.data.NameFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// -------------------------------------------------------------------------------------------------
// Name fonts
// -------------------------------------------------------------------------------------------------

private val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

private fun google(name: String, weight: FontWeight = FontWeight.Normal) =
    FontFamily(Font(GoogleFont(name), provider, weight))

private val families = HashMap<NameFont, FontFamily?>()

/** Fetched once through Google Play services and cached by it; the default font shows until then. */
fun NameFont.family(): FontFamily? = families.getOrPut(this) {
    when (this) {
        NameFont.DEFAULT -> null
        NameFont.BUBBLY -> google("Fredoka", FontWeight.Bold)
        NameFont.ROUNDED -> google("Nunito", FontWeight.Black)
        NameFont.SCRIPT -> google("Pacifico")
        NameFont.HANDWRITTEN -> google("Caveat", FontWeight.Bold)
        NameFont.ELEGANT -> google("Playfair Display", FontWeight.Bold)
        NameFont.TALL -> google("Bebas Neue")
        NameFont.RETRO -> google("Lobster")
        NameFont.MARKER -> google("Permanent Marker")
        NameFont.TYPEWRITER -> google("Special Elite")
        NameFont.PIXEL -> google("Press Start 2P")
        NameFont.COMIC -> google("Bangers")
    }
}

/** Some fonts run wide or small: keep names a similar size. */
private fun NameFont.sizeScale(): Float = when (this) {
    NameFont.PIXEL -> 0.62f
    NameFont.TALL -> 1.3f
    NameFont.HANDWRITTEN -> 1.25f
    NameFont.COMIC -> 1.15f
    else -> 1f
}

/** A contact's name in their chosen font. Bubbly gets a soft, thick outline; Comic a drop shadow. */
@Composable
fun NameText(text: String, font: NameFont, base: TextStyle, modifier: Modifier = Modifier, color: Color = Aura.colors.text, maxLines: Int = 2) {
    val c = Aura.colors
    val style = if (font == NameFont.DEFAULT) base.copy(color = color, textAlign = TextAlign.Center) else base.copy(
        fontFamily = font.family(),
        fontWeight = null,
        fontSize = base.fontSize * font.sizeScale(),
        lineHeight = base.lineHeight * font.sizeScale(),
        letterSpacing = if (font == NameFont.TALL) 0.04.sp * base.fontSize.value else base.letterSpacing,
        color = color,
        textAlign = TextAlign.Center,
        shadow = if (font == NameFont.COMIC) Shadow(Color.Black.copy(alpha = 0.45f), androidx.compose.ui.geometry.Offset(4f, 5f), 0f) else null,
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        if (font == NameFont.BUBBLY) {
            BasicText(
                text,
                style = style.copy(color = c.accent.copy(alpha = 0.45f), drawStyle = Stroke(width = 14f, join = StrokeJoin.Round)),
                maxLines = maxLines,
            )
        }
        BasicText(text, style = style, maxLines = maxLines)
    }
}

// -------------------------------------------------------------------------------------------------
// The photo, placed
// -------------------------------------------------------------------------------------------------

/** Loads a picked [Uri] or a saved [java.io.File], upright, no larger than [maxSide]. */
fun loadImage(context: Context, source: Any, maxSide: Int): ImageBitmap? = runCatching {
    val src = when (source) {
        is Uri -> android.graphics.ImageDecoder.createSource(context.contentResolver, source)
        is java.io.File -> android.graphics.ImageDecoder.createSource(source)
        else -> return null
    }
    android.graphics.ImageDecoder.decodeBitmap(src) { d, info, _ ->
        val s = minOf(1f, maxSide.toFloat() / maxOf(info.size.width, info.size.height))
        d.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
    }.asImageBitmap()
}.getOrNull()

@Composable
fun rememberImage(source: Any?, maxSide: Int = 1600): ImageBitmap? {
    val context = LocalContext.current
    val img by produceState<ImageBitmap?>(null, source) {
        value = source?.let { withContext(Dispatchers.IO) { loadImage(context, it, maxSide) } }
    }
    return img
}

/** The photo filling its box with the look's zoom and position, fading into the background toward the bottom. */
@Composable
fun PlacedPhoto(img: ImageBitmap, look: CallLook, modifier: Modifier = Modifier) {
    val c = Aura.colors
    Box(modifier.fillMaxSize().clipToBounds()) {
        Image(
            img, null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = look.zoom; scaleY = look.zoom
                translationX = look.x * size.width
                translationY = look.y * size.height
            },
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.14f to Color.Transparent,
                    0.38f to Color.Transparent,
                    0.58f to c.bg.copy(alpha = 0.82f),
                    0.70f to c.bg,
                    1f to c.bg,
                ),
            ),
        )
    }
}

// -------------------------------------------------------------------------------------------------
// Editor: pinch and drag the photo, pick the name font
// -------------------------------------------------------------------------------------------------

/**
 * Full-screen editor for how a contact looks when they call. Shows a phone-shaped preview of the
 * call screen: pinch to zoom the photo, drag to move it, pick a font for the name.
 */
@Composable
fun CallLookEditor(
    name: String,
    photo: Any?,
    initial: CallLook,
    /** Both get the look as edited so far, so a font picked before changing the photo isn't lost. */
    onChoosePhoto: (CallLook) -> Unit,
    onRemovePhoto: (CallLook) -> Unit,
    onCancel: () -> Unit,
    onDone: (CallLook) -> Unit,
) {
    val c = Aura.colors
    var look by remember(initial) { mutableStateOf(initial.clamped()) }
    val img = rememberImage(photo)
    val config = LocalConfiguration.current
    val aspect = config.screenWidthDp.toFloat() / config.screenHeightDp.coerceAtLeast(1)
    BackHandler(onBack = onCancel)

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .pointerInput(Unit) {} // swallow touches meant for the screen underneath
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(AuraIcons.Close, onClick = onCancel, description = "Cancel")
            Txt("Call screen look", style = Aura.type.title, modifier = Modifier.weight(1f).padding(start = 4.dp))
            AuraButton("Done", onClick = { onDone(look) }, modifier = Modifier.padding(end = 8.dp))
        }

        // Phone-shaped preview of the call screen.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            val frameH = maxHeight
            Box(
                Modifier
                    .height(frameH)
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(28.dp))
                    .background(c.surface)
                    .border(1.dp, c.textFaint.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
                    .pointerInput(img != null) {
                        if (img == null) return@pointerInput
                        detectTransformGestures { _, pan, zoom, _ ->
                            look = look.copy(
                                zoom = look.zoom * zoom,
                                x = look.x + pan.x / size.width,
                                y = look.y + pan.y / size.height,
                            ).clamped()
                        }
                    },
            ) {
                if (img != null) PlacedPhoto(img, look)
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.weight(if (img != null) 1f else 0.4f))
                    if (img == null) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(c.surfaceHigh))
                        Spacer(Modifier.height(8.dp))
                    }
                    NameText(name.ifBlank { "Name" }, look.font, Aura.type.title)
                    Txt("Ongoing call", style = Aura.type.caption, color = c.textMuted)
                    Spacer(Modifier.height(14.dp))
                    // Stand-ins for the buttons, so the fade can be judged.
                    repeat(2) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            repeat(3) { Box(Modifier.size(30.dp).clip(CircleShape).background(c.surfaceHigh)) }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    Box(Modifier.size(width = 52.dp, height = 28.dp).clip(CircleShape).background(c.danger))
                    Spacer(Modifier.height(16.dp))
                }
                if (img == null) {
                    Txt(
                        "No full-screen photo", style = Aura.type.caption, color = c.textFaint,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
                    )
                }
            }
        }
        if (img != null) {
            Txt(
                "Pinch to zoom, drag to move",
                style = Aura.type.caption, color = c.textMuted,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AuraButton(if (img == null) "Choose photo" else "Change photo", onClick = { onChoosePhoto(look) }, style = ButtonStyle.Tonal, icon = AuraIcons.Image, modifier = Modifier.weight(1f))
            if (img != null) {
                AuraButton("Reset", onClick = { look = look.copy(zoom = 1f, x = 0f, y = 0f) }, style = ButtonStyle.Ghost, icon = AuraIcons.Rotate)
                IconButton(AuraIcons.Trash, onClick = { onRemovePhoto(look) }, tint = c.danger, description = "Remove photo")
            }
        }
        Spacer(Modifier.height(14.dp))
        Txt("Name font", style = Aura.type.label, color = c.textMuted, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(NameFont.entries) { f ->
                val selected = look.font == f
                Column(
                    Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) c.accent.copy(alpha = 0.16f) else c.surface)
                        .border(if (selected) 2.dp else 0.dp, if (selected) c.accent else Color.Transparent, RoundedCornerShape(16.dp))
                        .pressable(pressedScale = 0.94f, haptic = true) { look = look.copy(font = f) }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    NameText(name.split(' ').firstOrNull()?.takeIf { it.isNotBlank() } ?: "Aa", f, Aura.type.subtitle, maxLines = 1, modifier = Modifier.height(30.dp))
                    Spacer(Modifier.height(4.dp))
                    Txt(f.label, style = Aura.type.caption, color = if (selected) c.accent else c.textMuted, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
