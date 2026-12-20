package dev.shiraken.aura.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class CallPhase { INCOMING, DIALING, CONNECTING, ACTIVE, HOLDING, ENDING, ENDED }

@Immutable
data class CallUi(
    val id: Int,
    val number: String,
    val name: String?,
    val photoUri: String?,
    val phase: CallPhase,
    val connectedAt: Long,
    val isConference: Boolean,
    val participants: Int,
    val canHold: Boolean,
    val canMerge: Boolean,
    val canSwap: Boolean,
    val disconnectReason: String?,
    /** For a conference: the people in it. */
    val members: List<Member> = emptyList(),
    /** The contact lookup finished, so [isContact] can be trusted (spam warnings wait for it). */
    val lookedUp: Boolean = true,
    val isContact: Boolean = false,
    /** The network reports the caller ID failed verification (STIR/SHAKEN, Android 11+). */
    val spoofed: Boolean = false,
    /** Both sides can do carrier video (ViLTE); [isVideo] once it's on. */
    val canVideo: Boolean = false,
    val isVideo: Boolean = false,
) {
    val title: String get() = name ?: number.ifBlank { "Unknown" }
}

@Immutable
data class Member(val number: String, val name: String?, val photoUri: String?) {
    val title: String get() = name ?: number
}

@Immutable
data class AudioUi(
    val muted: Boolean = false,
    val route: Int = CallAudioState.ROUTE_EARPIECE,
    val supported: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER,
    val bluetoothName: String? = null,
) {
    val hasBluetooth: Boolean get() = supported and CallAudioState.ROUTE_BLUETOOTH != 0
    val speaker: Boolean get() = route == CallAudioState.ROUTE_SPEAKER
}

@Immutable
data class CallerInfo(val name: String?, val photoUri: String?)

/** Process-wide call state, fed by [AuraInCallService] and observed by the call UI. */
object CallManager {
    private val ids = HashMap<Call, Int>()
    private var nextId = 1
    private val live = mutableListOf<Call>()
    private val callerInfo = HashMap<String, CallerInfo>()

    private val _calls = MutableStateFlow<List<CallUi>>(emptyList())
    val calls: StateFlow<List<CallUi>> = _calls.asStateFlow()

    private val _audio = MutableStateFlow(AudioUi())
    val audio: StateFlow<AudioUi> = _audio.asStateFlow()

    /** Last call that ended, kept briefly so the UI can show "Call ended". */
    private val _ended = MutableStateFlow<CallUi?>(null)
    val ended: StateFlow<CallUi?> = _ended.asStateFlow()

