package dev.shiraken.aura.data

import androidx.compose.runtime.Immutable

@Immutable
data class PhoneEntry(
    val number: String,
    val normalized: String,
    val type: Int,
    val label: String,
    val isPrimary: Boolean = false,
)

@Immutable
data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val photoUri: String?,
    val starred: Boolean,
    val phones: List<PhoneEntry>,
) {
    val primaryNumber: String? get() = (phones.firstOrNull { it.isPrimary } ?: phones.firstOrNull())?.number
    val sortKey: String get() = name.trim().lowercase()
    val section: Char
        get() {
            val c = name.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return if (c.isLetter()) c else '#'
        }
}

@Immutable
data class LabeledValue(val value: String, val type: Int, val label: String)

@Immutable
data class ContactDetail(
    val id: Long,
    val rawContactId: Long?,
    val lookupKey: String,
    val name: String,
    val givenName: String,
    val familyName: String,
    val photoUri: String?,
    val starred: Boolean,
    val phones: List<PhoneEntry>,
    val emails: List<LabeledValue>,
    val company: String,
    val title: String,
    val address: String,
    val website: String,
    val birthday: String,
    val note: String,
    val nickname: String,
    val accountName: String?,
    val socials: List<SocialProfile> = emptyList(),
    val customFields: List<CustomField> = emptyList(),
    val connected: List<ConnectedAction> = emptyList(),
    /** Custom ringtone URI; null = phone default, "silent" = no sound. */
    val ringtone: String? = null,
)

enum class CallType { INCOMING, OUTGOING, MISSED, REJECTED, BLOCKED, VOICEMAIL }

@Immutable
data class CallEntry(
    val id: Long,
    val number: String,
    val name: String?,
    val photoUri: String?,
    val type: CallType,
    val date: Long,
    val duration: Long,
    val accountId: String?,
)

/** Consecutive calls with the same number on the same day, collapsed for display. */
@Immutable
data class CallGroup(
    val key: String,
    val number: String,
    val name: String?,
    val photoUri: String?,
    val latest: CallEntry,
    val calls: List<CallEntry>,
) {
    val count: Int get() = calls.size
}

/** A social row being edited: the network may change while the handle is kept. */
data class SocialDraft(val network: SocialNetwork, val handle: String)

/** Editable form model for the contact editor. */
data class ContactDraft(
    val id: Long? = null,
    val rawContactId: Long? = null,
    val givenName: String = "",
    val familyName: String = "",
    val phones: List<LabeledValue> = listOf(LabeledValue("", android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, "")),
    val emails: List<LabeledValue> = emptyList(),
    val company: String = "",
    val title: String = "",
    val address: String = "",
    val website: String = "",
    val birthday: String = "",
    val note: String = "",
    val photoBytes: ByteArray? = null,
    val removePhoto: Boolean = false,
    val existingPhotoUri: String? = null,
    val socials: List<SocialDraft> = emptyList(),
    val customFields: List<CustomField> = emptyList(),
) {
    val displayName: String get() = listOf(givenName.trim(), familyName.trim()).filter { it.isNotEmpty() }.joinToString(" ")
    val isValid: Boolean get() = displayName.isNotBlank() || phones.any { it.value.isNotBlank() }

    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

@Immutable
data class Profile(
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val company: String = "",
    val about: String = "",
    val photoPath: String? = null,
    val socials: List<SocialProfile> = emptyList(),
    /** Card background: a preset id from ProfileCard, or "photo" for [cardImage]. */
    val cardStyle: String = "aurora",
    val cardImage: String? = null,
    val cardBlur: Boolean = true,
    val cardMotion: Boolean = true,
) {
    val isEmpty: Boolean get() = name.isBlank() && phone.isBlank()

    fun toVCard(): String = buildString {
        appendLine("BEGIN:VCARD")
        appendLine("VERSION:3.0")
        appendLine("FN:${name.trim()}")
        val parts = name.trim().split(" ")
        appendLine("N:${parts.drop(1).joinToString(" ")};${parts.firstOrNull() ?: ""};;;")
        if (phone.isNotBlank()) appendLine("TEL;TYPE=CELL:${phone.trim()}")
        if (email.isNotBlank()) appendLine("EMAIL:${email.trim()}")
        if (company.isNotBlank()) appendLine("ORG:${company.trim()}")
        if (about.isNotBlank()) appendLine("NOTE:${about.trim()}")
        socials.forEach { s ->
            appendLine("X-SOCIALPROFILE;TYPE=${s.network.label.lowercase()}:${s.network.urlFor(s.handle)}")
        }
        socials.firstOrNull()?.let { appendLine("URL:${it.network.urlFor(it.handle)}") }
        append("END:VCARD")
    }
}
