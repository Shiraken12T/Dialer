package dev.shiraken.aura.ui.profile

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import dev.shiraken.aura.core.design.ActionBubble
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.AuraTextField
import dev.shiraken.aura.core.design.Avatar
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.SectionLabel
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.Profile
import dev.shiraken.aura.data.SocialNetwork
import dev.shiraken.aura.data.SocialProfile
import dev.shiraken.aura.ui.common.SocialBadge
import dev.shiraken.aura.core.design.AuraSwitch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.heightIn
import dev.shiraken.aura.ui.Actions
import dev.shiraken.aura.ui.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ProfileScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val profile by vm.profile.collectAsStateWithLifecycle()

    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var company by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }
    var photoSheet by remember { mutableStateOf(false) }
    var socials by remember { mutableStateOf(listOf<SocialProfile>()) }
    var socialPicker by remember { mutableStateOf(false) }

    fun startEdit(p: Profile) {
        name = p.name; phone = p.phone; email = p.email; company = p.company; about = p.about
        socials = p.socials
        editing = true
    }
    LaunchedEffect(profile.isEmpty) { if (profile.isEmpty && !editing) startEdit(profile) }

    var cropUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> cropUri = uri }
    val cardPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.setCardImage(uri) }
    fun pickCardPhoto() = cardPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Column(Modifier.fillMaxSize().background(c.bg).imePadding()) {
        TopBar("My profile", onBack = onBack) {
            if (editing) {
                AuraButton("Save", onClick = {
                    vm.saveProfile(profile.copy(
                        name = name.trim(), phone = phone.trim(), email = email.trim(), company = company.trim(), about = about.trim(),
                        socials = socials.map { it.copy(handle = SocialNetwork.cleanHandle(it.handle)) }.filter { it.handle.isNotBlank() },
                    ))
                    editing = false
                }, enabled = name.isNotBlank() || phone.isNotBlank(), modifier = Modifier.padding(end = 8.dp))
            } else {
                dev.shiraken.aura.core.design.IconButton(AuraIcons.Edit, onClick = { startEdit(profile) }, description = "Edit profile")
            }
        }
        Column(
            Modifier
                .weight(1f)
                .bounceScroll()
                .verticalScroll(rememberScrollState(), flingBehavior = glideFling())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Card: a live background (preset, or your photo) with your details on top.
            val style = CardStyle.of(profile.cardStyle)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (profile.socials.isEmpty()) 300.dp else 344.dp)
                    .shadow(18.dp, RoundedCornerShape(32.dp))
                    .clip(RoundedCornerShape(32.dp)),
            ) {
                CardBackground(
                    if (style == CardStyle.PHOTO && profile.cardImage == null) CardStyle.AURORA else style,
                    profile.cardImage, profile.cardBlur, profile.cardMotion, Modifier.fillMaxSize(),
                )
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.pressable(pressedScale = 0.9f, haptic = true) { photoSheet = true }) {
                        Box(Modifier.size(112.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f)).padding(4.dp)) {
                            Avatar(profile.name.ifBlank { null }, profile.photoPath, size = 104.dp, seed = "me")
                        }
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(34.dp).clip(CircleShape).background(Color.White),
                            contentAlignment = Alignment.Center,
                        ) { Icon(AuraIcons.Camera, tint = Color.Black, size = 17.dp) }
                    }
                    Spacer(Modifier.height(14.dp))
                    Txt(profile.name.ifBlank { "Your name" }, style = Aura.type.title, color = Color.White, align = TextAlign.Center)
                    if (profile.phone.isNotBlank()) Txt(PhoneFormat.format(context, profile.phone), style = Aura.type.body, color = Color.White.copy(alpha = 0.88f))
                    if (profile.about.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Txt(profile.about, style = Aura.type.caption, color = Color.White.copy(alpha = 0.82f), align = TextAlign.Center, maxLines = 2)
                    }
                    if (profile.socials.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        SocialStrip(profile)
                    }
                }
                Box(
                    Modifier.align(Alignment.TopEnd).padding(12.dp).size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.28f))
                        .pressable(pressedScale = 0.85f, haptic = true) { showQr = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(AuraIcons.Qr, tint = Color.White, size = 20.dp) }
            }
            Spacer(Modifier.height(20.dp))
            if (!profile.isEmpty) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ActionBubble(AuraIcons.Qr, "QR code", { showQr = true })
                    ActionBubble(AuraIcons.Share, "Share", { Actions.shareVCard(context, profile.toVCard(), profile.name) })
                    ActionBubble(AuraIcons.Clipboard, "Copy", { Actions.copy(context, "My number", profile.phone) }, enabled = profile.phone.isNotBlank())
                }
            }

            if (editing) {
                SectionLabel("Card style", Modifier.fillMaxWidth().padding(start = 0.dp))
                CardStylePicker(profile, onPick = { st -> vm.updateProfile { it.copy(cardStyle = st.id) } }, onPickPhoto = { pickCardPhoto() })
                Spacer(Modifier.height(10.dp))
                dev.shiraken.aura.core.design.Card(Modifier.fillMaxWidth()) {
                    SettingRow("Blur background", subtitle = "Soft-focus the photo or effect behind your details", icon = AuraIcons.Droplet,
                        trailing = { AuraSwitch(profile.cardBlur, { v -> vm.updateProfile { it.copy(cardBlur = v) } }) })
                    SettingRow("Animate background", subtitle = "Let the effect drift and shimmer", icon = AuraIcons.Wave,
                        trailing = { AuraSwitch(profile.cardMotion, { v -> vm.updateProfile { it.copy(cardMotion = v) } }) })
                }
                SectionLabel("Details", Modifier.fillMaxWidth().padding(start = 0.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AuraTextField(name, { name = it }, "Name", leading = AuraIcons.User, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                    AuraTextField(phone, { phone = it }, "Phone number", leading = AuraIcons.Phone, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    AuraTextField(email, { email = it }, "Email", leading = AuraIcons.Mail, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    AuraTextField(company, { company = it }, "Company", leading = AuraIcons.Briefcase, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                    AuraTextField(about, { about = it }, "About / status", leading = AuraIcons.Note, singleLine = false, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                }
                SectionLabel("Social profiles", Modifier.fillMaxWidth().padding(start = 0.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    socials.forEachIndexed { i, sp ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SocialBadge(sp.network, size = 40.dp)
                            Spacer(Modifier.width(10.dp))
                            AuraTextField(
                                sp.handle, { v -> socials = socials.toMutableList().also { it[i] = sp.copy(handle = v) } },
                                "${sp.network.label} ${sp.network.hint}", modifier = Modifier.weight(1f),
                            )
                            dev.shiraken.aura.core.design.IconButton(AuraIcons.Close, onClick = { socials = socials.filterIndexed { j, _ -> j != i } }, description = "Remove", tint = c.textMuted)
                        }
                    }
                    SettingRow("Add Instagram, Discord, X…", icon = AuraIcons.At, onClick = { socialPicker = true })
                }
                Spacer(Modifier.height(12.dp))
                SettingRow(
                    "Import from device profile",
                    subtitle = "Fill empty fields from the \"Me\" contact",
                    icon = AuraIcons.Import,
                    onClick = {
                        vm.importDeviceProfile { ok ->
                            if (ok) editing = false
                            else Toast.makeText(context, "No device profile found", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            } else {
                SectionLabel("Details", Modifier.fillMaxWidth().padding(start = 0.dp))
                dev.shiraken.aura.core.design.Card(Modifier.fillMaxWidth()) {
                    DetailLine(AuraIcons.Phone, "Phone", profile.phone.ifBlank { "—" })
                    DetailLine(AuraIcons.Mail, "Email", profile.email.ifBlank { "—" })
                    DetailLine(AuraIcons.Briefcase, "Company", profile.company.ifBlank { "—" })
                }
                if (profile.socials.isNotEmpty()) {
                    SectionLabel("Social", Modifier.fillMaxWidth().padding(start = 0.dp))
                    dev.shiraken.aura.core.design.Card(Modifier.fillMaxWidth()) {
                        profile.socials.forEach { sp ->
                            Row(
                                Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { dev.shiraken.aura.data.SocialActions.open(context, sp) }.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SocialBadge(sp.network, size = 36.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Txt(sp.handle, style = Aura.type.subtitle, maxLines = 1)
                                    Txt(sp.network.label, style = Aura.type.caption, color = c.textMuted)
                                }
                                Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 18.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQr) QrPopup(profile) { showQr = false }

    if (socialPicker) {
        AuraSheet(onDismiss = { socialPicker = false }, title = "Add social profile") { dismiss ->
            Column(Modifier.heightIn(max = 460.dp).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling())) {
                SocialNetwork.entries.forEach { n ->
                    Row(
                        Modifier.fillMaxWidth().pressable(pressedScale = 0.985f) { socials = socials + SocialProfile(n, ""); dismiss() }.padding(horizontal = 20.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SocialBadge(n, size = 34.dp)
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
            onDone = { bytes -> vm.setProfilePhotoBytes(bytes); cropUri = null },
            onCancel = { cropUri = null },
            outputSize = 640,
        )
    }

    if (photoSheet) {
        AuraSheet(onDismiss = { photoSheet = false }, title = "Profile photo") { dismiss ->
            SettingRow("Choose photo", icon = AuraIcons.Camera, onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                dismiss()
            })
            if (profile.photoPath != null) {
                SettingRow("Remove photo", icon = AuraIcons.Trash, iconTint = c.danger, onClick = { vm.setProfilePhoto(null); dismiss() })
            }
        }
    }
}

@Composable
private fun DetailLine(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    val c = Aura.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, tint = c.accent, size = 20.dp)
        Spacer(Modifier.width(16.dp))
        Column {
            Txt(value, style = Aura.type.subtitle)
            Txt(label, style = Aura.type.caption, color = c.textMuted)
        }
    }
}

private fun qrBitmap(text: String, size: Int): ImageBitmap? = runCatching {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.CHARACTER_SET to "UTF-8"))
    val pixels = IntArray(size * size)
    for (y in 0 until size) for (x in 0 until size) pixels[y * size + x] = if (matrix[x, y]) 0xFF15131F.toInt() else 0xFFFFFFFF.toInt()
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()
