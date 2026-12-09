package dev.shiraken.aura.ui.recents

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.Chip
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.Format
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.CallGroup
import dev.shiraken.aura.data.CallType
import dev.shiraken.aura.data.Contact
import dev.shiraken.aura.ui.Actions
import dev.shiraken.aura.ui.AppViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Filter(val label: String) { ALL("All"), MISSED("Missed"), INCOMING("Incoming"), OUTGOING("Outgoing") }

@Composable
fun CallTypeIcon(type: CallType, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val (icon, tint) = when (type) {
        CallType.INCOMING -> AuraIcons.ArrowIn to c.success
        CallType.OUTGOING -> AuraIcons.ArrowOut to c.accent
        CallType.MISSED -> AuraIcons.ArrowIn to c.danger
        CallType.REJECTED -> AuraIcons.Close to c.danger
        CallType.BLOCKED -> AuraIcons.Block to c.textMuted
        CallType.VOICEMAIL -> AuraIcons.Voicemail to c.accent
    }
    Icon(icon, tint = tint, size = 14.dp, modifier = modifier)
}

fun CallType.label(): String = when (this) {
    CallType.INCOMING -> "Incoming"
    CallType.OUTGOING -> "Outgoing"
    CallType.MISSED -> "Missed"
    CallType.REJECTED -> "Declined"
    CallType.BLOCKED -> "Blocked"
    CallType.VOICEMAIL -> "Voicemail"
}

