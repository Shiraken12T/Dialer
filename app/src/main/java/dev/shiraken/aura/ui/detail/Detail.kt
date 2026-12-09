package dev.shiraken.aura.ui.detail

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import dev.shiraken.aura.ui.common.AppBadge
import dev.shiraken.aura.ui.common.SocialBadge

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.shiraken.aura.container
import dev.shiraken.aura.core.design.ActionBubble
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SectionLabel
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.Format
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.CallEntry
import dev.shiraken.aura.data.ContactDetail
import dev.shiraken.aura.ui.Actions
import dev.shiraken.aura.ui.AppViewModel
import dev.shiraken.aura.ui.LocalCaller
import dev.shiraken.aura.ui.Routes
import dev.shiraken.aura.ui.recents.CallTypeIcon
import dev.shiraken.aura.ui.recents.label
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(vm: AppViewModel, contactId: Long?, number: String?, nav: NavController) {
    val context = LocalContext.current
    val repo = remember { context.container }
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val callsTick by vm.calls.collectAsStateWithLifecycle()
    val blockedList by vm.blocked.collectAsStateWithLifecycle()

    // Reload when the contacts provider changes (edits, starring, sync).
    val detail by produceState<ContactDetail?>(null, contactId, contacts) {
        value = contactId?.let { repo.contacts.detail(it) }
    }
    val numbers = remember(detail, number) { detail?.phones?.map { it.number } ?: listOfNotNull(number) }
    val history by produceState(emptyList<CallEntry>(), numbers, callsTick) {
        value = repo.callLog.forNumbers(numbers).take(30)
    }
    val isBlocked = remember(blockedList, numbers) { numbers.any { n -> blockedList.any { PhoneFormat.same(it.second, n) } } }

    if (contactId != null && detail == null) {
        Box(Modifier.fillMaxSize().background(Aura.colors.bg))
        return
    }
    DetailContent(vm, detail, number, history, isBlocked, nav)
}

