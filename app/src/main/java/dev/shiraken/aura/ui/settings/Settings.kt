package dev.shiraken.aura.ui.settings

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.ColumnScope
import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.heightIn
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.SearchField

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.shiraken.aura.BuildConfigCompat
import dev.shiraken.aura.container
import dev.shiraken.aura.core.design.Accent
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.Reveal
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSwitch
import dev.shiraken.aura.core.design.AuraTextField
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.Chip
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SectionLabel
import dev.shiraken.aura.core.design.Segmented
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.ThemeMode
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.auraColors
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.perf.DisplayTuner
import dev.shiraken.aura.core.perf.MotionPref
import dev.shiraken.aura.core.perf.RefreshMode
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.data.StartTab
import dev.shiraken.aura.telecom.TelecomHelper
import dev.shiraken.aura.ui.AppViewModel
import dev.shiraken.aura.ui.Routes
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(vm: AppViewModel, settings: Settings, nav: NavController) {
    val c = Aura.colors
    val context = LocalContext.current
    val activity = context as? Activity
    val profile by vm.profile.collectAsStateWithLifecycle()
    val perf = remember { context.container.performance }
    var isDefault by remember { mutableStateOf(TelecomHelper.isDefaultDialer(context)) }
    val requestDefault = dev.shiraken.aura.ui.common.rememberDefaultDialerRequest { ok -> isDefault = ok }
    // Coming back from the system Default apps screen: re-check.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) isDefault = TelecomHelper.isDefaultDialer(context)
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }
    val rates = remember { activity?.let { DisplayTuner.supportedRates(it) }.orEmpty() }
    var currentRate by remember { mutableIntStateOf(activity?.let { DisplayTuner.currentRate(it) } ?: 60) }
    LaunchedEffect(settings.refresh) {
        // The panel switches modes asynchronously; sample it after it settles.
        repeat(3) {
            delay(350)
            activity?.let { currentRate = DisplayTuner.currentRate(it) }
        }
    }
    fun update(t: (Settings) -> Settings) { vm.updateSettings(t) }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Settings", onBack = { nav.popBackStack() })
        Column(
            Modifier
                .weight(1f)
                .bounceScroll()
                .verticalScroll(rememberScrollState(), flingBehavior = glideFling())
                .navigationBarsPadding()
                .padding(bottom = 40.dp),
        ) {
            // Profile
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(pressedScale = 0.985f) { nav.navigate(Routes.PROFILE) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(profile.name.ifBlank { null }, profile.photoPath, size = 56.dp, seed = "me")
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(profile.name.ifBlank { "Set up your profile" }, style = Aura.type.subtitle)
                        Txt(profile.phone.ifBlank { "Name, photo, number & QR card" }.let { if (profile.phone.isNotBlank()) PhoneFormat.format(context, it) else it }, style = Aura.type.caption, color = c.textMuted)
                    }
                    Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 20.dp)
                }
            }

            // Calls: who rings, and what the phone dials.
            SettingsGroup("Calls") {
                SettingRow(
                    "Default phone app",
                    subtitle = if (isDefault) "Dialer handles your calls" else "Tap to make Dialer your phone app",
                    icon = AuraIcons.Phone,
                    iconTint = if (isDefault) c.success else c.warning,
                    onClick = if (isDefault) null else requestDefault,
                    trailing = { if (isDefault) Icon(AuraIcons.Check, tint = c.success, size = 20.dp) else Chevron() },
                )
                RowDivider()
                NavRow("Speed dial", "${settings.speedDial.size} of 8 keys set", AuraIcons.Keypad) { nav.navigate(Routes.SPEED_DIAL) }
                RowDivider()
                NavRow("Voicemail", settings.voicemailNumber.ifBlank { "Carrier default" }, AuraIcons.Voicemail) { nav.navigate(Routes.VOICEMAIL) }
                RowDivider()
                NavRow("Blocked numbers", "Calls you never want to get", AuraIcons.Block, c.danger) { nav.navigate(Routes.BLOCKED) }
                RowDivider()
                NavRow("Emergency numbers", "For your country, plus your own", AuraIcons.Shield, c.danger) { nav.navigate(Routes.EMERGENCY) }
            }

            SettingsGroup("During calls") {
                ChoiceRow(
                    "Answer calls by",
                    null,
                    AuraIcons.PhoneFilled,
                    footnote = when (settings.answerStyle) {
                        dev.shiraken.aura.data.AnswerStyle.BUTTONS -> "Tap Answer or Decline."
                        dev.shiraken.aura.data.AnswerStyle.SWIPE_UP -> "Drag the middle button up to answer, down to decline."
                        dev.shiraken.aura.data.AnswerStyle.SWIPE_SIDE -> "Slide the button right to answer, left to decline."
                    },
                ) {
                    Segmented(dev.shiraken.aura.data.AnswerStyle.entries.toList(), settings.answerStyle, label = { it.label },
                        onSelect = { st -> update { it.copy(answerStyle = st) } })
                }
                RowDivider()
                val spamCount by dev.shiraken.aura.data.SpamList.numbers.collectAsStateWithLifecycle()
                ChoiceRow(
                    "Spam calls",
                    if (spamCount.isEmpty()) "Report spam from Recents or the call screen" else "${spamCount.size} numbers reported",
                    AuraIcons.Shield,
                    footnote = when (settings.spamAction) {
                        dev.shiraken.aura.data.SpamAction.WARN -> "Reported spam rings with a red warning."
                        dev.shiraken.aura.data.SpamAction.SILENCE -> "Reported spam shows on screen but doesn't ring."
                        dev.shiraken.aura.data.SpamAction.DECLINE -> "Reported spam is hung up on automatically. It still appears in Recents."
                    },
                ) {
                    Segmented(dev.shiraken.aura.data.SpamAction.entries.toList(), settings.spamAction, label = { it.label },
                        onSelect = { a -> update { it.copy(spamAction = a) } })
                }
                RowDivider()
                NavRow("Call screen buttons", "Move, swap or hide the buttons during a call", AuraIcons.Grid) { nav.navigate(Routes.CALL_BUTTONS) }
                RowDivider()
                NavRow("Quick replies", "${settings.quickReplies.size} messages for declining a call", AuraIcons.Message) { nav.navigate(Routes.QUICK_REPLIES) }
                RowDivider()
                SettingRow("Flash when ringing", subtitle = "Blink the camera flash for incoming calls", icon = AuraIcons.Zap,
                    trailing = { AuraSwitch(settings.ringFlash, { v -> update { it.copy(ringFlash = v) } }) })
                RowDivider()
                SettingRow("Call vibrations", subtitle = "A short buzz when your call is answered and when a call ends", icon = AuraIcons.Vibrate,
                    trailing = { AuraSwitch(settings.callBuzz, { v -> update { it.copy(callBuzz = v) } }) })
                RowDivider()
                SettingRow("Flip to silence", subtitle = "Turn a ringing phone face down to stop the ringing", icon = AuraIcons.Rotate,
                    trailing = { AuraSwitch(settings.flipToSilence, { v -> update { it.copy(flipToSilence = v) } }) })
                RowDivider()
                SettingRow("Raise to answer", subtitle = "Lift a ringing phone to your ear to answer", icon = AuraIcons.PhoneFilled,
                    trailing = { AuraSwitch(settings.raiseToAnswer, { v -> update { it.copy(raiseToAnswer = v) } }) })
                RowDivider()
                IslandRow(settings.island, settings.islandStyle, { v -> update { it.copy(island = v) } }, { st -> update { it.copy(islandStyle = st) } })
                RowDivider()
                SettingRow("Record calls automatically", subtitle = "No tone or message is played to the caller", icon = AuraIcons.Mic,
                    trailing = { AuraSwitch(settings.autoRecord, { v -> update { it.copy(autoRecord = v) } }) })
                RowDivider()
                NavRow("Call recordings", "Saved only on this phone", AuraIcons.Record, c.danger) { nav.navigate(Routes.RECORDINGS) }
                RowDivider()
                val openPrivate = dev.shiraken.aura.ui.contacts.rememberPrivateUnlock { nav.navigate(Routes.PRIVATE) }
                NavRow("Private contacts", "Hidden from lists and recents. Or dial ${settings.privateCode}", AuraIcons.Lock, onClick = openPrivate)
                RowDivider()
                NavRow("Call notifications", "Ringing and ongoing call alerts", AuraIcons.Info) {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    RowDivider()
                    NavRow("Full-screen incoming calls", "Show the call screen over the lock screen", AuraIcons.Monitor) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                    android.net.Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        }
                    }
                }
            }

            SettingsGroup("Sound & vibration") {
                SettingRow("Dial pad tones", subtitle = "Play a tone for each key", icon = AuraIcons.Music,
                    trailing = { AuraSwitch(settings.dialTones, { v -> update { it.copy(dialTones = v) } }) })
                RowDivider()
                SettingRow("Haptic feedback", subtitle = "Vibrate on taps and key presses", icon = AuraIcons.Vibrate,
                    trailing = { AuraSwitch(settings.haptics, { v -> update { it.copy(haptics = v) } }) })
            }

            SettingsGroup("Contacts & history") {
                NavRow("Backup & restore", "Google Drive backup, restore and sync", AuraIcons.Import) { nav.navigate(Routes.BACKUP) }
                RowDivider()
                NavRow("Merge duplicates", "Find contacts saved twice", AuraIcons.Merge) { nav.navigate(Routes.DUPLICATES) }
                RowDivider()
                SettingRow("Birthday reminders", subtitle = "A notification at 9 AM on a contact's birthday", icon = AuraIcons.Bell,
                    trailing = { AuraSwitch(settings.birthdayReminders, { v -> update { it.copy(birthdayReminders = v) } }) })
                RowDivider()
                val reminders by dev.shiraken.aura.data.CallReminders.list.collectAsStateWithLifecycle()
                NavRow("Call reminders", if (reminders.isEmpty()) "None scheduled" else "${reminders.size} upcoming", AuraIcons.Bell) { nav.navigate(Routes.REMINDERS) }

                RowDivider()
                SettingRow("Group similar calls", subtitle = "Collapse repeated calls from one number", icon = AuraIcons.Clock,
                    trailing = { AuraSwitch(settings.groupCalls, { v -> update { it.copy(groupCalls = v) } }) })
            }

            SettingsGroup("Appearance") {
                ChoiceRow("Theme", null, if (c.isDark) AuraIcons.Moon else AuraIcons.Sun) {
                    Segmented(
                        ThemeMode.entries.toList(), settings.theme,
                        label = { when (it) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" } },
                        onSelect = { m -> update { it.copy(theme = m) } },
                    )
                }
                AnimatedVisibility(c.isDark, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column {
                        RowDivider()
                        SettingRow("Pure black (AMOLED)", subtitle = "Saves power on OLED screens", icon = AuraIcons.Moon,
                            trailing = { AuraSwitch(settings.amoled, { v -> update { it.copy(amoled = v) } }) })
                    }
                }
                RowDivider()
                SettingRow("Accent colour", subtitle = settings.accent.label, icon = AuraIcons.Droplet)
                LazyRow(
                    modifier = Modifier.fillMaxWidth().bounceScroll(horizontal = true),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val accents = Accent.entries.filter { it != Accent.WALLPAPER || android.os.Build.VERSION.SDK_INT >= 31 }
                    items(accents) { a -> AccentSwatch(a, a == settings.accent) { update { it.copy(accent = a) } } }
                }
                RowDivider()
                ChoiceRow("Open app on", null, AuraIcons.Grid) {
                    Segmented(StartTab.entries.toList(), settings.startTab, label = { it.label }, onSelect = { t -> update { it.copy(startTab = t) } })
                }
            }

            SettingsGroup("Display & performance") {
                ChoiceRow(
                    "Refresh rate",
                    if (rates.size > 1) "Panel supports ${rates.joinToString(" · ")} Hz" else "Fixed ${rates.firstOrNull() ?: currentRate} Hz panel",
                    AuraIcons.Monitor,
                    trailing = {
                        Box(Modifier.clip(CircleShape).background(c.accentSoft).padding(horizontal = 10.dp, vertical = 4.dp)) {
                            Txt("$currentRate Hz", style = Aura.type.label, color = c.accent)
                        }
                    },
                    footnote = when (settings.refresh) {
                        RefreshMode.AUTO -> "Highest rate while in use, steps down in battery saver."
                        RefreshMode.HIGHEST -> "Always render at the panel's top rate for the smoothest motion."
                        RefreshMode.STANDARD -> "Locks to 60 Hz to save battery."
                    },
                ) {
                    Segmented(RefreshMode.entries.toList(), settings.refresh, label = { it.label }, onSelect = { m -> update { it.copy(refresh = m) } })
                }
                RowDivider()
                ChoiceRow(
                    "Animations",
                    perf.summary,
                    AuraIcons.Zap,
                    footnote = when (settings.motion) {
                        MotionPref.AUTO -> "Tuned to this device's processor and memory; reduced in battery saver."
                        MotionPref.FULL -> "Every spring and transition, all the time."
                        MotionPref.REDUCED -> "Shorter, calmer motion — lighter on the CPU."
                        MotionPref.OFF -> "Instant changes, no animation."
                    },
                ) {
                    Segmented(MotionPref.entries.toList(), settings.motion, label = { it.label }, onSelect = { m -> update { it.copy(motion = m) } })
                }
            }

            if (dev.shiraken.aura.BuildConfig.DEMO) {
                SectionLabel("Test calls")
                CallMeCard(vm, settings) { t -> update(t) }
            }

            SettingsGroup("About") {
                val update by dev.shiraken.aura.update.Updater.state.collectAsStateWithLifecycle()
                SettingRow(
                    "Dialer",
                    subtitle = "Version ${BuildConfigCompat.versionName(context)} · open source",
                    icon = AuraIcons.Info,
                    trailing = if (dev.shiraken.aura.update.Updater.supported) ({ UpdateButton(update) }) else null,
                )
                if (dev.shiraken.aura.update.Updater.supported) {
                    val status = when (val u = update) {
                        dev.shiraken.aura.update.UpdateState.Checking -> "Checking GitHub for updates…"
                        dev.shiraken.aura.update.UpdateState.UpToDate -> "You're on the latest version"
                        is dev.shiraken.aura.update.UpdateState.Available -> "Version ${u.release.version} is available"
                        is dev.shiraken.aura.update.UpdateState.Downloading -> "Downloading ${u.release.version}… ${(u.progress * 100).toInt()}%"
                        is dev.shiraken.aura.update.UpdateState.Ready -> "Downloaded — tap Install to finish"
                        is dev.shiraken.aura.update.UpdateState.Failed -> u.message
                        dev.shiraken.aura.update.UpdateState.Idle -> null
                    }
                    AnimatedVisibility(status != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Column(Modifier.padding(start = 68.dp, end = 16.dp, bottom = 14.dp)) {
                            Txt(status.orEmpty(), style = Aura.type.caption, color = if (update is dev.shiraken.aura.update.UpdateState.Failed) c.danger else c.textMuted)
                            val d = update as? dev.shiraken.aura.update.UpdateState.Downloading
                            if (d != null) {
                                Spacer(Modifier.height(8.dp))
                                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.surfaceHigh)) {
                                    Box(Modifier.fillMaxWidth(d.progress).height(4.dp).clip(CircleShape).background(c.accent))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Check → Update → Install, next to the version in About. */
@Composable
private fun UpdateButton(state: dev.shiraken.aura.update.UpdateState) {
    val context = LocalContext.current
    val u = dev.shiraken.aura.update.Updater
    when (state) {
        is dev.shiraken.aura.update.UpdateState.Available ->
            AuraButton("Update", onClick = { u.download(context, state.release) }, style = ButtonStyle.Primary)
        is dev.shiraken.aura.update.UpdateState.Ready ->
            AuraButton("Install", onClick = { u.install(context, state.file) }, style = ButtonStyle.Primary)
        is dev.shiraken.aura.update.UpdateState.Downloading, dev.shiraken.aura.update.UpdateState.Checking ->
            AuraButton("Wait…", onClick = {}, style = ButtonStyle.Tonal)
        else -> AuraButton("Check", onClick = { u.check() }, style = ButtonStyle.Tonal)
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title)
    Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), content = content)
}

/** Divider aligned with the row titles, past the icon tile. */
@Composable
private fun RowDivider() = Divider(inset = 68.dp)

@Composable
private fun Chevron() = Icon(AuraIcons.ChevronRight, tint = Aura.colors.textFaint, size = 20.dp)

/** A row that opens another screen. */
@Composable
private fun NavRow(title: String, subtitle: String, icon: ImageVector, tint: Color = Aura.colors.accent, onClick: () -> Unit) {
    SettingRow(title, subtitle = subtitle, icon = icon, iconTint = tint, onClick = onClick, trailing = { Chevron() })
}

/** A row header with its picker (and optional explanation) underneath. */
@Composable
private fun ChoiceRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    trailing: (@Composable () -> Unit)? = null,
    footnote: String? = null,
    picker: @Composable () -> Unit,
) {
    SettingRow(title, subtitle = subtitle, icon = icon, trailing = trailing)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        picker()
        if (footnote != null) {
            Spacer(Modifier.height(8.dp))
            Txt(footnote, style = Aura.type.caption, color = Aura.colors.textMuted)
        }
    }
}

@Composable
private fun AccentSwatch(accent: Accent, selected: Boolean, onClick: () -> Unit) {
    val c = Aura.colors
    val motion = Aura.motion
    val color = when {
        accent == Accent.WALLPAPER -> wallpaperPreview(c.isDark)
        c.isDark -> accent.dark
        else -> accent.light
    }
    val ring by animateDpAsState(if (selected) 3.dp else 0.dp, motion.bouncy(), label = "ring")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .border(ring, c.text, CircleShape)
                .padding(ring + 2.dp)
                .clip(CircleShape)
                .background(color)
                .pressable(pressedScale = 0.88f, overlay = false, haptic = true, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Reveal(selected, enter = fadeIn(), exit = fadeOut()) { Icon(AuraIcons.Check, tint = auraColors(c.isDark, false, color).onAccent, size = 18.dp) }
        }
        Spacer(Modifier.height(6.dp))
        Txt(accent.label, style = Aura.type.caption, color = if (selected) c.text else c.textMuted)
    }
}

