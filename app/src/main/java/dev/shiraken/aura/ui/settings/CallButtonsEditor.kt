package dev.shiraken.aura.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.Segmented
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.data.CallButton
import dev.shiraken.aura.data.CallButtonLayout
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.ui.AppViewModel
import kotlin.math.roundToInt

/** Icon for each call-screen button (the call screen swaps some for their "on" look). */
fun CallButton.icon(): ImageVector = when (this) {
    CallButton.MUTE -> AuraIcons.Mic
    CallButton.KEYPAD -> AuraIcons.Keypad
    CallButton.SPEAKER -> AuraIcons.Speaker
    CallButton.HOLD -> AuraIcons.Pause
    CallButton.ADD_CALL -> AuraIcons.UserPlus
    CallButton.RECORD -> AuraIcons.Record
    CallButton.BLOCK -> AuraIcons.Block
    CallButton.WHATSAPP -> AuraIcons.ChatCall
    CallButton.VIDEO -> AuraIcons.Video
}

/** One line on what each button does, shown when picking one for an empty spot. */
private fun CallButton.about(): String = when (this) {
    CallButton.MUTE -> "Turn your microphone off and on"
    CallButton.KEYPAD -> "Type numbers for phone menus"
    CallButton.SPEAKER -> "Speaker, plus Bluetooth and headsets when connected"
    CallButton.HOLD -> "Put the call on hold and resume it"
    CallButton.ADD_CALL -> "Call someone else and merge"
    CallButton.RECORD -> "Record the call"
    CallButton.BLOCK -> "Block or report spam, then hang up"
    CallButton.WHATSAPP -> "Hang up and call them on WhatsApp"
    CallButton.VIDEO -> "Turn on carrier video (if both phones support it)"
}

/**
 * Arrange the in-call buttons. Tap an empty spot to choose a button for it, tap × to take one off
 * (it can be added back later), hold and drag a button to move it (dropping on another swaps them).
 */
