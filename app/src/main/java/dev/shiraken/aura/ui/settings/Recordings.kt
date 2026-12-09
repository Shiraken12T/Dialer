package dev.shiraken.aura.ui.settings

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.EmptyState
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.Reveal
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.Format
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.telecom.CallRecorder
import dev.shiraken.aura.telecom.Recording
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun RecordingsScreen(onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val items by produceState<List<Recording>?>(null, version) {
        value = withContext(Dispatchers.IO) { CallRecorder.list(context) }
    }
    var playing by remember { mutableStateOf<Recording?>(null) }
    var paused by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var confirm by remember { mutableStateOf<Recording?>(null) }
    val player = remember { mutableStateOf<MediaPlayer?>(null) }

    fun stop() {
        player.value?.release(); player.value = null
        playing = null; paused = false; progress = 0f
    }

    fun play(r: Recording) {
        if (playing == r) {
            val p = player.value ?: return
            if (p.isPlaying) { p.pause(); paused = true } else { p.start(); paused = false }
            return
        }
        stop()
        player.value = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(r.file.absolutePath)
                prepare()
                setOnCompletionListener { stop() }
                start()
            }
        }.getOrNull()
        if (player.value != null) playing = r
    }

    LaunchedEffect(playing, paused) {
        while (playing != null && !paused) {
            val p = player.value ?: break
            progress = runCatching { p.currentPosition.toFloat() / p.duration.coerceAtLeast(1) }.getOrDefault(0f)
            delay(100)
        }
    }
    DisposableEffect(Unit) { onDispose { stop() } }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Call recordings", onBack = onBack)
        val list = items
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyState(
                AuraIcons.Record,
                "No recordings yet",
                "Tap Record during a call, or turn on automatic recording in Settings. Recordings stay on this phone.",
                Modifier.fillMaxSize(),
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().bounceScroll().navigationBarsPadding(),
                flingBehavior = glideFling(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            ) {
                item {
                    Txt(
                        "Only you can hear these. Android limits apps to the microphone, so the other person is clearest when the call was on speaker.",
                        style = Aura.type.caption, color = c.textMuted,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp),
                    )
                }
                items(list, key = { it.file.name }) { r ->
                    val isPlaying = playing == r
                    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp).animateItem()) {
                        Column {
                            Row(
                                Modifier.fillMaxWidth().pressable(pressedScale = 0.985f) { play(r) }.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Avatar(r.name, null, size = 44.dp, seed = r.name ?: r.number)
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Txt(r.title, style = Aura.type.subtitle, maxLines = 1)
                                    Txt(
                                        listOfNotNull(
                                            if (r.name != null && r.number.isNotBlank()) PhoneFormat.format(context, r.number) else null,
                                            CallRecorder.displayDate(r.date),
                                            Format.duration(r.durationMs / 1000),
                                        ).joinToString(" · "),
                                        style = Aura.type.caption, color = c.textMuted, maxLines = 1,
                                    )
                                }
                                Box(
                                    Modifier.size(42.dp).clip(CircleShape).background(if (isPlaying) c.accent else c.accentSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(if (isPlaying && !paused) AuraIcons.Pause else AuraIcons.Play, tint = if (isPlaying) c.onAccent else c.accent, size = 18.dp)
                                }
                            }
                            Reveal(isPlaying) {
                                Column(Modifier.padding(start = 14.dp, end = 6.dp, bottom = 8.dp)) {
                                    val shown by animateFloatAsState(progress, Aura.motion.quick(), label = "progress")
                                    Box(Modifier.fillMaxWidth().padding(end = 8.dp).height(4.dp).clip(CircleShape).background(c.surfaceSunken)) {
                                        Box(Modifier.fillMaxWidth(shown).height(4.dp).clip(CircleShape).background(c.accent))
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Spacer(Modifier.weight(1f))
                                        IconButton(AuraIcons.Share, onClick = { share(context, r) }, tint = c.textMuted, size = 40.dp, iconSize = 19.dp, description = "Share")
                                        IconButton(AuraIcons.Trash, onClick = { confirm = r }, tint = c.danger, size = 40.dp, iconSize = 19.dp, description = "Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirm?.let { r ->
        AuraDialog(
            title = "Delete recording?",
            onDismiss = { confirm = null },
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                if (playing == r) stop()
                CallRecorder.delete(r)
                confirm = null
                version++
            },
        ) { Txt("The recording with ${r.title} will be removed from this phone. This can't be undone.", color = c.textMuted) }
    }
}

private fun share(context: android.content.Context, r: Recording) {
    val uri = runCatching { FileProvider.getUriForFile(context, "${context.packageName}.files", r.file) }.getOrNull() ?: return
    val send = Intent(Intent.ACTION_SEND)
        .setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, "Share recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