@Composable
private fun wallpaperPreview(dark: Boolean): androidx.compose.ui.graphics.Color {
    val context = LocalContext.current
    return if (android.os.Build.VERSION.SDK_INT >= 31) {
        androidx.compose.ui.graphics.Color(context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600))
    } else if (dark) Accent.IRIS.dark else Accent.IRIS.light
}

@Composable
fun BlockedScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val available = remember { context.container.blocked.available() }
    var adding by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Blocked numbers", onBack = onBack) {
            if (available) IconButton(AuraIcons.Plus, onClick = { adding = true }, description = "Block a number")
        }
        when {
            !available -> EmptyState(AuraIcons.Shield, "Set Dialer as default phone app", "Android only lets the default phone app manage blocked numbers.")
            blocked.isEmpty() -> EmptyState(AuraIcons.Block, "No blocked numbers", "Calls and texts from numbers you block won't reach you.") {
                AuraButton("Block a number", onClick = { adding = true }, icon = AuraIcons.Plus)
            }
            else -> LazyColumn(Modifier.fillMaxSize().bounceScroll(), contentPadding = PaddingValues(bottom = 40.dp), flingBehavior = glideFling()) {
                items(blocked, key = { it.first }) { (_, number) ->
                    SettingRow(
                        PhoneFormat.format(context, number),
                        icon = AuraIcons.Block,
                        iconTint = c.danger,
                        modifier = Modifier.animateItem(),
                        trailing = { IconButton(AuraIcons.Close, onClick = { vm.unblock(number) }, tint = c.textMuted, description = "Unblock") },
                    )
                }
            }
        }
    }

    if (adding) {
        AuraDialog(
            title = "Block a number",
            onDismiss = { adding = false; input = "" },
            confirmText = "Block",
            danger = true,
            onConfirm = {
                if (input.isNotBlank()) vm.block(input.trim())
                adding = false
                input = ""
            },
        ) {
            AuraTextField(input, { input = it }, "Phone number", leading = AuraIcons.Phone, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        }
    }
}

