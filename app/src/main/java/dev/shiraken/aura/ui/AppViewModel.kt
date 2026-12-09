package dev.shiraken.aura.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.shiraken.aura.container
import dev.shiraken.aura.data.CallEntry
import dev.shiraken.aura.data.CallGroup
import dev.shiraken.aura.data.CallLogRepository
import dev.shiraken.aura.data.Contact
import dev.shiraken.aura.data.Profile
import dev.shiraken.aura.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Activity-scoped state shared by every tab. Lists are driven by ContentObservers, so edits made
 * anywhere (this app, the system, sync) show up live.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container

    /** Bumped after permissions are granted so observers re-query. */
    private val permissionTick = MutableStateFlow(0)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val allContacts: StateFlow<List<Contact>> = permissionTick
        .flatMapLatest { c.contacts.observeContacts() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Everyone except private contacts: what every list, search and picker shows. */
    val contacts: StateFlow<List<Contact>> = combine(allContacts, dev.shiraken.aura.data.ContactMeta.all) { list, meta ->
        if (meta.values.none { it.private }) list
        else list.filterNot { meta[dev.shiraken.aura.data.ContactMeta.keyOf(it)]?.private == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Private contacts, shown only after the screen lock is confirmed. */
    val privateContacts: StateFlow<List<Contact>> = combine(allContacts, dev.shiraken.aura.data.ContactMeta.all) { list, meta ->
        list.filter { meta[dev.shiraken.aura.data.ContactMeta.keyOf(it)]?.private == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val allCalls: StateFlow<List<CallEntry>> = permissionTick
        .flatMapLatest { c.callLog.observe() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Call history without private contacts' calls. */
    val calls: StateFlow<List<CallEntry>> = combine(allCalls, privateContacts) { list, hidden ->
        if (hidden.isEmpty()) list
        else {
            val numbers = hidden.flatMap { p -> p.phones.map { dev.shiraken.aura.core.util.PhoneFormat.normalize(it.number).takeLast(9) } }.toHashSet()
            list.filterNot { dev.shiraken.aura.core.util.PhoneFormat.normalize(it.number).takeLast(9) in numbers }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<Settings?> = c.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val groupedCalls: StateFlow<List<CallGroup>> = combine(calls, c.settings.settings, contacts) { list, s, people ->
        val byNumber = HashMap<String, String>()
        people.forEach { p -> p.phones.forEach { ph -> byNumber[dev.shiraken.aura.core.util.PhoneFormat.normalize(ph.number).takeLast(9)] = "c${p.id}" } }
        CallLogRepository.group(list, s.groupCalls) { n -> byNumber[dev.shiraken.aura.core.util.PhoneFormat.normalize(n).takeLast(9)] }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val profile: StateFlow<Profile> = c.settings.profile
        .stateIn(viewModelScope, SharingStarted.Eagerly, Profile())

    val blocked: StateFlow<List<Pair<Long, String>>> = c.blocked.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refreshPermissions() { permissionTick.value++ }

    fun updateSettings(transform: (Settings) -> Settings) = viewModelScope.launch { c.settings.update(transform) }

    fun setStarred(id: Long, starred: Boolean) = viewModelScope.launch { c.contacts.setStarred(id, starred) }
    fun mergeContacts(ids: List<Long>, done: (Boolean) -> Unit = {}) = viewModelScope.launch { done(c.contacts.merge(ids)) }
    fun mergeGroups(groups: List<List<Long>>, done: (Int) -> Unit = {}) = viewModelScope.launch { done(c.contacts.mergeGroups(groups)) }
    fun setRingtone(id: Long, uri: String?) = viewModelScope.launch { c.contacts.setRingtone(id, uri) }

    fun deleteContact(id: Long, lookup: String) = viewModelScope.launch { c.contacts.delete(id, lookup) }

    fun deleteCalls(ids: List<Long>) = viewModelScope.launch { c.callLog.delete(ids) }

    fun clearCallLog() = viewModelScope.launch { c.callLog.clearAll() }

    fun markMissedRead() = viewModelScope.launch { c.callLog.markMissedRead() }

    fun block(number: String) = viewModelScope.launch { c.blocked.block(number) }

    fun unblock(number: String) = viewModelScope.launch { c.blocked.unblock(number) }

    fun saveProfile(p: Profile) = viewModelScope.launch { c.settings.saveProfile(p) }

    fun setProfilePhotoBytes(bytes: ByteArray) = viewModelScope.launch {
        val path = c.settings.importProfilePhoto(bytes)
        c.settings.saveProfile(profile.value.copy(photoPath = path))
    }

    fun setProfilePhoto(uri: Uri?) = viewModelScope.launch {
        val cur = profile.value
        if (uri == null) {
            c.settings.removeProfilePhoto()
            c.settings.saveProfile(cur.copy(photoPath = null))
        } else {
            val path = c.settings.importProfilePhoto(uri) ?: return@launch
            c.settings.saveProfile(cur.copy(photoPath = path))
        }
    }

    fun setCardImage(uri: Uri) = viewModelScope.launch {
        val path = c.settings.importCardImage(uri) ?: return@launch
        c.settings.saveProfile(profile.value.copy(cardImage = path, cardStyle = "photo"))
    }

    fun updateProfile(t: (Profile) -> Profile) = viewModelScope.launch { c.settings.saveProfile(t(profile.value)) }

    fun importDeviceProfile(onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val p = c.contacts.deviceProfile()
        if (p != null) {
            val cur = profile.value
            c.settings.saveProfile(
                cur.copy(
                    name = cur.name.ifBlank { p.name },
                    phone = cur.phone.ifBlank { p.phone },
                    email = cur.email.ifBlank { p.email },
                    company = cur.company.ifBlank { p.company },
                ),
            )
        }
        onResult(p != null)
    }
}
