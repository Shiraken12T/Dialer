package dev.shiraken.aura.ui.home

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.clipToBounds

import androidx.activity.compose.BackHandler
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.shiraken.aura.DialRequest
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.Reveal
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.GlassBackdrop
import dev.shiraken.aura.core.design.animateLiquidSpan
import dev.shiraken.aura.core.design.glass
import dev.shiraken.aura.core.design.backdropBlur
import dev.shiraken.aura.core.design.rootBackdrop
import dev.shiraken.aura.core.design.Overlay
import androidx.compose.animation.core.MutableTransitionState
import dev.shiraken.aura.core.design.glassSource
import dev.shiraken.aura.core.design.liquidIndicator
import dev.shiraken.aura.core.design.rememberGlassBackdrop
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SearchField
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.container
import dev.shiraken.aura.data.Contact
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.data.StartTab
import dev.shiraken.aura.ui.AppViewModel
import dev.shiraken.aura.ui.LocalCaller
import dev.shiraken.aura.ui.Routes
import dev.shiraken.aura.ui.contacts.ContactRow
import dev.shiraken.aura.ui.contacts.ContactsPage
import dev.shiraken.aura.ui.dialer.DialerPanel
import dev.shiraken.aura.ui.favorites.FavoritesPage
import dev.shiraken.aura.ui.recents.RecentsPage
import kotlinx.coroutines.launch

private data class Tab(val title: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Favourites", AuraIcons.Star),
    Tab("Recents", AuraIcons.Clock),
    Tab("Contacts", AuraIcons.Users),
)