@Composable
fun SpeedDialScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Int?>(null) }
    var typing by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Speed dial", onBack = onBack)
        Txt(
            "Long-press a key on the dial pad to call its number.",
            style = Aura.type.body, color = c.textMuted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
            (2..9).forEachIndexed { i, key ->
                if (i > 0) Divider(inset = 72.dp)
                val number = settings.speedDial[key]
                val name = number?.let { n -> contacts.firstOrNull { ct -> ct.phones.any { PhoneFormat.same(it.number, n) } }?.name }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(pressedScale = 0.985f) { editing = key; typing = false; input = number.orEmpty() }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(if (number != null) c.accent else c.surfaceHigh),
                        contentAlignment = Alignment.Center,
                    ) { Txt(key.toString(), style = Aura.type.subtitle, color = if (number != null) c.onAccent else c.textMuted) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(name ?: number?.let { PhoneFormat.format(context, it) } ?: "Not set", style = Aura.type.subtitle, color = if (number != null) c.text else c.textFaint)
                        if (name != null) Txt(PhoneFormat.format(context, number), style = Aura.type.caption, color = c.textMuted)
                    }
                    if (number != null) {
                        IconButton(AuraIcons.Close, onClick = { vm.updateSettings { it.copy(speedDial = it.speedDial - key) } }, tint = c.textMuted, size = 36.dp, iconSize = 18.dp, description = "Clear")
                    }
                }
            }
        }
    }

    fun assign(key: Int, raw: String) {
        val n = PhoneFormat.dialable(raw)
        vm.updateSettings { s -> s.copy(speedDial = if (n.isBlank()) s.speedDial - key else s.speedDial + (key to n)) }
    }

    // Pick a saved contact's number; typing one in is still there as the first option.
    editing?.takeIf { !typing }?.let { key ->
        var query by remember(key) { mutableStateOf("") }
        val options = remember(contacts, query) {
            val q = query.trim().lowercase()
            val digits = q.filter { it.isDigit() }
            contacts.flatMap { ct -> ct.phones.map { ct to it } }
                .filter { (ct, ph) -> q.isEmpty() || ct.name.lowercase().contains(q) || (digits.isNotEmpty() && ph.number.filter { it.isDigit() }.contains(digits)) }
                .distinctBy { (ct, ph) -> ct.id to PhoneFormat.normalize(ph.number) }
        }
        AuraSheet(onDismiss = { editing = null }, title = "Speed dial $key") { dismiss ->
            SearchField(query, { query = it }, "Search contacts", modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            SettingRow("Enter a number", icon = AuraIcons.Keypad, onClick = { typing = true; input = settings.speedDial[key].orEmpty() },
                trailing = { Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 20.dp) })
            Divider()
            Column(Modifier.heightIn(max = 460.dp).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling())) {
                if (options.isEmpty()) {
                    Txt(if (contacts.isEmpty()) "No contacts with phone numbers" else "No matches", style = Aura.type.caption, color = c.textMuted,
                        modifier = Modifier.padding(20.dp))
                }
                options.forEach { (ct, ph) ->
                    val current = settings.speedDial[key]?.let { PhoneFormat.same(it, ph.number) } == true
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(pressedScale = 0.985f) { assign(key, ph.number); dismiss() }
                            .padding(horizontal = 20.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(ct.name, ct.photoUri, size = 38.dp, seed = ct.name)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Txt(ct.name, style = Aura.type.subtitle, maxLines = 1)
                            Txt(
                                listOf(ph.label, PhoneFormat.format(context, ph.number)).filter { it.isNotBlank() }.joinToString(" · "),
                                style = Aura.type.caption, color = c.textMuted, maxLines = 1,
                            )
                        }
                        if (current) Icon(AuraIcons.Check, tint = c.accent)
                    }
                }
            }
        }
    }

    editing?.takeIf { typing }?.let { key ->
        AuraDialog(
            title = "Speed dial $key",
            onDismiss = { editing = null; typing = false },
            confirmText = "Save",
            onConfirm = {
                assign(key, input)
                editing = null
                typing = false
            },
        ) {
            AuraTextField(input, { input = it }, "Phone number", leading = AuraIcons.Phone, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        }
    }
}


