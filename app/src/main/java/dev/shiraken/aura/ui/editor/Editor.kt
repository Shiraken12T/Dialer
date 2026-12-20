package dev.shiraken.aura.ui.editor

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import dev.shiraken.aura.data.CustomField
import dev.shiraken.aura.data.SocialDraft
import dev.shiraken.aura.data.SocialNetwork
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn

import android.app.Application
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.shiraken.aura.container
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.AuraTextField
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.data.CallPhotos
import dev.shiraken.aura.data.CallLook
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SectionLabel
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.data.ContactDraft
import dev.shiraken.aura.data.LabeledValue
import dev.shiraken.aura.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditorViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.container.contacts
    private val _draft = MutableStateFlow<ContactDraft?>(null)
    val draft: StateFlow<ContactDraft?> = _draft.asStateFlow()
    var saving by mutableStateOf(false)
        private set
    private var loaded = false

    fun load(id: Long?, number: String?) {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            val d = if (id != null) repo.draftFor(id) ?: ContactDraft() else ContactDraft(
                phones = listOf(LabeledValue(number.orEmpty(), Phone.TYPE_MOBILE, "")),
            )
            originalNumbers = d.phones.map { it.value }.filter { it.isNotBlank() }
            CallPhotos.lookForAny(getApplication(), originalNumbers)?.let { l ->
                hadLook = true
                look = l
                savedPhoto = CallPhotos.fileOf(getApplication(), l)
            }
            _draft.value = d
        }
    }

    // Call screen look (full-screen photo, its zoom and position, name font): kept by number,
    // applied when the contact is saved.
    private var originalNumbers: List<String> = emptyList()
    private var hadLook = false
    private var savedPhoto: java.io.File? = null
    var look by mutableStateOf(CallLook())
        private set
    var newPhoto by mutableStateOf<Uri?>(null)
        private set
    /** The full-screen photo to show: a just-picked image or the saved one. */
    val lookPhoto: Any? get() = if (look.file == null) null else newPhoto ?: savedPhoto

    fun updateLook(l: CallLook) { look = l }
    fun pickPhoto(uri: Uri, keep: CallLook = look) { newPhoto = uri; look = keep.copy(file = keep.file ?: "new", zoom = 1f, x = 0f, y = 0f) }
    fun removePhoto(keep: CallLook = look) { newPhoto = null; look = keep.copy(file = null, zoom = 1f, x = 0f, y = 0f) }

    private suspend fun applyLook(numbers: List<String>) {
        if (!hadLook && look.isEmpty) return
        CallPhotos.save(getApplication(), originalNumbers, numbers, look, newPhoto)
    }

    fun edit(transform: (ContactDraft) -> ContactDraft) = _draft.update { it?.let(transform) }

    fun setPhoto(uri: Uri) = viewModelScope.launch {
        val bytes = withContext(Dispatchers.IO) { SettingsRepository.compressImage(getApplication(), uri, 720) }
        if (bytes != null) edit { it.copy(photoBytes = bytes, removePhoto = false) }
    }

    fun save(onDone: (Long?) -> Unit) {
        val d = _draft.value ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            val id = repo.save(d)
            if (id != null) applyLook(d.phones.map { it.value }.filter { it.isNotBlank() })
            saving = false
            onDone(id)
        }
    }
}

private val phoneTypes = listOf(
    Phone.TYPE_MOBILE to "Mobile", Phone.TYPE_HOME to "Home", Phone.TYPE_WORK to "Work",
    Phone.TYPE_MAIN to "Main", Phone.TYPE_FAX_WORK to "Work fax", Phone.TYPE_PAGER to "Pager", Phone.TYPE_OTHER to "Other",
)
private val emailTypes = listOf(Email.TYPE_HOME to "Home", Email.TYPE_WORK to "Work", Email.TYPE_MOBILE to "Mobile", Email.TYPE_OTHER to "Other")