@Composable
private fun DetailContent(
    vm: AppViewModel,
    d: ContactDetail?,
    number: String?,
    history: List<CallEntry>,
    isBlocked: Boolean,
    nav: NavController,
) {
    val c = Aura.colors
    val motion = Aura.motion
    val context = LocalContext.current
    val caller = LocalCaller.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var remind by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val showTitle by remember { derivedStateOf { scroll.value > 300 } }

    val title = d?.name ?: number?.let { PhoneFormat.format(context, it) } ?: "Unknown"
    val primary = d?.phones?.let { p -> (p.firstOrNull { it.isPrimary } ?: p.firstOrNull())?.number } ?: number
    val subtitle = listOf(d?.title.orEmpty(), d?.company.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")

    Box(Modifier.fillMaxSize().background(c.bg)) {
        // Soft accent wash behind the header that fades as you scroll.
        Box(
            Modifier
                .fillMaxWidth()
                .height(320.dp)
                .graphicsLayer { alpha = (1f - scroll.value / 600f).coerceIn(0f, 1f) }
                .background(Brush.verticalGradient(listOf(c.accentSoft, c.bg))),
        )
        Column(Modifier.fillMaxSize()) {
            TopBar(
                title = if (showTitle) title else "",
                onBack = { nav.popBackStack() },
            ) {
                if (d != null) {
                    AnimatedContent(
                        d.starred,
                        transitionSpec = { scaleIn(motion.bouncy(), initialScale = 0.4f) + fadeIn() togetherWith scaleOut() + fadeOut() },
                        label = "star",
                    ) { starred ->
                        IconButton(
                            if (starred) AuraIcons.StarFilled else AuraIcons.Star,
                            onClick = { vm.setStarred(d.id, !starred) },
                            tint = if (starred) c.warning else c.text,
                            description = if (starred) "Unfavourite" else "Favourite",
                        )
                    }
                    IconButton(AuraIcons.Qr, onClick = { showQr = true }, description = "Share as QR code")
                    IconButton(AuraIcons.Edit, onClick = { nav.navigate(Routes.editContact(d.id)) }, description = "Edit")
                }
                IconButton(AuraIcons.More, onClick = { menu = true }, description = "More")
            }
            Column(
                Modifier
                    .weight(1f)
                    .bounceScroll()
                    .verticalScroll(scroll, flingBehavior = glideFling())
                    .navigationBarsPadding()
                    .padding(bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val appear = remember { MutableTransitionState(false).apply { targetState = true } }
                androidx.compose.animation.AnimatedVisibility(
                    appear,
                    enter = fadeIn(motion.soft()) + slideInVertically(motion.soft<IntOffset>()) { it / 5 },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Avatar(d?.name, d?.photoUri, size = 112.dp, seed = d?.name ?: number)
                        Spacer(Modifier.height(16.dp))
                        Txt(title, style = Aura.type.headline, align = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Txt(subtitle, style = Aura.type.body, color = c.textMuted, align = TextAlign.Center)
                        }
                        if (isBlocked) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier
                                    .background(c.dangerSoft, androidx.compose.foundation.shape.CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(AuraIcons.Block, tint = c.danger, size = 14.dp)
                                Spacer(Modifier.width(6.dp))
                                Txt("Blocked", style = Aura.type.label, color = c.danger)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ActionBubble(AuraIcons.PhoneFilled, "Call", { primary?.let(caller::call) }, enabled = primary != null, active = true, activeColor = c.success)
                    ActionBubble(AuraIcons.Message, "Message", { primary?.let { Actions.sms(context, it) } }, enabled = primary != null)
                    ActionBubble(AuraIcons.Video, "Video", { primary?.let { Actions.video(context, it) } }, enabled = primary != null)
                    val email = d?.emails?.firstOrNull()?.value
                    if (email != null) ActionBubble(AuraIcons.Mail, "Email", { Actions.email(context, email) })
                    else if (d == null && number != null) ActionBubble(AuraIcons.UserPlus, "Add", { nav.navigate(Routes.newContact(number)) })
                }
                Spacer(Modifier.height(20.dp))

                // Phone numbers
                val phones = d?.phones?.map { Triple(it.number, it.label, it.isPrimary) } ?: listOfNotNull(number?.let { Triple(it, "Phone", false) })
                if (phones.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        phones.forEachIndexed { i, (num, label, isPrimary) ->
                            if (i > 0) Divider(inset = 68.dp)
                            InfoRow(
                                icon = AuraIcons.Phone,
                                value = PhoneFormat.format(context, num),
                                label = if (isPrimary) "$label · Default" else label,
                                onClick = { caller.call(num) },
                                onLongClick = { Actions.copy(context, "Number", num) },
                                trailing = { IconButton(AuraIcons.Message, onClick = { Actions.sms(context, num) }, tint = c.accent, size = 40.dp, iconSize = 19.dp) },
                            )
                        }
                    }
                }

                // Chat apps: rows other apps (WhatsApp, Telegram, Signal…) synced onto this contact,
                // or direct WhatsApp/Telegram chats by number when nothing is synced.
                val connected = d?.connected.orEmpty()
                val fallbacks = remember(primary, connected) {
                    if (connected.isEmpty() && primary != null) dev.shiraken.aura.data.SocialActions.messengerFallbacks(context, primary) else emptyList()
                }
                if (connected.isNotEmpty() || fallbacks.isNotEmpty()) {
                    SectionLabel("Apps", Modifier.fillMaxWidth())
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        connected.forEachIndexed { i, a ->
                            if (i > 0) Divider(inset = 68.dp)
                            BadgeRow(
                                badge = { AppBadge(a.packageName, a.appName.take(1), c.accent) },
                                value = a.summary,
                                label = a.appName,
                                onClick = { dev.shiraken.aura.data.SocialActions.open(context, a) },
                            )
                        }
                        fallbacks.forEachIndexed { i, (network, value) ->
                            if (i > 0 || connected.isNotEmpty()) Divider(inset = 68.dp)
                            BadgeRow(
                                badge = { SocialBadge(network) },
                                value = "Message on ${network.label}",
                                label = PhoneFormat.format(context, primary.orEmpty()),
                                onClick = { dev.shiraken.aura.data.SocialActions.openMessenger(context, network, value) },
                            )
                        }
                    }
                }

                // Social profiles
                if (d != null && d.socials.isNotEmpty()) {
                    SectionLabel("Social", Modifier.fillMaxWidth())
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        d.socials.forEachIndexed { i, sp ->
                            if (i > 0) Divider(inset = 68.dp)
                            BadgeRow(
                                badge = { SocialBadge(sp.network) },
                                value = if (sp.network == dev.shiraken.aura.data.SocialNetwork.WHATSAPP_ID) sp.handle else "@${sp.handle}",
                                label = sp.network.label,
                                onClick = { dev.shiraken.aura.data.SocialActions.open(context, sp) },
                                onLongClick = { dev.shiraken.aura.data.SocialActions.copy(context, sp.handle) },
                                trailing = { Icon(AuraIcons.ArrowOut, tint = c.textFaint, size = 16.dp) },
                            )
                        }
                    }
                }

                if (d != null) {
                    SectionLabel("About them", Modifier.fillMaxWidth())
                    TagsCard(dev.shiraken.aura.data.ContactMeta.keyOf(d.lookupKey, d.id), Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }

                if (d != null) {
                    SectionLabel("Ringtone", Modifier.fillMaxWidth())
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { RingtoneRow(vm, d) }
                }

                // Other details
                if (d != null) {
                    val rows = buildList<@Composable () -> Unit> {
                        d.emails.forEach { e -> add { InfoRow(AuraIcons.Mail, e.value, e.label, onClick = { Actions.email(context, e.value) }, onLongClick = { Actions.copy(context, "Email", e.value) }) } }
                        if (d.address.isNotBlank()) add { InfoRow(AuraIcons.MapPin, d.address, "Address", onClick = { Actions.map(context, d.address) }, onLongClick = { Actions.copy(context, "Address", d.address) }) }
                        if (d.website.isNotBlank()) add { InfoRow(AuraIcons.Globe, d.website, "Website", onClick = { Actions.web(context, d.website) }, onLongClick = { Actions.copy(context, "Website", d.website) }) }
                        if (d.birthday.isNotBlank()) add { InfoRow(AuraIcons.Calendar, d.birthday, "Birthday") }
                        if (d.nickname.isNotBlank()) add { InfoRow(AuraIcons.User, d.nickname, "Nickname") }
                        if (d.note.isNotBlank()) add { InfoRow(AuraIcons.Note, d.note, "Note") }
                        d.customFields.forEach { f -> add { InfoRow(AuraIcons.Type, f.value, f.label, onClick = { Actions.copy(context, f.label, f.value) }) } }
                    }
                    if (rows.isNotEmpty()) {
                        SectionLabel("Details", Modifier.fillMaxWidth())
                        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            rows.forEachIndexed { i, row ->
                                if (i > 0) Divider(inset = 68.dp)
                                row()
                            }
                        }
                    }
                }

                // Call history
                if (history.isNotEmpty()) {
                    SectionLabel("Call history", Modifier.fillMaxWidth())
                    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        history.forEachIndexed { i, call ->
                            if (i > 0) Divider(inset = 52.dp)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { CallTypeIcon(call.type) }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Txt(call.type.label(), style = Aura.type.label)
                                    Txt(Format.fullDate(context, call.date), style = Aura.type.caption, color = c.textMuted)
                                }
                                if (call.duration > 0) Txt(Format.durationWords(call.duration), style = Aura.type.caption, color = c.textMuted)
                            }
                        }
                    }
                }
                if (d?.accountName != null) {
                    Spacer(Modifier.height(16.dp))
                    Txt("Saved to ${d.accountName}", style = Aura.type.caption, color = c.textFaint)
                }
            }
        }
    }

    if (remind) {
        primary?.let { n -> dev.shiraken.aura.ui.common.ReminderSheet(n, d?.name) { remind = false } } ?: run { remind = false }
    }

    if (menu) {
        val nums = d?.phones?.map { it.number } ?: listOfNotNull(number)
        val share: () -> Unit = {
            if (d != null) scope.launch {
                val vcard = context.container.contacts.vcard(d.lookupKey)
                if (vcard != null) Actions.shareVCard(context, vcard, d.name)
                else Actions.shareText(context, "${d.name}\n${primary.orEmpty()}", "Share contact")
            }
        }
        val copy = MenuAction(AuraIcons.Clipboard, "Copy") { primary?.let { Actions.copy(context, "Number", it) } }
        ContactMenu(
            title = title,
            subtitle = primary?.let { PhoneFormat.format(context, it) }?.takeIf { it != title },
            photoUri = d?.photoUri,
            seed = d?.name ?: number,
            tiles = if (d != null) listOfNotNull(
                MenuAction(AuraIcons.Qr, "QR code") { showQr = true },
                MenuAction(AuraIcons.Share, "Share", onClick = share),
                copy.takeIf { primary != null },
                MenuAction(if (d.starred) AuraIcons.StarFilled else AuraIcons.Star, if (d.starred) "Unstar" else "Favourite") { vm.setStarred(d.id, !d.starred) },
            ) else listOfNotNull(
                number?.let { n -> MenuAction(AuraIcons.UserPlus, "New") { nav.navigate(Routes.newContact(n)) } },
                number?.let { n -> MenuAction(AuraIcons.Users, "Add to") { Actions.addToExisting(context, n) } },
                copy.takeIf { primary != null },
            ),
            actions = listOfNotNull(
                d?.let { MenuAction(AuraIcons.Edit, "Edit contact") { nav.navigate(Routes.editContact(it.id)) } },
                primary?.let { MenuAction(AuraIcons.Bell, "Remind me to call") { remind = true } },
                d?.let { dd ->
                    val key = dev.shiraken.aura.data.ContactMeta.keyOf(dd.lookupKey, dd.id)
                    val isPrivate = dev.shiraken.aura.data.ContactMeta[key].private
                    MenuAction(if (isPrivate) AuraIcons.Unlock else AuraIcons.Lock, if (isPrivate) "Remove from private" else "Make private") {
                        dev.shiraken.aura.data.ContactMeta.setPrivate(key, !isPrivate)
                        android.widget.Toast.makeText(
                            context,
                            if (isPrivate) "${dd.name} is visible again" else "${dd.name} is private. Find them in Settings → Private contacts.",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                        if (!isPrivate) nav.popBackStack()
                    }
                },
                history.takeIf { it.isNotEmpty() }?.let { h -> MenuAction(AuraIcons.Clock, "Clear call history") { vm.deleteCalls(h.map { it.id }) } },
            ),
            danger = listOfNotNull(
                nums.takeIf { it.isNotEmpty() }?.let {
                    MenuAction(AuraIcons.Block, if (isBlocked) "Unblock number" else "Block number", danger = true) {
                        nums.forEach { n -> if (isBlocked) vm.unblock(n) else vm.block(n) }
                    }
                },
                d?.let { MenuAction(AuraIcons.Trash, "Delete contact", danger = true) { confirmDelete = true } },
            ),
            onDismiss = { menu = false },
        )
    }

    if (showQr && d != null) {
        dev.shiraken.aura.ui.profile.QrPopup(
            profile = dev.shiraken.aura.data.Profile(
                name = d.name,
                phone = primary.orEmpty(),
                photoPath = d.photoUri,
                socials = d.socials,
            ),
            card = remember(d) { qrCardFor(d) },
            caption = "Scan to save ${d.name.substringBefore(' ')}'s contact",
            seed = d.name,
            onDismiss = { showQr = false },
        )
    }

    if (confirmDelete && d != null) {
        AuraDialog(
            title = "Delete ${d.name}?",
            onDismiss = { confirmDelete = false },
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                vm.deleteContact(d.id, d.lookupKey)
                confirmDelete = false
                nav.popBackStack()
            },
        ) { Txt("This contact will be removed from your phone and synced accounts.", color = c.textMuted) }
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector,
    value: String,
    label: String,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Aura.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.985f, onLongClick = onLongClick, onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = c.accent, size = 20.dp)
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Txt(value, style = Aura.type.subtitle)
            Txt(label, style = Aura.type.caption, color = c.textMuted)
        }
        trailing?.invoke()
    }
}