/** Demo build: schedule a simulated incoming call so the ringing, lock-screen and island UI can be tried. */
@Composable
private fun CallMeCard(vm: AppViewModel, settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val scheduledAt by dev.shiraken.aura.telecom.FakeCall.scheduledAt.collectAsStateWithLifecycle()
    var callerId by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf(false) }
    val caller = contacts.firstOrNull { it.id == callerId }
    val delays = listOf(3, 5, 10, 30, 60)
    val remaining by produceState(0L, scheduledAt) {
        val at = scheduledAt
        if (at == null) { value = 0; return@produceState }
        while (true) {
            value = ((at - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
            if (value <= 0) break
            delay(200)
        }
    }
    var scenario by rememberSaveable { mutableStateOf(TestCaller.CONTACT) }
    val schedule = {
        val number = when (scenario) {
            TestCaller.CONTACT -> caller?.primaryNumber ?: contacts.filter { it.primaryNumber != null }.randomOrNull()?.primaryNumber ?: "+1 202-555-0188"
            else -> scenario.number
        }
        when (scenario) {
            TestCaller.SPAM -> dev.shiraken.aura.data.SpamList.report(number, true)
            // Two earlier missed calls today, so this one is the third.
            TestCaller.REPEATED -> repeat(2) { dev.shiraken.aura.data.DemoData.addCall(number, dev.shiraken.aura.data.CallType.MISSED, 0) }
            else -> Unit
        }
        dev.shiraken.aura.telecom.FakeCall.startIncoming(context, number, settings.callMeDelay * 1000L, spoofed = scenario == TestCaller.FAKED)
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { schedule() }

    Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AuraIcons.Timer, tint = c.accent, size = 20.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Txt("Ring after", style = Aura.type.subtitle)
                    Txt("Lock the phone or open another app — the call still arrives.", style = Aura.type.caption, color = c.textMuted)
                }
            }
            Spacer(Modifier.height(12.dp))
            Segmented(delays, settings.callMeDelay.takeIf { it in delays } ?: 5, label = { if (it < 60) "${it}s" else "1m" }, onSelect = { d -> update { it.copy(callMeDelay = d) } })
        }
        Divider(inset = 68.dp)
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AuraIcons.Shield, tint = c.accent, size = 20.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Txt("Ring as", style = Aura.type.subtitle)
                    Txt(scenario.hint, style = Aura.type.caption, color = c.textMuted)
                }
            }
            Spacer(Modifier.height(12.dp))
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TestCaller.entries.forEach { t -> Chip(t.label, scenario == t, { scenario = t }) }
            }
        }
        if (scenario == TestCaller.CONTACT) {
            Divider(inset = 68.dp)
            SettingRow(
                "Caller",
                subtitle = caller?.name ?: "Random demo contact",
                icon = AuraIcons.User,
                onClick = { picking = true },
                trailing = { Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 20.dp) },
            )
        }
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            val counting = scheduledAt != null
            AuraButton(
                if (counting) "Ringing in ${remaining}s · tap to cancel" else "Call me",
                icon = if (counting) AuraIcons.Close else AuraIcons.PhoneFilled,
                style = if (counting) ButtonStyle.Tonal else ButtonStyle.Success,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (counting) {
                        dev.shiraken.aura.telecom.FakeCall.cancelScheduled()
                    } else if (android.os.Build.VERSION.SDK_INT >= 33 &&
                        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        // The ringing notification is what brings the call screen up over other apps.
                        notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        schedule()
                    }
                },
            )
        }
    }

    if (picking) {
        AuraSheet(onDismiss = { picking = false }, title = "Who calls you?") { dismiss ->
            Column(Modifier.heightIn(max = 480.dp).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling())) {
                SettingRow("Random demo contact", icon = AuraIcons.Users, onClick = { callerId = null; dismiss() },
                    trailing = { if (callerId == null) Icon(AuraIcons.Check, tint = c.accent) })
                contacts.filter { it.primaryNumber != null }.forEach { ct ->
                    Row(
                        Modifier.fillMaxWidth().pressable(pressedScale = 0.985f) { callerId = ct.id; dismiss() }.padding(horizontal = 20.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(ct.name, ct.photoUri, size = 36.dp, seed = ct.name)
                        Spacer(Modifier.width(14.dp))
                        Txt(ct.name, style = Aura.type.subtitle, modifier = Modifier.weight(1f))
                        if (ct.id == callerId) Icon(AuraIcons.Check, tint = c.accent)
                    }
                }
            }
        }
    }
}

