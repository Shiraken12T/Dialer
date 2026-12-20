package dev.shiraken.aura.telecom

import android.Manifest
import dev.shiraken.aura.container
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import dev.shiraken.aura.AuraApp
import dev.shiraken.aura.R
import dev.shiraken.aura.core.util.PhoneFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AuraInCallService : InCallService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var ringer: Ringer
    /** The ringing call the user silenced (flip to silence); stays quiet until it stops ringing. */
    private var silenced: Int? = null

    override fun onCreate() {
        super.onCreate()
        CallManager.service = this
        ringer = Ringer(this)
        scope.launch {
            CallManager.calls.collect { calls ->
                // Notifications and the call island are driven app-wide by CallSurfaces.
                val ringing = calls.firstOrNull { it.phase == CallPhase.INCOMING }
                if (ringing != null && (ringing.id == silenced || CallGestures.quietSpam(ringing.number))) {
                    ringer.stop()
                } else if (ringing != null) {
                    silenced = null
                    ringer.start(waiting = calls.any { it.phase == CallPhase.ACTIVE || it.phase == CallPhase.HOLDING }, number = ringing.number)
                } else {
                    silenced = null
                    ringer.stop()
                }
            }
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.add(call)
        val number = CallManager.numberOf(call)
        scope.launch {
            val contact = (application as AuraApp).container.contacts.findByNumber(number)
            CallManager.setCallerInfo(number, CallerInfo(contact?.name, contact?.photoUri))
        }
        @Suppress("DEPRECATION")
        val ringing = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else call.state) == Call.STATE_RINGING
        // A number you reported as spam, with "Decline" chosen: hang up before it ever shows.
        if (ringing && CallGestures.spamAction == dev.shiraken.aura.data.SpamAction.DECLINE && dev.shiraken.aura.data.SpamList.isSpam(number)) {
            call.reject(false, null)
            return
        }
        // Open the call screen ourselves instead of relying only on the full-screen notification:
        // that never shows if notifications or full-screen intents are denied, or the OEM blocks it.
        // A ringing call stays in the island only when the island can actually show it.
        if (!ringing || !(IslandController.handlesIncoming(this) || IslandController.systemHandlesIncoming(this))) CallActivity.launch(this)
    }

    /** Telecom asks us to show the call UI again (e.g. the user tapped the status-bar call chip). */
    override fun onBringToForeground(showDialpad: Boolean) {
        super.onBringToForeground(showDialpad)
        if (showDialpad) CallActivity.keypadRequest.value = true
        CallActivity.launch(this)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        CallManager.remove(call)
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        @Suppress("DEPRECATION")
        super.onCallAudioStateChanged(audioState)
        CallManager.setAudio(audioState)
    }

    fun silence(id: Int) {
        silenced = id
        ringer.stop()
    }

    override fun onSilenceRinger() {
        super.onSilenceRinger()
        ringer.stop()
    }

    override fun onDestroy() {
        ringer.stop()
        scope.cancel()
        if (CallManager.service === this) CallManager.service = null
        super.onDestroy()
    }
}

/** Plays the ringtone and vibration pattern, honouring the phone's ringer mode. */
class Ringer(private val context: Context) {
    private var ringtone: Ringtone? = null
    private var vibrating = false
    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Vibrator::class.java)
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val flasher = Flasher(context)
    private var pattern: LongArray = LongArray(0)
    private val revibrate = object : Runnable {
        override fun run() {
            // Some phones (OxygenOS, HyperOS) cut a repeating vibration when the screen turns on or the
            // call screen opens: play one round at a time and start the next one ourselves.
            if (!vibrating) return
            buzz(pattern)
            main.postDelayed(this, pattern.sum())
        }
    }

    /**
     * The power button silences a ringing call. Android tells the phone app through onSilenceRinger,
     * but some phones skip that when the app plays its own ringtone, so the screen turning off is
     * caught too. It's ignored once the screen could have timed out on its own.
     */
    private var ringStartedAt = 0L
    private var screenReceiver: android.content.BroadcastReceiver? = null

    private fun watchPowerButton() {
        if (screenReceiver != null) return
        ringStartedAt = android.os.SystemClock.elapsedRealtime()
        val timeout = runCatching { android.provider.Settings.System.getLong(context.contentResolver, android.provider.Settings.System.SCREEN_OFF_TIMEOUT) }.getOrDefault(30_000L)
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) {
                if (android.os.SystemClock.elapsedRealtime() - ringStartedAt >= timeout - 500) return
                CallManager.calls.value.firstOrNull { it.phase == CallPhase.INCOMING }?.let { CallManager.silence(it.id) } ?: stop()
            }
        }
        runCatching { context.registerReceiver(r, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF)) }
        screenReceiver = r
    }

    fun start(waiting: Boolean, number: String = "") {
        if (ringtone?.isPlaying == true || vibrating) return
        if (!waiting) watchPowerButton()
        if (flash && !waiting) flasher.start()
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val mode = am.ringerMode
        if (mode == AudioManager.RINGER_MODE_SILENT) return
        // A contact's own ringtone wins; "silent" means vibrate only.
        val custom = runCatching { context.container.contacts.ringtoneFor(number) }.getOrNull()
        if (!waiting && mode == AudioManager.RINGER_MODE_NORMAL && custom != "silent") {
            val uri = custom?.let { android.net.Uri.parse(it) }
                ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                runCatching { play() }
            }
        }
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        pattern = if (waiting) longArrayOf(0, 120, 120, 120, 2000) else longArrayOf(0, 800, 600, 800, 1400)
        vibrating = true
        main.removeCallbacks(revibrate)
        revibrate.run()
    }

    private fun buzz(p: LongArray) {
        val v = vibrator ?: return
        // Full strength in vibrate mode: it's the only thing telling you the phone is ringing.
        val effect = if (v.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(p, IntArray(p.size) { i -> if (i % 2 == 1) 255 else 0 }, -1)
        } else VibrationEffect.createWaveform(p, -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_RINGTONE))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
        }
    }

    fun stop() {
        ringtone?.stop()
        ringtone = null
        main.removeCallbacks(revibrate)
        if (vibrating) vibrator?.cancel()
        vibrating = false
        flasher.stop()
        screenReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        screenReceiver = null
    }

    companion object {
        /** Settings > Flash when ringing (mirrored from settings by CallSurfaces). */
        @Volatile var flash = false
    }
}