    internal var service: AuraInCallService? = null

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = publish()
        override fun onDetailsChanged(call: Call, details: Call.Details) = publish()
        override fun onChildrenChanged(call: Call, children: MutableList<Call>) = publish()
        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: MutableList<Call>) = publish()
        override fun onParentChanged(call: Call, parent: Call?) = publish()
        override fun onVideoCallChanged(call: Call, videoCall: InCallService.VideoCall?) = publish()
    }

    @Suppress("DEPRECATION")
    private fun Call.stateCompat(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) details.state else state

    internal fun add(call: Call) {
        ids.getOrPut(call) { nextId++ }
        live += call
        call.registerCallback(callback)
        _ended.value = null
        publish()
    }

    internal fun remove(call: Call) {
        call.unregisterCallback(callback)
        val ui = toUi(call)
        live -= call
        ids.remove(call)
        if (live.isEmpty()) _ended.value = ui.copy(phase = CallPhase.ENDED)
        publish()
    }

    internal fun setCallerInfo(number: String, info: CallerInfo) {
        callerInfo[number] = info
        publish()
    }

    internal fun setAudio(state: CallAudioState) {
        @Suppress("DEPRECATION")
        val bt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) state.activeBluetoothDevice else null
        @SuppressLint("MissingPermission")
        val btName = runCatching { bt?.name }.getOrNull()
        _audio.value = AudioUi(state.isMuted, state.route, state.supportedRouteMask, btName)
    }

    fun numberOf(call: Call): String = call.details?.handle?.schemeSpecificPart ?: ""

    fun clearEnded() { _ended.value = null }

    private fun phaseOf(call: Call): CallPhase = when (call.stateCompat()) {
        Call.STATE_RINGING -> CallPhase.INCOMING
        Call.STATE_DIALING, Call.STATE_SELECT_PHONE_ACCOUNT -> CallPhase.DIALING
        Call.STATE_CONNECTING, Call.STATE_NEW, Call.STATE_PULLING_CALL, Call.STATE_AUDIO_PROCESSING, Call.STATE_SIMULATED_RINGING -> CallPhase.CONNECTING
        Call.STATE_ACTIVE -> CallPhase.ACTIVE
        Call.STATE_HOLDING -> CallPhase.HOLDING
        Call.STATE_DISCONNECTING -> CallPhase.ENDING
        else -> CallPhase.ENDED
    }

    private fun toUi(call: Call): CallUi {
        val number = numberOf(call)
        val info = callerInfo[number]
        val details = call.details
        val presentationName = details?.callerDisplayName?.takeIf { it.isNotBlank() }
        val contactName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) details?.contactDisplayName else null
        val isConf = details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true
        val caps = details?.callCapabilities ?: 0
        return CallUi(
            id = ids[call] ?: 0,
            number = number,
            name = if (isConf) "Conference" else info?.name ?: contactName ?: presentationName,
            photoUri = info?.photoUri,
            phase = phaseOf(call),
            connectedAt = details?.connectTimeMillis?.takeIf { it > 0 } ?: 0L,
            isConference = isConf,
            participants = call.children.size,
            canHold = caps and Call.Details.CAPABILITY_HOLD != 0,
            canMerge = call.conferenceableCalls.isNotEmpty() || caps and Call.Details.CAPABILITY_MERGE_CONFERENCE != 0,
            canSwap = caps and Call.Details.CAPABILITY_SWAP_CONFERENCE != 0 || live.count { it.parent == null } > 1,
            disconnectReason = details?.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() },
            members = if (isConf) call.children.map { child ->
                val n = numberOf(child)
                val ci = callerInfo[n]
                Member(n, ci?.name ?: (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) child.details?.contactDisplayName else null), ci?.photoUri)
            } else emptyList(),
            lookedUp = number.isBlank() || callerInfo.containsKey(number),
            isContact = info?.name != null || contactName != null,
            spoofed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                details?.callerNumberVerificationStatus == android.telecom.Connection.VERIFICATION_STATUS_FAILED,
            canVideo = caps and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_BIDIRECTIONAL != 0 &&
                caps and Call.Details.CAPABILITY_SUPPORTS_VT_REMOTE_BIDIRECTIONAL != 0,
            isVideo = details != null && android.telecom.VideoProfile.isVideo(details.videoState),
        )
    }

    private fun publish() {
        // Children of a conference are represented by the conference call itself.
        _calls.update { live.filter { it.parent == null }.map(::toUi) + FakeCall.calls }
    }

    // --- Demo-build simulated calls ---
    internal fun publishFake() {
        if (FakeCall.active) _ended.value = null
        publish()
    }

    internal fun setFakeAudio(a: AudioUi) { _audio.value = a }

    internal fun endFake(ui: CallUi) {
        if (live.isEmpty() && !FakeCall.active) _ended.value = ui
        publish()
    }

    private fun find(id: Int): Call? = ids.entries.firstOrNull { it.value == id }?.key

    /** The call the UI should focus on: ringing first, then active, then anything else. */
    fun primary(list: List<CallUi>): CallUi? =
        list.firstOrNull { it.phase == CallPhase.INCOMING }
            ?: list.firstOrNull { it.phase == CallPhase.ACTIVE || it.phase == CallPhase.DIALING || it.phase == CallPhase.CONNECTING }
            ?: list.firstOrNull()

    /** Stops the ringtone and vibration of a ringing call without declining it. */
    fun silence(id: Int) { if (FakeCall.isFake(id)) FakeCall.silence(id) else service?.silence(id) }

    fun answer(id: Int) { if (FakeCall.isFake(id)) return FakeCall.answer(id); find(id)?.answer(VideoProfile.STATE_AUDIO_ONLY) }

    /**
     * Declines a ringing call and texts the caller [message]. Real calls use Telecom's own
     * "respond via message" (the phone sends the SMS; no SMS permission needed).
     */
    fun declineWithMessage(id: Int, message: String) {
        if (FakeCall.isFake(id)) return FakeCall.decline(id)
        val c = find(id) ?: return
        if (phaseOf(c) == CallPhase.INCOMING) c.reject(true, message) else c.disconnect()
    }

    fun decline(id: Int) {
        if (FakeCall.isFake(id)) return FakeCall.decline(id)
        val c = find(id) ?: return
        if (phaseOf(c) == CallPhase.INCOMING) c.reject(false, null) else c.disconnect()
    }

    fun hangup(id: Int) { if (FakeCall.isFake(id)) return FakeCall.hangup(id); find(id)?.disconnect() }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun toggleHold(id: Int) {
        if (FakeCall.isFake(id)) return FakeCall.toggleHold(id)
        // A conference is held and resumed as a whole.
        val c = find(id)?.let { it.parent ?: it } ?: return
        val resume = phaseOf(c) == CallPhase.HOLDING
        request(c, resume)
        // Some phones silently drop the first request (often resume): if nothing changed, ask again.
        main.postDelayed({
            if (c in live && (phaseOf(c) == CallPhase.HOLDING) == resume) request(c, resume)
        }, 1200)
    }

    private fun request(c: Call, resume: Boolean) {
        if (resume) {
            // Most phones refuse to resume while another call is live: hold that one first.
            live.filter { it.parent == null && it != c && phaseOf(it) == CallPhase.ACTIVE }.forEach { it.hold() }
            c.unhold()
        } else {
            c.hold()
        }
    }

    fun dtmf(id: Int, digit: Char) {
        if (FakeCall.isFake(id)) return
        val c = find(id) ?: return
        c.playDtmfTone(digit)
        c.stopDtmfTone()
    }

    fun merge(id: Int) {
        if (FakeCall.isFake(id)) return FakeCall.merge()
        val c = find(id) ?: return
        val other = c.conferenceableCalls.firstOrNull()
        if (other != null) c.conference(other) else c.mergeConference()
    }

    fun swap(id: Int) {
        if (FakeCall.isFake(id)) return FakeCall.swap()
        val c = find(id) ?: return
        if (c.details.can(Call.Details.CAPABILITY_SWAP_CONFERENCE)) {
            c.swapConference()
            return
        }
        // Two separate calls: put the active one on hold and resume the other.
        live.filter { it.parent == null }.firstOrNull { it != c && phaseOf(it) == CallPhase.HOLDING }?.unhold()
            ?: live.filter { it.parent == null }.firstOrNull { it != c }?.let { other ->
                if (phaseOf(c) == CallPhase.HOLDING) c.unhold() else other.unhold()
            }
    }

    /** The carrier video channel of a call, for the video surfaces. */
    fun videoCallOf(id: Int): InCallService.VideoCall? = if (FakeCall.isFake(id)) null else find(id)?.videoCall

    /** Asks the network to turn video on or off (the other side may decline). */
    fun requestVideo(id: Int, on: Boolean): Boolean {
        val vc = videoCallOf(id) ?: return false
        vc.sendSessionModifyRequest(
            android.telecom.VideoProfile(if (on) android.telecom.VideoProfile.STATE_BIDIRECTIONAL else android.telecom.VideoProfile.STATE_AUDIO_ONLY),
        )
        return true
    }

    fun setMuted(muted: Boolean) { if (FakeCall.active) return FakeCall.setMuted(muted); service?.setMuted(muted) }

    @Suppress("DEPRECATION")
    fun setRoute(route: Int) { if (FakeCall.active) return FakeCall.setRoute(route); service?.setAudioRoute(route) }
}

