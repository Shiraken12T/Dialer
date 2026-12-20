package dev.shiraken.aura.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.BlockedNumberContract
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.shiraken.aura.core.design.Accent
import dev.shiraken.aura.core.design.ThemeMode
import dev.shiraken.aura.core.perf.MotionPref
import dev.shiraken.aura.core.perf.RefreshMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "aura")

enum class StartTab(val label: String) { FAVORITES("Favourites"), RECENTS("Recents"), CONTACTS("Contacts") }

const val DEFAULT_PRIVATE_CODE = "*#*#7748#*#*"

/** 4–20 characters of digits, * and #, with at least one digit. */
fun isValidSecretCode(code: String): Boolean =
    code.length in 4..20 && code.all { it.isDigit() || it == '*' || it == '#' } && code.any(Char::isDigit)

/**
 * Codes with * or # open the moment they're typed. A numbers-only code waits for the call button,
 * otherwise typing a real number that starts with it would open private contacts instead.
 */
fun opensWhenTyped(code: String): Boolean = code.any { it == '*' || it == '#' }

val DEFAULT_QUICK_REPLIES = listOf(
    "Can't talk right now. I'll call you back.",
    "I'm in a meeting. Text me?",
    "On my way.",
    "Call you in 5 minutes.",
)

/** What happens when a number you reported as spam calls. */
enum class SpamAction(val label: String) { WARN("Warn"), SILENCE("Silence"), DECLINE("Decline") }

/** How an incoming call is answered on the call screen. */
enum class AnswerStyle(val label: String) { BUTTONS("Buttons"), SWIPE_UP("Swipe up"), SWIPE_SIDE("Slide") }

/** Which pill shows an ongoing call: the phone's own island when it has one (Auto), Aura's, or the phone's. */
enum class IslandStyle(val label: String) { AUTO("Auto"), AURA("Dialer"), SYSTEM("Phone's own") }

@Immutable
data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val amoled: Boolean = false,
    val accent: Accent = Accent.IRIS,
    val refresh: RefreshMode = RefreshMode.AUTO,
    val motion: MotionPref = MotionPref.AUTO,
    val haptics: Boolean = true,
    val dialTones: Boolean = true,
    val groupCalls: Boolean = true,
    val lastNameFirst: Boolean = false,
    val startTab: StartTab = StartTab.RECENTS,
    val speedDial: Map<Int, String> = emptyMap(),
    val onboarded: Boolean = false,
    val island: Boolean = true,
    val islandAsked: Boolean = false,
    val islandStyle: IslandStyle = IslandStyle.AUTO,
    val answerStyle: AnswerStyle = AnswerStyle.BUTTONS,
    /** Messages offered when declining a call (sent as SMS, or on WhatsApp). */
    val quickReplies: List<String> = DEFAULT_QUICK_REPLIES,
    /** Turn a ringing phone face down to silence it. */
    val flipToSilence: Boolean = true,
    /** Blink the camera flash while a call rings. */
    val ringFlash: Boolean = false,
    /** A short buzz when a call you made is answered, and when a call ends. */
    val callBuzz: Boolean = true,
    /** Raise a ringing phone to your ear to answer. Off by default: it can answer by accident. */
    val raiseToAnswer: Boolean = false,
    /** A notification on contacts' birthdays, at 9 AM. */
    val birthdayReminders: Boolean = true,
    /** Typed on the dial pad, opens private contacts (after the screen lock check). */
    val privateCode: String = DEFAULT_PRIVATE_CODE,
    val spamAction: SpamAction = SpamAction.WARN,
    /** Where the buttons sit on the in-call screen. */
    val callButtons: CallButtonLayout = CallButtonLayout.DEFAULT,
    val autoRecord: Boolean = false,
    val callMeDelay: Int = 5,
    val voicemailNumber: String = "",
    val emergencyCountry: String = "",
    val emergencyCustom: String = "",
    val backupUri: String = "",
    val backupAt: Long = 0L,
    val backupCount: Int = 0,
    val backupAuto: Boolean = false,
)

