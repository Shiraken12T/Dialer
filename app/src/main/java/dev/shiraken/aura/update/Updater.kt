package dev.shiraken.aura.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import dev.shiraken.aura.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Release(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val size: Long,
    val pageUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Checks GitHub releases for a newer full build, downloads its APK and hands it to the system
 * installer. Only talks to GitHub; nothing about the user is sent.
 */
object Updater {
    private const val REPO = "Shiraken12T/Dialer"
    private const val PREFS = "updater"
    private const val DAY = 24 * 60 * 60 * 1000L

    /** The demo build never updates itself: releases ship the full app. */
    val supported: Boolean get() = !BuildConfig.DEMO

    val current: String get() = BuildConfig.VERSION_NAME.substringBefore('-')

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    /** Set when a background check found an update the user hasn't answered yet. */
    val prompt = MutableStateFlow<Release?>(null)

    /** Quiet check, at most once a day; offers the update through [prompt]. */
    fun checkInBackground(context: Context) {
        if (!supported) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("checkedAt", 0) < DAY) return
        scope.launch {
            val release = runCatching { fetchLatest() }.getOrNull() ?: return@launch
            prefs.edit().putLong("checkedAt", System.currentTimeMillis()).apply()
            if (isNewer(release.version, current) && prefs.getString("skipped", null) != release.version) {
                if (_state.value is UpdateState.Idle) _state.value = UpdateState.Available(release)
                prompt.value = release
            }
        }
    }

    fun skip(context: Context, release: Release) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("skipped", release.version).apply()
        prompt.value = null
    }

    fun check() {
        if (!supported) return
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        scope.launch {
            _state.value = runCatching { fetchLatest() }.fold(
                onSuccess = { r ->
                    when {
                        r == null -> UpdateState.Failed("No release found")
                        isNewer(r.version, current) -> UpdateState.Available(r)
                        else -> UpdateState.UpToDate
                    }
                },
                onFailure = { UpdateState.Failed("Couldn't reach GitHub") },
            )
        }
    }

    fun download(context: Context, release: Release) {
        if (_state.value is UpdateState.Downloading) return
        prompt.value = null
        val app = context.applicationContext
        _state.value = UpdateState.Downloading(release, 0f)
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    val out = File(dir, "aura-${release.version}.apk")
                    val conn = open(release.apkUrl)
                    val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.size
                    conn.inputStream.use { input ->
                        out.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            var read = 0L
                            var lastPost = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                read += n
                                if (total > 0 && read - lastPost > 128 * 1024) {
                                    lastPost = read
                                    val p = (read.toFloat() / total).coerceIn(0f, 1f)
                                    withContext(Dispatchers.Main) { _state.value = UpdateState.Downloading(release, p) }
                                }
                            }
                        }
                    }
                    out
                }
            }
            result.onSuccess { file ->
                _state.value = UpdateState.Ready(release, file)
                install(app, file)
            }.onFailure { _state.value = UpdateState.Failed("Download failed") }
        }
    }

    /** Opens the system installer, or first the "install unknown apps" switch if it's off. */
    fun install(context: Context, file: File) {
        val pm = context.packageManager
        if (!pm.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "AuraPhone")
        }

    private suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        val conn = open("https://api.github.com/repos/$REPO/releases/latest")
        if (conn.responseCode == 404) return@withContext null
        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val assets = json.optJSONArray("assets") ?: return@withContext null
        var apk: JSONObject? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name").lowercase()
            if (name.endsWith(".apk") && "demo" !in name) { apk = a; break }
        }
        apk ?: return@withContext null
        Release(
            version = json.optString("tag_name").trimStart('v', 'V'),
            notes = json.optString("body").trim(),
            apkUrl = apk.optString("browser_download_url"),
            size = apk.optLong("size"),
            pageUrl = json.optString("html_url"),
        )
    }

    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.split('.', '-').mapNotNull { it.toIntOrNull() }
        val r = parts(remote)
        val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}
