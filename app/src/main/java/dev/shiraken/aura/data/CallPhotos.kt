package dev.shiraken.aura.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Fonts for a contact's name on the call screen. */
enum class NameFont(val label: String) {
    DEFAULT("Default"),
    BUBBLY("Bubbly"),
    ROUNDED("Rounded"),
    SCRIPT("Script"),
    HANDWRITTEN("Handwritten"),
    ELEGANT("Elegant"),
    TALL("Tall"),
    RETRO("Retro"),
    MARKER("Marker"),
    TYPEWRITER("Typewriter"),
    PIXEL("Pixel"),
    COMIC("Comic"),
}

/**
 * How one contact looks when they call: a full-screen photo (with the zoom and position chosen in the
 * editor) and the font for their name.
 */
@Immutable
data class CallLook(
    val file: String? = null,
    /** 1 = the photo just fills the screen; more zooms in. */
    val zoom: Float = 1f,
    /** Shift as a fraction of the screen's width / height (0 = centred). */
    val x: Float = 0f,
    val y: Float = 0f,
    val font: NameFont = NameFont.DEFAULT,
) {
    val isEmpty: Boolean get() = file == null && font == NameFont.DEFAULT

    /** Keeps the photo covering the screen: it can only move as far as the zoom allows. */
    fun clamped(): CallLook {
        val z = zoom.coerceIn(1f, 5f)
        val lim = (z - 1f) / 2f
        return copy(zoom = z, x = x.coerceIn(-lim, lim), y = y.coerceIn(-lim, lim))
    }
}

/**
 * Full-screen call photos and name fonts. Stored on this phone only (photos in app storage), found
 * by the caller's number so the call screen needs no contact lookup.
 */
object CallPhotos {
    private const val PREFS = "call_photos"
    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File
    /** Number key (last 9 digits) → look. */
    private val _all = MutableStateFlow<Map<String, CallLook>>(emptyMap())
    val all: StateFlow<Map<String, CallLook>> = _all

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        dir = File(context.filesDir, "callphotos").apply { mkdirs() }
        _all.value = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to decode(it) } }.toMap()
    }

    fun keyOf(number: String): String = number.filter(Char::isDigit).takeLast(9)

    fun lookFor(context: Context, number: String): CallLook? {
        init(context)
        val k = keyOf(number).takeIf { it.length >= 5 } ?: return null
        return _all.value[k]
    }

    fun lookForAny(context: Context, numbers: List<String>): CallLook? = numbers.firstNotNullOfOrNull { lookFor(context, it) }

    fun fileOf(context: Context, look: CallLook?): File? {
        init(context)
        return look?.file?.let { File(dir, it) }?.takeIf { it.exists() }
    }

    /**
     * Saves [look] for a contact whose numbers were [old] and are now [new]. [newImage], when set,
     * replaces the photo.
     */
    suspend fun save(context: Context, old: List<String>, new: List<String>, look: CallLook, newImage: Uri?) = withContext(Dispatchers.IO) {
        init(context)
        var l = look.clamped()
        if (newImage != null) {
            val bytes = scaled(context, newImage, 1600)
            l = if (bytes != null) {
                val name = UUID.randomUUID().toString() + ".jpg"
                File(dir, name).writeBytes(bytes)
                l.copy(file = name)
            } else l.copy(file = null)
        }
        val oldKeys = old.map(::keyOf).toSet()
        val newKeys = new.map(::keyOf).filter { it.length >= 5 }.toSet()
        _all.value = (_all.value - oldKeys).let { m -> if (l.isEmpty) m else m + newKeys.associateWith { l } }
        prefs.edit().apply {
            oldKeys.forEach { remove(it) }
            if (!l.isEmpty) newKeys.forEach { putString(it, encode(l)) }
        }.apply()
        cleanUp()
    }

    /** The image, upright (EXIF rotation applied) and no larger than [maxSide], as a JPEG. Keeps its shape. */
    private fun scaled(context: Context, uri: Uri, maxSide: Int): ByteArray? = runCatching {
        val src = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
        val bmp = android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, maxSide.toFloat() / maxOf(w, h))
            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        }
        java.io.ByteArrayOutputStream().use { out ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
    }.getOrNull()

    /** Deletes image files nothing points at any more. */
    private fun cleanUp() {
        val used = _all.value.values.mapNotNull { it.file }.toSet()
        dir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    private fun encode(l: CallLook): String = JSONObject().apply {
        l.file?.let { put("file", it) }
        put("zoom", l.zoom.toDouble()); put("x", l.x.toDouble()); put("y", l.y.toDouble())
        put("font", l.font.name)
    }.toString()

    private fun decode(s: String): CallLook =
        if (!s.startsWith("{")) CallLook(file = s) // test builds stored just the file name
        else runCatching {
            val o = JSONObject(s)
            CallLook(
                file = o.optString("file").ifBlank { null },
                zoom = o.optDouble("zoom", 1.0).toFloat(),
                x = o.optDouble("x", 0.0).toFloat(),
                y = o.optDouble("y", 0.0).toFloat(),
                font = runCatching { NameFont.valueOf(o.optString("font")) }.getOrDefault(NameFont.DEFAULT),
            ).clamped()
        }.getOrDefault(CallLook())
}