@Composable
fun EditorScreen(contactId: Long?, prefillNumber: String?, onDone: (Long?) -> Unit, onBack: () -> Unit) {
    val vm: EditorViewModel = viewModel(key = "editor-$contactId-$prefillNumber")
    vm.load(contactId, prefillNumber)
    val draft by vm.draft.collectAsStateWithLifecycle()
    val c = Aura.colors
    val context = LocalContext.current
    var typePicker by remember { mutableStateOf<Pair<Boolean, Int>?>(null) } // (isPhone, index)
    var photoSheet by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var socialPicker by remember { mutableStateOf<Int?>(null) } // -1 = add new

    var cropUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> cropUri = uri }
    var lookEditor by remember { mutableStateOf(false) }
    var keepLook by remember { mutableStateOf<CallLook?>(null) }
    val callPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { vm.pickPhoto(uri, keepLook ?: vm.look); lookEditor = true }
        keepLook = null
    }
    fun chooseCallPhoto(keep: CallLook? = null) {
        keepLook = keep
        callPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .imePadding(),
    ) {
        TopBar(if (contactId == null) "New contact" else "Edit contact", onBack = onBack) {
            AuraButton(
                if (vm.saving) "Saving…" else "Save",
                onClick = {
                    vm.save { id ->
                        if (id == null) Toast.makeText(context, "Couldn't save contact", Toast.LENGTH_SHORT).show()
                        onDone(id)
                    }
                },
                enabled = draft?.isValid == true && !vm.saving,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        val d = draft
        if (d != null) {
        LaunchedShowMore(d) { showMore = true }
        Column(
            Modifier
                .weight(1f)
                .bounceScroll()
                .verticalScroll(rememberScrollState(), flingBehavior = glideFling())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp),
        ) {
            // Photo
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.pressable(pressedScale = 0.94f) { photoSheet = true }) {
                    val bytes = d.photoBytes
                    val bitmap = remember(bytes) { bytes?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
                    if (bitmap != null) {
                        Image(bitmap, null, contentScale = ContentScale.Crop, modifier = Modifier.size(112.dp).clip(CircleShape))
                    } else {
                        Avatar(d.displayName.ifBlank { null }, if (d.removePhoto) null else d.existingPhotoUri, size = 112.dp, seed = d.displayName.ifBlank { "new" })
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(c.accent),
                        contentAlignment = Alignment.Center,
                    ) { Icon(AuraIcons.Camera, tint = c.onAccent, size = 18.dp) }
                }
            }

            if (contactId == null) {
                ScanButtons(onScanned = { sc ->
                    vm.edit { it.applyScan(sc) }
                    if (sc.company.isNotBlank() || sc.title.isNotBlank() || sc.address.isNotBlank() || sc.website.isNotBlank()) showMore = true
                    Toast.makeText(context, "Filled in from the scan. Check the details before saving.", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.padding(bottom = 4.dp))
            }

            SectionLabel("Name", Modifier.padding(start = 0.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AuraTextField(d.givenName, { v -> vm.edit { it.copy(givenName = v) } }, "First name", leading = AuraIcons.User,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                AuraTextField(d.familyName, { v -> vm.edit { it.copy(familyName = v) } }, "Last name", indent = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            }

            SectionLabel("Phone", Modifier.padding(start = 0.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                d.phones.forEachIndexed { i, p ->
                    LabeledField(
                        value = p.value,
                        onValueChange = { v -> vm.edit { it.copy(phones = it.phones.replace(i, p.copy(value = v))) } },
                        typeLabel = phoneTypes.firstOrNull { it.first == p.type }?.second ?: "Other",
                        onType = { typePicker = true to i },
                        onRemove = if (d.phones.size > 1) ({ vm.edit { it.copy(phones = it.phones.filterIndexed { j, _ -> j != i }) } }) else null,
                        placeholder = "Phone number",
                        keyboardType = KeyboardType.Phone,
                        icon = AuraIcons.Phone,
                    )
                }
                AddRow("Add phone") { vm.edit { it.copy(phones = it.phones + LabeledValue("", Phone.TYPE_MOBILE, "")) } }
            }

            SectionLabel("Email", Modifier.padding(start = 0.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                d.emails.forEachIndexed { i, e ->
                    LabeledField(
                        value = e.value,
                        onValueChange = { v -> vm.edit { it.copy(emails = it.emails.replace(i, e.copy(value = v))) } },
                        typeLabel = emailTypes.firstOrNull { it.first == e.type }?.second ?: "Other",
                        onType = { typePicker = false to i },
                        onRemove = { vm.edit { it.copy(emails = it.emails.filterIndexed { j, _ -> j != i }) } },
                        placeholder = "Email",
                        keyboardType = KeyboardType.Email,
                        icon = AuraIcons.Mail,
                    )
                }
                AddRow("Add email") { vm.edit { it.copy(emails = it.emails + LabeledValue("", Email.TYPE_HOME, "")) } }
            }

            SectionLabel("Work", Modifier.padding(start = 0.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AuraTextField(d.company, { v -> vm.edit { it.copy(company = v) } }, "Company", leading = AuraIcons.Briefcase,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                AuraTextField(d.title, { v -> vm.edit { it.copy(title = v) } }, "Job title", indent = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }

            SectionLabel("Social profiles", Modifier.padding(start = 0.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                d.socials.forEachIndexed { i, sp ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clip(RoundedCornerShape(12.dp)).pressable(pressedScale = 0.9f) { socialPicker = i }) {
                            dev.shiraken.aura.ui.common.SocialBadge(sp.network, size = 44.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        AuraTextField(
                            sp.handle,
                            { v -> vm.edit { it.copy(socials = it.socials.replace(i, sp.copy(handle = v))) } },
                            "${sp.network.label} ${sp.network.hint}",
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (sp.network == SocialNetwork.WHATSAPP_ID) KeyboardType.Phone else KeyboardType.Uri,
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                            ),
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(AuraIcons.Close, onClick = { vm.edit { it.copy(socials = it.socials.filterIndexed { j, _ -> j != i }) } }, tint = c.textMuted, size = 36.dp, iconSize = 18.dp, description = "Remove")
                    }
                }
                AddRow("Add Instagram, Discord, X…") { socialPicker = -1 }
            }

            SectionLabel("Custom fields", Modifier.padding(start = 0.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                d.customFields.forEachIndexed { i, f ->
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AuraTextField(f.label, { v -> vm.edit { it.copy(customFields = it.customFields.replace(i, f.copy(label = v))) } }, "Label (e.g. Gate code)", leading = AuraIcons.Type,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                            AuraTextField(f.value, { v -> vm.edit { it.copy(customFields = it.customFields.replace(i, f.copy(value = v))) } }, "Value", indent = true, singleLine = false,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                        }
                        Spacer(Modifier.width(6.dp))
                        IconButton(AuraIcons.Close, onClick = { vm.edit { it.copy(customFields = it.customFields.filterIndexed { j, _ -> j != i }) } }, tint = c.textMuted, size = 36.dp, iconSize = 18.dp, description = "Remove", modifier = Modifier.padding(top = 6.dp))
                    }
                }
                AddRow("Add field") { vm.edit { it.copy(customFields = it.customFields + CustomField("", "")) } }
            }

            AnimatedVisibility(!showMore, enter = fadeIn(), exit = fadeOut() + shrinkVertically()) {
                AddRow("More fields", modifier = Modifier.padding(top = 16.dp)) { showMore = true }
            }
            AnimatedVisibility(showMore, enter = fadeIn(Aura.motion.soft()) + expandVertically(Aura.motion.soft()), exit = fadeOut()) {
                Column {
                    SectionLabel("More", Modifier.padding(start = 0.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AuraTextField(d.address, { v -> vm.edit { it.copy(address = v) } }, "Address", leading = AuraIcons.MapPin, singleLine = false)
                        AuraTextField(d.website, { v -> vm.edit { it.copy(website = v) } }, "Website", leading = AuraIcons.Globe,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                        AuraTextField(d.birthday, { v -> vm.edit { it.copy(birthday = v) } }, "Birthday (YYYY-MM-DD)", leading = AuraIcons.Calendar,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        AuraTextField(d.note, { v -> vm.edit { it.copy(note = v) } }, "Notes", leading = AuraIcons.Note, singleLine = false,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                    }
                }
            }
        }
        }
    }

    typePicker?.let { (isPhone, index) ->
        AuraSheet(onDismiss = { typePicker = null }, title = "Label") { dismiss ->
            (if (isPhone) phoneTypes else emailTypes).forEach { (type, label) ->
                SettingRow(label, onClick = {
                    vm.edit {
                        if (isPhone) it.copy(phones = it.phones.replace(index, it.phones[index].copy(type = type)))
                        else it.copy(emails = it.emails.replace(index, it.emails[index].copy(type = type)))
                    }
                    dismiss()
                })
            }
        }
    }

    socialPicker?.let { index ->
        AuraSheet(onDismiss = { socialPicker = null }, title = if (index < 0) "Add social profile" else "Change network") { dismiss ->
            Column(Modifier.heightIn(max = 460.dp).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling())) {
                SocialNetwork.entries.forEach { n ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(pressedScale = 0.985f) {
                                vm.edit {
                                    if (index < 0) it.copy(socials = it.socials + SocialDraft(n, ""))
                                    else it.copy(socials = it.socials.replace(index, it.socials[index].copy(network = n)))
                                }
                                dismiss()
                            }
                            .padding(horizontal = 20.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dev.shiraken.aura.ui.common.SocialBadge(n, size = 34.dp)
                        Spacer(Modifier.width(14.dp))
                        Txt(n.label, style = Aura.type.subtitle)
                    }
                }
            }
        }
    }

    cropUri?.let { uri ->
        dev.shiraken.aura.ui.common.CircleCropper(
            uri,
            onDone = { bytes -> vm.edit { it.copy(photoBytes = bytes, removePhoto = false) }; cropUri = null },
            onCancel = { cropUri = null },
        )
    }

    if (photoSheet) {
        AuraSheet(onDismiss = { photoSheet = false }, title = "Contact photo") { dismiss ->
            SettingRow("Choose photo", icon = AuraIcons.Camera, onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                dismiss()
            })
            val d = draft
            if (d != null && (d.photoBytes != null || (d.existingPhotoUri != null && !d.removePhoto))) {
                SettingRow("Remove photo", icon = AuraIcons.Trash, iconTint = c.danger, onClick = {
                    vm.edit { it.copy(photoBytes = null, removePhoto = true) }
                    dismiss()
                })
            }
            dev.shiraken.aura.core.design.Divider(inset = 20.dp)
            SettingRow(
                "Full-screen call photo",
                subtitle = if (vm.lookPhoto == null) "Fills the call screen when they call" else "Zoom, move or change it",
                icon = AuraIcons.Image,
                onClick = { if (vm.lookPhoto == null) chooseCallPhoto() else lookEditor = true; dismiss() },
            )
            SettingRow(
                "Name style",
                subtitle = "Font for their name on the call screen: " + vm.look.font.label,
                icon = AuraIcons.Edit,
                onClick = { lookEditor = true; dismiss() },
            )
        }
    }

    if (lookEditor) {
        dev.shiraken.aura.ui.common.CallLookEditor(
            name = draft?.displayName.orEmpty(),
            photo = vm.lookPhoto,
            initial = vm.look,
            onChoosePhoto = { l -> chooseCallPhoto(l) },
            onRemovePhoto = { l -> vm.removePhoto(l) },
            onCancel = { lookEditor = false },
            onDone = { l -> vm.updateLook(l); lookEditor = false },
        )
    }
}

@Composable
private fun LaunchedShowMore(d: ContactDraft, show: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(d.id) {
        if (d.address.isNotBlank() || d.website.isNotBlank() || d.birthday.isNotBlank() || d.note.isNotBlank()) show()
    }
}

private fun <T> List<T>.replace(index: Int, value: T): List<T> = mapIndexed { i, v -> if (i == index) value else v }

@Composable
private fun LabeledField(
    value: String,
    onValueChange: (String) -> Unit,
    typeLabel: String,
    onType: () -> Unit,
    onRemove: (() -> Unit)?,
    placeholder: String,
    keyboardType: KeyboardType,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    val c = Aura.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        AuraTextField(
            value, onValueChange, placeholder,
            leading = icon,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.weight(1f),
            trailing = {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(c.surface)
                        .pressable(onClick = onType)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(typeLabel, style = Aura.type.caption, color = c.textMuted)
                    Icon(AuraIcons.ChevronDown, tint = c.textMuted, size = 14.dp)
                }
            },
        )
        if (onRemove != null) {
            Spacer(Modifier.width(6.dp))
            IconButton(AuraIcons.Close, onClick = onRemove, tint = c.textMuted, size = 36.dp, iconSize = 18.dp, description = "Remove")
        }
    }
}

@Composable
private fun AddRow(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Aura.colors
    Row(
        modifier
            .clip(CircleShape)
            .pressable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AuraIcons.Plus, tint = c.accent, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Txt(label, style = Aura.type.label, color = c.accent)
    }
}


/** Merges scanned details into the draft: fills empty fields and adds new numbers and emails. */
private fun ContactDraft.applyScan(sc: dev.shiraken.aura.data.Scanned): ContactDraft {
    val words = sc.name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val digits = { n: String -> n.filter(Char::isDigit).takeLast(9) }
    val havePhones = phones.filter { it.value.isNotBlank() }
    val newPhones = sc.phones.filter { p -> havePhones.none { digits(it.value) == digits(p) } }
        .map { LabeledValue(it, android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, "") }
    val newEmails = sc.emails.filter { e -> emails.none { it.value.equals(e, true) } }
        .map { LabeledValue(it, android.provider.ContactsContract.CommonDataKinds.Email.TYPE_WORK, "") }
    return copy(
        givenName = givenName.ifBlank { words.firstOrNull().orEmpty() },
        familyName = familyName.ifBlank { if (givenName.isBlank()) words.drop(1).joinToString(" ") else "" },
        phones = (havePhones + newPhones).ifEmpty { phones },
        emails = emails + newEmails,
        company = company.ifBlank { sc.company },
        title = title.ifBlank { sc.title },
        address = address.ifBlank { sc.address },
        website = website.ifBlank { sc.website },
    )
}
