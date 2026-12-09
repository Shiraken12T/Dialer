package dev.shiraken.aura.data

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import dev.shiraken.aura.BuildConfig
import dev.shiraken.aura.core.util.PhoneFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * In-memory phone book for the demo build. Nothing touches the device's contacts, call log or
 * telephony; every number uses the fictional 555-01xx range.
 */
object DemoData {
    val enabled: Boolean get() = BuildConfig.DEMO

    private lateinit var appContext: Context

    private val details = MutableStateFlow<List<ContactDetail>>(emptyList())
    val callLog = MutableStateFlow<List<CallEntry>>(emptyList())
    val blocked = MutableStateFlow<List<Pair<Long, String>>>(emptyList())
    private var nextCallId = 10_000L

    fun init(context: Context) {
        if (!enabled || ::appContext.isInitialized) return
        appContext = context.applicationContext
        details.value = seedContacts()
        callLog.value = seedCalls(details.value)
        blocked.value = listOf(1L to "+1 202-555-0199")
    }

    // --- Contacts ------------------------------------------------------------------------------

    private fun phoneLabel(type: Int) = when (type) {
        Phone.TYPE_MOBILE -> "Mobile"
        Phone.TYPE_HOME -> "Home"
        Phone.TYPE_WORK -> "Work"
        Phone.TYPE_MAIN -> "Main"
        else -> "Other"
    }

    private fun emailLabel(type: Int) = when (type) {
        Email.TYPE_HOME -> "Home"
        Email.TYPE_WORK -> "Work"
        else -> "Other"
    }

    private fun contactOf(d: ContactDetail) = Contact(d.id, d.lookupKey, d.name, d.photoUri, d.starred, d.phones)

    fun contacts(): Flow<List<Contact>> = details.map { list -> list.map(::contactOf).sortedBy { it.sortKey } }

    fun detail(id: Long): ContactDetail? = details.value.firstOrNull { it.id == id }

    fun birthdays(): List<Pair<Contact, String>> = details.value.filter { it.birthday.isNotBlank() }.map { contactOf(it) to it.birthday }

    fun findByNumber(number: String): Contact? =
        details.value.firstOrNull { d -> d.phones.any { PhoneFormat.same(it.number, number) } }?.let(::contactOf)

    fun setStarred(id: Long, starred: Boolean) = details.update { l -> l.map { if (it.id == id) it.copy(starred = starred) else it } }

    fun setRingtone(id: Long, uri: String?) = details.update { l -> l.map { if (it.id == id) it.copy(ringtone = uri) else it } }

    fun ringtoneFor(number: String): String? =
        details.value.firstOrNull { d -> d.phones.any { PhoneFormat.same(it.number, number) } }?.ringtone

    /** Folds the other contacts into the first: every number, email, social and field is kept once. */
    fun merge(ids: List<Long>) {
        val all = ids.mapNotNull { detail(it) }
        if (all.size < 2) return
        val keep = all.first()
        val rest = all.drop(1)
        fun <T> union(get: (ContactDetail) -> List<T>, same: (T, T) -> Boolean) =
            all.flatMap(get).fold(emptyList<T>()) { acc, x -> if (acc.any { same(it, x) }) acc else acc + x }
        fun pick(get: (ContactDetail) -> String) = all.map(get).firstOrNull { it.isNotBlank() } ?: ""
        val merged = keep.copy(
            photoUri = all.firstNotNullOfOrNull { it.photoUri },
            starred = all.any { it.starred },
            phones = union({ it.phones }) { a, b -> PhoneFormat.same(a.number, b.number) },
            emails = union({ it.emails }) { a, b -> a.value.equals(b.value, ignoreCase = true) },
            company = pick { it.company }, title = pick { it.title }, address = pick { it.address },
            website = pick { it.website }, birthday = pick { it.birthday }, nickname = pick { it.nickname },
            note = all.map { it.note }.filter { it.isNotBlank() }.distinct().joinToString("\n"),
            socials = union({ it.socials }) { a, b -> a.network == b.network && a.handle.equals(b.handle, true) },
            customFields = union({ it.customFields }) { a, b -> a.label == b.label && a.value == b.value },
            ringtone = all.firstNotNullOfOrNull { it.ringtone },
        )
        val drop = rest.map { it.id }.toSet()
        details.update { l -> l.filterNot { it.id in drop }.map { if (it.id == keep.id) merged else it } }
    }

    fun delete(id: Long) = details.update { l -> l.filterNot { it.id == id } }

