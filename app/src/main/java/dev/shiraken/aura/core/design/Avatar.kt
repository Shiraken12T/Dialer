package dev.shiraken.aura.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shiraken.aura.core.util.PhotoLoader

private val palettes = listOf(
    Color(0xFF7C6CFF) to Color(0xFFB59CFF),
    Color(0xFF0EA5E9) to Color(0xFF67E8F9),
    Color(0xFF10B981) to Color(0xFF6EE7B7),
    Color(0xFFF97316) to Color(0xFFFDBA74),
    Color(0xFFEC4899) to Color(0xFFF9A8D4),
    Color(0xFFEAB308) to Color(0xFFFDE047),
    Color(0xFF6366F1) to Color(0xFFA5B4FC),
    Color(0xFFEF4444) to Color(0xFFFCA5A5),
)

fun initialsOf(name: String?): String {
    if (name.isNullOrBlank()) return ""
    val parts = name.trim().split(Regex("\\s+")).filter { it.firstOrNull()?.isLetter() == true }
    return when {
        parts.isEmpty() -> ""
        parts.size == 1 -> parts[0].take(1).uppercase()
        else -> (parts.first().take(1) + parts.last().take(1)).uppercase()
    }
}

@Composable
fun Avatar(
    name: String?,
    photoUri: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    seed: String? = name,
) {
    val context = LocalContext.current
    val sizePx = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val bitmap: ImageBitmap? by produceState<ImageBitmap?>(PhotoLoader.cached(photoUri, sizePx), photoUri, sizePx) {
        if (photoUri != null && value == null) value = PhotoLoader.load(context, photoUri, sizePx)
    }
    val (a, b) = remember(seed) { palettes[((seed ?: "").hashCode() and 0x7fffffff) % palettes.size] }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(a, b))),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            val initials = remember(name) { initialsOf(name) }
            if (initials.isNotEmpty()) {
                Txt(
                    initials,
                    style = Aura.type.subtitle.copy(fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                )
            } else {
                Icon(AuraIcons.User, tint = Color.White, size = size * 0.46f)
            }
        }
    }
}
