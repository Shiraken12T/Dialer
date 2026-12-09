package dev.shiraken.aura.ui.contacts

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import dev.shiraken.aura.ui.common.SelectableAvatar
import dev.shiraken.aura.ui.common.selectedTint
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.Contact
import kotlinx.coroutines.launch

@Composable
fun ContactRow(
    contact: Contact,
    onClick: () -> Unit,
    onCall: (() -> Unit)?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val c = Aura.colors
    val context = LocalContext.current
    Row(
        modifier
            .fillMaxWidth()
            .selectedTint(selected)
            .pressable(pressedScale = 0.985f, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectableAvatar(selected, 44.dp) { Avatar(contact.name, contact.photoUri, size = 44.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(contact.name, style = Aura.type.subtitle, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                if (contact.starred) {
                    Spacer(Modifier.width(6.dp))
                    Icon(AuraIcons.StarFilled, tint = c.warning, size = 13.dp)
                }
            }
            contact.primaryNumber?.let {
                Txt(PhoneFormat.format(context, it), style = Aura.type.caption, color = c.textMuted, maxLines = 1)
            }
        }
        if (onCall != null) {
            IconButton(AuraIcons.Phone, onClick = onCall, tint = c.textMuted, size = 40.dp, iconSize = 19.dp, description = "Call")
        }
    }
}

private sealed interface Item {
    val key: String
    data class Header(val letter: Char) : Item { override val key = "h$letter" }
    data class Row(val contact: Contact) : Item { override val key = "c${contact.id}" }
}

@Composable
fun ContactsPage(
    contacts: List<Contact>,
    profileName: String,
    profilePhoto: String?,
    contentPadding: PaddingValues,
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onProfile: () -> Unit,
    onDuplicates: () -> Unit = {},
    state: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    /** Ids of selected contacts; empty when not selecting. */
    selection: Set<Long> = emptySet(),
    onToggleSelect: (Long) -> Unit = {},
    /** The ids currently listed (after the tag filter), for "Select all". */
    onVisibleIds: (List<Long>) -> Unit = {},
) {
    val c = Aura.colors
    val scope = rememberCoroutineScope()

    // Flatten into headers + rows once per data change; remember index of each section.
    val duplicates by androidx.compose.runtime.produceState(emptyList<dev.shiraken.aura.data.DuplicateGroup>(), contacts) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { dev.shiraken.aura.data.Duplicates.find(contacts) }
    }
    // Tag filter: chips for every tag in use; picking one narrows the list to those people.
    val meta by dev.shiraken.aura.data.ContactMeta.all.collectAsStateWithLifecycle()
    val tags = remember(meta) { dev.shiraken.aura.data.ContactMeta.allTags() }
    var tag by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    if (tag != null && tag !in tags) tag = null
    val shown = remember(contacts, meta, tag) {
        val t = tag ?: return@remember contacts
        contacts.filter { meta[dev.shiraken.aura.data.ContactMeta.keyOf(it)]?.tags?.contains(t) == true }
    }
    androidx.compose.runtime.LaunchedEffect(shown) { onVisibleIds(shown.map { it.id }) }
    val (items, sectionIndex) = remember(shown, duplicates.isEmpty(), tags.isEmpty()) {
        val out = ArrayList<Item>(shown.size + 30)
        val idx = LinkedHashMap<Char, Int>()
        // Grouped (not run-length) so a letter can never appear twice and clash as a list key.
        shown.sortedBy { it.sortKey }.groupBy { it.section }.entries.sortedBy { if (it.key == '#') 1 else 0 }.forEach { (letter, people) ->
            // Fixed rows above the list: profile, create, then the optional duplicates and tags rows.
            idx[letter] = out.size + 2 + (if (duplicates.isEmpty()) 0 else 1) + (if (tags.isEmpty()) 0 else 1)
            out += Item.Header(letter)
            people.forEach { out += Item.Row(it) }
        }
        out to idx
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().bounceScroll(), contentPadding = contentPadding, flingBehavior = glideFling()) {
            item(key = "me") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(c.surface)
                        .pressable(pressedScale = 0.98f, onClick = onProfile)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(profileName.ifBlank { null }, profilePhoto, size = 52.dp, seed = "me")
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(profileName.ifBlank { "Set up your profile" }, style = Aura.type.subtitle)
                        Txt("My card · ${contacts.size} contacts", style = Aura.type.caption, color = c.textMuted)
                    }
                    Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 20.dp)
                }
            }
            item(key = "create") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(pressedScale = 0.985f, onClick = onCreate)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
                        Icon(AuraIcons.UserPlus, tint = c.accent, size = 20.dp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Txt("Create new contact", style = Aura.type.subtitle, color = c.accent)
                }
            }
            if (duplicates.isNotEmpty()) {
                item(key = "dupes") { DuplicatesBanner(duplicates, onDuplicates) }
            }
            if (tags.isNotEmpty()) {
                item(key = "tags") {
                    androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier.fillMaxWidth().bounceScroll(horizontal = true),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item { dev.shiraken.aura.core.design.Chip("All", tag == null, { tag = null }) }
                        items(tags.size) { i -> val t = tags[i]; dev.shiraken.aura.core.design.Chip(t, tag == t, { tag = if (tag == t) null else t }) }
                    }
                }
            }
            if (contacts.isEmpty()) {
                item(key = "empty") { EmptyState(AuraIcons.Users, "No contacts yet", "Contacts you add, or sync from your accounts, appear here.") }
            }
            items.forEach { entry ->
                when (entry) {
                    is Item.Header -> stickyHeader(key = entry.key, contentType = "header") {
                        Txt(
                            entry.letter.toString(),
                            style = Aura.type.label,
                            color = c.accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.bg)
                                .padding(start = 26.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    is Item.Row -> item(key = entry.key, contentType = "contact") {
                        val id = entry.contact.id
                        ContactRow(
                            entry.contact,
                            onClick = { if (selection.isNotEmpty()) onToggleSelect(id) else onOpen(id) },
                            onCall = null,
                            selected = id in selection,
                            onLongClick = { onToggleSelect(id) },
                        )
                    }
                }
            }
        }

        if (sectionIndex.size > 4) {
            FastScroller(
                letters = sectionIndex.keys.toList(),
                onLetter = { letter -> sectionIndex[letter]?.let { scope.launch { state.scrollToItem(it) } } },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(bottom = 100.dp, top = contentPadding.calculateTopPadding()),
            )
        }
    }
}