private inline fun <reified T : Enum<T>> Preferences.enum(key: Preferences.Key<String>, default: T): T =
    this[key]?.let { v -> runCatching { enumValueOf<T>(v) }.getOrNull() } ?: default

class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val amoled = booleanPreferencesKey("amoled")
        val accent = stringPreferencesKey("accent")
        val refresh = stringPreferencesKey("refresh")
        val motion = stringPreferencesKey("motion")
        val haptics = booleanPreferencesKey("haptics")
        val tones = booleanPreferencesKey("tones")
        val group = booleanPreferencesKey("group")
        val lastFirst = booleanPreferencesKey("lastFirst")
        val startTab = stringPreferencesKey("startTab")
        val speedDial = stringPreferencesKey("speedDial")
        val quickReplies = stringPreferencesKey("quickReplies")
        val flipToSilence = booleanPreferencesKey("flipToSilence")
        val ringFlash = booleanPreferencesKey("ringFlash")
        val callBuzz = booleanPreferencesKey("callBuzz")
        val raiseToAnswer = booleanPreferencesKey("raiseToAnswer")
        val birthdayReminders = booleanPreferencesKey("birthdayReminders")
        val privateCode = stringPreferencesKey("privateCode")
        val spamAction = stringPreferencesKey("spamAction")
        val callButtons = stringPreferencesKey("callButtons")
        val onboarded = booleanPreferencesKey("onboarded")
        val island = booleanPreferencesKey("island")
        val islandAsked = booleanPreferencesKey("islandAsked")
        val islandStyle = stringPreferencesKey("islandStyle")
        val answerStyle = stringPreferencesKey("answerStyle")
        val autoRecord = booleanPreferencesKey("autoRecord")
        val callMeDelay = androidx.datastore.preferences.core.intPreferencesKey("callMeDelay")
        val voicemail = stringPreferencesKey("voicemail")
        val emCountry = stringPreferencesKey("emCountry")
        val emCustom = stringPreferencesKey("emCustom")
        val backupUri = stringPreferencesKey("backupUri")
        val backupAt = androidx.datastore.preferences.core.longPreferencesKey("backupAt")
        val backupCount = androidx.datastore.preferences.core.intPreferencesKey("backupCount")
        val backupAuto = booleanPreferencesKey("backupAuto")
        val pName = stringPreferencesKey("p_name")
        val pPhone = stringPreferencesKey("p_phone")
        val pEmail = stringPreferencesKey("p_email")
        val pCompany = stringPreferencesKey("p_company")
        val pAbout = stringPreferencesKey("p_about")
        val pPhoto = stringPreferencesKey("p_photo")
        val pSocials = stringPreferencesKey("p_socials")
        val pCard = stringPreferencesKey("p_card")
        val pCardImg = stringPreferencesKey("p_card_img")
        val pCardBlur = booleanPreferencesKey("p_card_blur")
        val pCardMotion = booleanPreferencesKey("p_card_motion")
    }

    val settings: Flow<Settings> = context.store.data.map(::read)

    private fun read(p: Preferences): Settings = Settings(
        theme = p.enum(K.theme, ThemeMode.SYSTEM),
        amoled = p[K.amoled] ?: false,
        accent = p.enum(K.accent, Accent.IRIS),
        refresh = p.enum(K.refresh, RefreshMode.AUTO),
        motion = p.enum(K.motion, MotionPref.AUTO),
        haptics = p[K.haptics] ?: true,
        dialTones = p[K.tones] ?: true,
        groupCalls = p[K.group] ?: true,
        lastNameFirst = p[K.lastFirst] ?: false,
        startTab = p.enum(K.startTab, StartTab.RECENTS),
        speedDial = p[K.speedDial].orEmpty().split('\n').mapNotNull { line ->
            val k = line.substringBefore('=', "").toIntOrNull() ?: return@mapNotNull null
            k to line.substringAfter('=')
        }.toMap(),
        quickReplies = p[K.quickReplies]?.split('\n')?.filter { it.isNotBlank() } ?: DEFAULT_QUICK_REPLIES,
        flipToSilence = p[K.flipToSilence] ?: true,
        ringFlash = p[K.ringFlash] ?: false,
        callBuzz = p[K.callBuzz] ?: true,
        raiseToAnswer = p[K.raiseToAnswer] ?: false,
        birthdayReminders = p[K.birthdayReminders] ?: true,
        spamAction = p.enum(K.spamAction, SpamAction.WARN),
        callButtons = CallButtonLayout.decode(p[K.callButtons]),
        privateCode = p[K.privateCode]?.takeIf(::isValidSecretCode) ?: DEFAULT_PRIVATE_CODE,
        onboarded = p[K.onboarded] ?: false,
        island = p[K.island] ?: true,
        islandAsked = p[K.islandAsked] ?: false,
        islandStyle = p.enum(K.islandStyle, IslandStyle.AUTO),
        answerStyle = p.enum(K.answerStyle, AnswerStyle.BUTTONS),
        autoRecord = p[K.autoRecord] ?: false,
        callMeDelay = p[K.callMeDelay] ?: 5,
        voicemailNumber = p[K.voicemail] ?: "",
        emergencyCountry = p[K.emCountry] ?: "",
        emergencyCustom = p[K.emCustom] ?: "",
        backupUri = p[K.backupUri] ?: "",
        backupAt = p[K.backupAt] ?: 0L,
        backupCount = p[K.backupCount] ?: 0,
        backupAuto = p[K.backupAuto] ?: false,
    )

    val profile: Flow<Profile> = context.store.data.map { p ->
        Profile(
            name = p[K.pName] ?: "",
            phone = p[K.pPhone] ?: "",
            email = p[K.pEmail] ?: "",
            company = p[K.pCompany] ?: "",
            about = p[K.pAbout] ?: "",
            photoPath = p[K.pPhoto],
            socials = p[K.pSocials].orEmpty().split('\n').mapNotNull { line ->
                val i = line.indexOf('|'); if (i <= 0) return@mapNotNull null
                val n = runCatching { SocialNetwork.valueOf(line.substring(0, i)) }.getOrNull() ?: return@mapNotNull null
                SocialProfile(n, line.substring(i + 1))
            },
            cardStyle = p[K.pCard] ?: "aurora",
            cardImage = p[K.pCardImg],
            cardBlur = p[K.pCardBlur] ?: true,
            cardMotion = p[K.pCardMotion] ?: true,
        )
    }

    suspend fun update(transform: (Settings) -> Settings) {
        context.store.edit { p ->
            val cur = read(p)
            val n = transform(cur)
            p[K.theme] = n.theme.name
            p[K.amoled] = n.amoled
            p[K.accent] = n.accent.name
            p[K.refresh] = n.refresh.name
            p[K.motion] = n.motion.name
            p[K.haptics] = n.haptics
            p[K.tones] = n.dialTones
            p[K.group] = n.groupCalls
            p[K.lastFirst] = n.lastNameFirst
            p[K.startTab] = n.startTab.name
            p[K.onboarded] = n.onboarded
            p[K.island] = n.island
            p[K.islandAsked] = n.islandAsked
            p[K.islandStyle] = n.islandStyle.name
            p[K.answerStyle] = n.answerStyle.name
            p[K.autoRecord] = n.autoRecord
            p[K.callMeDelay] = n.callMeDelay
            p[K.voicemail] = n.voicemailNumber
            p[K.emCountry] = n.emergencyCountry
            p[K.emCustom] = n.emergencyCustom
            p[K.backupUri] = n.backupUri
            p[K.backupAt] = n.backupAt
            p[K.backupCount] = n.backupCount
            p[K.backupAuto] = n.backupAuto
            p[K.speedDial] = n.speedDial.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}=${it.value}" }
            p[K.flipToSilence] = n.flipToSilence
            p[K.ringFlash] = n.ringFlash
            p[K.callBuzz] = n.callBuzz
            p[K.raiseToAnswer] = n.raiseToAnswer
            p[K.birthdayReminders] = n.birthdayReminders
            p[K.privateCode] = n.privateCode
            p[K.spamAction] = n.spamAction.name
            p[K.callButtons] = n.callButtons.encode()
            p[K.quickReplies] = n.quickReplies.joinToString("\n") { it.replace('\n', ' ') }
        }
    }

    suspend fun saveProfile(profile: Profile) {
        context.store.edit { p ->
            p[K.pName] = profile.name
            p[K.pPhone] = profile.phone
            p[K.pEmail] = profile.email
            p[K.pCompany] = profile.company
            p[K.pAbout] = profile.about
            if (profile.photoPath != null) p[K.pPhoto] = profile.photoPath else p.remove(K.pPhoto)
            p[K.pSocials] = profile.socials.joinToString("\n") { "${it.network.name}|${it.handle}" }
            p[K.pCard] = profile.cardStyle
            if (profile.cardImage != null) p[K.pCardImg] = profile.cardImage else p.remove(K.pCardImg)
            p[K.pCardBlur] = profile.cardBlur
            p[K.pCardMotion] = profile.cardMotion
        }
    }

    /** Copies a picked image into app storage as a downscaled JPEG. Returns its file path. */
    suspend fun importProfilePhoto(uri: Uri): String? = withContext(Dispatchers.IO) {
        val bytes = compressImage(context, uri, 640) ?: return@withContext null
        val dir = File(context.filesDir, "profile").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        // Unique name per change so cached thumbnails of the old photo are never reused.
        val file = File(dir, "me_${System.currentTimeMillis()}.jpg")
        file.writeBytes(bytes)
        file.absolutePath
    }

    suspend fun importProfilePhoto(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "profile").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "me_${System.currentTimeMillis()}.jpg")
        file.writeBytes(bytes)
        file.absolutePath
    }

    /** Copies a picked image for the profile card background, keeping its aspect ratio. */
    suspend fun importCardImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1440) sample *= 2
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null
            val dir = File(context.filesDir, "profile_card").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "card_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            file.absolutePath
        }.getOrNull()
    }

    suspend fun removeProfilePhoto() = withContext(Dispatchers.IO) {
        File(context.filesDir, "profile").listFiles()?.forEach { it.delete() }
    }

    companion object {
        fun compressImage(context: Context, uri: Uri, maxSize: Int): ByteArray? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) sample *= 2
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            // Centre-crop to a square, then scale.
            val side = minOf(bmp.width, bmp.height)
            val cropped = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            val scaled = if (side > maxSize) Bitmap.createScaledBitmap(cropped, maxSize, maxSize, true) else cropped
            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                out.toByteArray()
            }
        }.getOrNull()
    }
}

