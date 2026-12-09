package dev.shiraken.aura.telecom

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.shiraken.aura.BuildConfig
import dev.shiraken.aura.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class Recording(
    val file: File,
    val number: String,
    val name: String?,
    val date: Long,
    val durationMs: Long,
) {
    val title: String get() = name ?: number.ifBlank { "Unknown" }
}

/**
 * Records calls to app-private storage. Nothing is played into the call and no tone or
 * announcement is sent, so the other person is not notified.
 *
 * Android does not let ordinary apps capture the downlink (the other side) of a cellular call;
 * the recorder first tries the call stream, which some devices allow for the default dialer,
 * and otherwise records from the microphone — the other side is then captured clearly only on
 * speaker.
 */
object CallRecorder {
    @Immutable
    data class Active(val callId: Int, val startedAt: Long, val file: File, val fullCall: Boolean)

    private val _state = MutableStateFlow<Active?>(null)
    val state: StateFlow<Active?> = _state.asStateFlow()

    private var recorder: MediaRecorder? = null
    private val autoStarted = HashSet<Int>()

    /** Set by [CallSurfaces] from settings. */
    @Volatile var autoRecord = false

    fun dir(context: Context): File = File(context.filesDir, "recordings").apply { mkdirs() }

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun toggle(context: Context, call: CallUi) {
        if (_state.value != null) stop(context) else start(context, call)
    }

    fun start(context: Context, call: CallUi): Boolean {
        if (_state.value != null) return true
        val app = context.applicationContext
        if (!hasPermission(app)) return false
        val file = File(dir(app), fileName(call))
        // Start the foreground service first: microphone access needs it once the app is in the background.
        runCatching { ContextCompat.startForegroundService(app, Intent(app, RecordingService::class.java)) }
        val sources = buildList {
            if (!BuildConfig.DEMO) add(MediaRecorder.AudioSource.VOICE_CALL)
            add(MediaRecorder.AudioSource.MIC)
        }
        for (source in sources) {
            val r = newRecorder(app)
            val ok = runCatching {
                r.setAudioSource(source)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(96_000)
                r.setAudioSamplingRate(44_100)
                r.setAudioChannels(1)
                r.setOutputFile(file.absolutePath)
                r.prepare()
                r.start()
            }.isSuccess
            if (ok) {
                recorder = r
                _state.value = Active(call.id, System.currentTimeMillis(), file, source == MediaRecorder.AudioSource.VOICE_CALL)
                return true
            }
            runCatching { r.reset() }
            r.release()
            file.delete()
        }
        app.stopService(Intent(app, RecordingService::class.java))
        Toast.makeText(app, "This phone doesn't allow call recording right now", Toast.LENGTH_SHORT).show()
        return false
    }

    fun stop(context: Context) {
        val active = _state.value ?: return
        val app = context.applicationContext
        runCatching { recorder?.stop() }.onFailure { active.file.delete() }
        recorder?.release()
        recorder = null
        _state.value = null
        app.stopService(Intent(app, RecordingService::class.java))
        if (active.file.exists() && active.file.length() < 2048) active.file.delete()
        else if (active.file.exists()) Toast.makeText(app, "Recording saved", Toast.LENGTH_SHORT).show()
    }

    /** Stops when the recorded call ends; starts automatically when "Record every call" is on. */
    internal fun onCallsChanged(context: Context, calls: List<CallUi>) {
        val active = _state.value
        if (active != null && calls.none { it.id == active.callId && it.phase != CallPhase.ENDED }) stop(context)
        if (autoRecord && _state.value == null) {
            calls.firstOrNull { it.phase == CallPhase.ACTIVE && it.id !in autoStarted }?.let { call ->
                autoStarted += call.id
                start(context, call)
            }
        }
        autoStarted.retainAll(calls.map { it.id }.toSet())
    }

    fun list(context: Context): List<Recording> =
        dir(context).listFiles { f -> f.extension == "m4a" }.orEmpty().map(::parse).sortedByDescending { it.date }

    fun delete(recording: Recording) { recording.file.delete() }

    // File name carries the metadata: <epoch>__<number>__<name>.m4a
    private fun fileName(call: CallUi): String {
        fun clean(s: String) = s.replace(Regex("[^\\p{L}\\p{N} +()-]"), "").trim().take(40)
        val name = if (call.name != null && !call.isConference) clean(call.name) else if (call.isConference) "Conference" else ""
        return "${System.currentTimeMillis()}__${clean(call.number)}__$name.m4a"
    }

    private fun parse(file: File): Recording {
        val parts = file.nameWithoutExtension.split("__")
        val date = parts.getOrNull(0)?.toLongOrNull() ?: file.lastModified()
        val duration = runCatching {
            MediaMetadataRetriever().use { mmr ->
                mmr.setDataSource(file.absolutePath)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)
        return Recording(file, parts.getOrNull(1).orEmpty(), parts.getOrNull(2)?.takeIf { it.isNotBlank() }, date, duration)
    }

    fun displayDate(date: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(date))

    @Suppress("DEPRECATION")
    private fun newRecorder(context: Context): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
}

/** Keeps microphone access alive while a call is recorded with the app in the background. */
class RecordingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Call recording", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(this, 12, CallActivity.intent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle("Recording call")
            .setContentText("Only on this phone")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(ID, n)
            }
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "recording"
        private const val ID = 43
    }
}