@Composable
fun RecentsPage(
    vm: AppViewModel,
    contentPadding: PaddingValues,
    onOpenContact: (Long) -> Unit,
    onOpenNumber: (String) -> Unit,
    onCall: (String) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    /** Keys of selected call groups; empty when not selecting. */
    selection: Set<String> = emptySet(),
    onToggleSelect: (String) -> Unit = {},
    /** The groups currently listed (after the filter), for "Select all" and the bar's actions. */
    onVisible: (List<CallGroup>) -> Unit = {},
    /** Set by the selection bar's "More": open the menu for this group. */
    menuRequest: String? = null,
    onMenuRequestHandled: () -> Unit = {},
) {
    val groups by vm.groupedCalls.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var menuFor by remember { mutableStateOf<CallGroup?>(null) }
    var remindFor by remember { mutableStateOf<CallGroup?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val motion = Aura.motion

    // Map numbers to saved contacts so rows can open the contact card.
    val byNumber = remember(contacts) {
        val m = HashMap<String, Contact>()
        contacts.forEach { ct -> ct.phones.forEach { p -> m[PhoneFormat.normalize(p.number).takeLast(9)] = ct } }
        m
    }
    fun contactFor(number: String): Contact? = byNumber[PhoneFormat.normalize(number).takeLast(9)]

    // Spam / fraud tag for numbers not in contacts (the most serious one).
    val spam by dev.shiraken.aura.data.SpamList.numbers.collectAsStateWithLifecycle()
    val homeIso = remember { PhoneFormat.iso(context) }
    fun tagFor(g: CallGroup, isContact: Boolean): dev.shiraken.aura.data.CallWarning? =
        dev.shiraken.aura.data.SpamCheck.check(g.number, homeIso, isContact, reportedSpam = dev.shiraken.aura.data.SpamList.keyOf(g.number) in spam)
            .filter { it.level != dev.shiraken.aura.data.WarnLevel.INFO }
            .maxByOrNull { it.level }

    var expanded by remember { mutableStateOf(setOf<String>()) }
    // Filters apply to the calls inside each group, so a person's missed calls still show under "Missed".
    val filtered = remember(groups, filter) {
        val keep: (CallType) -> Boolean = when (filter) {
            Filter.ALL -> { _ -> true }
            Filter.MISSED -> { t -> t == CallType.MISSED || t == CallType.REJECTED }
            Filter.INCOMING -> { t -> t == CallType.INCOMING }
            Filter.OUTGOING -> { t -> t == CallType.OUTGOING }
        }
        if (filter == Filter.ALL) groups
        else groups.mapNotNull { g ->
            val calls = g.calls.filter { keep(it.type) }
            if (calls.isEmpty()) null else g.copy(latest = calls.first(), calls = calls)
        }
    }
    androidx.compose.runtime.LaunchedEffect(filtered) { onVisible(filtered) }
    androidx.compose.runtime.LaunchedEffect(menuRequest) {
        val key = menuRequest ?: return@LaunchedEffect
        menuFor = filtered.firstOrNull { it.key == key }
        onMenuRequestHandled()
    }
    val sections = remember(filtered) { filtered.groupBy { Format.dayKey(it.latest.date) }.entries.toList() }

    LazyColumn(Modifier.fillMaxSize().bounceScroll(), state = listState, contentPadding = contentPadding, flingBehavior = glideFling()) {
        item(key = "filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Filter.entries.toList()) { f -> Chip(f.label, filter == f, { filter = f }) }
                item {
                    if (groups.isNotEmpty()) Chip("Clear", false, { confirmClear = true })
                }
            }
        }
        if (filtered.isEmpty()) {
            item(key = "empty") {
                EmptyState(AuraIcons.Clock, if (filter == Filter.ALL) "No recent calls" else "Nothing here", "Calls you make and receive will show up here.")
            }
        } else {
            sections.forEach { (day, list) ->
                // Plain (not sticky) day labels: the frosted header is what stays pinned.
                item(key = "h$day") {
                    Txt(
                        Format.dayHeader(list.first().latest.date).uppercase(),
                        style = Aura.type.overline,
                        color = Aura.colors.textMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, top = 14.dp, bottom = 6.dp),
                    )
                }
                items(list, key = { it.key }, contentType = { "call" }) { g ->
                    val contact = contactFor(g.number)
                    val selecting = selection.isNotEmpty()
                    SwipeRow(
                        enabled = !selecting,
                        onSwipeRight = { if (g.number.isNotBlank()) onCall(g.number) },
                        onSwipeLeft = { vm.deleteCalls(g.calls.map { it.id }) },
                        modifier = if (motion.enabled) Modifier.animateItem() else Modifier,
                    ) {
                        CallRow(
                            g,
                            displayName = contact?.name ?: g.name,
                            photo = contact?.photoUri ?: g.photoUri,
                            onClick = {
                                when {
                                    selecting -> onToggleSelect(g.key)
                                    contact != null -> onOpenContact(contact.id)
                                    g.number.isNotBlank() -> onOpenNumber(g.number)
                                }
                            },
                            // Long-press starts selecting; the old menu is under "More" in the bar.
                            onLongClick = { onToggleSelect(g.key) },
                            selected = g.key in selection,
                            tag = remember(g.number, contact != null, spam) { tagFor(g, contact != null) },
                            onCall = { onCall(g.number) },
                            expanded = g.key in expanded,
                            onToggle = { expanded = if (g.key in expanded) expanded - g.key else expanded + g.key },
                        )
                    }
                }
            }
        }
    }

    menuFor?.let { g ->
        val contact = contactFor(g.number)
        AuraSheet(onDismiss = { menuFor = null }, title = contact?.name ?: g.name ?: PhoneFormat.format(context, g.number)) { dismiss ->
            if (g.number.isNotBlank()) {
                SettingRow("Call", icon = AuraIcons.Phone, iconTint = Aura.colors.success, onClick = { onCall(g.number); dismiss() })
                SettingRow("Send message", icon = AuraIcons.Message, onClick = { Actions.sms(context, g.number); dismiss() })
                SettingRow("Copy number", icon = AuraIcons.Clipboard, onClick = { Actions.copy(context, "Number", g.number); dismiss() })
                SettingRow("Remind me to call", icon = AuraIcons.Bell, onClick = { remindFor = g; dismiss() })
                if (contact == null) SettingRow("Add to contacts", icon = AuraIcons.UserPlus, onClick = { Actions.addToExisting(context, g.number); dismiss() })
                if (contact == null) {
                    SettingRow("Look up number", subtitle = "Search the web for who it is", icon = AuraIcons.Search, onClick = {
                        dev.shiraken.aura.telecom.lookUpNumber(context, g.number); dismiss()
                    })
                    val isSpam = dev.shiraken.aura.data.SpamList.isSpam(g.number)
                    SettingRow(
                        if (isSpam) "Not spam" else "Report spam",
                        subtitle = if (isSpam) "Remove the spam warning" else "Warn next time (or silence / decline it, in Settings)",
                        icon = AuraIcons.Shield, iconTint = if (isSpam) Aura.colors.success else Aura.colors.warning,
                        onClick = { dev.shiraken.aura.data.SpamList.report(g.number, !isSpam); dismiss() },
                    )
                }
                SettingRow("Block number", icon = AuraIcons.Block, iconTint = Aura.colors.danger, onClick = { vm.block(g.number); dismiss() })
            }
            SettingRow("Delete from history", icon = AuraIcons.Trash, iconTint = Aura.colors.danger, onClick = { vm.deleteCalls(g.calls.map { it.id }); dismiss() })
        }
    }

    remindFor?.let { g ->
        dev.shiraken.aura.ui.common.ReminderSheet(g.number, contactFor(g.number)?.name ?: g.name) { remindFor = null }
    }

    if (confirmClear) {
        AuraDialog(
            title = "Clear call history?",
            onDismiss = { confirmClear = false },
            confirmText = "Clear all",
            danger = true,
            onConfirm = { vm.clearCallLog(); confirmClear = false },
        ) { Txt("This removes every call from your history. It can't be undone.", color = Aura.colors.textMuted) }
    }
}