class BlockedRepository(private val context: Context) {
    private val resolver = context.contentResolver

    fun available(): Boolean = DemoData.enabled || runCatching { BlockedNumberContract.canCurrentUserBlockNumbers(context) }.getOrDefault(false)

    fun observe(): Flow<List<Pair<Long, String>>> = if (DemoData.enabled) DemoData.blocked else resolver.changes(BlockedNumberContract.BlockedNumbers.CONTENT_URI).map {
        runCatching {
            val out = ArrayList<Pair<Long, String>>()
            resolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(BlockedNumberContract.BlockedNumbers.COLUMN_ID, BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                null, null, null,
            )?.use { c -> while (c.moveToNext()) out += c.getLong(0) to (c.getString(1) ?: "") }
            out.toList()
        }.getOrDefault(emptyList())
    }.catch { emit(emptyList()) }.flowOn(Dispatchers.IO)

    suspend fun isBlocked(number: String): Boolean = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext DemoData.isBlocked(number)
        runCatching { BlockedNumberContract.isBlocked(context, number) }.getOrDefault(false)
    }

    suspend fun block(number: String): Boolean = withContext(Dispatchers.IO) {
        if (DemoData.enabled) { DemoData.block(number); return@withContext true }
        runCatching {
            val values = android.content.ContentValues().apply { put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) }
            resolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
            true
        }.getOrDefault(false)
    }

    suspend fun unblock(number: String): Boolean = withContext(Dispatchers.IO) {
        if (DemoData.enabled) { DemoData.unblock(number); return@withContext true }
        runCatching { BlockedNumberContract.unblock(context, number) > 0 }.getOrDefault(false)
    }
}