/** Blinks the camera flash while a call rings. Needs no permission. */
class Flasher(private val context: Context) {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val cm by lazy { context.getSystemService(android.hardware.camera2.CameraManager::class.java) }
    private val torchId: String? by lazy {
        runCatching {
            cm?.cameraIdList?.firstOrNull {
                cm?.getCameraCharacteristics(it)?.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }
    private var running = false
    private var step = 0
    // on, off, on, long pause
    private val timings = longArrayOf(120, 120, 120, 700)
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            set(step % 4 == 0 || step % 4 == 2)
            main.postDelayed(this, timings[step % 4])
            step++
        }
    }

    fun start() {
        if (running || torchId == null) return
        running = true
        step = 0
        tick.run()
    }

    fun stop() {
        if (!running) return
        running = false
        main.removeCallbacks(tick)
        set(false)
    }

    private fun set(on: Boolean) { runCatching { cm?.setTorchMode(torchId!!, on) } }
}

/** Short buzzes for call status: answered, ended. */
object CallBuzz {
    @Volatile var enabled = true

    fun connected(context: Context) = buzz(context, longArrayOf(0, 60, 80, 60))
    fun ended(context: Context) = buzz(context, longArrayOf(0, 140))

    private fun buzz(context: Context, p: LongArray) {
        if (!enabled) return
        val am = context.getSystemService(AudioManager::class.java)
        if (am?.ringerMode == AudioManager.RINGER_MODE_SILENT) return
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Vibrator::class.java)
        if (v?.hasVibrator() != true) return
        val effect = VibrationEffect.createWaveform(p, -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST))
        else v.vibrate(effect)
    }
}

