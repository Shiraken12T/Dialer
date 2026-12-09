package dev.shiraken.aura

import android.content.Intent
import android.os.Bundle
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.shiraken.aura.core.design.pressable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.OverlayRoot
import dev.shiraken.aura.ui.AppNavigation
import dev.shiraken.aura.ui.AppThemed
import dev.shiraken.aura.ui.CallerHost
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** A number handed to us by a tel: link or DIAL intent, consumed by the dial pad. */
    private val dialRequest = MutableStateFlow<DialRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            AppThemed { settings ->
                val request by dialRequest.collectAsStateWithLifecycle()
                // During a call the island floats under the status bar: slide the app down to clear it.
                val islandSpace by androidx.compose.animation.core.animateDpAsState(
                    if (dev.shiraken.aura.telecom.IslandController.isShowing) dev.shiraken.aura.telecom.IslandGeometry.collapsedHeight + 8.dp else 0.dp,
                    Aura.motion.soft(), label = "island",
                )
                Box(Modifier.fillMaxSize().background(Aura.colors.bg)) {
                    Box(Modifier.fillMaxSize().padding(top = islandSpace.coerceAtLeast(0.dp))) { OverlayRoot {
                        CallerHost {
                            AppNavigation(
                                settings = settings,
                                dialRequest = request,
                                onDialRequestConsumed = { dialRequest.value = null },
                            )
                        }
                    } }
                    ReturnToCall()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The user may be back from granting "display over other apps".
        dev.shiraken.aura.telecom.IslandController.recheck()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                val number = if (intent.data?.scheme == "tel") intent.data?.schemeSpecificPart.orEmpty() else ""
                if (intent.type == CallLog.Calls.CONTENT_TYPE) {
                    dialRequest.value = DialRequest("", openPad = false, showRecents = true)
                } else {
                    dialRequest.value = DialRequest(number, openPad = true)
                }
            }
        }
    }
}

data class DialRequest(val number: String, val openPad: Boolean, val showRecents: Boolean = false, val nonce: Long = System.nanoTime())

/**
 * Inside Aura the floating island stays hidden; an ongoing call shows as a slim "return to call"
 * capsule at the bottom instead, springing in and out.
 */
@androidx.compose.runtime.Composable
private fun ReturnToCall() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val calls by dev.shiraken.aura.telecom.CallManager.calls.collectAsStateWithLifecycle()
    val call = dev.shiraken.aura.telecom.CallManager.primary(calls)?.takeIf { it.phase != dev.shiraken.aura.telecom.CallPhase.ENDED }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 92.dp), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
        androidx.compose.animation.AnimatedVisibility(
            visible = call != null && !dev.shiraken.aura.telecom.IslandController.isShowing,
            enter = androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(0.45f, 500f), 0.4f) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.scaleOut(targetScale = 0.6f) + androidx.compose.animation.fadeOut(),
        ) {
            val lastState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(call) }
            if (call != null) lastState.value = call
            val c = lastState.value ?: return@AnimatedVisibility
            val elapsed by androidx.compose.runtime.produceState(0L, c.connectedAt, c.phase) {
                while (c.phase == dev.shiraken.aura.telecom.CallPhase.ACTIVE && c.connectedAt > 0) {
                    value = (System.currentTimeMillis() - c.connectedAt) / 1000
                    kotlinx.coroutines.delay(1000)
                }
            }
            val green = androidx.compose.ui.graphics.Color(0xFF34E07A)
            androidx.compose.foundation.layout.Row(
                Modifier
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF1E2128), androidx.compose.ui.graphics.Color(0xFF07080A))))
                    .pressable(pressedScale = 0.9f, haptic = true) { dev.shiraken.aura.telecom.CallActivity.launchFromIsland(context) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(green))
                androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                dev.shiraken.aura.core.design.Txt(
                    when (c.phase) {
                        dev.shiraken.aura.telecom.CallPhase.INCOMING -> "Incoming · ${c.title}"
                        dev.shiraken.aura.telecom.CallPhase.ACTIVE -> "${c.title} · ${dev.shiraken.aura.core.util.Format.duration(elapsed)}"
                        dev.shiraken.aura.telecom.CallPhase.HOLDING -> "${c.title} · On hold"
                        else -> "Calling ${c.title}…"
                    },
                    style = Aura.type.label,
                    color = androidx.compose.ui.graphics.Color.White,
                    maxLines = 1,
                )
                androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                dev.shiraken.aura.core.design.Txt("Return", style = Aura.type.label, color = green)
            }
        }
    }
}

