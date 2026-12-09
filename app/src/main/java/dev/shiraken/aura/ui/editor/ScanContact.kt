package dev.shiraken.aura.ui.editor

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.shiraken.aura.core.design.AuraButton
import dev.shiraken.aura.core.design.AuraIcons
import dev.shiraken.aura.core.design.AuraSheet
import dev.shiraken.aura.core.design.ButtonStyle
import dev.shiraken.aura.core.design.SettingRow
import dev.shiraken.aura.data.ContactScan
import dev.shiraken.aura.data.Scanned
import java.io.File

/**
 * "Scan QR" and "Scan card" for a new contact. QR uses Google's scanner (no camera permission);
 * a card is photographed with the system camera, or picked from the gallery, and read on the phone.
 */
@Composable
fun ScanButtons(onScanned: (Scanned) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var cardSheet by remember { mutableStateOf(false) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    fun read(uri: Uri) = readCard(context, uri) { s ->
        if (s.isEmpty) Toast.makeText(context, "Couldn't read that card. Try a sharper, flatter photo.", Toast.LENGTH_LONG).show()
        else onScanned(s)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) photoUri?.let(::read) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::read) }

    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AuraButton("Scan QR", icon = AuraIcons.Qr, style = ButtonStyle.Tonal, modifier = Modifier.weight(1f), onClick = {
            scanQr(context) { s -> onScanned(s) }
        })
        AuraButton("Scan card", icon = AuraIcons.Scan, style = ButtonStyle.Tonal, modifier = Modifier.weight(1f), onClick = { cardSheet = true })
    }

    if (cardSheet) {
        AuraSheet(onDismiss = { cardSheet = false }, title = "Scan a business card") { dismiss ->
            SettingRow("Take a photo", subtitle = "Lay the card flat in good light", icon = AuraIcons.Camera, onClick = {
                val uri = newScanUri(context)
                photoUri = uri
                runCatching { camera.launch(uri) }.onFailure { Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show() }
                dismiss()
            })
            SettingRow("Choose from gallery", icon = AuraIcons.Import, onClick = {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                dismiss()
            })
        }
    }
}

private fun newScanUri(context: Context): Uri {
    val dir = File(context.cacheDir, "scans").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() } // only the latest photo is ever needed
    val file = File(dir, "card-${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

private fun scanQr(context: Context, onScanned: (Scanned) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .enableAutoZoom()
        .build()
    GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { code ->
            val s = code.rawValue?.let(ContactScan::fromQr)
            if (s == null || s.isEmpty) Toast.makeText(context, "That QR code isn't a contact", Toast.LENGTH_SHORT).show()
            else onScanned(s)
        }
        .addOnFailureListener {
            Toast.makeText(context, "QR scanner needs Google Play services", Toast.LENGTH_LONG).show()
        }
}

private fun readCard(context: Context, uri: Uri, onDone: (Scanned) -> Unit) {
    val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrElse {
        onDone(Scanned()); return
    }
    Toast.makeText(context, "Reading card…", Toast.LENGTH_SHORT).show()
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    recognizer.process(image)
        .addOnSuccessListener { text ->
            // Rebuild the text line by line, top to bottom, which suits the parser best.
            val lines = text.textBlocks.flatMap { it.lines }.sortedBy { it.boundingBox?.top ?: 0 }.joinToString("\n") { it.text }
            onDone(ContactScan.fromCardText(lines))
        }
        .addOnFailureListener { onDone(Scanned()) }
        .addOnCompleteListener { recognizer.close() }
}
