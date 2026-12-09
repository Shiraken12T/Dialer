package dev.shiraken.aura.ui.settings

import dev.shiraken.aura.core.design.glideFling
import dev.shiraken.aura.core.design.bounceScroll
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shiraken.aura.ui.AppViewModel
import dev.shiraken.aura.BuildConfig
import dev.shiraken.aura.core.design.Aura
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraDialog
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraTextField
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.Card
import dev.shiraken.aura.core.design.Divider
import dev.shiraken.aura.core.design.Icon
import dev.shiraken.aura.core.design.IconButton
import dev.shiraken.aura.core.design.SectionLabel
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.core.design.TopBar
import dev.shiraken.aura.core.design.Txt
import dev.shiraken.aura.core.design.pressable
import dev.shiraken.aura.core.util.PhoneFormat
import dev.shiraken.aura.data.Settings
import dev.shiraken.aura.telecom.TelecomHelper
import dev.shiraken.aura.ui.LocalCaller
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------------------------
// Voicemail
// ---------------------------------------------------------------------------------------------

@Composable
fun VoicemailScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val caller = LocalCaller.current
    val carrier = remember { carrierVoicemail(context) }
    var number by remember { mutableStateOf(settings.voicemailNumber) }
    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Voicemail", onBack = onBack)
        Column(Modifier.weight(1f).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling()).navigationBarsPadding().padding(bottom = 32.dp)) {
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(c.accentSoft), contentAlignment = Alignment.Center) {
                        Icon(AuraIcons.Voicemail, tint = c.accent, size = 32.dp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Txt("Listen to your messages", style = Aura.type.subtitle)
                    Txt(
                        when {
                            settings.voicemailNumber.isNotBlank() -> "Calls ${PhoneFormat.format(context, settings.voicemailNumber)}"
                            carrier != null -> "Calls your carrier's voicemail · ${PhoneFormat.format(context, carrier)}"
                            else -> "Calls your carrier's voicemail"
                        },
                        style = Aura.type.caption, color = c.textMuted,
                    )
                    Spacer(Modifier.height(14.dp))
                    AuraButton("Call voicemail", icon = AuraIcons.Phone, onClick = {
                        if (settings.voicemailNumber.isNotBlank()) caller.call(settings.voicemailNumber) else TelecomHelper.voicemail(context)
                    })
                    Spacer(Modifier.height(6.dp))
                    Txt("Tip: hold 1 on the dial pad", style = Aura.type.caption, color = c.textFaint)
                }
            }

            SectionLabel("Voicemail number")
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    AuraTextField(
                        number, { number = it.filter { ch -> ch.isDigit() || ch in "+*#,;" } },
                        placeholder = carrier?.let { "Carrier default · $it" } ?: "Use carrier default",
                        leading = AuraIcons.Hash,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AuraButton("Save", onClick = { vm.updateSettings { it.copy(voicemailNumber = number.trim()) } }, enabled = number.trim() != settings.voicemailNumber)
                        if (settings.voicemailNumber.isNotBlank()) {
                            AuraButton("Reset", style = ButtonStyle.Ghost, onClick = { number = ""; vm.updateSettings { it.copy(voicemailNumber = "") } })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Txt("Leave empty to use the number your carrier provides.", style = Aura.type.caption, color = c.textMuted)
                }
            }

            SectionLabel("Carrier")
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                SettingRow(
                    "Voicemail settings", subtitle = "Greeting, PIN and visual voicemail from your carrier", icon = AuraIcons.Sliders,
                    onClick = { openSystem(context, Intent(TelephonyManager.ACTION_CONFIGURE_VOICEMAIL)) },
                    trailing = { Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 20.dp) },
                )
                Divider(inset = 68.dp)
                SettingRow(
                    "Voicemail notifications", icon = AuraIcons.Music,
                    onClick = {
                        openSystem(
                            context,
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    },
                    trailing = { Icon(AuraIcons.ChevronRight, tint = c.textFaint, size = 20.dp) },
                )
            }
        }
    }
}

@android.annotation.SuppressLint("MissingPermission")
private fun carrierVoicemail(context: Context): String? {
    if (BuildConfig.DEMO) return null
    return runCatching { context.getSystemService(TelephonyManager::class.java)?.voiceMailNumber }.getOrNull()?.takeIf { it.isNotBlank() }
}