@Composable
fun HomeScreen(
    vm: AppViewModel,
    settings: Settings,
    nav: NavController,
    dialRequest: DialRequest?,
    onDialRequestConsumed: () -> Unit,
) {
    val c = Aura.colors
    val motion = Aura.motion
    val caller = LocalCaller.current
    val scope = rememberCoroutineScope()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val calls by vm.calls.collectAsStateWithLifecycle()
    val padContext = androidx.compose.ui.platform.LocalContext.current
    val openPrivate = dev.shiraken.aura.ui.contacts.rememberPrivateUnlock { nav.navigate(Routes.PRIVATE) }
    val profile by vm.profile.collectAsStateWithLifecycle()

    val startPage = remember { settings.startTab.ordinal }
    val pager = rememberPagerState(initialPage = startPage) { tabs.size }
    var dialOpen by rememberSaveable { mutableStateOf(false) }
    var dialNumber by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val backdrop = rememberGlassBackdrop()

    LaunchedEffect(dialRequest) {
        val r = dialRequest ?: return@LaunchedEffect
        if (r.showRecents) pager.animateScrollToPage(StartTab.RECENTS.ordinal)
        if (r.openPad) {
            dialNumber = PhoneFormat.dialable(r.number)
            dialOpen = true
        }
        onDialRequestConsumed()
    }
    LaunchedEffect(pager.currentPage) {
        if (pager.currentPage == StartTab.RECENTS.ordinal) vm.markMissedRead()
    }

    BackHandler(enabled = dialOpen || query.isNotEmpty()) {
        if (dialOpen) dialOpen = false else query = ""
    }

    // Multi-select: long-press a contact or call to start; the tab bar becomes a selection bar.
    var contactSel by remember { mutableStateOf(setOf<Long>()) }
    var callSel by remember { mutableStateOf(setOf<String>()) }
    var visibleContactIds by remember { mutableStateOf(emptyList<Long>()) }
    var visibleGroups by remember { mutableStateOf(emptyList<dev.shiraken.aura.data.CallGroup>()) }
    var recentsMenu by remember { mutableStateOf<String?>(null) }
    var confirmSel by remember { mutableStateOf<String?>(null) } // "delete" | "merge" | "deleteCalls"
    fun clearSelection() { contactSel = emptySet(); callSel = emptySet() }
    val selecting = contactSel.isNotEmpty() || callSel.isNotEmpty()
    BackHandler(enabled = selecting && !dialOpen) { clearSelection() }
    LaunchedEffect(pager.currentPage) { clearSelection() }
    // Drop selections whose rows went away (deleted, merged, filtered out).
    LaunchedEffect(visibleContactIds) { contactSel = contactSel.intersect(visibleContactIds.toSet()) }
    LaunchedEffect(visibleGroups) { callSel = callSel.intersect(visibleGroups.map { it.key }.toSet()) }

    // Collapsing header: derived from each list's real scroll position, so it can never drift.
    // The big title shrinks into a compact bar and the bar turns to frosted glass as content
    // slides under it.
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val expandedH = 136.dp
    val favState = rememberLazyGridState()
    val recentState = rememberLazyListState()
    val contactState = rememberLazyListState()
    var searching by rememberSaveable { mutableStateOf(false) }
    val searchActive = searching || query.isNotBlank()
    val searchFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    fun closeSearch() { searching = false; query = ""; focusManager.clearFocus() }
    BackHandler(enabled = searching && !dialOpen) { closeSearch() }
    LaunchedEffect(searching) {
        if (searching) { delay(60); runCatching { searchFocus.requestFocus() } }
    }
    val scrolled by remember {
        derivedStateOf {
            val (index, offset) = when (pager.currentPage) {
                0 -> favState.firstVisibleItemIndex to favState.firstVisibleItemScrollOffset
                1 -> recentState.firstVisibleItemIndex to recentState.firstVisibleItemScrollOffset
                else -> contactState.firstVisibleItemIndex to contactState.firstVisibleItemScrollOffset
            }
            if (index > 0) Float.MAX_VALUE else offset.toFloat()
        }
    }
    val collapse by remember {
        derivedStateOf { if (searching || query.isNotEmpty()) 0f else (scrolled / with(density) { 56.dp.toPx() }).coerceIn(0f, 1f) }
    }
    val under by remember {
        derivedStateOf { if (searching || query.isNotEmpty()) 1f else (scrolled / with(density) { 24.dp.toPx() }).coerceIn(0f, 1f) }
    }

    Box(Modifier.fillMaxSize()) {
        // Everything here is what the floating glass (bar, FAB, header) refracts.
        Box(Modifier.fillMaxSize().background(c.bg).glassSource(backdrop)) {
            HorizontalPager(
                state = pager,
                // Tabs switch from the bar; row swipe gestures (call / delete) own horizontal drags.
                userScrollEnabled = false,
                beyondViewportPageCount = 1,
                key = { it },
            ) { page ->
                val pad = PaddingValues(top = statusTop + expandedH, bottom = 120.dp)
                when (page) {
                    0 -> FavoritesPage(vm, contacts, calls, pad, onOpen = { nav.navigate(Routes.contact(it)) }, onCall = caller::call, gridState = favState)
                    1 -> RecentsPage(
                        vm, pad, onOpenContact = { nav.navigate(Routes.contact(it)) }, onOpenNumber = { nav.navigate(Routes.number(it)) }, onCall = caller::call, listState = recentState,
                        selection = callSel,
                        onToggleSelect = { k -> callSel = if (k in callSel) callSel - k else callSel + k },
                        onVisible = { visibleGroups = it },
                        menuRequest = recentsMenu,
                        onMenuRequestHandled = { recentsMenu = null },
                    )
                    else -> ContactsPage(
                        contacts = contacts,
                        profileName = profile.name,
                        profilePhoto = profile.photoPath,
                        contentPadding = pad,
                        onOpen = { nav.navigate(Routes.contact(it)) },
                        onCreate = { nav.navigate(Routes.newContact()) },
                        onProfile = { nav.navigate(Routes.PROFILE) },
                        onDuplicates = { nav.navigate(Routes.DUPLICATES) },
                        state = contactState,
                        selection = contactSel,
                        onToggleSelect = { id -> contactSel = if (id in contactSel) contactSel - id else contactSel + id },
                        onVisibleIds = { visibleContactIds = it },
                    )
                }
            }
            // Global search covers the pages completely (opaque from the very top, so nothing of the
            // list underneath can peek through) and its results scroll behind the frosted header.
            Reveal(searchActive, enter = fadeIn(motion.quick()), exit = fadeOut(motion.quick())) {
                SearchResults(query, contacts, top = statusTop + expandedH + 14.dp, onOpen = { nav.navigate(Routes.contact(it)) }, onCall = caller::call)
            }
        }

        // Header (outside the glass source: it blurs what scrolls beneath it)
        HomeHeader(
            title = if (searchActive) "Search" else tabs[pager.currentPage].title,
            collapse = { collapse },
            under = { under },
            backdrop = backdrop,
            searching = searching,
            query = query,
            onQuery = { query = it },
            onSearch = { searching = true },
            onCloseSearch = { closeSearch() },
            searchFocus = searchFocus,
            profileName = profile.name,
            profilePhoto = profile.photoPath,
            onSettings = { nav.navigate(Routes.SETTINGS) },
            onProfile = { nav.navigate(Routes.PROFILE) },
        )

        // Selection bar, in place of the tab bar while selecting.
        AnimatedVisibility(
            selecting && !dialOpen,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(motion.quick()) + slideInVertically(motion.soft<IntOffset>()) { it / 2 },
            exit = fadeOut(motion.quick()) + slideOutVertically(motion.quick<IntOffset>()) { it / 2 },
        ) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val bar = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp)
            if (contactSel.isNotEmpty()) {
                val chosen = contacts.filter { it.id in contactSel }
                val allStarred = chosen.isNotEmpty() && chosen.all { it.starred }
                dev.shiraken.aura.ui.common.SelectionBar(
                    backdrop = backdrop,
                    count = contactSel.size,
                    allSelected = visibleContactIds.isNotEmpty() && contactSel.containsAll(visibleContactIds),
                    onClose = ::clearSelection,
                    onSelectAll = { contactSel = if (contactSel.containsAll(visibleContactIds)) emptySet() else visibleContactIds.toSet() },
                    actions = listOfNotNull(
                        dev.shiraken.aura.ui.common.SelectionAction(if (allStarred) AuraIcons.Star else AuraIcons.StarFilled, if (allStarred) "Unstar" else "Favourite") {
                            chosen.forEach { vm.setStarred(it.id, !allStarred) }
                            clearSelection()
                        },
                        dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Share, "Share") {
                            scope.launch {
                                val cards = chosen.mapNotNull { context.container.contacts.vcard(it.lookupKey) }
                                if (cards.isNotEmpty()) dev.shiraken.aura.ui.Actions.shareVCard(context, cards.joinToString("\n"), if (cards.size == 1) chosen.first().name else "${cards.size} contacts")
                            }
                        },
                        dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Lock, "Private") {
                            chosen.forEach { dev.shiraken.aura.data.ContactMeta.setPrivate(dev.shiraken.aura.data.ContactMeta.keyOf(it), true) }
                            android.widget.Toast.makeText(context, "${chosen.size} made private. Settings → Private contacts.", android.widget.Toast.LENGTH_LONG).show()
                            clearSelection()
                        },
                        if (contactSel.size >= 2) dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Merge, "Merge") { confirmSel = "merge" } else null,
                        dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Trash, "Delete", danger = true) { confirmSel = "delete" },
                    ),
                    modifier = bar,
                )
            } else {
                val chosen = visibleGroups.filter { it.key in callSel }
                val numbers = chosen.map { it.number }.filter { it.isNotBlank() }.distinctBy { PhoneFormat.normalize(it).takeLast(9) }
                dev.shiraken.aura.ui.common.SelectionBar(
                    backdrop = backdrop,
                    count = callSel.size,
                    allSelected = visibleGroups.isNotEmpty() && callSel.size == visibleGroups.size,
                    onClose = ::clearSelection,
                    onSelectAll = { callSel = if (callSel.size == visibleGroups.size) emptySet() else visibleGroups.map { it.key }.toSet() },
                    actions = listOfNotNull(
                        if (numbers.size == 1) dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Message, "Message") {
                            dev.shiraken.aura.ui.Actions.sms(context, numbers.first())
                        } else null,
                        if (numbers.isNotEmpty()) dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Clipboard, "Copy") {
                            dev.shiraken.aura.ui.Actions.copy(context, "Numbers", numbers.joinToString("\n"))
                        } else null,
                        if (numbers.isNotEmpty()) dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Block, "Block") {
                            numbers.forEach { vm.block(it) }
                            android.widget.Toast.makeText(context, if (numbers.size == 1) "Number blocked" else "${numbers.size} numbers blocked", android.widget.Toast.LENGTH_SHORT).show()
                            clearSelection()
                        } else null,
                        if (callSel.size == 1) dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.More, "More") {
                            recentsMenu = callSel.first(); clearSelection()
                        } else null,
                        dev.shiraken.aura.ui.common.SelectionAction(AuraIcons.Trash, "Delete", danger = true) { confirmSel = "deleteCalls" },
                    ),
                    modifier = bar,
                )
            }
        }

        // Bottom navigation + dial FAB
        AnimatedVisibility(
            !dialOpen && !selecting,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(motion.quick()) + slideInVertically(motion.soft<IntOffset>()) { it / 2 },
            exit = fadeOut(motion.quick()) + slideOutVertically(motion.quick<IntOffset>()) { it / 2 },
        ) {
            Row(
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomBar(
                    backdrop = backdrop,
                    selected = pager.targetPage,
                    onSelect = { i -> scope.launch { pager.animateScrollToPage(i, animationSpec = motion.soft()) } },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier
                        .size(64.dp)
                        .shadow(16.dp, CircleShape, ambientColor = c.accent, spotColor = c.accent)
                        .clip(CircleShape)
                        .glass(backdrop, CircleShape, tint = c.accent, tintAlpha = 0.84f)
                        .pressable(pressedScale = 0.88f, haptic = true) { dialOpen = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(AuraIcons.Keypad, tint = c.onAccent, size = 26.dp, description = "Open dial pad") }
            }
        }

        confirmSel?.let { what ->
            val n = if (what == "deleteCalls") callSel.size else contactSel.size
            dev.shiraken.aura.core.design.AuraDialog(
                title = when (what) {
                    "merge" -> "Merge $n contacts?"
                    "delete" -> if (n == 1) "Delete contact?" else "Delete $n contacts?"
                    else -> if (n == 1) "Delete from history?" else "Delete $n from history?"
                },
                onDismiss = { confirmSel = null },
                confirmText = if (what == "merge") "Merge" else "Delete",
                danger = what != "merge",
                onConfirm = {
                    when (what) {
                        "merge" -> vm.mergeContacts(contactSel.toList())
                        "delete" -> contacts.filter { it.id in contactSel }.forEach { vm.deleteContact(it.id, it.lookupKey) }
                        else -> vm.deleteCalls(visibleGroups.filter { it.key in callSel }.flatMap { g -> g.calls.map { it.id } })
                    }
                    confirmSel = null
                    clearSelection()
                },
            ) {
                Txt(
                    when (what) {
                        "merge" -> "They become one contact with all their numbers and details."
                        "delete" -> "They're removed from your phone and synced accounts. This can't be undone."
                        else -> "Those calls are removed from your call history."
                    },
                    color = c.textMuted,
                )
            }
        }

        // Dial pad: rendered in the window overlay layer, so it can blur the whole app beneath it
        // (header, lists, bar) instead of only the part recorded for the floating glass.
        val dialState = remember { MutableTransitionState(false) }
        dialState.targetState = dialOpen
        if (dialState.currentState || dialState.targetState) {
            Overlay {
                val root = rootBackdrop()
                AnimatedVisibility(dialState, enter = fadeIn(motion.quick()), exit = fadeOut(motion.quick())) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().backdropBlur(root, blur = 30.dp, tintAlpha = if (c.isDark) 0.5f else 0.55f).pressable(pressedScale = 1f, overlay = false) { dialOpen = false })
                        DialerPanel(
                            number = dialNumber,
                            onNumberChange = {
                                // A secret code with * or # opens private contacts as soon as it's typed.
                                if (it == settings.privateCode && dev.shiraken.aura.data.opensWhenTyped(it)) {
                                    dialNumber = ""
                                    dialOpen = false
                                    openPrivate()
                                } else if (dev.shiraken.aura.ui.dialer.SpecialCodes.handle(padContext, it, dev.shiraken.aura.BuildConfig.DEMO)) {
                                    // Phone secret code (*#*#…#*#*, *#06#, *#07#): runs as soon as it's typed.
                                    dialNumber = ""
                                } else dialNumber = it.take(40)
                            },
                            contacts = contacts,
                            calls = calls,
                            settings = settings,
                            onCall = {
                                // A numbers-only secret code opens private contacts on the call button.
                                if (PhoneFormat.dialable(it) == settings.privateCode) {
                                    dialNumber = ""
                                    dialOpen = false
                                    openPrivate()
                                } else if (dev.shiraken.aura.ui.dialer.SpecialCodes.handle(padContext, PhoneFormat.dialable(it), dev.shiraken.aura.BuildConfig.DEMO)) {
                                    dialNumber = ""
                                } else caller.call(it)
                            },
                            onOpenContact = { dialOpen = false; nav.navigate(Routes.contact(it)) },
                            onCreateContact = { dialOpen = false; nav.navigate(Routes.newContact(it)) },
                            onClose = { dialOpen = false },
                            backdrop = root,
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(top = 8.dp)
                                .animateEnterExit(
                                    enter = slideInVertically(motion.soft<IntOffset>()) { it / 3 },
                                    exit = slideOutVertically(motion.soft<IntOffset>()) { it / 2 },
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** Sets the height from a value read during layout, so animating it never recomposes. */
private fun Modifier.dynamicHeight(height: () -> androidx.compose.ui.unit.Dp): Modifier = layout { measurable, constraints ->
    val px = height().roundToPx()
    val placeable = measurable.measure(constraints.copy(minHeight = px, maxHeight = px))
    layout(placeable.width, px) { placeable.place(0, 0) }
}

@Composable
private fun HomeHeader(
    title: String,
    collapse: () -> Float,
    under: () -> Float,
    backdrop: GlassBackdrop,
    searching: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    searchFocus: FocusRequester,
    profileName: String,
    profilePhoto: String?,
    onSettings: () -> Unit,
    onProfile: () -> Unit,
) {
    val c = Aura.colors
    val motion = Aura.motion
    val collapsed by remember { derivedStateOf { collapse() > 0.6f } }
    Box(Modifier.fillMaxWidth()) {
        // Progressive frost: solid at the top, melting away at the bottom edge, so rows slide
        // behind the title and icons with no visible seam.
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = under(); compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val fade = 28.dp.toPx().coerceAtMost(size.height)
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black,
                            (size.height - fade) / size.height to Color.Black,
                            (size.height - fade / 2) / size.height to Color.Black.copy(alpha = 0.6f),
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
                .backdropBlur(backdrop, blur = 32.dp, tintAlpha = if (c.isDark) 0.78f else 0.8f, fallbackAlpha = 0.97f),
        )
        Column(
            Modifier
                .statusBarsPadding()
                .padding(start = 20.dp, end = 12.dp, top = 6.dp),
        ) {
            Row(
                Modifier.dynamicHeight { androidx.compose.ui.unit.lerp(56.dp, 46.dp, collapse()) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(
                    title,
                    style = Aura.type.headline,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            val s = androidx.compose.ui.util.lerp(1f, 0.64f, collapse())
                            scaleX = s; scaleY = s
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        },
                )
                val shrink: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
                    val k = androidx.compose.ui.util.lerp(1f, 0.86f, collapse())
                    scaleX = k; scaleY = k
                }
                Reveal(collapsed, enter = fadeIn(motion.quick()) + scaleIn(motion.bouncy()), exit = fadeOut(motion.quick()) + scaleOut(motion.quick())) {
                    IconButton(AuraIcons.Search, onClick = onSearch, description = "Search")
                }
                Reveal(searching, enter = fadeIn(motion.quick()) + scaleIn(motion.soft()), exit = fadeOut(motion.quick()) + scaleOut(motion.quick())) {
                    IconButton(AuraIcons.Close, onClick = onCloseSearch, description = "Close search")
                }
                IconButton(
                    AuraIcons.Sliders, onClick = onSettings, description = "Settings",
                    modifier = Modifier.graphicsLayer(shrink),
                )
                Spacer(Modifier.width(4.dp))
                Avatar(
                    profileName.ifBlank { null },
                    profilePhoto,
                    size = 38.dp,
                    modifier = Modifier
                        .graphicsLayer(shrink)
                        .pressable(pressedScale = 0.9f, onClick = onProfile),
                )
                Spacer(Modifier.width(8.dp))
            }
            Box(
                Modifier
                    .dynamicHeight { androidx.compose.ui.unit.lerp(68.dp, 0.dp, collapse()) }
                    .clipToBounds()
                    .graphicsLayer { alpha = (1f - collapse() * 1.6f).coerceIn(0f, 1f) },
            ) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    SearchField(query, onQuery, "Search contacts & numbers", modifier = Modifier.padding(end = 8.dp).focusRequester(searchFocus))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BottomBar(backdrop: GlassBackdrop, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Aura.colors
    val motion = Aura.motion
    BoxWithConstraints(
        modifier
            .height(64.dp)
            .shadow(18.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .clip(CircleShape)
            .glass(backdrop, CircleShape)
            .padding(6.dp),
    ) {
        val w = maxWidth / tabs.size
        val span = animateLiquidSpan(w * selected, w, "tab")
        Box(
            Modifier
                .fillMaxSize()
                .liquidIndicator(span)
                .clip(CircleShape)
                .glass(null, CircleShape, tint = c.accent, tintAlpha = if (c.isDark) 0.22f else 0.16f),
        )
        Row(Modifier.fillMaxSize()) {
            tabs.forEachIndexed { i, tab ->
                val isSel = i == selected
                val tint by animateColorAsState(if (isSel) c.accent else c.textMuted, motion.soft(), label = "tabTint")
                val scale by animateFloatAsState(if (isSel) 1.08f else 1f, motion.bouncy(), label = "tabScale")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .pressable(pressedScale = 0.9f, overlay = false, haptic = true) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (i == 0 && isSel) AuraIcons.StarFilled else tab.icon,
                        tint = tint,
                        size = 22.dp,
                        modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                        description = tab.title,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResults(query: String, contacts: List<Contact>, top: androidx.compose.ui.unit.Dp, onOpen: (Long) -> Unit, onCall: (String) -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val q = query.trim().lowercase()
    val digits = q.filter { it.isDigit() }
    val results = remember(q, contacts) {
        contacts.filter { ct ->
            ct.name.lowercase().contains(q) ||
                dev.shiraken.aura.data.ContactMeta.matches(ct, q) ||
                (digits.length >= 2 && ct.phones.any { PhoneFormat.normalize(it.number).contains(digits) })
        }
    }
    Box(Modifier.fillMaxSize().background(c.bg).imePadding()) {
        if (results.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = top)) {
                EmptyState(AuraIcons.Search, "No matches", "Nothing found for \"$query\"")
                if (digits.length >= 3) {
                    Row(
                        Modifier
                            .padding(horizontal = 24.dp)
                            .clip(CircleShape)
                            .background(c.successSoft)
                            .pressable { onCall(PhoneFormat.dialable(query)) }
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .align(Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AuraIcons.Phone, tint = c.success, size = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Txt("Call ${PhoneFormat.format(context, PhoneFormat.dialable(query))}", style = Aura.type.label, color = c.success)
                    }
                }
            }
        } else {
            LazyColumn(Modifier.bounceScroll(), contentPadding = PaddingValues(top = top, bottom = 24.dp), flingBehavior = glideFling()) {
                items(results, key = { it.id }) { ct ->
                    ContactRow(ct, onClick = { onOpen(ct.id) }, onCall = ct.primaryNumber?.let { n -> { onCall(n) } }, modifier = Modifier.animateItem())
                }
            }
        }
    }
}