    fun save(draft: ContactDraft): Long {
        val id = draft.id ?: ((details.value.maxOfOrNull { it.id } ?: 0L) + 1)
        val existing = detail(id)
        val photo = when {
            draft.photoBytes != null -> savePhoto(id, draft.photoBytes)
            draft.removePhoto -> null
            else -> existing?.photoUri
        }
        val d = ContactDetail(
            id = id,
            rawContactId = id,
            lookupKey = "demo$id",
            name = draft.displayName.ifBlank { draft.phones.firstOrNull { it.value.isNotBlank() }?.value ?: "Unnamed" },
            givenName = draft.givenName.trim(),
            familyName = draft.familyName.trim(),
            photoUri = photo,
            starred = existing?.starred ?: false,
            phones = draft.phones.filter { it.value.isNotBlank() }.mapIndexed { i, p ->
                PhoneEntry(p.value.trim(), PhoneFormat.normalize(p.value), p.type, phoneLabel(p.type), i == 0)
            },
            emails = draft.emails.filter { it.value.isNotBlank() }.map { LabeledValue(it.value.trim(), it.type, emailLabel(it.type)) },
            company = draft.company.trim(),
            title = draft.title.trim(),
            address = draft.address.trim(),
            website = draft.website.trim(),
            birthday = draft.birthday.trim(),
            note = draft.note.trim(),
            nickname = existing?.nickname ?: "",
            accountName = "Demo phone book",
            socials = draft.socials.map { SocialProfile(it.network, SocialNetwork.cleanHandle(it.handle)) }.filter { it.handle.isNotBlank() },
            customFields = draft.customFields.filter { it.value.isNotBlank() }.map { CustomField(it.label.trim().ifBlank { "Field" }, it.value.trim()) },
            ringtone = existing?.ringtone,
        )
        details.update { l -> l.filterNot { it.id == id } + d }
        return id
    }

    private fun savePhoto(id: Long, bytes: ByteArray): String {
        val dir = File(appContext.filesDir, "demo_photos").apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("${id}_") }?.forEach { it.delete() }
        val file = File(dir, "${id}_${System.currentTimeMillis()}.jpg")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    fun vcard(lookupKey: String): String? {
        val d = details.value.firstOrNull { it.lookupKey == lookupKey } ?: return null
        return buildString {
            appendLine("BEGIN:VCARD")
            appendLine("VERSION:3.0")
            appendLine("FN:${d.name}")
            d.phones.forEach { appendLine("TEL;TYPE=${it.label.uppercase()}:${it.number}") }
            d.emails.forEach { appendLine("EMAIL:${it.value}") }
            if (d.company.isNotBlank()) appendLine("ORG:${d.company}")
            append("END:VCARD")
        }
    }

    // --- Call log ------------------------------------------------------------------------------

    fun addCall(number: String, type: CallType, durationSec: Long) {
        val c = findByNumber(number)
        callLog.update { listOf(CallEntry(nextCallId++, number, c?.name, c?.photoUri, type, System.currentTimeMillis(), durationSec, null)) + it }
    }

    fun deleteCalls(ids: List<Long>) = callLog.update { l -> l.filterNot { it.id in ids } }

    fun clearCalls() { callLog.value = emptyList() }

    // --- Blocked -------------------------------------------------------------------------------

    fun block(number: String) = blocked.update { l -> if (l.any { PhoneFormat.same(it.second, number) }) l else l + ((l.maxOfOrNull { it.first } ?: 0L) + 1 to number) }

    fun unblock(number: String) = blocked.update { l -> l.filterNot { PhoneFormat.same(it.second, number) } }

    fun isBlocked(number: String) = blocked.value.any { PhoneFormat.same(it.second, number) }

    // --- Seed data -----------------------------------------------------------------------------

    private data class Seed(
        val first: String, val last: String, val number: String, val starred: Boolean = false,
        val email: String = "", val company: String = "", val title: String = "", val second: String? = null,
        val note: String = "", val birthday: String = "",
    )

