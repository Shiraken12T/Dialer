package dev.shiraken.aura.ui.favorites

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.SectionLabel
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.CallEntry
import dev.shiraken.aura.data.CallType
import dev.shiraken.aura.data.Contact
import dev.shiraken.aura.ui.AppViewModel

@Composable
fun FavoritesPage(
    @Suppress("UNUSED_PARAMETER") vm: AppViewModel,
    contacts: List<Contact>,
    calls: List<CallEntry>,
    contentPadding: PaddingValues,
    onOpen: (Long) -> Unit,
    onCall: (String) -> Unit,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
) {
    val starred = remember(contacts) { contacts.filter { it.starred && it.primaryNumber != null } }
    // Frequent: most-called saved contacts over the last 90 days that aren't already starred.
    val frequent = remember(contacts, calls) {
        val since = System.currentTimeMillis() - 90L * 24 * 3600 * 1000
        val byKey = HashMap<String, Contact>()
        contacts.forEach { ct -> ct.phones.forEach { byKey[PhoneFormat.normalize(it.number).takeLast(9)] = ct } }
        calls.asSequence()
            .filter { it.date > since && it.type != CallType.BLOCKED }
            .mapNotNull { byKey[PhoneFormat.normalize(it.number).takeLast(9)] }
            .filter { !it.starred }
            .groupingBy { it.id }
            .eachCount()
            .entries.sortedByDescending { it.value }
            .take(6)
            .mapNotNull { e -> contacts.firstOrNull { it.id == e.key } }
    }

    if (starred.isEmpty() && frequent.isEmpty()) {
        EmptyState(
            AuraIcons.Star,
            "No favourites yet",
            "Star a contact to keep them one tap away. People you call often will show up here too.",
            Modifier.padding(top = contentPadding.calculateTopPadding()),
        )
        return
    }

    LazyVerticalGrid(
        state = gridState,
        flingBehavior = glideFling(),
        columns = GridCells.Adaptive(104.dp),
        modifier = Modifier.bounceScroll().fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp + contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (starred.isNotEmpty()) {
            items(starred, key = { "s${it.id}" }) { ct -> FavoriteTile(ct, onCall = onCall, onOpen = onOpen, modifier = Modifier.animateItem()) }
        }
        if (frequent.isNotEmpty()) {
            item(key = "freq", span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Frequently called", Modifier.padding(start = 0.dp)) }
            items(frequent, key = { "f${it.id}" }) { ct -> FavoriteTile(ct, onCall = onCall, onOpen = onOpen, modifier = Modifier.animateItem()) }
        }
    }
}

@Composable
private fun FavoriteTile(contact: Contact, onCall: (String) -> Unit, onOpen: (Long) -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .pressable(
                pressedScale = 0.94f,
                haptic = true,
                onLongClick = { onOpen(contact.id) },
                onClick = { contact.primaryNumber?.let(onCall) ?: onOpen(contact.id) },
            )
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(contact.name, contact.photoUri, size = 72.dp)
        Spacer(Modifier.height(10.dp))
        Txt(contact.name.substringBefore(' '), style = Aura.type.label, maxLines = 1, align = TextAlign.Center)
        val label = contact.phones.firstOrNull()?.label.orEmpty()
        if (label.isNotEmpty()) Txt(label, style = Aura.type.caption, color = c.textMuted, maxLines = 1)
    }
}
