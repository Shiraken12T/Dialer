package dev.shiraken.aura.core.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// ---------------------------------------------------------------------------------------------
// Interaction
// ---------------------------------------------------------------------------------------------

/**
 * Aura's press feedback: a springy scale-down plus a soft tint overlay. Replaces ripples.
 */
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.93f,
    overlay: Boolean = true,
    haptic: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** Loose jelly rebound; off for controls that are tapped rapidly (the dial pad). */
    wobble: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = Aura.motion
    // Jelly press: squeeze in (slightly wider than tall), and on release always finish the squeeze
    // first, even for a quick tap, then wobble back with a loose spring so every tap visibly bounces.
    val sx = remember { androidx.compose.animation.core.Animatable(1f) }
    val sy = remember { androidx.compose.animation.core.Animatable(1f) }
    val target = if (enabled) pressedScale else 1f
    // Taps inside scrolling lists report press and release together, so a click also bumps.
    val bump = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(bump.intValue) {
        if (bump.intValue == 0 || !motion.enabled || sy.value < 0.999f) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            launch { sx.animateTo(target + (1f - target) * 0.25f, motion.quick()) }
            launch { sy.animateTo(target, motion.quick()) }
        }
        kotlinx.coroutines.coroutineScope {
            launch { sx.animateTo(1f, if (wobble) motion.jelly() else motion.soft()) }
            launch { kotlinx.coroutines.delay(24); sy.animateTo(1f, if (wobble) motion.jelly() else motion.soft()) }
        }
    }
    LaunchedEffect(pressed, enabled) {
        if (!motion.enabled) { sx.snapTo(1f); sy.snapTo(1f); return@LaunchedEffect }
        // Rows entering a scrolling list are already at rest: nothing to animate.
        if (!pressed && sx.value == 1f && sy.value == 1f) return@LaunchedEffect
        if (pressed && enabled) {
            kotlinx.coroutines.coroutineScope {
                launch { sx.animateTo(target + (1f - target) * 0.25f, motion.quick()) }
                launch { sy.animateTo(target, motion.quick()) }
            }
        } else {
            if (sy.value > target + (1f - target) * 0.5f && sy.value < 0.999f) {
                kotlinx.coroutines.coroutineScope {
                    launch { sx.animateTo(target + (1f - target) * 0.25f, motion.quick()) }
                    launch { sy.animateTo(target, motion.quick()) }
                }
            }
            kotlinx.coroutines.coroutineScope {
                launch { sx.animateTo(1f, if (wobble) motion.jelly() else motion.soft()) }
                launch { kotlinx.coroutines.delay(24); sy.animateTo(1f, if (wobble) motion.jelly() else motion.soft()) }
            }
        }
    }
    val overlayAlpha by animateFloatAsState(if (pressed && enabled && overlay) 1f else 0f, motion.quick(), label = "overlay")
    val tint = Aura.colors.text.copy(alpha = 0.06f)
    val hapticFeedback = LocalHapticFeedback.current
    return this
        .graphicsLayer { scaleX = sx.value; scaleY = sy.value }
        .drawWithContent {
            drawContent()
            if (overlayAlpha > 0f) drawRect(tint, alpha = overlayAlpha)
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onLongClick = onLongClick?.let { lc ->
                {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    lc()
                }
            },
            onClick = {
                if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                bump.intValue++
                onClick()
            },
        )
}

// ---------------------------------------------------------------------------------------------
// Primitives
// ---------------------------------------------------------------------------------------------

@Composable
fun Txt(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Aura.type.body,
    color: Color = Aura.colors.text,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = if (align != null) style.copy(color = color, textAlign = align) else style.copy(color = color),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Icon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Aura.colors.text, size: Dp = 22.dp, description: String? = null) {
    Image(
        imageVector = icon,
        contentDescription = description,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    color: Color = Aura.colors.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(shape)
            .background(color)
            .border(1.dp, Aura.colors.stroke, shape),
        content = content,
    )
}

@Composable
fun Divider(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(
        modifier
            .padding(start = inset)
            .fillMaxWidth()
            .height(1.dp)
            .background(Aura.colors.stroke),
    )
}

// ---------------------------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------------------------

enum class ButtonStyle { Primary, Tonal, Ghost, Danger, Success }

@Composable
fun AuraButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = Aura.colors
    val (bg, fg) = when (style) {
        ButtonStyle.Primary -> c.accent to c.onAccent
        ButtonStyle.Tonal -> c.accentSoft to c.accent
        ButtonStyle.Ghost -> Color.Transparent to c.text
        ButtonStyle.Danger -> c.dangerSoft to c.danger
        ButtonStyle.Success -> c.success to Color.White
    }
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(bg)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .pressable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, tint = fg, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Txt(text, style = Aura.type.label.copy(fontSize = Aura.type.subtitle.fontSize), color = fg, maxLines = 1)
    }
}

@Composable
fun IconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Aura.colors.text,
    background: Color = Color.Transparent,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
    description: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .pressable(enabled = enabled, pressedScale = 0.88f, onLongClick = onLongClick, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, tint = if (enabled) tint else tint.copy(alpha = 0.35f), size = iconSize, description = description)
    }
}

