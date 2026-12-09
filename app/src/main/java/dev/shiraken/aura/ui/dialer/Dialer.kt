package dev.shiraken.aura.ui.dialer

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.Reveal
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.GlassBackdrop
import dev.shiraken.aura.core.design.glass
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.KeyFeedback
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.core.util.T9
import dev.shiraken.aura.data.CallEntry
import dev.shiraken.aura.data.Contact
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.telecom.TelecomHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val keys = listOf(
    '1' to "",
    '2' to "ABC",
    '3' to "DEF",
    '4' to "GHI",
    '5' to "JKL",
    '6' to "MNO",
    '7' to "PQRS",
    '8' to "TUV",
    '9' to "WXYZ",
    '*' to "",
    '0' to "+",
    '#' to "",
)

/** 4×3 dial pad. [onLongKey] returns true if it handled the long press. */
@Composable
fun Keypad(
    onKey: (Char) -> Unit,
    onLongKey: ((Char) -> Boolean)?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { (digit, letters) ->
                    Key(digit, letters, compact, onKey, onLongKey)
                }
            }
        }
    }
}

@Composable
private fun Key(digit: Char, letters: String, compact: Boolean, onKey: (Char) -> Unit, onLongKey: ((Char) -> Boolean)?) {
    val c = Aura.colors
    val motion = Aura.motion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, if (pressed) motion.quick() else motion.soft(), label = "key")
    // Solid, raised keys: an opaque fill a step lighter than the panel, a top sheen and a hairline
    // rim, so digits read clearly over any glass or wallpaper behind the pad.
    val fill by animateColorAsState(
        when {
            pressed -> c.accent
            c.isDark -> c.surfaceHigh
            else -> Color.White
        },
        motion.quick(), label = "keyBg",
    )
    val digitColor by animateColorAsState(if (pressed) c.onAccent else c.text, motion.quick(), label = "keyFg")
    val letterColor = if (pressed) c.onAccent.copy(alpha = 0.8f) else c.text.copy(alpha = 0.62f)
    val sheen = Color.White.copy(alpha = if (c.isDark) 0.09f else 0.0f)
    val rim = if (c.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val haptic = LocalHapticFeedback.current
    val size = if (compact) 58.dp else 60.dp
    val shape = RoundedCornerShape(percent = 50)
    Column(
        Modifier
            .size(width = size * 1.55f, height = size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(if (c.isDark) 0.dp else 3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f))
            .clip(shape)
            .drawBehind {
                drawRect(fill)
                drawRect(Brush.verticalGradient(listOf(sheen, Color.Transparent), endY = this.size.height * 0.6f))
                drawRoundRect(rim, cornerRadius = CornerRadius(this.size.height / 2), style = Stroke(1.dp.toPx()))
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = { onKey(digit) },
                onLongClick = if (onLongKey != null) ({
                    if (onLongKey(digit)) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }) else null,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val digitStyle = Aura.type.keypadDigit.copy(fontWeight = FontWeight.Medium, fontSize = if (compact) 28.sp else 30.sp, lineHeight = if (compact) 30.sp else 32.sp)
        if (digit == '1' && !compact) {
            Txt("1", style = digitStyle, color = digitColor)
            Icon(AuraIcons.Voicemail, tint = letterColor, size = 12.dp)
        } else {
            Txt(digit.toString(), style = if (digit == '*') digitStyle.copy(fontSize = 36.sp, lineHeight = 30.sp) else digitStyle, color = digitColor)
            if (letters.isNotEmpty()) Txt(letters, style = Aura.type.keypadLetters, color = letterColor)
        }
    }
}

@Immutable
data class Suggestion(
    val key: String,
    val name: String?,
    val number: String,
    val photoUri: String?,
    val contactId: Long?,
    val nameMatch: IntRange?,
    val numberMatch: IntRange?,
)

private fun search(digits: String, contacts: List<Contact>, calls: List<CallEntry>): List<Suggestion> {
    if (digits.isEmpty()) return emptyList()
    val clean = digits.filter { it.isDigit() }
    val out = ArrayList<Suggestion>()
    val seen = HashSet<String>()
    for (contact in contacts) {
        val nameRange = if (clean.isNotEmpty()) T9.matchName(contact.name, clean) else null
        val initials = nameRange == null && clean.length >= 2 && T9.matchInitials(contact.name, clean)
        for (phone in contact.phones) {
            val norm = PhoneFormat.normalize(phone.number)
            val idx = if (clean.isNotEmpty()) norm.indexOf(clean) else -1
            if (nameRange != null || initials || idx >= 0) {
                val k = norm.takeLast(9)
                if (!seen.add(k)) continue
                val numberRange = if (idx >= 0) mapRange(phone.number, idx, clean.length) else null
                out += Suggestion("c${contact.id}$norm", contact.name, phone.number, contact.photoUri, contact.id, nameRange, numberRange)
            }
        }
        if (out.size > 60) break
    }
    // Numbers from the call log that aren't saved contacts.
    for (call in calls) {
        val norm = PhoneFormat.normalize(call.number)
        val idx = norm.indexOf(clean)
        if (clean.isEmpty() || idx < 0) continue
        if (!seen.add(norm.takeLast(9))) continue
        out += Suggestion("n$norm", call.name, call.number, call.photoUri, null, null, mapRange(call.number, idx, clean.length))
        if (out.size > 80) break
    }
    // Name prefix matches first, then number matches.
    return out.sortedWith(compareBy({ if (it.nameMatch != null) 0 else 1 }, { it.nameMatch?.first ?: 99 }))
}

/** Maps a range in the digits-only string back onto the formatted number. */
private fun mapRange(formatted: String, start: Int, len: Int): IntRange? {
    var digitIndex = 0
    var from = -1
    for ((i, ch) in formatted.withIndex()) {
        if (ch.isDigit() || ch == '+') {
            if (digitIndex == start) from = i
            if (digitIndex == start + len - 1 && from >= 0) return from..i
            digitIndex++
        }
    }
    return null
}

/**
 * The dial pad panel: live T9 suggestions, number display, keypad and call button.
 */
@Composable
fun DialerPanel(
    number: String,
    onNumberChange: (String) -> Unit,
    contacts: List<Contact>,
    calls: List<CallEntry>,
    settings: Settings,
    onCall: (String) -> Unit,
    onOpenContact: (Long) -> Unit,
    onCreateContact: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = null,
) {
    val c = Aura.colors
    val context = LocalContext.current
    val feedback = remember { KeyFeedback(context) }
    DisposableEffect(Unit) { onDispose { feedback.release() } }

    val suggestions by produceState(emptyList<Suggestion>(), number, contacts, calls) {
        value = withContext(Dispatchers.Default) { search(number, contacts, calls) }
    }

    Column(modifier) {
        // Suggestions sit on an opaque surface so they never mix with the page underneath.
        val surfaceAlpha by animateFloatAsState(if (number.isNotEmpty()) 1f else 0f, Aura.motion.soft(), label = "sugBg")
        LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer { alpha = 0.999f }
                .drawBehind { drawRect(c.bg, alpha = surfaceAlpha) }
                .bounceScroll(),
            reverseLayout = true,
            flingBehavior = glideFling(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (number.isNotEmpty() && suggestions.none { PhoneFormat.same(it.number, number) }) {
                item(key = "create") {
                    SuggestionAction(AuraIcons.UserPlus, "Create new contact") { onCreateContact(number) }
                }
            }
            items(suggestions, key = { it.key }) { s ->
                SuggestionRow(s, onClick = { onCall(s.number) }, onAvatar = { s.contactId?.let(onOpenContact) }, modifier = Modifier.animateItem())
            }
        }

        // Pad surface
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                .glass(backdrop, RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp), blur = 48.dp, tintAlpha = if (c.isDark) 0.82f else 0.86f)
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(width = 40.dp, height = 4.dp).clip(CircleShape).background(c.stroke).pressable(onClick = onClose))
            Spacer(Modifier.height(8.dp))
            NumberDisplay(
                number = number,
                onBackspace = {
                    if (number.isNotEmpty()) {
                        onNumberChange(number.dropLast(1))
                        if (settings.haptics) feedback.tick()
                    }
                },
                onClear = { onNumberChange("") },
                onPaste = {
                    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    val dialable = PhoneFormat.dialable(text.orEmpty())
                    if (dialable.isNotEmpty()) onNumberChange(dialable)
                },
            )
            Spacer(Modifier.height(8.dp))
            Keypad(
                onKey = { key ->
                    feedback.play(key, settings.dialTones, settings.haptics)
                    onNumberChange(number + key)
                },
                onLongKey = { key ->
                    when (key) {
                        '0' -> { onNumberChange(number + '+'); true }
                        '1' -> if (number.isEmpty()) { TelecomHelper.voicemail(context); true } else false
                        in '2'..'9' -> {
                            if (number.isNotEmpty()) return@Keypad false
                            val target = settings.speedDial[key.digitToInt()]
                            if (target != null) onCall(target)
                            else Toast.makeText(context, "No speed dial for $key — set one in Settings", Toast.LENGTH_SHORT).show()
                            true
                        }
                        else -> false
                    }
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(AuraIcons.ChevronDown, onClick = onClose, size = 52.dp, tint = c.textMuted, description = "Hide keypad")
                CallButton(enabled = true) {
                    if (number.isNotEmpty()) onCall(number)
                    else calls.firstOrNull { it.number.isNotBlank() }?.let { onNumberChange(it.number) } // redial: fill last number
                }
                IconButton(
                    AuraIcons.UserPlus,
                    onClick = { if (number.isNotEmpty()) onCreateContact(number) },
                    size = 52.dp,
                    tint = if (number.isNotEmpty()) c.textMuted else c.textFaint,
                    enabled = number.isNotEmpty(),
                    description = "Add contact",
                )
            }
        }
    }
}

