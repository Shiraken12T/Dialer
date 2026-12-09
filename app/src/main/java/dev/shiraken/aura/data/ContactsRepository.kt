package dev.shiraken.aura.data

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Im
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Emits Unit immediately and on every change under [uri]. */
fun ContentResolver.changes(uri: Uri): Flow<Unit> = callbackFlow {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            trySend(Unit)
        }
    }
    registerContentObserver(uri, true, observer)
    trySend(Unit)
    awaitClose { unregisterContentObserver(observer) }
}.conflate()

/**
 * First value straight away, then later bursts settled for [ms]: a merge or sync fires dozens of
 * change events in a row, and reloading the whole phone book for each one stalls the app.
 */
@OptIn(kotlinx.coroutines.FlowPreview::class)
fun <T> Flow<T>.settle(ms: Long): Flow<T> = kotlinx.coroutines.flow.flow {
    var first = true
    emitAll(this@settle.debounce { if (first) { first = false; 0L } else ms })
}

class ContactsRepository(private val context: Context) {
    private val resolver = context.contentResolver

    private fun canRead() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun observeContacts(): Flow<List<Contact>> = if (DemoData.enabled) DemoData.contacts() else
        resolver.changes(ContactsContract.Contacts.CONTENT_URI)
            .settle(400)
            .map { if (canRead()) queryContacts() else emptyList() }
            .flowOn(Dispatchers.IO)