/** A labelled circular action, as used on contact detail and the in-call screen. */
@Composable
fun ActionBubble(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 60.dp,
    activeColor: Color = Aura.colors.accent,
    backdrop: GlassBackdrop? = null,
) {
    val c = Aura.colors
    val motion = Aura.motion
    val bg by animateColorAsState(if (active) activeColor else c.surfaceHigh, motion.soft(), label = "bubbleBg")
    val fg by animateColorAsState(if (active) c.onAccent else c.text, motion.soft(), label = "bubbleFg")
    Column(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .glass(backdrop, CircleShape, tint = bg, tintAlpha = if (active) 0.92f else null)
                .pressable(enabled = enabled, pressedScale = 0.88f, haptic = true, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, tint = fg, size = 24.dp) }
        Spacer(Modifier.height(8.dp))
        Txt(label, style = Aura.type.caption, color = c.textMuted, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Inputs
// ---------------------------------------------------------------------------------------------

@Composable
fun AuraSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val motion = Aura.motion
    val track by animateColorAsState(if (checked) c.accent else c.surfaceSunken, motion.soft(), label = "track")
    val thumb = animateLiquidSpan(if (checked) 20.dp else 0.dp, 22.dp, "thumb")
    val thumbScale by animateFloatAsState(if (checked) 1f else 0.82f, motion.bouncy(), label = "thumbScale")
    Box(
        modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .background(track)
            .border(1.dp, c.stroke, CircleShape)
            .pressable(pressedScale = 0.92f, overlay = false, haptic = true) { onCheckedChange(!checked) }
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .liquidIndicator(thumb)
                .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                .clip(CircleShape)
                .background(if (checked) c.onAccent else c.textFaint),
        )
    }
}

/** Pill-shaped segmented control with a sliding, springy selection indicator. */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Aura.colors
    val motion = Aura.motion
    val index = options.indexOf(selected).coerceAtLeast(0)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .background(c.surfaceSunken)
            .padding(4.dp),
    ) {
        val segment = maxWidth / options.size
        val span = animateLiquidSpan(segment * index, segment, "seg")
        Box(
            Modifier
                .fillMaxSize()
                .liquidIndicator(span)
                .glass(null, CircleShape, tintAlpha = if (c.isDark) 0.9f else 1f),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEach { opt ->
                val isSel = opt == selected
                val color by animateColorAsState(if (isSel) c.text else c.textMuted, motion.soft(), label = "segText")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(CircleShape)
                        .pressable(pressedScale = 0.95f, overlay = false, haptic = true) { onSelect(opt) },
                    contentAlignment = Alignment.Center,
                ) { Txt(label(opt), style = Aura.type.label, color = color, maxLines = 1) }
            }
        }
    }
}

@Composable
fun AuraTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
    indent: Boolean = false,
) {
    val c = Aura.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = Aura.type.body.copy(color = c.text),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.surfaceSunken)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leading != null) {
                    Icon(leading, tint = c.textMuted, size = 20.dp)
                    Spacer(Modifier.width(12.dp))
                } else if (indent) {
                    Spacer(Modifier.width(32.dp))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Txt(placeholder, color = c.textFaint, maxLines = 1)
                    inner()
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    trailing()
                }
            }
        },
    )
}

@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    AuraTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        leading = AuraIcons.Search,
        modifier = modifier,
        trailing = {
            AnimatedVisibility(value.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                IconButton(AuraIcons.Close, onClick = { onValueChange("") }, size = 24.dp, iconSize = 16.dp, tint = Aura.colors.textMuted)
            }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Layout pieces
// ---------------------------------------------------------------------------------------------

@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(AuraIcons.Back, onClick = onBack, description = "Back")
            Spacer(Modifier.width(4.dp))
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Txt(title, style = Aura.type.title, modifier = Modifier.weight(1f), maxLines = 1)
        actions()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Txt(
        text.uppercase(),
        style = Aura.type.overline,
        color = Aura.colors.textMuted,
        modifier = modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = Aura.colors.accent,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Aura.colors
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.985f, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = if (Aura.colors.isDark) 0.22f else 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, tint = iconTint, size = 20.dp) }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Txt(title, style = Aura.type.subtitle, maxLines = 1)
            if (subtitle != null) Txt(subtitle, style = Aura.type.caption, color = c.textMuted, maxLines = 2)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val motion = Aura.motion
    val bg by animateColorAsState(if (selected) c.accent else c.surfaceHigh, motion.soft(), label = "chipBg")
    val fg by animateColorAsState(if (selected) c.onAccent else c.textMuted, motion.soft(), label = "chipFg")
    Box(
        modifier
            .clip(CircleShape)
            .background(bg)
            .pressable(pressedScale = 0.92f, overlay = false, haptic = true, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) { Txt(text, style = Aura.type.label, color = fg, maxLines = 1) }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Aura.colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, tint = Aura.colors.accent, size = 30.dp) }
        Spacer(Modifier.height(16.dp))
        Txt(title, style = Aura.type.subtitle, align = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Txt(body, style = Aura.type.body, color = Aura.colors.textMuted, align = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Dialog & sheet
// ---------------------------------------------------------------------------------------------

@Composable
fun AuraDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    dismissText: String = "Cancel",
    danger: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Dialog(onDismissRequest = onDismiss) {
        val state = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            state,
            enter = scaleIn(Aura.motion.bouncy(), initialScale = 0.9f) + fadeIn(Aura.motion.quick()),
        ) {
            Card(Modifier.widthIn(max = 420.dp), shape = RoundedCornerShape(28.dp)) {
                Column(Modifier.padding(24.dp)) {
                    Txt(title, style = Aura.type.title)
                    Spacer(Modifier.height(12.dp))
                    content()
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        AuraButton(dismissText, onClick = onDismiss, style = ButtonStyle.Ghost)
                        if (confirmText != null && onConfirm != null) {
                            Spacer(Modifier.width(8.dp))
                            AuraButton(confirmText, onClick = onConfirm, style = if (danger) ButtonStyle.Danger else ButtonStyle.Primary)
                        }
                    }
                }
            }
        }
    }
}