object TelecomHelper {
    fun isDefaultDialer(context: Context): Boolean {
        val rm = context.getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_DIALER) && rm.isRoleHeld(RoleManager.ROLE_DIALER)
    }

    fun roleRequestIntent(context: Context) =
        context.getSystemService(RoleManager::class.java)?.takeIf { it.isRoleAvailable(RoleManager.ROLE_DIALER) }
            ?.createRequestRoleIntent(RoleManager.ROLE_DIALER)

    data class Sim(val handle: PhoneAccountHandle, val label: String, val slot: Int)

    @SuppressLint("MissingPermission")
    fun sims(context: Context): List<Sim> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val tm = context.getSystemService(TelecomManager::class.java) ?: return emptyList()
        return runCatching {
            tm.callCapablePhoneAccounts.mapIndexed { i, h ->
                Sim(h, tm.getPhoneAccount(h)?.label?.toString() ?: "SIM ${i + 1}", i)
            }
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    fun needsSimChoice(context: Context): Boolean {
        val tm = context.getSystemService(TelecomManager::class.java) ?: return false
        if (sims(context).size < 2) return false
        return runCatching { tm.getDefaultOutgoingPhoneAccount("tel") == null }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun placeCall(context: Context, number: String, sim: PhoneAccountHandle? = null): Boolean {
        if (number.isBlank()) return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return false
        val tm = context.getSystemService(TelecomManager::class.java) ?: return false
        val extras = Bundle()
        if (sim != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim)
        return runCatching { tm.placeCall(Uri.fromParts("tel", number, null), extras); true }.getOrDefault(false)
    }

    /** User-set voicemail number from settings; blank means the carrier's. */
    @Volatile var customVoicemail: String = ""

    @SuppressLint("MissingPermission")
    fun voicemail(context: Context): Boolean {
        if (dev.shiraken.aura.BuildConfig.DEMO) { FakeCall.startOutgoing(context, customVoicemail.ifBlank { "Voicemail" }); return true }
        if (customVoicemail.isNotBlank()) return placeCall(context, customVoicemail)
        val tm = context.getSystemService(TelecomManager::class.java) ?: return false
        val number = runCatching { tm.getVoiceMailNumber(tm.getDefaultOutgoingPhoneAccount("tel") ?: return false) }.getOrNull()
        return if (!number.isNullOrBlank()) placeCall(context, number) else {
            runCatching { tm.placeCall(Uri.fromParts("voicemail", "", null), Bundle()); true }.getOrDefault(false)
        }
    }
}
