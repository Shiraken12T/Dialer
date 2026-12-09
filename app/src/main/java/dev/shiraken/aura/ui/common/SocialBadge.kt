package dev.shiraken.aura.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.data.SocialActions
import dev.shiraken.aura.data.SocialNetwork

/**
 * A rounded app badge: the real app icon when the app is installed, otherwise a brand-coloured
 * tile with a short glyph, so the row still reads at a glance.
 */
@Composable
fun AppBadge(packageName: String?, fallbackGlyph: String, fallbackColor: Color, size: Dp = 36.dp, darkGlyph: Boolean = false) {
    val context = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val icon = remember(packageName, px) {
        SocialActions.appIcon(context, packageName)?.let { runCatching { it.toBitmap(px, px).asImageBitmap() }.getOrNull() }
    }
    val shape = RoundedCornerShape(size * 0.3f)
    if (icon != null) {
        Image(icon, null, Modifier.size(size).clip(shape))
    } else {
        Box(Modifier.size(size).clip(shape).background(fallbackColor), contentAlignment = Alignment.Center) {
            Txt(
                fallbackGlyph,
                style = Aura.type.label.copy(fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp),
                color = if (darkGlyph) Color.Black else Color.White,
            )
        }
    }
}

@Composable
fun SocialBadge(network: SocialNetwork, size: Dp = 36.dp) =
    AppBadge(network.packageName, network.badge, Color(network.color), size, network.darkGlyph)