private fun openSystem(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { android.widget.Toast.makeText(context, "Not available on this phone", android.widget.Toast.LENGTH_SHORT).show() }
}

// ---------------------------------------------------------------------------------------------
// Emergency numbers
// ---------------------------------------------------------------------------------------------

data class EmergencyNumber(val label: String, val number: String, val primary: Boolean = false)

object EmergencyNumbers {
    private val countries: Map<String, Pair<String, List<EmergencyNumber>>> = mapOf(
        "IN" to ("India" to listOf(
            EmergencyNumber("All emergencies", "112", true), EmergencyNumber("Police", "100"), EmergencyNumber("Fire", "101"),
            EmergencyNumber("Ambulance", "102"), EmergencyNumber("Emergency medical", "108"), EmergencyNumber("Women helpline", "1091"),
            EmergencyNumber("Child helpline", "1098"), EmergencyNumber("Disaster management", "1078"), EmergencyNumber("Cyber crime", "1930"),
        )),
        "US" to ("United States" to listOf(
            EmergencyNumber("Emergency", "911", true), EmergencyNumber("Suicide & crisis lifeline", "988"),
            EmergencyNumber("Poison control", "18002221222"), EmergencyNumber("City services", "311"),
        )),
        "CA" to ("Canada" to listOf(EmergencyNumber("Emergency", "911", true), EmergencyNumber("Suicide crisis helpline", "988"), EmergencyNumber("Health info", "811"))),
        "GB" to ("United Kingdom" to listOf(
            EmergencyNumber("Emergency", "999", true), EmergencyNumber("Emergency (EU)", "112"), EmergencyNumber("NHS non-emergency", "111"), EmergencyNumber("Police non-emergency", "101"),
        )),
        "AU" to ("Australia" to listOf(EmergencyNumber("Emergency", "000", true), EmergencyNumber("From mobiles", "112"), EmergencyNumber("SES flood & storm", "132500"), EmergencyNumber("Lifeline", "131114"))),
        "NZ" to ("New Zealand" to listOf(EmergencyNumber("Emergency", "111", true), EmergencyNumber("Healthline", "0800611116"))),
        "AE" to ("UAE" to listOf(EmergencyNumber("Police", "999", true), EmergencyNumber("Ambulance", "998"), EmergencyNumber("Fire", "997"))),
        "SA" to ("Saudi Arabia" to listOf(EmergencyNumber("Unified emergency", "911", true), EmergencyNumber("Police", "999"), EmergencyNumber("Ambulance", "997"), EmergencyNumber("Fire", "998"))),
        "PK" to ("Pakistan" to listOf(EmergencyNumber("Police", "15", true), EmergencyNumber("Rescue", "1122"), EmergencyNumber("Fire", "16"), EmergencyNumber("Edhi ambulance", "115"))),
        "BD" to ("Bangladesh" to listOf(EmergencyNumber("National emergency", "999", true))),
        "JP" to ("Japan" to listOf(EmergencyNumber("Police", "110", true), EmergencyNumber("Fire & ambulance", "119"), EmergencyNumber("Coast guard", "118"))),
        "CN" to ("China" to listOf(EmergencyNumber("Police", "110", true), EmergencyNumber("Ambulance", "120"), EmergencyNumber("Fire", "119"), EmergencyNumber("Traffic accidents", "122"))),
        "KR" to ("South Korea" to listOf(EmergencyNumber("Police", "112", true), EmergencyNumber("Fire & ambulance", "119"))),
        "SG" to ("Singapore" to listOf(EmergencyNumber("Police", "999", true), EmergencyNumber("Ambulance & fire", "995"))),
        "MY" to ("Malaysia" to listOf(EmergencyNumber("Emergency", "999", true), EmergencyNumber("From mobiles", "112"))),
        "PH" to ("Philippines" to listOf(EmergencyNumber("Emergency", "911", true))),
        "ID" to ("Indonesia" to listOf(EmergencyNumber("Emergency", "112", true), EmergencyNumber("Police", "110"), EmergencyNumber("Ambulance", "118"), EmergencyNumber("Fire", "113"))),
        "BR" to ("Brazil" to listOf(EmergencyNumber("Police", "190", true), EmergencyNumber("Ambulance", "192"), EmergencyNumber("Fire", "193"))),
        "MX" to ("Mexico" to listOf(EmergencyNumber("Emergency", "911", true))),
        "ZA" to ("South Africa" to listOf(EmergencyNumber("From mobiles", "112", true), EmergencyNumber("Police", "10111"), EmergencyNumber("Ambulance", "10177"))),
        "NG" to ("Nigeria" to listOf(EmergencyNumber("Emergency", "112", true), EmergencyNumber("Police", "199"))),
        "RU" to ("Russia" to listOf(EmergencyNumber("Emergency", "112", true), EmergencyNumber("Fire", "101"), EmergencyNumber("Police", "102"), EmergencyNumber("Ambulance", "103"))),
    )
    private val europe = setOf("DE", "FR", "ES", "IT", "NL", "BE", "AT", "PT", "IE", "SE", "DK", "FI", "NO", "PL", "CZ", "GR", "CH", "HU", "RO", "TR")
    private val fallback = listOf(EmergencyNumber("Emergency", "112", true), EmergencyNumber("Emergency (Americas)", "911"))