/** Per-contact ringtone, picked with the system ringtone picker. */
@Composable
private fun RingtoneRow(vm: AppViewModel, d: ContactDetail) {
    val c = Aura.colors
    val context = LocalContext.current
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode != android.app.Activity.RESULT_OK) return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION")
        val uri = r.data?.getParcelableExtra<android.net.Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        val value = when {
            uri == null -> "silent"
            android.media.RingtoneManager.isDefault(uri) -> null
            else -> uri.toString()
        }
        vm.setRingtone(d.id, value)
    }
    val title = remember(d.ringtone) {
        when (d.ringtone) {
            null -> "Default"
            "silent" -> "Silent (vibrate only)"
            else -> runCatching { android.media.RingtoneManager.getRingtone(context, android.net.Uri.parse(d.ringtone))?.getTitle(context) }.getOrNull() ?: "Custom"
        }
    }
    SettingRow(
        title, subtitle = if (d.ringtone == null) "Uses your phone's ringtone" else "Plays when ${d.name.substringBefore(' ')} calls",
        icon = AuraIcons.Music,
        onClick = {
            val existing = when (d.ringtone) {
                null -> android.provider.Settings.System.DEFAULT_RINGTONE_URI
                "silent" -> null
                else -> android.net.Uri.parse(d.ringtone)
            }
            val i = android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_RINGTONE)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Ringtone for ${d.name}")
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
            runCatching { picker.launch(i) }
        },
        trailing = {
            if (d.ringtone != null) IconButton(AuraIcons.Close, onClick = { vm.setRingtone(d.id, null) }, description = "Use default", tint = c.textMuted)
            else Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 20.dp)
        },
    )
}

@Composable
private fun BadgeRow(
    badge: @Composable () -> Unit,
    value: String,
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.985f, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        badge()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Txt(value, style = Aura.type.subtitle, maxLines = 1)
            Txt(label, style = Aura.type.caption, color = Aura.colors.textMuted)
        }
        trailing?.invoke()
    }
}