    private fun queryContacts(): List<Contact> {
        val phonesByContact = HashMap<Long, MutableList<PhoneEntry>>()
        resolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.CONTACT_ID, Phone.NUMBER, Phone.NORMALIZED_NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY),
            null, null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(Phone.CONTACT_ID)
            val iNum = c.getColumnIndexOrThrow(Phone.NUMBER)
            val iNorm = c.getColumnIndexOrThrow(Phone.NORMALIZED_NUMBER)
            val iType = c.getColumnIndexOrThrow(Phone.TYPE)
            val iLabel = c.getColumnIndexOrThrow(Phone.LABEL)
            val iPrim = c.getColumnIndexOrThrow(Phone.IS_SUPER_PRIMARY)
            while (c.moveToNext()) {
                val number = c.getString(iNum) ?: continue
                val type = c.getInt(iType)
                val label = Phone.getTypeLabel(context.resources, type, c.getString(iLabel)).toString()
                val list = phonesByContact.getOrPut(c.getLong(iId)) { mutableListOf() }
                val norm = c.getString(iNorm) ?: number.filter { it.isDigit() || it == '+' }
                if (list.none { it.normalized == norm }) list += PhoneEntry(number, norm, type, label, c.getInt(iPrim) != 0)
            }
        }
        val result = ArrayList<Contact>()
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                ContactsContract.Contacts.STARRED,
            ),
            null, null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val phones = phonesByContact[id].orEmpty()
                val name = c.getString(2)?.takeIf { it.isNotBlank() } ?: phones.firstOrNull()?.number ?: continue
                result += Contact(id, c.getString(1) ?: "", name, c.getString(3), c.getInt(4) != 0, phones)
            }
        }
        return result
    }

    suspend fun detail(contactId: Long): ContactDetail? = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext DemoData.detail(contactId)
        if (!canRead()) return@withContext null
        var lookup = ""
        var name = ""
        var photo: String? = null
        var starred = false
        var ringtone: String? = null
        resolver.query(
            ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId),
            arrayOf(ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.PHOTO_URI, ContactsContract.Contacts.STARRED, ContactsContract.Contacts.CUSTOM_RINGTONE),
            null, null, null,
        )?.use { c ->
            if (!c.moveToFirst()) return@withContext null
            lookup = c.getString(0) ?: ""
            name = c.getString(1) ?: ""
            photo = c.getString(2)
            starred = c.getInt(3) != 0
            ringtone = c.getString(4)
        } ?: return@withContext null

        var rawId: Long? = null
        var account: String? = null
        var given = ""
        var family = ""
        val phones = mutableListOf<PhoneEntry>()
        val emails = mutableListOf<LabeledValue>()
        var company = ""
        var title = ""
        var address = ""
        var website = ""
        var birthday = ""
        var note = ""
        var nickname = ""
        val socials = mutableListOf<SocialProfile>()
        val custom = mutableListOf<CustomField>()
        val connected = mutableListOf<ConnectedAction>()
        var rawIsApp = false
        resolver.query(
            Data.CONTENT_URI,
            arrayOf(
                Data.RAW_CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.IS_SUPER_PRIMARY,
                RawContacts.ACCOUNT_NAME, Data._ID, Data.DATA5, Data.DATA6, RawContacts.ACCOUNT_TYPE,
            ),
            "${Data.CONTACT_ID} = ?", arrayOf(contactId.toString()), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val accountType = c.getString(11)
                // Prefer a regular raw contact over app-sync ones (WhatsApp etc.) as the edit target.
                if (rawId == null || (rawIsApp && !isAppAccount(accountType))) {
                    rawId = c.getLong(0); account = c.getString(7); rawIsApp = isAppAccount(accountType)
                }
                val d1 = c.getString(2) ?: ""
                val mime = c.getString(1) ?: continue
                if (mime.startsWith("vnd.android.cursor.item/vnd.") && mime != CUSTOM_FIELD_MIME) {
                    connectedAction(c.getLong(8), mime, accountType, c.getString(4), c.getString(5), d1)?.let { a ->
                        if (connected.none { it.mimeType == a.mimeType && it.summary == a.summary }) connected += a
                    }
                    continue
                }
                when (mime) {
                    CUSTOM_FIELD_MIME -> if (d1.isNotBlank()) custom += CustomField(c.getString(3) ?: "", d1)
                    Im.CONTENT_ITEM_TYPE -> {
                        val protocol = c.getString(9)?.toIntOrNull()
                        val network = if (protocol == Im.PROTOCOL_CUSTOM) SocialNetwork.fromLabel(c.getString(10)) else null
                        if (network != null && d1.isNotBlank()) socials += SocialProfile(network, d1)
                    }
                    StructuredName.CONTENT_ITEM_TYPE -> { given = c.getString(3) ?: ""; family = c.getString(4) ?: "" }
                    Phone.CONTENT_ITEM_TYPE -> {
                        val type = c.getInt(3)
                        val label = Phone.getTypeLabel(context.resources, type, c.getString(4)).toString()
                        val norm = d1.filter { it.isDigit() || it == '+' }
                        if (d1.isNotBlank() && phones.none { it.normalized == norm }) phones += PhoneEntry(d1, norm, type, label, c.getInt(6) != 0)
                    }
                    Email.CONTENT_ITEM_TYPE -> {
                        val type = c.getInt(3)
                        if (d1.isNotBlank()) emails += LabeledValue(d1, type, Email.getTypeLabel(context.resources, type, c.getString(4)).toString())
                    }
                    Organization.CONTENT_ITEM_TYPE -> { company = d1; title = c.getString(5) ?: "" }
                    StructuredPostal.CONTENT_ITEM_TYPE -> if (address.isEmpty()) address = d1
                    Website.CONTENT_ITEM_TYPE -> if (website.isEmpty()) website = d1
                    Event.CONTENT_ITEM_TYPE -> if (c.getInt(3) == Event.TYPE_BIRTHDAY) birthday = d1
                    Note.CONTENT_ITEM_TYPE -> note = d1
                    Nickname.CONTENT_ITEM_TYPE -> nickname = d1
                }
            }
        }
        ContactDetail(
            contactId, rawId, lookup, name, given, family, photo, starred, phones, emails, company, title, address, website,
            birthday, note, nickname, account, socials, custom, connected.sortedBy { it.appName }, ringtone,
        )
    }

    private val appNames = HashMap<String, String?>()

    private fun isAppAccount(type: String?): Boolean = type != null && type != "com.google" &&
        (type.startsWith("com.whatsapp") || type.startsWith("org.telegram") || type.startsWith("org.thoughtcrime") ||
            type.startsWith("com.viber") || type.startsWith("jp.naver.line") || type.startsWith("com.facebook") || type.startsWith("com.skype"))

    /** Maps a sync account type to the app that owns it, for its name and icon. */
    private fun packageForAccount(type: String?): String? {
        if (type == null) return null
        if (SocialActions.isInstalled(context, type)) return type
        return runCatching {
            android.accounts.AccountManager.get(context).authenticatorTypes.firstOrNull { it.type == type }?.packageName
        }.getOrNull()
    }

    private fun connectedAction(id: Long, mime: String, accountType: String?, data3: String?, data4: String?, data1: String): ConnectedAction? {
        val summary = data3?.takeIf { it.isNotBlank() } ?: data4?.takeIf { it.isNotBlank() } ?: return null
        val pkg = packageForAccount(accountType)
        val app = pkg?.let { p -> appNames.getOrPut(p) { SocialActions.appLabel(context, p) } }
            ?: accountType?.substringAfterLast('.')?.replaceFirstChar { it.uppercase() } ?: "App"
        val detail = data4?.takeIf { it.isNotBlank() && it != summary } ?: data1.substringBefore('@')
        return ConnectedAction(id, mime, pkg, app, summary, detail, data1)
    }

    /** Everyone with a birthday saved: (contact, birthday text as stored, e.g. "1994-04-12" or "--04-12"). */
    suspend fun birthdays(): List<Pair<Contact, String>> = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext DemoData.birthdays()
        if (!canRead()) return@withContext emptyList()
        val dates = HashMap<Long, String>()
        resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.CONTACT_ID, Event.START_DATE),
            "${ContactsContract.Data.MIMETYPE} = ? AND ${Event.TYPE} = ?",
            arrayOf(Event.CONTENT_ITEM_TYPE, Event.TYPE_BIRTHDAY.toString()), null,
        )?.use { c -> while (c.moveToNext()) c.getString(1)?.takeIf { it.isNotBlank() }?.let { dates[c.getLong(0)] = it } }
        if (dates.isEmpty()) return@withContext emptyList()
        dates.mapNotNull { (id, date) ->
            val d = detail(id) ?: return@mapNotNull null
            Contact(d.id, d.lookupKey, d.name, d.photoUri, d.starred, d.phones) to date
        }
    }

    suspend fun findByNumber(number: String): Contact? = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext DemoData.findByNumber(number)
        if (!canRead() || number.isBlank()) return@withContext null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        resolver.query(
            uri,
            arrayOf(ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.LOOKUP_KEY, ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI, ContactsContract.PhoneLookup.STARRED),
            null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) Contact(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: number, c.getString(3), c.getInt(4) != 0, emptyList()) else null
        }
    }

    suspend fun setStarred(contactId: Long, starred: Boolean): Unit = withContext(Dispatchers.IO) {
        if (DemoData.enabled) { DemoData.setStarred(contactId, starred); return@withContext }
        val values = ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0) }
        resolver.update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId), values, null, null)
    }

    /**
     * Merges contacts into one. On the device this links their raw contacts (the same thing the
     * system "link contacts" does), so every account keeps its own copy and nothing is deleted.
     */
    suspend fun merge(contactIds: List<Long>): Boolean = mergeGroups(listOf(contactIds)) > 0

    /**
     * Links each group of contacts into one card. All groups go in a single batch, so the contacts
     * provider re-aggregates once instead of once per group. Returns how many groups were merged.
     */
    suspend fun mergeGroups(groups: List<List<Long>>): Int = withContext(Dispatchers.IO) {
        val real = groups.map { it.distinct() }.filter { it.size >= 2 }
        if (real.isEmpty()) return@withContext 0
        if (DemoData.enabled) { real.forEach { DemoData.merge(it) }; return@withContext real.size }
        // One query for every contact's raw contacts.
        val ids = real.flatten().distinct()
        val rawByContact = HashMap<Long, MutableList<Long>>()
        ids.chunked(400).forEach { chunk ->
            resolver.query(
                RawContacts.CONTENT_URI, arrayOf(RawContacts._ID, RawContacts.CONTACT_ID),
                "${RawContacts.DELETED}=0 AND ${RawContacts.CONTACT_ID} IN (${chunk.joinToString(",")})", null, null,
            )?.use { c -> while (c.moveToNext()) rawByContact.getOrPut(c.getLong(1)) { mutableListOf() } += c.getLong(0) }
        }
        val ops = ArrayList<ContentProviderOperation>()
        var merged = 0
        for (group in real) {
            val raw = group.flatMap { rawByContact[it].orEmpty() }.distinct()
            if (raw.size < 2) continue
            merged++
            // Keeping every raw contact together with the first is enough: aggregation is transitive.
            for (j in 1 until raw.size) {
                ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                    .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                    .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, raw[0])
                    .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, raw[j])
                    .build()
            }
        }
        if (ops.isEmpty()) return@withContext 0
        runCatching { resolver.applyBatch(ContactsContract.AUTHORITY, ops); merged }.getOrDefault(0)
    }

    /** Sets the contact's ringtone: a URI string, null for the default, or "silent". */
    suspend fun setRingtone(contactId: Long, uri: String?): Unit = withContext(Dispatchers.IO) {
        if (DemoData.enabled) { DemoData.setRingtone(contactId, uri); return@withContext }
        val values = ContentValues().apply {
            if (uri == null) putNull(ContactsContract.Contacts.CUSTOM_RINGTONE) else put(ContactsContract.Contacts.CUSTOM_RINGTONE, uri)
        }
        runCatching { resolver.update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId), values, null, null) }
    }

    /** The custom ringtone of whoever owns [number], or null when they use the default. */
    fun ringtoneFor(number: String): String? {
        if (number.isBlank()) return null
        if (DemoData.enabled) return DemoData.ringtoneFor(number)
        if (!canRead()) return null
        return runCatching {
            resolver.query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup.CUSTOM_RINGTONE), null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    suspend fun delete(contactId: Long, lookupKey: String): Unit = withContext(Dispatchers.IO) {
        if (DemoData.enabled) { DemoData.delete(contactId); return@withContext }
        val uri = ContactsContract.Contacts.getLookupUri(contactId, lookupKey)
            ?: ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
        resolver.delete(uri, null, null)
    }

    suspend fun draftFor(contactId: Long): ContactDraft? {
        val d = detail(contactId) ?: return null
        val given = d.givenName.ifBlank { d.name.substringBefore(' ') }
        val family = if (d.givenName.isBlank() && d.familyName.isBlank()) d.name.substringAfter(' ', "") else d.familyName
        return ContactDraft(
            id = d.id,
            rawContactId = d.rawContactId,
            givenName = given,
            familyName = family,
            phones = d.phones.map { LabeledValue(it.number, it.type, it.label) }.ifEmpty { listOf(LabeledValue("", Phone.TYPE_MOBILE, "")) },
            emails = d.emails,
            company = d.company,
            title = d.title,
            address = d.address,
            website = d.website,
            birthday = d.birthday,
            note = d.note,
            existingPhotoUri = d.photoUri,
            socials = d.socials.map { SocialDraft(it.network, it.handle) },
            customFields = d.customFields,
        )
    }

    /** Inserts or updates a contact. Returns the contact id. */
    suspend fun save(draft: ContactDraft, googleAccount: String? = null): Long? = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext DemoData.save(draft)
        val ops = ArrayList<ContentProviderOperation>()
        val rawId = draft.rawContactId
        if (rawId == null) {
            ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, googleAccount?.let { "com.google" })
                .withValue(RawContacts.ACCOUNT_NAME, googleAccount)
                .build()
        } else {
            // Replace the editable data kinds; untouched kinds (groups, IM, etc.) stay.
            val kinds = mutableListOf(
                StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE,
                Organization.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE, Website.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE,
            )
            if (draft.photoBytes != null || draft.removePhoto) kinds += Photo.CONTENT_ITEM_TYPE
            ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection(
                    "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} IN (${kinds.joinToString { "?" }})",
                    arrayOf(rawId.toString()) + kinds,
                ).build()
            ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection(
                    "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND ${Data.DATA2} = ?",
                    arrayOf(rawId.toString(), Event.CONTENT_ITEM_TYPE, Event.TYPE_BIRTHDAY.toString()),
                ).build()
            ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection("${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?", arrayOf(rawId.toString(), CUSTOM_FIELD_MIME))
                .build()
            val labels = SocialNetwork.entries.map { it.label }
            ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection(
                    "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND ${Im.PROTOCOL} = ? AND ${Im.CUSTOM_PROTOCOL} IN (${labels.joinToString { "?" }})",
                    arrayOf(rawId.toString(), Im.CONTENT_ITEM_TYPE, Im.PROTOCOL_CUSTOM.toString()) + labels,
                ).build()
        }

        fun insert(mime: String, vararg values: Pair<String, Any?>) {
            val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
            if (rawId == null) b.withValueBackReference(Data.RAW_CONTACT_ID, 0) else b.withValue(Data.RAW_CONTACT_ID, rawId)
            b.withValue(Data.MIMETYPE, mime)
            values.forEach { (k, v) -> b.withValue(k, v) }
            ops += b.build()
        }

        insert(
            StructuredName.CONTENT_ITEM_TYPE,
            StructuredName.GIVEN_NAME to draft.givenName.trim(),
            StructuredName.FAMILY_NAME to draft.familyName.trim(),
            StructuredName.DISPLAY_NAME to draft.displayName,
        )
        draft.phones.filter { it.value.isNotBlank() }.forEach {
            insert(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to it.value.trim(), Phone.TYPE to it.type)
        }
        draft.emails.filter { it.value.isNotBlank() }.forEach {
            insert(Email.CONTENT_ITEM_TYPE, Email.ADDRESS to it.value.trim(), Email.TYPE to it.type)
        }
        if (draft.company.isNotBlank() || draft.title.isNotBlank()) {
            insert(Organization.CONTENT_ITEM_TYPE, Organization.COMPANY to draft.company.trim(), Organization.TITLE to draft.title.trim(), Organization.TYPE to Organization.TYPE_WORK)
        }
        if (draft.address.isNotBlank()) insert(StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.FORMATTED_ADDRESS to draft.address.trim(), StructuredPostal.TYPE to StructuredPostal.TYPE_HOME)
        if (draft.website.isNotBlank()) insert(Website.CONTENT_ITEM_TYPE, Website.URL to draft.website.trim(), Website.TYPE to Website.TYPE_HOMEPAGE)
        if (draft.birthday.isNotBlank()) insert(Event.CONTENT_ITEM_TYPE, Event.START_DATE to draft.birthday.trim(), Event.TYPE to Event.TYPE_BIRTHDAY)
        if (draft.note.isNotBlank()) insert(Note.CONTENT_ITEM_TYPE, Note.NOTE to draft.note.trim())
        draft.photoBytes?.let { insert(Photo.CONTENT_ITEM_TYPE, Photo.PHOTO to it) }
        draft.socials.map { it.copy(handle = SocialNetwork.cleanHandle(it.handle)) }.filter { it.handle.isNotBlank() }.forEach {
            insert(
                Im.CONTENT_ITEM_TYPE,
                Im.DATA to it.handle,
                Im.TYPE to Im.TYPE_OTHER,
                Im.PROTOCOL to Im.PROTOCOL_CUSTOM,
                Im.CUSTOM_PROTOCOL to it.network.label,
            )
        }
        draft.customFields.filter { it.value.isNotBlank() }.forEach {
            insert(CUSTOM_FIELD_MIME, Data.DATA1 to it.value.trim(), Data.DATA2 to it.label.trim().ifBlank { "Field" })
        }

        val results = runCatching { resolver.applyBatch(ContactsContract.AUTHORITY, ops) }.getOrElse { return@withContext null }
        val newRawId = rawId ?: results.firstOrNull()?.uri?.let { ContentUris.parseId(it) } ?: return@withContext null
        draft.existingPhotoUri?.let { dev.shiraken.aura.core.util.PhotoLoader.invalidate(it) }
        draft.id ?: resolver.query(
            ContentUris.withAppendedId(RawContacts.CONTENT_URI, newRawId),
            arrayOf(RawContacts.CONTACT_ID), null, null, null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }
    }

    /** Returns the vCard text for a contact, for sharing. */
    suspend fun vcard(lookupKey: String): String? = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext DemoData.vcard(lookupKey)
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, lookupKey)
        runCatching { resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
    }

    /** The device owner's "Me" contact, used to pre-fill the profile. */
    suspend fun deviceProfile(): Profile? = withContext(Dispatchers.IO) {
        if (DemoData.enabled) return@withContext null
        if (!canRead()) return@withContext null
        var name = ""
        var phone = ""
        var email = ""
        var company = ""
        runCatching {
            resolver.query(
                Uri.withAppendedPath(ContactsContract.Profile.CONTENT_URI, ContactsContract.Contacts.Data.CONTENT_DIRECTORY),
                arrayOf(Data.MIMETYPE, Data.DATA1),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val v = c.getString(1) ?: continue
                    when (c.getString(0)) {
                        StructuredName.CONTENT_ITEM_TYPE -> if (name.isEmpty()) name = v
                        Phone.CONTENT_ITEM_TYPE -> if (phone.isEmpty()) phone = v
                        Email.CONTENT_ITEM_TYPE -> if (email.isEmpty()) email = v
                        Organization.CONTENT_ITEM_TYPE -> if (company.isEmpty()) company = v
                    }
                }
            }
        }
        if (name.isEmpty() && phone.isEmpty()) null else Profile(name = name, phone = phone, email = email, company = company)
    }
}
