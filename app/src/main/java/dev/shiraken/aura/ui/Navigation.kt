package dev.shiraken.aura.ui

import android.net.Uri
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.shiraken.aura.BuildConfig
import dev.shiraken.aura.DialRequest
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.ui.detail.DetailScreen
import dev.shiraken.aura.ui.editor.EditorScreen
import dev.shiraken.aura.ui.home.HomeScreen
import dev.shiraken.aura.ui.onboarding.OnboardingScreen
import dev.shiraken.aura.ui.onboarding.hasCorePermissions
import dev.shiraken.aura.ui.profile.ProfileScreen
import dev.shiraken.aura.ui.settings.BlockedScreen
import dev.shiraken.aura.ui.settings.SettingsScreen
import dev.shiraken.aura.ui.settings.SpeedDialScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val PROFILE = "profile"
    const val BLOCKED = "blocked"
    const val SPEED_DIAL = "speeddial"
    const val RECORDINGS = "recordings"
    const val VOICEMAIL = "voicemail"
    const val BACKUP = "backup"
    const val DUPLICATES = "duplicates"
    const val EMERGENCY = "emergency"
    const val QUICK_REPLIES = "quickreplies"
    const val CALL_BUTTONS = "callbuttons"
    const val PRIVATE = "private"
    const val REMINDERS = "reminders"
    fun contact(id: Long) = "detail?id=$id"
    fun number(number: String) = "detail?number=${Uri.encode(number)}"
    fun newContact(number: String? = null) = "edit" + (number?.let { "?number=${Uri.encode(it)}" } ?: "")
    fun editContact(id: Long) = "edit?id=$id"
}