class CallNotifier(private val context: Context) {
    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        nm.createNotificationChannel(
            NotificationChannel(CH_INCOMING, context.getString(R.string.channel_incoming), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // the Ringer plays the ringtone
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, context.getString(R.string.channel_ongoing), NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
    }

    private fun canNotify() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun action(action: String, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, action.hashCode() * 31 + id,
        Intent(context, CallActionReceiver::class.java).setAction(action).putExtra(CallActionReceiver.EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openCall(): PendingIntent = PendingIntent.getActivity(
        context, 7, CallActivity.intent(context), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // Answer goes straight to the activity (no broadcast trampoline, which Android 12+ blocks).
    private fun answerIntent(id: Int): PendingIntent = PendingIntent.getActivity(
        context, 8 + id, CallActivity.intent(context).putExtra(CallActivity.EXTRA_ANSWER, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Unlocked: answer in place, leaving whatever app is open on screen (the island or the ongoing
     * notification takes over). Locked: open the call screen.
     */
    private fun answerAction(id: Int): PendingIntent =
        if (context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false && (IslandController.canShow(context) || IslandController.usesSystem(context))) action(CallActionReceiver.ANSWER, id)
        else answerIntent(id)

    @SuppressLint("MissingPermission")
    private var last: Triple<CallUi?, Boolean, Boolean>? = null

    /** Re-posts the ongoing notification so its Mute button follows the mic state. */
    fun refresh() { last?.let { (c, r, q) -> update(c, r, q) } }

    fun update(call: CallUi?, ringing: Boolean, quiet: Boolean = false) {
        last = Triple(call, ringing, quiet)
        if (call == null || call.phase == CallPhase.ENDED) { cancel(); return }
        if (!canNotify()) return
        val title = call.title
        val number = PhoneFormat.format(context, call.number)
        val person = Person.Builder().setName(title).setImportant(true).build()
        if (ringing && call.phase == CallPhase.INCOMING) {
            nm.cancel(ID_ONGOING)
            // Quiet: the island is showing the ringing call, so no heads-up or full-screen launch.
            val n = NotificationCompat.Builder(context, if (quiet) CH_ONGOING else CH_INCOMING)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(title)
                .setContentText(if (call.name != null) number else "Incoming call")
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(if (quiet) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .setOnlyAlertOnce(quiet)
                .setContentIntent(openCall())
                .apply { if (!quiet) setFullScreenIntent(openCall(), true) }
                .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, action(CallActionReceiver.DECLINE, call.id), answerAction(call.id)))
                .build()
            nm.notify(ID_INCOMING, n)
        } else {
            nm.cancel(ID_INCOMING)
            val status = when (call.phase) {
                CallPhase.DIALING, CallPhase.CONNECTING -> "Calling…"
                CallPhase.HOLDING -> "On hold"
                else -> "Ongoing call"
            }
            val b = NotificationCompat.Builder(context, CH_ONGOING)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(title)
                .setContentText(status)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openCall())
                .addAction(0, "Hang up", action(CallActionReceiver.HANGUP, call.id))
                .apply { extraActions(call).forEach { (label, pi) -> addAction(0, label, pi) } }
            if (call.connectedAt > 0) b.setUsesChronometer(true).setWhen(call.connectedAt).setShowWhen(true)
            // CallStyle + "promoted ongoing" puts the call in the status-bar call chip / Live
            // Update area on Android 16 and OEM islands (HyperOS, One UI Now Bar). CallStyle needs a
            // full-screen intent when not posted by a foreground service; on this low-importance
            // channel it never fires, it only qualifies the style.
            val styled = runCatching {
                NotificationCompat.Builder(context, CH_ONGOING)
                    .setSmallIcon(R.drawable.ic_stat_call)
                    .setContentTitle(title)
                    .setContentText(status)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    // Not colorized: Android 16 refuses to promote colorized notifications to Live Updates.
                    .setColor(0xFF2F6BFF.toInt())
                    .setContentIntent(openCall())
                    .setFullScreenIntent(openCall(), false)
                    .setStyle(NotificationCompat.CallStyle.forOngoingCall(person, action(CallActionReceiver.HANGUP, call.id)))
                    .apply { extraActions(call).forEach { (label, pi) -> addAction(0, label, pi) } }
                    .apply {
                        if (call.connectedAt > 0) setUsesChronometer(true).setWhen(call.connectedAt).setShowWhen(true)
                        extras.putBoolean("android.requestPromotedOngoing", true)
                    }
                    .build()
                    .also { nm.notify(ID_ONGOING, it) }
            }
            if (styled.isFailure) nm.notify(ID_ONGOING, b.build())
        }
    }

    /** Mute and Hold, next to Hang up, once the call is connected. */
    private fun extraActions(call: CallUi): List<Pair<String, PendingIntent>> {
        if (call.phase != CallPhase.ACTIVE && call.phase != CallPhase.HOLDING) return emptyList()
        val muted = CallManager.audio.value.muted
        return listOfNotNull(
            (if (muted) "Unmute" else "Mute") to action(CallActionReceiver.MUTE, call.id),
            if (call.canHold || call.phase == CallPhase.HOLDING) (if (call.phase == CallPhase.HOLDING) "Resume" else "Hold") to action(CallActionReceiver.HOLD, call.id) else null,
        )
    }

    fun cancel() {
        nm.cancel(ID_INCOMING)
        nm.cancel(ID_ONGOING)
    }

    companion object {
        const val CH_INCOMING = "incoming_calls"
        const val CH_ONGOING = "ongoing_calls"
        const val ID_INCOMING = 41
        const val ID_ONGOING = 42
    }
}

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, -1)
        when (intent.action) {
            ANSWER -> CallManager.answer(id)
            DECLINE -> CallManager.decline(id)
            HANGUP -> CallManager.hangup(id)
            MUTE -> CallManager.setMuted(!CallManager.audio.value.muted)
            HOLD -> CallManager.toggleHold(id)
        }
    }

    companion object {
        const val EXTRA_ID = "call_id"
        const val ANSWER = "dev.shiraken.aura.ANSWER"
        const val DECLINE = "dev.shiraken.aura.DECLINE"
        const val HANGUP = "dev.shiraken.aura.HANGUP"
        const val MUTE = "dev.shiraken.aura.MUTE"
        const val HOLD = "dev.shiraken.aura.HOLD"
    }
}