/** Registry of in-window overlays (sheets). Rendered above the app by [OverlayRoot]. */
@Stable
class OverlayHost {
    internal val entries = mutableStateListOf<OverlayEntry>()
}

@Stable
internal class OverlayEntry {
    var content by mutableStateOf<@Composable () -> Unit>({})
}

val LocalOverlayHost = staticCompositionLocalOf<OverlayHost?> { null }
private val LocalRootBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/**
 * Hosts sheets inside the activity window (not a separate Dialog window), so system-bar insets,
 * predictive back and the app's glass backdrop all work. Wrap each activity's content in it.
 */
@Composable
fun OverlayRoot(content: @Composable () -> Unit) {
    val host = remember { OverlayHost() }
    val backdrop = rememberGlassBackdrop()
    CompositionLocalProvider(LocalOverlayHost provides host, LocalRootBackdrop provides backdrop) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassSource(backdrop)) { content() }
            host.entries.forEach { entry -> key(entry) { entry.content() } }
        }
    }
}

/**
 * Renders [content] full-window above the app (inside the nearest [OverlayRoot]) for as long as
 * this composable is in the composition. Building block for sheets, croppers and pickers.
 */
@Composable
fun Overlay(content: @Composable () -> Unit) {
    val host = LocalOverlayHost.current ?: error("Overlay needs an OverlayRoot")
    val entry = remember { OverlayEntry() }
    val current by rememberUpdatedState(content)
    SideEffect { entry.content = { current() } }
    DisposableEffect(host) {
        host.entries.add(entry)
        onDispose { host.entries.remove(entry) }
    }
}

/** The glass backdrop recorded by the nearest [OverlayRoot] (the whole app content). */
@Composable
fun rootBackdrop(): GlassBackdrop? = LocalRootBackdrop.current

/** Bottom sheet: glass surface, spring slide-up, scrim, back to dismiss. */
@Composable
fun AuraSheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) {
    val host = LocalOverlayHost.current ?: error("AuraSheet needs an OverlayRoot")
    val entry = remember { OverlayEntry() }
    val currentDismiss by rememberUpdatedState(onDismiss)
    val sheet: @Composable () -> Unit = { SheetSurface({ currentDismiss() }, title, content) }
    SideEffect { entry.content = sheet }
    DisposableEffect(host) {
        host.entries.add(entry)
        onDispose { host.entries.remove(entry) }
    }
}

@Composable
private fun SheetSurface(onDismiss: () -> Unit, title: String?, content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) {
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    var closing by remember { mutableStateOf(false) }
    val dismiss = { state.targetState = false; closing = true }
    LaunchedEffect(state.currentState, state.isIdle, closing) {
        if (closing && state.isIdle && !state.currentState) onDismiss()
    }
    BackHandler(enabled = !closing) { dismiss() }
    val motion = Aura.motion
    val c = Aura.colors
    val backdrop = LocalRootBackdrop.current
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Reveal(state.targetState, enter = fadeIn(motion.quick()), exit = fadeOut(motion.quick())) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(c.scrim)
                    .pressable(pressedScale = 1f, overlay = false) { dismiss() },
            )
        }
        AnimatedVisibility(
            state,
            enter = slideInVertically(motion.soft<IntOffset>()) { it } + fadeIn(motion.quick()),
            exit = slideOutVertically(motion.quick<IntOffset>()) { it } + fadeOut(motion.quick()),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .glass(backdrop, shape, tintAlpha = if (c.isDark) 0.82f else 0.86f, blur = 40.dp)
                    .pressable(pressedScale = 1f, overlay = false) {} // swallow taps so they don't hit the scrim
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 40.dp, height = 4.dp).clip(CircleShape).background(c.textFaint.copy(alpha = 0.5f)))
                }
                if (title != null) {
                    Txt(title, style = Aura.type.title, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp))
                }
                content(dismiss)
            }
        }
    }
}
