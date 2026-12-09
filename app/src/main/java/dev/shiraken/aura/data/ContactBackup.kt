package dev.shiraken.aura.data

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.RawContacts
import dev.shiraken.aura.container
import dev.shiraken.aura.core.util.PhoneFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

data class RestoreResult(val added: Int, val skipped: Int, val failed: Int)

/**
 * Contacts backup to a .vcf file wherever the user chooses (Google Drive included, through the
 * system file picker — no sign-in or API key needed) and restore from such a file.
 */
object ContactBackup {

    /** Writes every contact to [uri]. Returns how many, or throws if the file can't be written. */
    suspend fun export(context: Context, uri: Uri, atLeast: Int = 1, onProgress: (Float) -> Unit = {}): Int = withContext(Dispatchers.IO) {
        val repo = context.container.contacts
        val contacts = repo.observeContacts().first()
        // Never replace a good backup with an empty or badly shrunken phone book.
        if (contacts.size < atLeast) return@withContext 0
        val text = StringBuilder()
        var count = 0
        contacts.forEachIndexed { i, contact ->
            val d = repo.detail(contact.id)
            if (d != null) {
                text.append(VCard.write(card(context, d)))
                count++
            }
            onProgress((i + 1f) / contacts.size)
        }
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Can't open the file")
        stream.use { it.write(text.toString().toByteArray()) }
        count
    }

    private fun card(context: Context, d: ContactDetail) = BackupCard(
        name = d.name,
        given = d.givenName.ifBlank { if (d.familyName.isBlank()) d.name.substringBefore(' ') else "" },
        family = if (d.givenName.isBlank() && d.familyName.isBlank()) d.name.substringAfter(' ', "") else d.familyName,
        phones = d.phones.map {
            it.number to when (it.type) {
                Phone.TYPE_MOBILE -> "CELL"
                Phone.TYPE_HOME -> "HOME"
                Phone.TYPE_WORK -> "WORK"
                Phone.TYPE_MAIN -> "MAIN"
                else -> "OTHER"
            }
        },
        emails = d.emails.map { it.value to when (it.type) { Email.TYPE_HOME -> "HOME"; Email.TYPE_WORK -> "WORK"; else -> "OTHER" } },
        company = d.company, title = d.title, address = d.address, website = d.website,
        birthday = d.birthday, nickname = d.nickname, note = d.note,
        photo = d.photoUri?.let { readPhoto(context, it) },
        starred = d.starred,
        socials = d.socials.map { it.network.name to it.handle },
        fields = d.customFields.map { it.label to it.value },
    )

    private fun readPhoto(context: Context, uri: String): ByteArray? = runCatching {
        if (uri.startsWith("/")) File(uri).readBytes()
        else context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
    }.getOrNull()

    suspend fun read(context: Context, uri: Uri): List<BackupCard> = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("Can't open the file")
        VCard.parse(text).filter { it.name.isNotBlank() || it.phones.isNotEmpty() || it.emails.isNotEmpty() }
    }

    /**
     * Adds the cards that aren't already in the phone book (same name and a shared number counts
     * as already there). Nothing existing is changed or removed.
     */
    suspend fun restore(context: Context, cards: List<BackupCard>, googleAccount: String?, onProgress: (Float) -> Unit = {}): RestoreResult =
        withContext(Dispatchers.IO) {
            val repo = context.container.contacts
            val have = repo.observeContacts().first()
                .map { key(it.name) to it.phones.map { p -> p.number } }
                .toMutableList()
            var added = 0
            var skipped = 0
            var failed = 0
            cards.forEachIndexed { i, card ->
                val numbers = card.phones.map { it.first }
                val name = card.name.ifBlank { numbers.firstOrNull() ?: card.emails.first().first }
                val exists = have.any { (n, nums) ->
                    n == key(name) && (numbers.isEmpty() && nums.isEmpty() || numbers.any { a -> nums.any { PhoneFormat.same(a, it) } })
                }
                if (exists) {
                    skipped++
                } else {
                    val id = runCatching { repo.save(draft(card, name), googleAccount) }.getOrNull()
                    if (id == null) {
                        failed++
                    } else {
                        added++
                        have += key(name) to numbers
                        if (card.starred) runCatching { repo.setStarred(id, true) }
                    }
                }
                onProgress((i + 1f) / cards.size)
            }
            RestoreResult(added, skipped, failed)
        }

    private fun key(name: String) = name.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun draft(card: BackupCard, name: String): ContactDraft {
        val noParts = card.given.isBlank() && card.family.isBlank()
        return ContactDraft(
            givenName = if (noParts) name.substringBefore(' ') else card.given,
            familyName = if (noParts) name.substringAfter(' ', "") else card.family,
            phones = card.phones.map { (v, t) ->
                val type = when (t) {
                    "CELL" -> Phone.TYPE_MOBILE
                    "HOME" -> Phone.TYPE_HOME
                    "WORK" -> Phone.TYPE_WORK
                    "MAIN" -> Phone.TYPE_MAIN
                    else -> Phone.TYPE_OTHER
                }
                LabeledValue(v, type, "")
            },
            emails = card.emails.map { (v, t) -> LabeledValue(v, when (t) { "HOME" -> Email.TYPE_HOME; "WORK" -> Email.TYPE_WORK; else -> Email.TYPE_OTHER }, "") },
            company = card.company, title = card.title, address = card.address, website = card.website,
            birthday = card.birthday, note = card.note,
            photoBytes = card.photo,
            socials = card.socials.mapNotNull { (n, h) -> SocialNetwork.entries.firstOrNull { it.name == n }?.let { SocialDraft(it, h) } },
            customFields = card.fields.map { CustomField(it.first, it.second) } +
                listOfNotNull(card.nickname.takeIf { it.isNotBlank() }?.let { CustomField("Nickname", it) }),
        )
    }

    /** Google accounts that already hold contacts on this phone. */
    suspend fun googleAccounts(context: Context): List<String> = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext emptyList()
        runCatching {
            context.contentResolver.query(
                RawContacts.CONTENT_URI, arrayOf(RawContacts.ACCOUNT_NAME),
                "${RawContacts.ACCOUNT_TYPE}=? AND ${RawContacts.DELETED}=0", arrayOf("com.google"), null,
            )?.use { c -> buildSet { while (c.moveToNext()) c.getString(0)?.let(::add) }.sorted() }
        }.getOrNull().orEmpty()
    }

    /** Refreshes the chosen backup file once a day, when the app starts. */
    suspend fun autoBackup(context: Context) {
        val repo = context.container.settings
        val s = repo.settings.first()
        if (!s.backupAuto || s.backupUri.isBlank()) return
        if (System.currentTimeMillis() - s.backupAt < 24 * 60 * 60 * 1000L) return
        val count = runCatching { export(context, Uri.parse(s.backupUri), atLeast = maxOf(1, s.backupCount / 2)) }.getOrDefault(0)
        if (count > 0) repo.update { it.copy(backupAt = System.currentTimeMillis(), backupCount = count) }
    }
}