/**
 * Call island toggle plus which island shows the call: the phone's own (Live Updates, Live
 * Alerts, HyperIsland) or Aura's pill. Aura's needs "display over other apps".
 */
@Composable
private fun IslandRow(
    enabled: Boolean,
    style: dev.shiraken.aura.data.IslandStyle,
    onChange: (Boolean) -> Unit,
    onStyle: (dev.shiraken.aura.data.IslandStyle) -> Unit,
) {
    val c = Aura.colors
    val context = LocalContext.current
    val ctl = dev.shiraken.aura.telecom.IslandController
    val systemName = remember { dev.shiraken.aura.telecom.SystemIsland.name(context) }
    val system = ctl.systemFor(context, style)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ctl.canOverlay(context)) }
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                granted = ctl.canOverlay(context)
                ctl.recheck()
            }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }
    val needsPermission = enabled && !system && !granted
    SettingRow(
        "Call island",
        subtitle = when {
            !enabled -> "Off"
            system -> "Using your phone's ${systemName ?: "own call island"}"
            granted -> "Dialer's live pill at the top while you use other apps"
            else -> "Tap to allow “display over other apps”"
        },
        icon = AuraIcons.Layers,
        iconTint = if (needsPermission) c.warning else c.accent,
        onClick = if (needsPermission) ({ runCatching { context.startActivity(ctl.permissionIntent(context)) } }) else null,
        trailing = {
            AuraSwitch(enabled, { v ->
                onChange(v)
                if (v && !system && !granted) runCatching { context.startActivity(ctl.permissionIntent(context)) }
            })
        },
    )
    AnimatedVisibility(enabled, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(Modifier.padding(start = 68.dp, end = 16.dp, bottom = 14.dp)) {
            Segmented(
                dev.shiraken.aura.data.IslandStyle.entries.toList(), style,
                label = { it.label },
                onSelect = { st ->
                    onStyle(st)
                    if (!ctl.systemFor(context, st) && !granted) runCatching { context.startActivity(ctl.permissionIntent(context)) }
                },
            )
            Spacer(Modifier.height(8.dp))
            Txt(
                when {
                    systemName != null -> "This phone has $systemName. Auto uses it; Dialer draws its own pill instead."
                    style == dev.shiraken.aura.data.IslandStyle.SYSTEM -> "No built-in call island found on this phone; the call shows in the status bar and notification."
                    else -> "No built-in call island found on this phone, so Auto uses Dialer's pill."
                },
                style = Aura.type.caption, color = c.textMuted,
            )
        }
    }
}

/** Demo test callers, one per call-screen warning. Numbers are made up and not in the demo contacts. */
private enum class TestCaller(val label: String, val number: String, val hint: String) {
    CONTACT("Contact", "", "A saved contact: no warnings"),
    SPAM("Spam", "+91 98100 77123", "A number you reported as spam (red warning)"),
    FAKED("Faked ID", "+91 99880 45621", "The network says the caller ID is faked"),
    BANK("Bank", "1600 123 456", "A bank calling (green). Shows with an Indian SIM or region"),
    TELEMARKETING("Telemarketing", "140 456 7890", "A promotional call. Shows with an Indian SIM or region"),
    INTERNATIONAL("International", "+44 7700 900123", "A call from another country"),
    HIDDEN("Hidden", "", "The caller hid their number"),
    REPEATED("Repeated", "+91 97300 11845", "An unknown number calling for the third time today"),
}