@Composable
fun AppNavigation(settings: Settings, dialRequest: DialRequest?, onDialRequestConsumed: () -> Unit) {
    val vm: AppViewModel = viewModel()
    val context = LocalContext.current
    var permitted by remember { mutableStateOf(hasCorePermissions(context)) }

    if (!BuildConfig.DEMO && (!permitted || !settings.onboarded)) {
        OnboardingScreen(
            onDone = {
                permitted = hasCorePermissions(context)
                vm.refreshPermissions()
                vm.updateSettings { it.copy(onboarded = true, islandAsked = true) }
            },
        )
        return
    }

    val nav = rememberNavController()
    val motion = Aura.motion
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { slideInHorizontally(motion.soft<IntOffset>()) { it / 3 } + fadeIn(motion.quick()) },
        exitTransition = { slideOutHorizontally(motion.soft<IntOffset>()) { -it / 8 } + fadeOut(motion.quick()) },
        popEnterTransition = { slideInHorizontally(motion.soft<IntOffset>()) { -it / 8 } + fadeIn(motion.quick()) },
        popExitTransition = { slideOutHorizontally(motion.soft<IntOffset>()) { it / 3 } + fadeOut(motion.quick()) + scaleOut(spring(), targetScale = 0.96f) },
    ) {
        composable(Routes.HOME) {
            HomeScreen(vm = vm, settings = settings, nav = nav, dialRequest = dialRequest, onDialRequestConsumed = onDialRequestConsumed)
        }
        composable(
            "detail?id={id}&number={number}",
            arguments = listOf(
                navArgument("id") { type = NavType.LongType; defaultValue = -1L },
                navArgument("number") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val id = entry.arguments?.getLong("id")?.takeIf { it >= 0 }
            val number = entry.arguments?.getString("number")
            DetailScreen(vm = vm, contactId = id, number = number, nav = nav)
        }
        composable(
            "edit?id={id}&number={number}",
            arguments = listOf(
                navArgument("id") { type = NavType.LongType; defaultValue = -1L },
                navArgument("number") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val id = entry.arguments?.getLong("id")?.takeIf { it >= 0 }
            val number = entry.arguments?.getString("number")
            EditorScreen(contactId = id, prefillNumber = number, onDone = { savedId ->
                nav.popBackStack()
                if (id == null && savedId != null) nav.navigate(Routes.contact(savedId))
            }, onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) { SettingsScreen(vm = vm, settings = settings, nav = nav) }
        composable(Routes.PROFILE) { ProfileScreen(vm = vm, onBack = { nav.popBackStack() }) }
        composable(Routes.BLOCKED) { BlockedScreen(vm = vm, onBack = { nav.popBackStack() }) }
        composable(Routes.RECORDINGS) { dev.shiraken.aura.ui.settings.RecordingsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.DUPLICATES) { dev.shiraken.aura.ui.contacts.DuplicatesScreen(vm = vm, onOpen = { nav.navigate(Routes.contact(it)) }, onBack = { nav.popBackStack() }) }
        composable(Routes.BACKUP) { dev.shiraken.aura.ui.settings.BackupScreen(vm = vm, settings = settings, onBack = { nav.popBackStack() }) }
        composable(Routes.VOICEMAIL) { dev.shiraken.aura.ui.settings.VoicemailScreen(vm = vm, settings = settings, onBack = { nav.popBackStack() }) }
        composable(Routes.EMERGENCY) { dev.shiraken.aura.ui.settings.EmergencyScreen(vm = vm, settings = settings, onBack = { nav.popBackStack() }) }
        composable(Routes.PRIVATE) {
            val caller = LocalCaller.current
            dev.shiraken.aura.ui.contacts.PrivateContactsScreen(vm = vm, onOpen = { nav.navigate(Routes.contact(it)) }, onCall = { caller.call(it) }, onBack = { nav.popBackStack() })
        }
        composable(Routes.REMINDERS) { dev.shiraken.aura.ui.common.RemindersScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.CALL_BUTTONS) { dev.shiraken.aura.ui.settings.CallButtonsEditorScreen(vm = vm, settings = settings, onBack = { nav.popBackStack() }) }
        composable(Routes.QUICK_REPLIES) { dev.shiraken.aura.ui.settings.QuickRepliesScreen(vm = vm, settings = settings, onBack = { nav.popBackStack() }) }
        composable(Routes.SPEED_DIAL) { SpeedDialScreen(vm = vm, settings = settings, onBack = { nav.popBackStack() }) }
    }

    LaunchedEffect(dialRequest) {
        if (dialRequest != null && nav.currentDestination?.route != Routes.HOME) {
            nav.popBackStack(Routes.HOME, inclusive = false)
        }
    }

    // Asked once: the demo skips onboarding, and installs from before the island step never saw it.
    if (settings.island && !settings.islandAsked && !dev.shiraken.aura.telecom.IslandController.systemFor(context, settings.islandStyle) &&
        !dev.shiraken.aura.telecom.IslandController.canOverlay(context)
    ) {
        fun asked() = vm.updateSettings { it.copy(islandAsked = true) }
        dev.shiraken.aura.core.design.AuraDialog(
            title = "Keep calls in a pill",
            onDismiss = { asked() },
            confirmText = "Allow",
            onConfirm = {
                asked()
                runCatching { context.startActivity(dev.shiraken.aura.telecom.IslandController.permissionIntent(context)) }
            },
            dismissText = "Not now",
        ) {
            dev.shiraken.aura.core.design.Txt(
                "Dialer can show an ongoing call as a small pill at the top while you use other apps. " +
                    "On the next screen, turn on “Allow display over other apps” for Dialer.",
                style = Aura.type.body,
                color = Aura.colors.textMuted,
            )
        }
    }

    val offer by dev.shiraken.aura.update.Updater.prompt.collectAsStateWithLifecycle()
    offer?.let { r ->
        dev.shiraken.aura.core.design.AuraDialog(
            title = "Update available",
            onDismiss = { dev.shiraken.aura.update.Updater.prompt.value = null },
            confirmText = "Update",
            onConfirm = { dev.shiraken.aura.update.Updater.download(context, r) },
            dismissText = "Later",
        ) {
            dev.shiraken.aura.core.design.Txt(
                "Version ${r.version} is ready (you have ${dev.shiraken.aura.update.Updater.current})." +
                    (if (r.notes.isNotBlank()) "\n\n" + r.notes.take(600) else ""),
                style = Aura.type.body,
                color = Aura.colors.textMuted,
            )
            androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
            dev.shiraken.aura.core.design.AuraButton(
                "Skip this version",
                onClick = { dev.shiraken.aura.update.Updater.skip(context, r) },
                style = dev.shiraken.aura.core.design.ButtonStyle.Ghost,
            )
        }
    }
}