@Composable
fun CallButtonsEditorScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit) {
    val c = Aura.colors
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val layout = settings.callButtons
    fun save(l: CallButtonLayout) = vm.updateSettings { it.copy(callButtons = l) }

    val slotRects = remember { mutableStateMapOf<Int, Rect>() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf<CallButton?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var choosingFor by remember { mutableStateOf<Int?>(null) }

    // Read fresh at drop time too: a value computed during composition would be stale inside the gesture.
    fun slotAt(p: Offset): Int? = slotRects.entries.firstOrNull { it.value.contains(p) }?.key
    val hoverSlot = if (dragging != null) slotAt(dragPos) else null

    Box(Modifier.fillMaxSize().background(c.bg).onGloballyPositioned { origin = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            TopBar("Call screen buttons", onBack = onBack)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState(), enabled = dragging == null)) {
                Txt(
                    "Tap an empty spot to add a button. Tap × to remove one. Drag a button to move it; drop it on another to swap.",
                    style = Aura.type.caption, color = c.textMuted,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(12.dp))

                // The grid, framed like the bottom of the call screen.
                Column(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(c.surface)
                        .padding(vertical = 18.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    for (r in 0 until layout.rows) {
                        Row(Modifier.fillMaxWidth()) {
                            for (col in 0 until layout.cols) {
                                val slot = r * layout.cols + col
                                val b = layout.at(r, col)
                                var buttonTopLeft by remember { mutableStateOf(Offset.Zero) }
                                val hovered = hoverSlot == slot
                                val outline by animateColorAsState(
                                    if (hovered || choosingFor == slot) c.accent else c.textFaint.copy(alpha = 0.5f),
                                    label = "slot",
                                )
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(100.dp)
                                        .padding(4.dp)
                                        .onGloballyPositioned { slotRects[slot] = it.boundsInRoot() }
                                        .drawBehind {
                                            if (b == null || hovered) drawRoundRect(
                                                outline, cornerRadius = CornerRadius(18.dp.toPx()),
                                                style = Stroke(width = (if (hovered) 2.dp else 1.dp).toPx(), pathEffect = if (hovered) null else PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                                            )
                                            if (hovered) drawRoundRect(c.accent.copy(alpha = 0.12f), cornerRadius = CornerRadius(18.dp.toPx()))
                                        }
                                        .then(
                                            if (b == null) Modifier.pressable(pressedScale = 0.94f, overlay = false) {
                                                if (layout.hidden.isNotEmpty()) choosingFor = slot
                                            } else Modifier,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (b == null) {
                                        if (layout.hidden.isNotEmpty()) Icon(AuraIcons.Plus, tint = c.textFaint, size = 20.dp)
                                    } else {
                                        Box(
                                            Modifier
                                                .onGloballyPositioned { buttonTopLeft = it.positionInRoot() }
                                                .graphicsLayer { alpha = if (dragging == b) 0.25f else 1f }
                                                .pointerInput(b, layout) {
                                                    // Drag straight away (it wins over the page scroll once the finger moves).
                                                    detectDragGestures(
                                                        onDragStart = { at ->
                                                            dragging = b
                                                            dragPos = buttonTopLeft + at
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        },
                                                        onDragEnd = {
                                                            slotAt(dragPos)?.let { target ->
                                                                save(layout.place(b, target))
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                            dragging = null
                                                        },
                                                        onDragCancel = { dragging = null },
                                                    ) { change, amount ->
                                                        change.consume()
                                                        dragPos += amount
                                                    }
                                                },
                                        ) {
                                            ButtonPreview(b)
                                            // Remove: the button goes back to the list offered for empty spots.
                                            Box(
                                                Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = (-2).dp, y = (-4).dp)
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(c.danger)
                                                    .pressable(pressedScale = 0.8f, haptic = true) { save(layout.hide(b)) },
                                                contentAlignment = Alignment.Center,
                                            ) { Icon(AuraIcons.Close, tint = Color.White, size = 13.dp) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    // The end-call button always sits below the grid.
                    Box(
                        Modifier.size(width = 96.dp, height = 52.dp).clip(CircleShape).background(c.danger.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(AuraIcons.PhoneHangup, tint = Color.White, size = 24.dp) }
                }

                val hidden = layout.hidden
                if (hidden.isNotEmpty()) {
                    Txt(
                        "Not on the call screen: " + hidden.joinToString(", ") { it.label },
                        style = Aura.type.caption, color = c.textFaint,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Txt("Buttons per row", style = Aura.type.label, color = c.textMuted, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                    Segmented(listOf(3, 4), layout.cols, label = { "$it" }, onSelect = { n -> save(layout.withCols(n)) })
                    Spacer(Modifier.height(12.dp))
                    AuraButton("Reset to default", style = ButtonStyle.Ghost, icon = AuraIcons.Rotate, modifier = Modifier.fillMaxWidth(), onClick = {
                        save(CallButtonLayout.DEFAULT)
                    })
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        // The button following the finger.
        dragging?.let { b ->
            val half = with(density) { 38.dp.toPx() }
            Box(
                Modifier
                    .offset { IntOffset((dragPos.x - origin.x - half).roundToInt(), (dragPos.y - origin.y - half).roundToInt()) }
                    .graphicsLayer { scaleX = 1.12f; scaleY = 1.12f },
            ) { ButtonPreview(b, highlighted = true) }
        }
    }

    choosingFor?.let { slot ->
        AuraSheet(onDismiss = { choosingFor = null }, title = "Add a button") { dismiss ->
            layout.hidden.forEach { b ->
                SettingRow(b.label, subtitle = b.about(), icon = b.icon(), onClick = {
                    save(layout.place(b, slot))
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    dismiss()
                })
            }
        }
    }
}

@Composable
private fun ButtonPreview(b: CallButton, highlighted: Boolean = false) {
    val c = Aura.colors
    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(58.dp).clip(CircleShape).background(if (highlighted) c.accent else c.surfaceHigh),
            contentAlignment = Alignment.Center,
        ) { Icon(b.icon(), tint = if (highlighted) c.onAccent else c.text, size = 22.dp) }
        Spacer(Modifier.height(4.dp))
        Txt(b.label, style = Aura.type.caption, color = c.textMuted, maxLines = 1)
    }
}