    private fun seedContacts(): List<ContactDetail> = listOf(
        Seed("Ava", "Thompson", "+1 202-555-0101", true, "ava.thompson@example.com", "Northwind", "Product Lead", birthday = "1994-04-12"),
        Seed("Ben", "Carter", "+1 202-555-0102", second = "+1 202-555-0142"),
        Seed("Ben", "C.", "+12025550102", email = "ben.carter@example.com", company = "Northwind"),
        Seed("Grace", "Lee", "+1 202-555-0177", email = "grace.lee@example.com"),
        Seed("Chloe", "Martin", "+1 202-555-0103", true, "chloe@example.com"),
        Seed("Daniel", "Kim", "+1 202-555-0104", company = "Contoso", title = "Designer"),
        Seed("Emma", "Wilson", "+1 202-555-0105", email = "emma.w@example.com"),
        Seed("Farhan", "Ahmed", "+1 202-555-0106", true, company = "Fabrikam", title = "Engineer"),
        Seed("Grace", "Lee", "+1 202-555-0107", note = "Met at the design meetup"),
        Seed("Hiro", "Tanaka", "+1 202-555-0108"),
        Seed("Isabella", "Rossi", "+1 202-555-0109", email = "isa.rossi@example.com"),
        Seed("Jack", "Nguyen", "+1 202-555-0110", company = "Adventure Works"),
        Seed("Kavya", "Sharma", "+1 202-555-0111", true, "kavya@example.com", birthday = "1997-09-03"),
        Seed("Liam", "O'Brien", "+1 202-555-0112"),
        Seed("Mia", "Johnson", "+1 202-555-0113", second = "+1 202-555-0153"),
        Seed("Noah", "Patel", "+1 202-555-0114", company = "Tailspin Toys", title = "Sales"),
        Seed("Olivia", "Brown", "+1 202-555-0115"),
        Seed("Priya", "Das", "+1 202-555-0116", email = "priya.das@example.com"),
        Seed("Ravi", "Kumar", "+1 202-555-0117"),
        Seed("Sofia", "Garcia", "+1 202-555-0118", company = "Litware"),
        Seed("Tom", "Becker", "+1 202-555-0119"),
        Seed("Zara", "Ali", "+1 202-555-0120", true),
        Seed("Mom", "", "+1 202-555-0121", true, note = "Call on Sundays"),
        Seed("Pizza", "Palace", "+1 202-555-0122", company = "Pizza Palace"),
    ).mapIndexed { i, s ->
        val id = (i + 1).toLong()
        val phones = buildList {
            add(PhoneEntry(s.number, PhoneFormat.normalize(s.number), Phone.TYPE_MOBILE, "Mobile", true))
            s.second?.let { add(PhoneEntry(it, PhoneFormat.normalize(it), Phone.TYPE_WORK, "Work")) }
        }
        ContactDetail(
            id = id, rawContactId = id, lookupKey = "demo$id",
            name = listOf(s.first, s.last).filter { it.isNotBlank() }.joinToString(" "),
            givenName = s.first, familyName = s.last, starred = s.starred,
            // Businesses and a couple of people keep initials, so both looks show up.
            photoUri = if (s.last == "Palace" || s.first == "Hiro" || s.first == "Tom") null else DemoPortraits.pathFor(appContext, "$id", s.first + s.last),
            phones = phones,
            emails = if (s.email.isNotBlank()) listOf(LabeledValue(s.email, Email.TYPE_HOME, "Home")) else emptyList(),
            company = s.company, title = s.title, address = "", website = "", birthday = s.birthday,
            note = s.note, nickname = "", accountName = "Demo phone book",
            socials = demoSocials(i),
            customFields = when (i) {
                0 -> listOf(CustomField("Gate code", "4471"), CustomField("Favourite coffee", "Flat white"))
                3 -> listOf(CustomField("Employee ID", "TT-20931"))
                else -> emptyList()
            },
        )
    }

    private fun demoSocials(i: Int): List<SocialProfile> = when (i % 5) {
        0 -> listOf(SocialProfile(SocialNetwork.INSTAGRAM, "instagram"), SocialProfile(SocialNetwork.DISCORD, "aura_demo"))
        1 -> listOf(SocialProfile(SocialNetwork.X, "android"), SocialProfile(SocialNetwork.GITHUB, "android"))
        2 -> listOf(SocialProfile(SocialNetwork.TELEGRAM, "telegram"))
        3 -> listOf(SocialProfile(SocialNetwork.LINKEDIN, "williamhgates"), SocialProfile(SocialNetwork.YOUTUBE, "AndroidDevelopers"))
        else -> emptyList()
    }

    private fun seedCalls(contacts: List<ContactDetail>): List<CallEntry> {
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val pattern = listOf(
            Triple(0, CallType.OUTGOING, 0.4), Triple(2, CallType.INCOMING, 1.2), Triple(0, CallType.MISSED, 2.0),
            Triple(5, CallType.INCOMING, 5.5), Triple(10, CallType.OUTGOING, 9.0), Triple(20, CallType.MISSED, 22.0),
            Triple(20, CallType.MISSED, 22.3), Triple(3, CallType.OUTGOING, 26.0), Triple(7, CallType.INCOMING, 30.0),
            Triple(-1, CallType.MISSED, 34.0), Triple(1, CallType.OUTGOING, 49.0), Triple(14, CallType.INCOMING, 52.0),
            Triple(-1, CallType.REJECTED, 60.0), Triple(16, CallType.OUTGOING, 75.0), Triple(8, CallType.INCOMING, 98.0),
            Triple(12, CallType.OUTGOING, 120.0), Triple(-1, CallType.BLOCKED, 130.0), Triple(4, CallType.INCOMING, 150.0),
        )
        return pattern.mapIndexed { i, (who, type, hoursAgo) ->
            val c = contacts.getOrNull(who)
            val number = c?.phones?.first()?.number ?: if (type == CallType.BLOCKED) "+1 202-555-0199" else "+1 202-555-0188"
            val dur = if (type == CallType.INCOMING || type == CallType.OUTGOING) (40L + i * 37L) % 900 else 0L
            CallEntry((i + 1).toLong(), number, c?.name, c?.photoUri, type, now - (hoursAgo * hour).toLong(), dur, null)
        }
    }
}