@Composable
private fun CallRow(
    g: CallGroup,
    displayName: String?,
    photo: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCall: () -> Unit,
    expanded: Boolean = false,
    onToggle: () -> Unit = {},
    selected: Boolean = false,
    tag: dev.shiraken.aura.data.CallWarning? = null,
) {
    val c = Aura.colors
    val context = LocalContext.current
    val missed = g.latest.type == CallType.MISSED
    Column(Modifier.fillMaxWidth().background(c.bg)) {
    val title = displayName ?: g.number.takeIf { it.isNotBlank() }?.let { PhoneFormat.format(context, it) } ?: "Private number"
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.bg)
            .then(if (selected) Modifier.background(c.accent.copy(alpha = if (c.isDark) 0.16f else 0.10f)) else Modifier)
            .pressable(pressedScale = 0.985f, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.shiraken.aura.ui.common.SelectableAvatar(selected, 46.dp) { Avatar(displayName, photo, size = 46.dp, seed = displayName ?: g.number) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(title, style = Aura.type.subtitle, color = if (missed) c.danger else c.text, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                if (tag != null) {
                    val tint = when (tag.level) {
                        dev.shiraken.aura.data.WarnLevel.DANGER -> c.danger
                        dev.shiraken.aura.data.WarnLevel.CAUTION -> c.warning
                        else -> c.success
                    }
                    Spacer(Modifier.width(6.dp))
                    Txt(
                        tag.short, style = Aura.type.caption, color = tint, maxLines = 1,
                        modifier = Modifier.clip(CircleShape).background(tint.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The latest few calls' directions, newest first, like "↙ ↗ ✕".
                g.calls.take(3).forEach { CallTypeIcon(it.type); Spacer(Modifier.width(2.dp)) }
                Spacer(Modifier.width(4.dp))
                val sub = buildString {
                    if (displayName != null && g.number.isNotBlank()) append(PhoneFormat.format(context, g.number)).append(" · ")
                    append(Format.time(context, g.latest.date))
                }
                Txt(sub, style = Aura.type.caption, color = c.textMuted, maxLines = 1)
            }
        }
        if (g.count > 1) {
            // Tap the count to see each call in the group.
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(c.surfaceHigh)
                    .pressable(pressedScale = 0.9f, onClick = onToggle)
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("${g.count}", style = Aura.type.label, color = c.textMuted)
                val turn by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f, Aura.motion.bouncy(), label = "chev")
                Icon(AuraIcons.ChevronDown, tint = c.textMuted, size = 16.dp, modifier = Modifier.graphicsLayer { rotationZ = turn })
            }
            Spacer(Modifier.width(8.dp))
        }
        if (g.number.isNotBlank()) {
            IconButton(AuraIcons.Phone, onClick = onCall, tint = c.success, background = c.successSoft, size = 42.dp, iconSize = 19.dp, description = "Call back")
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        expanded && g.count > 1,
        enter = androidx.compose.animation.expandVertically(Aura.motion.soft()) + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.shrinkVertically(Aura.motion.soft()) + androidx.compose.animation.fadeOut(),
    ) {
        Column(Modifier.padding(start = 80.dp, end = 20.dp, bottom = 10.dp)) {
            g.calls.forEach { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    CallTypeIcon(e.type)
                    Spacer(Modifier.width(8.dp))
                    val label = when (e.type) {
                        CallType.MISSED -> "Missed"
                        CallType.REJECTED -> "Declined"
                        CallType.BLOCKED -> "Blocked"
                        CallType.VOICEMAIL -> "Voicemail"
                        CallType.INCOMING -> if (e.duration > 0) "Incoming · ${Format.duration(e.duration)}" else "Incoming"
                        CallType.OUTGOING -> if (e.duration > 0) "Outgoing · ${Format.duration(e.duration)}" else "Not answered"
                    }
                    Txt(label, style = Aura.type.caption, color = if (e.type == CallType.MISSED) c.danger else c.text, modifier = Modifier.weight(1f), maxLines = 1)
                    if (!PhoneFormat.same(e.number, g.number) && e.number.isNotBlank()) {
                        Txt(PhoneFormat.format(context, e.number) + "  ", style = Aura.type.caption, color = c.textMuted, maxLines = 1)
                    }
                    Txt(Format.time(context, e.date), style = Aura.type.caption, color = c.textMuted)
                }
            }
        }
    }
    }
}