    fun country(context: Context): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val iso = listOfNotNull(
            runCatching { tm?.networkCountryIso }.getOrNull(),
            runCatching { tm?.simCountryIso }.getOrNull(),
            java.util.Locale.getDefault().country,
        ).firstOrNull { it.isNotBlank() } ?: ""
        return iso.uppercase()
    }

    fun forCountry(iso: String): Pair<String, List<EmergencyNumber>> = countries[iso]
        ?: if (iso in europe) (java.util.Locale("", iso).displayCountry to listOf(EmergencyNumber("All emergencies", "112", true), EmergencyNumber("Child helpline", "116111")))
        else ("International" to fallback)

    val allCountries: List<String> get() = (countries.keys + europe).sortedBy { java.util.Locale("", it).displayCountry }

    /** Stored as "label|number" lines. */
    fun parseCustom(raw: String): List<EmergencyNumber> = raw.split('\n').mapNotNull { l ->
        val i = l.indexOf('|'); if (i <= 0) null else EmergencyNumber(l.substring(0, i), l.substring(i + 1))
    }

    fun encodeCustom(list: List<EmergencyNumber>) = list.joinToString("\n") { "${it.label.replace('|', ' ').replace('\n', ' ')}|${it.number}" }
}

@Composable
fun EmergencyScreen(vm: AppViewModel, settings: Settings, onBack: () -> Unit) {
    val c = Aura.colors
    val context = LocalContext.current
    val caller = LocalCaller.current
    val detected = remember { EmergencyNumbers.country(context) }
    val iso = settings.emergencyCountry.ifBlank { detected }
    val (countryName, preset) = EmergencyNumbers.forCountry(iso)
    val custom = remember(settings.emergencyCustom) { EmergencyNumbers.parseCustom(settings.emergencyCustom) }
    var confirm by remember { mutableStateOf<EmergencyNumber?>(null) }
    var adding by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("Emergency numbers", onBack = onBack)
        Column(Modifier.weight(1f).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling()).navigationBarsPadding().padding(bottom = 32.dp)) {
            preset.firstOrNull { it.primary }?.let { main -> SosCard(main, countryName) { confirm = main } }

            Row(Modifier.padding(start = 24.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("${countryName.uppercase()} · PRELOADED", style = Aura.type.overline, color = c.textMuted, modifier = Modifier.weight(1f))
                Txt("Change", style = Aura.type.label, color = c.accent, modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable { picking = true }.padding(6.dp))
            }
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                preset.forEachIndexed { i, e ->
                    if (i > 0) Divider(inset = 68.dp)
                    EmergencyRow(e, onCall = { confirm = e })
                }
            }

            SectionLabel("Your numbers")
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                custom.forEachIndexed { i, e ->
                    if (i > 0) Divider(inset = 68.dp)
                    EmergencyRow(e, onCall = { confirm = e }, onRemove = {
                        vm.updateSettings { s -> s.copy(emergencyCustom = EmergencyNumbers.encodeCustom(custom - e)) }
                    })
                }
                if (custom.isNotEmpty()) Divider()
                SettingRow("Add a number", subtitle = "Local hospital, building security, a family doctor…", icon = AuraIcons.Plus, onClick = { adding = true })
            }
            Txt(
                "Emergency calls can be placed even without a SIM where your network allows it.",
                style = Aura.type.caption, color = c.textFaint,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }

    confirm?.let { e ->
        AuraDialog(
            title = "Call ${e.label}?",
            onDismiss = { confirm = null },
            confirmText = "Call ${e.number}",
            danger = true,
            onConfirm = { confirm = null; caller.call(e.number) },
        ) { Txt("This will place a call to ${e.number}.", style = Aura.type.body, color = c.textMuted) }
    }
    if (adding) {
        var label by remember { mutableStateOf("") }
        var num by remember { mutableStateOf("") }
        AuraDialog(
            title = "Add emergency number",
            onDismiss = { adding = false },
            confirmText = "Add",
            onConfirm = {
                if (num.isNotBlank()) {
                    val next = custom + EmergencyNumber(label.trim().ifBlank { "Emergency" }, num.trim())
                    vm.updateSettings { s -> s.copy(emergencyCustom = EmergencyNumbers.encodeCustom(next)) }
                }
                adding = false
            },
        ) {
            AuraTextField(label, { label = it }, placeholder = "Label (e.g. City hospital)")
            Spacer(Modifier.height(8.dp))
            AuraTextField(num, { num = it.filter { ch -> ch.isDigit() || ch in "+*#" } }, placeholder = "Number", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        }
    }
    if (picking) {
        dev.shiraken.aura.core.design.AuraSheet(onDismiss = { picking = false }, title = "Country") { dismiss ->
            Column(Modifier.height(420.dp).bounceScroll().verticalScroll(rememberScrollState(), flingBehavior = glideFling())) {
                SettingRow(
                    "Automatic", subtitle = EmergencyNumbers.forCountry(detected).first, icon = AuraIcons.Globe,
                    onClick = { vm.updateSettings { it.copy(emergencyCountry = "") }; dismiss() },
                    trailing = { if (settings.emergencyCountry.isBlank()) Icon(AuraIcons.Check, tint = c.accent) },
                )
                EmergencyNumbers.allCountries.forEach { code ->
                    SettingRow(
                        EmergencyNumbers.forCountry(code).first, subtitle = EmergencyNumbers.forCountry(code).second.first().number,
                        onClick = { vm.updateSettings { it.copy(emergencyCountry = code) }; dismiss() },
                        trailing = { if (settings.emergencyCountry == code) Icon(AuraIcons.Check, tint = c.accent) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SosCard(main: EmergencyNumber, country: String, onCall: () -> Unit) {
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        while (true) {
            pulse.animateTo(1.06f, spring(dampingRatio = 0.35f, stiffness = 200f))
            pulse.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 200f))
            delay(900)
        }
    }
    val red = Color(0xFFE5383B)
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFFFF5A5F), Color(0xFFB5179E))))
            .pressable(pressedScale = 0.95f, haptic = true, onClick = onCall)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp).graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }.clip(androidx.compose.foundation.shape.CircleShape).background(Color.White),
                contentAlignment = Alignment.Center,
            ) { Txt("SOS", style = Aura.type.subtitle.copy(fontWeight = FontWeight.Black, fontSize = 18.sp), color = red) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Txt(main.number, style = Aura.type.headline.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Txt("${main.label} · $country", style = Aura.type.caption, color = Color.White.copy(alpha = 0.85f))
            }
            Icon(AuraIcons.PhoneFilled, tint = Color.White, size = 26.dp)
        }
    }
}

@Composable
private fun EmergencyRow(e: EmergencyNumber, onCall: () -> Unit, onRemove: (() -> Unit)? = null) {
    val c = Aura.colors
    SettingRow(
        e.label, subtitle = e.number, icon = if (e.primary) AuraIcons.Shield else AuraIcons.Phone,
        iconTint = if (e.primary) c.danger else c.accent,
        onClick = onCall,
        trailing = { if (onRemove != null) IconButton(AuraIcons.Trash, onClick = onRemove, description = "Remove") },
    )
}
