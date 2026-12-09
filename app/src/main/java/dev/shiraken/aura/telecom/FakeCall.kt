package dev.shiraken.aura.telecom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.telecom.CallAudioState
import android.widget.Toast
import dev.shiraken.aura.DemoAudio
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.CallType
import dev.shiraken.aura.data.DemoData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Demo-build call simulator. No telephony is used: an outgoing call rings back, "connects", and a
 * recorded voice line plays as the other party. Several lines can run at once; they can be held,
 * swapped, and merged into a conference that grows one person at a time.
 */
object FakeCall {
    const val ID = -7
    private const val MAX_LINES = 5

    fun isFake(id: Int): Boolean = id <= ID

    private class Line(
        var ui: CallUi,
        val incoming: Boolean,
        var answered: Boolean = false,
        var job: Job? = null,
        var player: MediaPlayer? = null,
        var tone: ToneGenerator? = null,
        var ringer: Ringer? = null,
        val members: MutableList<Member> = mutableListOf(),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: Context
    private val lines = mutableListOf<Line>()
    private var nextId = ID
    private var pendingIncoming: Job? = null
    private var savedMode = AudioManager.MODE_NORMAL
    private var inCallAudio = false

    /** When a scheduled "call me" will ring (epoch ms), or null. */
    val scheduledAt = MutableStateFlow<Long?>(null)

    val calls: List<CallUi> get() = lines.map { it.ui }
    val active: Boolean get() = lines.isNotEmpty()

    private fun line(id: Int) = lines.firstOrNull { it.ui.id == id }

    private fun publish() {
        val connected = lines.count { it.ui.phase == CallPhase.ACTIVE || it.ui.phase == CallPhase.HOLDING }
        lines.forEach { l -> l.ui = l.ui.copy(canSwap = lines.size > 1, canMerge = connected > 1) }
        CallManager.publishFake()
    }

    private fun base(number: String, phase: CallPhase): CallUi {
        val contact = DemoData.findByNumber(number)
        return CallUi(
            id = nextId--, number = number, name = contact?.name, photoUri = contact?.photoUri, phase = phase,
            connectedAt = 0L, isConference = false, participants = 0, canHold = true, canMerge = false,
            canSwap = false, disconnectReason = null, isContact = contact != null,
        )
    }

    private fun busyWith(number: String) = lines.any { l ->
        PhoneFormat.same(l.ui.number, number) || l.members.any { PhoneFormat.same(it.number, number) }
    }

    fun startOutgoing(context: Context, number: String) {
        app = context.applicationContext
        if (lines.size >= MAX_LINES || lines.sumOf { maxOf(1, it.members.size) } >= MAX_LINES) {
            Toast.makeText(app, "Calls hold up to $MAX_LINES people — end one first", Toast.LENGTH_SHORT).show()
            return
        }
        if (busyWith(number)) {
            Toast.makeText(app, "Already on a call with that number", Toast.LENGTH_SHORT).show()
            return
        }
        lines.filter { it.ui.phase == CallPhase.ACTIVE }.forEach { hold(it) }
        val l = Line(base(number, CallPhase.DIALING), incoming = false)
        lines += l
        publish()
        CallActivity.launch(app)
        enterCallAudio()
        l.job = scope.launch {
            delay(900)
            if (DemoData.isBlocked(number)) { end(l, "Number is blocked"); return@launch }
            l.tone = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80) }.getOrNull()
            l.tone?.startTone(ToneGenerator.TONE_SUP_RINGTONE)
            delay(4200)
            l.tone?.stopTone()
            connect(l)
        }
    }

    /** [spoofed]: pretend the network flagged the caller ID as faked (to preview that warning). */
    fun startIncoming(context: Context, number: String, afterMs: Long = 2500, spoofed: Boolean = false) {
        app = context.applicationContext
        pendingIncoming?.cancel()
        scheduledAt.value = System.currentTimeMillis() + afterMs
        pendingIncoming = scope.launch {
            delay(afterMs)
            scheduledAt.value = null
            if (lines.size >= MAX_LINES || busyWith(number)) return@launch
            val waiting = lines.isNotEmpty()
            val l = Line(base(number, CallPhase.INCOMING).copy(spoofed = spoofed), incoming = true)
            lines += l
            publish()
            l.ringer = Ringer(app).also { it.start(waiting = waiting, number = number) }
            // Unlocked and outside Aura: the call rings in the island instead of taking over the screen.
            if (!IslandController.handlesIncoming(app) && !IslandController.systemHandlesIncoming(app)) CallActivity.launch(app)
            l.job = scope.launch {
                delay(30_000)
                if (l.ui.phase == CallPhase.INCOMING) end(l, null, missed = true)
            }
        }
    }

    fun cancelScheduled() { pendingIncoming?.cancel(); pendingIncoming = null; scheduledAt.value = null }

    fun answer(id: Int) {
        val l = line(id) ?: return
        if (l.ui.phase != CallPhase.INCOMING) return
        l.ringer?.stop(); l.ringer = null
        l.job?.cancel()
        enterCallAudio()
        connect(l)
    }

    private fun connect(l: Line) {
        if (l !in lines) return
        l.answered = true
        lines.filter { it !== l && it.ui.phase == CallPhase.ACTIVE }.forEach { hold(it) }
        l.ui = l.ui.copy(phase = CallPhase.ACTIVE, connectedAt = System.currentTimeMillis())
        publish()
        l.job = scope.launch {
            delay(600)
            val res = DemoAudio.voiceLine
            if (res == 0 || l !in lines) return@launch
            l.player = MediaPlayer.create(
                app, res,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                app.getSystemService(AudioManager::class.java)?.generateAudioSessionId() ?: 0,
            )?.apply {
                setOnCompletionListener {
                    scope.launch {
                        delay(1200)
                        if (l in lines) end(l, if (l.ui.isConference) "Conference ended" else "Caller hung up")
                    }
                }
                if (l.ui.phase == CallPhase.ACTIVE) start()
            }
        }
    }

    private fun hold(l: Line) {
        if (l.ui.phase != CallPhase.ACTIVE) return
        l.player?.takeIf { it.isPlaying }?.pause()
        l.ui = l.ui.copy(phase = CallPhase.HOLDING)
    }

    private fun resume(l: Line) {
        if (l.ui.phase != CallPhase.HOLDING) return
        lines.filter { it !== l && it.ui.phase == CallPhase.ACTIVE }.forEach { hold(it) }
        l.player?.start()
        l.ui = l.ui.copy(phase = CallPhase.ACTIVE)
    }

    fun hangup(id: Int) { line(id)?.let { end(it, null) } }

    fun silence(id: Int) { line(id)?.let { it.ringer?.stop(); it.ringer = null } }

    fun decline(id: Int) { line(id)?.let { end(it, null, declined = true) } }

    fun toggleHold(id: Int) {
        val l = line(id) ?: return
        when (l.ui.phase) {
            CallPhase.ACTIVE -> hold(l)
            CallPhase.HOLDING -> resume(l)
            else -> Unit
        }
        publish()
    }

    fun swap() {
        val active = lines.firstOrNull { it.ui.phase == CallPhase.ACTIVE }
        val held = lines.lastOrNull { it.ui.phase == CallPhase.HOLDING && it !== active } ?: return
        active?.let { hold(it) }
        resume(held)
        publish()
    }

    private fun memberOf(ui: CallUi) = Member(ui.number, ui.name, ui.photoUri)

    /** Merges every connected line into one conference; an existing conference stays the host. */
    fun merge() {
        val connected = lines.filter { it.ui.phase == CallPhase.ACTIVE || it.ui.phase == CallPhase.HOLDING }
        if (connected.size < 2) return
        val people = connected.sumOf { maxOf(1, it.members.size) }
        if (people > MAX_LINES) {
            Toast.makeText(app, "Conferences hold up to $MAX_LINES people", Toast.LENGTH_SHORT).show()
            return
        }
        val host = connected.firstOrNull { it.ui.isConference } ?: connected.first()
        if (host.members.isEmpty()) host.members += memberOf(host.ui)
        connected.filter { it !== host }.forEach { other ->
            other.job?.cancel(); other.player?.release(); other.player = null
            if (other.members.isNotEmpty()) host.members += other.members else host.members += memberOf(other.ui)
            lines.remove(other)
        }
        host.ui = host.ui.copy(
            name = "Conference", photoUri = null, isConference = true,
            participants = host.members.size, members = host.members.toList(),
        )
        if (host.ui.phase == CallPhase.HOLDING) resume(host)
        publish()
    }

    fun setMuted(muted: Boolean) {
        CallManager.setFakeAudio(CallManager.audio.value.copy(muted = muted))
    }

    fun setRoute(route: Int) {
        val am = app.getSystemService(AudioManager::class.java) ?: return
        val speaker = route == CallAudioState.ROUTE_SPEAKER
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (speaker) {
                am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
            } else {
                am.clearCommunicationDevice()
            }
        } else {
            legacySpeaker(am, speaker)
        }
        CallManager.setFakeAudio(CallManager.audio.value.copy(route = if (speaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE))
    }

    @Suppress("DEPRECATION")
    private fun legacySpeaker(am: AudioManager, on: Boolean) { am.isSpeakerphoneOn = on }

    private fun enterCallAudio() {
        if (inCallAudio) return
        val am = app.getSystemService(AudioManager::class.java) ?: return
        savedMode = am.mode
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        inCallAudio = true
        CallManager.setFakeAudio(AudioUi(muted = false, route = CallAudioState.ROUTE_EARPIECE))
    }

    private fun leaveCallAudio() {
        if (!inCallAudio) return
        val am = app.getSystemService(AudioManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.clearCommunicationDevice() else legacySpeaker(am, false)
        am.mode = savedMode
        inCallAudio = false
    }

    private fun end(l: Line, reason: String?, missed: Boolean = false, declined: Boolean = false) {
        if (l !in lines) return
        l.job?.cancel()
        l.ringer?.stop(); l.ringer = null
        l.tone?.stopTone(); l.tone?.release(); l.tone = null
        l.player?.release(); l.player = null
        lines.remove(l)
        val ui = l.ui
        val duration = if (ui.connectedAt > 0 && l.answered) (System.currentTimeMillis() - ui.connectedAt) / 1000 else 0
        val type = when {
            missed -> CallType.MISSED
            declined -> CallType.REJECTED
            l.incoming -> CallType.INCOMING
            else -> CallType.OUTGOING
        }
        l.members.map { it.number }.ifEmpty { listOf(ui.number) }.forEach { DemoData.addCall(it, type, duration) }
        if (lines.isEmpty()) leaveCallAudio()
        publish()
        CallManager.endFake(ui.copy(phase = CallPhase.ENDED, disconnectReason = reason))
    }
}