@Composable
private fun DuplicatesBanner(groups: List<dev.shiraken.aura.data.DuplicateGroup>, onClick: () -> Unit) {
    val c = Aura.colors
    val people = groups.sumOf { it.contacts.size }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(c.accentSoft)
            .pressable(pressedScale = 0.97f, haptic = true, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp)) {
            groups.first().contacts.take(2).forEachIndexed { i, ct ->
                Avatar(ct.name, ct.photoUri, size = 34.dp, seed = ct.name, modifier = Modifier.align(if (i == 0) Alignment.TopStart else Alignment.BottomEnd).clip(CircleShape).background(c.bg).padding(2.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Txt(if (groups.size == 1) "1 possible duplicate" else "${groups.size} possible duplicates", style = Aura.type.subtitle, color = c.accent)
            Txt("$people contacts look like the same people · Review & merge", style = Aura.type.caption, color = c.textMuted, maxLines = 2)
        }
        Icon(AuraIcons.Merge, tint = c.accent, size = 22.dp)
    }
}

/** A–Z index. Drag or tap to jump; a bubble shows the current letter. */
@Composable
private fun FastScroller(letters: List<Char>, onLetter: (Char) -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val motion = Aura.motion
    val haptic = LocalHapticFeedback.current
    var height by remember { mutableStateOf(1) }
    var active by remember { mutableStateOf<Char?>(null) }

    fun pick(y: Float) {
        val i = ((y / height) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val l = letters[i]
        if (l != active) {
            active = l
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onLetter(l)
        }
    }

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(active != null, enter = scaleIn(motion.bouncy()) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(c.accent),
                contentAlignment = Alignment.Center,
            ) { Txt(active?.toString() ?: "", style = Aura.type.title, color = c.onAccent) }
        }
        // A slim strip hugging the edge, so thumb swipes beside it scroll the list normally.
        Column(
            Modifier
                .width(16.dp)
                .clip(CircleShape)
                .background(if (active != null) c.surfaceHigh else c.bg.copy(alpha = 0f))
                .onSizeChanged { height = it.height }
                .pointerInput(letters) {
                    detectVerticalDragGestures(
                        onDragStart = { pick(it.y) },
                        onDragEnd = { active = null },
                        onDragCancel = { active = null },
                    ) { change, _ ->
                        change.consume()
                        pick(change.position.y)
                    }
                }
                .pointerInput(letters) {
                    detectTapGestures(onPress = { pos ->
                        pick(pos.y)
                        tryAwaitRelease()
                        active = null
                    })
                }
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            letters.forEach { l ->
                Txt(
                    l.toString(),
                    style = Aura.type.caption,
                    color = if (l == active) c.accent else c.textMuted,
                    align = TextAlign.Center,
                )
            }
        }
    }
}