/**
 * Swipe right to call, left to delete. Springs back below the threshold; frame-clock driven so
 * it tracks the finger at the display's full refresh rate.
 */
@Composable
fun SwipeRow(
    enabled: Boolean = true,
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = Aura.colors
    val motion = Aura.motion
    val offset = remember { Animatable(0f) }
    var width by remember { mutableStateOf(1) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var armed by remember { mutableStateOf(false) }

    Box(modifier.onSizeChanged { width = it.width }) {
        val progress = offset.value / width
        val right = offset.value > 0
        Row(
            Modifier
                .matchParentSize()
                .background(if (right) c.success else c.danger)
                .padding(horizontal = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (right) Arrangement.Start else Arrangement.End,
        ) {
            val s = (abs(progress) * 3f).coerceIn(0.6f, 1.15f)
            Icon(
                if (right) AuraIcons.PhoneFilled else AuraIcons.Trash,
                tint = Color.White,
                size = 24.dp,
                modifier = Modifier.graphicsLayer { scaleX = s; scaleY = s },
            )
        }
        Box(
            Modifier
                .graphicsLayer { translationX = offset.value }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val p = offset.value / width
                            scope.launch {
                                when {
                                    p > 0.32f -> { onSwipeRight(); offset.animateTo(0f, motion.bouncy()) }
                                    p < -0.32f -> { offset.animateTo(-width.toFloat(), motion.quick()); onSwipeLeft() }
                                    else -> offset.animateTo(0f, motion.bouncy())
                                }
                                armed = false
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, motion.bouncy()); armed = false } },
                    ) { change, delta ->
                        change.consume()
                        scope.launch { offset.snapTo((offset.value + delta).coerceIn(-width * 0.9f, width * 0.6f)) }
                        val nowArmed = abs(offset.value / width) > 0.32f
                        if (nowArmed != armed) {
                            armed = nowArmed
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
        ) { content() }
    }
}