@Composable
private fun NumberDisplay(number: String, onBackspace: () -> Unit, onClear: () -> Unit, onPaste: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val formatted = remember(number) { if (number.length in 4..18 && number.all { it.isDigit() || it == '+' }) PhoneFormat.format(context, number) else number }
    val fontSize = when {
        formatted.length > 18 -> 24.sp
        formatted.length > 14 -> 28.sp
        else -> Aura.type.dialNumber.fontSize
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(48.dp))
        Box(
            Modifier
                .weight(1f)
                .pressable(pressedScale = 1f, overlay = false, onLongClick = onPaste, onClick = {}),
            contentAlignment = Alignment.Center,
        ) {
            if (number.isEmpty()) {
                Txt("Enter a number", style = Aura.type.subtitle, color = c.textFaint, align = TextAlign.Center)
            } else {
                BasicText(
                    formatted,
                    style = Aura.type.dialNumber.copy(color = c.text, fontSize = fontSize, textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
            Reveal(number.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                IconButton(AuraIcons.Backspace, onClick = onBackspace, onLongClick = onClear, tint = c.textMuted, description = "Delete")
            }
        }
    }
}

@Composable
fun CallButton(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Aura.colors
    Box(
        modifier
            .size(width = 96.dp, height = 58.dp)
            .clip(CircleShape)
            .background(c.success)
            .pressable(enabled = enabled, pressedScale = 0.96f, haptic = true, wobble = false, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(AuraIcons.PhoneFilled, tint = Color.White, size = 28.dp, description = "Call") }
}

@Composable
private fun SuggestionRow(s: Suggestion, onClick: () -> Unit, onAvatar: () -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val context = LocalContext.current
    val highlight = SpanStyle(color = c.accent, fontWeight = FontWeight.SemiBold)
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(s.name, s.photoUri, size = 40.dp, seed = s.name ?: s.number, modifier = Modifier.pressable(onClick = onAvatar))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            val name = s.name ?: PhoneFormat.format(context, s.number)
            BasicText(
                buildAnnotatedString {
                    val r = s.nameMatch
                    if (r != null && s.name != null && r.last < name.length) {
                        append(name.substring(0, r.first))
                        withStyle(highlight) { append(name.substring(r.first, r.last + 1)) }
                        append(name.substring(r.last + 1))
                    } else append(name)
                },
                style = Aura.type.subtitle.copy(color = c.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (s.name != null) {
                BasicText(
                    buildAnnotatedString {
                        val r = s.numberMatch
                        if (r != null && r.last < s.number.length) {
                            append(s.number.substring(0, r.first))
                            withStyle(highlight) { append(s.number.substring(r.first, r.last + 1)) }
                            append(s.number.substring(r.last + 1))
                        } else append(s.number)
                    },
                    style = Aura.type.caption.copy(color = c.textMuted),
                    maxLines = 1,
                )
            }
        }
        Icon(AuraIcons.Phone, tint = c.success, size = 20.dp)
    }
}

@Composable
private fun SuggestionAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(40.dp).clip(CircleShape).background(c.accentSoft),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, tint = c.accent, size = 20.dp) }
        Spacer(Modifier.width(14.dp))
        Txt(label, style = Aura.type.subtitle, color = c.accent)
    }
}
