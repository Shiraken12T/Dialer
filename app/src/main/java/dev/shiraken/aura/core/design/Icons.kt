package dev.shiraken.aura.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Aura's own line-icon set, drawn on a 24×24 grid with round caps. Several shapes follow the
 * geometry of the Lucide icon set (ISC licence).
 */
object AuraIcons {
    private class Spec {
        val stroke = mutableListOf<String>()
        val fill = mutableListOf<String>()
        var rotate = 0f
        fun s(vararg d: String) { stroke += d }
        fun f(vararg d: String) { fill += d }
    }

    private fun circ(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private fun icon(name: String, width: Float = 1.9f, block: Spec.() -> Unit): ImageVector {
        val spec = Spec().apply(block)
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        b.addGroup(rotate = spec.rotate, pivotX = 12f, pivotY = 12f)
        spec.fill.forEach { d ->
            b.addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black))
        }
        spec.stroke.forEach { d ->
            b.addPath(
                PathParser().parsePathString(d).toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        b.clearGroup()
        return b.build()
    }

    private const val PHONE =
        "M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z"

    val Phone = icon("phone") { s(PHONE) }
    val PhoneFilled = icon("phoneFilled") { f(PHONE) }
    val PhoneHangup = icon("hangup") { f(PHONE); rotate = 135f }
    val Backspace = icon("backspace") { s("M20 5H9l-7 7 7 7h11a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2Z", "M18 9l-6 6", "M12 9l6 6") }
    val Search = icon("search") { s(circ(11f, 11f, 7f), "M21 21l-4.3-4.3") }
    val Star = icon("star") { s("M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z") }
    val StarFilled = icon("starFilled") { f("M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z") }
    val User = icon("user") { s("M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2", circ(12f, 7f, 4f)) }
    val Users = icon("users") { s("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2", circ(9f, 7f, 4f), "M22 21v-2a4 4 0 0 0-3-3.87", "M16 3.13a4 4 0 0 1 0 7.75") }
    val UserPlus = icon("userPlus") { s("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2", circ(9f, 7f, 4f), "M19 8v6", "M22 11h-6") }
    val Clock = icon("clock") { s(circ(12f, 12f, 10f), "M12 6v6l4 2") }
    val Keypad = icon("keypad") {
        val pts = listOf(5f to 3.5f, 12f to 3.5f, 19f to 3.5f, 5f to 9.2f, 12f to 9.2f, 19f to 9.2f, 5f to 14.9f, 12f to 14.9f, 19f to 14.9f, 12f to 20.6f)
        pts.forEach { (x, y) -> f(circ(x, y, 2f)) }
    }
    val Sliders = icon("sliders") { s("M4 21v-7", "M4 10V3", "M12 21v-9", "M12 8V3", "M20 21v-5", "M20 12V3", "M1 14h6", "M9 8h6", "M17 16h6") }
    val Plus = icon("plus") { s("M12 5v14", "M5 12h14") }
    val Minus = icon("minus") { s("M5 12h14") }
    val Close = icon("close") { s("M18 6 6 18", "M6 6l12 12") }
    val Check = icon("check") { s("M20 6 9 17l-5-5") }
    val Back = icon("back") { s("M15 18l-6-6 6-6") }
    val ChevronRight = icon("chevronRight") { s("M9 18l6-6-6-6") }
    val ChevronDown = icon("chevronDown") { s("M6 9l6 6 6-6") }
    val Message = icon("message") { s("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z") }
    val Mail = icon("mail") { s("M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M22 6l-10 7L2 6") }
    val Video = icon("video") { s("M23 7l-7 5 7 5V7z", "M3 5h11a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z") }
    val Mic = icon("mic") { s("M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z", "M19 10v2a7 7 0 0 1-14 0v-2", "M12 19v3") }
    val MicOff = icon("micOff") { s("M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z", "M19 10v2a7 7 0 0 1-14 0v-2", "M12 19v3", "M2 2l20 20") }
    val Speaker = icon("speaker") { s("M11 5L6 9H2v6h4l5 4V5z", "M15.54 8.46a5 5 0 0 1 0 7.07", "M19.07 4.93a10 10 0 0 1 0 14.14") }
    val Earpiece = icon("earpiece") { s("M11 5L6 9H2v6h4l5 4V5z") }
    val Bluetooth = icon("bluetooth") { s("M7 7l10 10-5 5V2l5 5L7 17") }
    val Pause = icon("pause") { s("M6 4h4v16H6z", "M14 4h4v16h-4z") }
    val Play = icon("play") { s("M6 3l14 9-14 9V3z") }
    val Trash = icon("trash") { s("M3 6h18", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6", "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2") }
    val Edit = icon("edit") { s("M17 3a2.85 2.83 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5Z") }
    val Share = icon("share") { s(circ(18f, 5f, 3f), circ(6f, 12f, 3f), circ(18f, 19f, 3f), "M8.59 13.51l6.83 3.98", "M15.41 6.51l-6.82 3.98") }
    val Block = icon("block") { s(circ(12f, 12f, 10f), "M4.93 4.93l14.14 14.14") }
    val Sun = icon("sun") { s(circ(12f, 12f, 4f), "M12 2v2", "M12 20v2", "M4.93 4.93l1.41 1.41", "M17.66 17.66l1.41 1.41", "M2 12h2", "M20 12h2", "M6.34 17.66l-1.41 1.41", "M19.07 4.93l-1.41 1.41") }
    val Moon = icon("moon") { s("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z") }
    val Droplet = icon("droplet") { s("M12 22a7 7 0 0 0 7-7c0-2-1-3.9-3-5.5s-3.5-4-4-6.5c-.5 2.5-2 4.9-4 6.5C6 11.1 5 13 5 15a7 7 0 0 0 7 7z") }
    val Zap = icon("zap") { s("M13 2L3 14h9l-1 8 10-12h-9l1-8z") }
    val Monitor = icon("monitor") { s("M4 3h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", "M8 21h8", "M12 17v4") }
    val Vibrate = icon("vibrate") { s("M2 8v8", "M22 8v8", "M8 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z") }
    val Music = icon("music") { s("M9 18V5l12-2v13", circ(6f, 18f, 3f), circ(18f, 16f, 3f)) }
    val Info = icon("info") { s(circ(12f, 12f, 10f), "M12 16v-4", "M12 8h.01") }
    val More = icon("more") { f(circ(12f, 5f, 1.8f), circ(12f, 12f, 1.8f), circ(12f, 19f, 1.8f)) }
    val Clipboard = icon("clipboard") { s("M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2", "M9 2h6v4H9z") }
    val Qr = icon("qr") { s("M3 3h7v7H3z", "M14 3h7v7h-7z", "M3 14h7v7H3z", "M14 14h3v3h-3z", "M18 18h3v3h-3z") }
    val Camera = icon("camera") { s("M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z", circ(12f, 13f, 4f)) }
    val Merge = icon("merge") { s("M8 6l4-4 4 4", "M12 2v10.3a4 4 0 0 1-1.17 2.83L4 22", "M20 22l-5-5") }
    val Swap = icon("swap") { s("M16 3l4 4-4 4", "M20 7H4", "M8 21l-4-4 4-4", "M4 17h16") }
    val Globe = icon("globe") { s(circ(12f, 12f, 10f), "M2 12h20", "M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z") }
    val MapPin = icon("mapPin") { s("M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z", circ(12f, 10f, 3f)) }
    val Briefcase = icon("briefcase") { s("M4 7h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z", "M16 7V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v2") }
    val Calendar = icon("calendar") { s("M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z", "M16 2v4", "M8 2v4", "M3 10h18") }
    val Note = icon("note") { s("M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z", "M14 2v6h6", "M16 13H8", "M16 17H8") }
    val Voicemail = icon("voicemail") { s(circ(5.5f, 12f, 3.5f), circ(18.5f, 12f, 3.5f), "M5.5 15.5h13") }
    val Sim = icon("sim") { s("M6 2h9l5 5v13a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z", "M8 11h8v7H8z") }
    val Shield = icon("shield") { s("M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z") }
    val Lock = icon("lock") { s("M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z", "M7 11V7a5 5 0 0 1 10 0v4") }
    val Unlock = icon("unlock") { s("M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z", "M7 11V7a5 5 0 0 1 9.9-1") }
    val Tag = icon("tag") { s("M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z", "M7 7h.01") }
    val Bell = icon("bell") { s("M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9", "M13.73 21a2 2 0 0 1-3.46 0") }
    val Scan = icon("scan") { s("M3 7V5a2 2 0 0 1 2-2h2", "M17 3h2a2 2 0 0 1 2 2v2", "M21 17v2a2 2 0 0 1-2 2h-2", "M7 21H5a2 2 0 0 1-2-2v-2", "M7 12h10") }
    val Type = icon("type") { s("M4 7V4h16v3", "M9 20h6", "M12 4v16") }
    val Import = icon("import") { s("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "M7 10l5 5 5-5", "M12 15V3") }
    val ArrowIn = icon("arrowIn", 2.2f) { s("M17 7 7 17", "M17 17H7V7") }
    val ArrowOut = icon("arrowOut", 2.2f) { s("M7 17 17 7", "M7 7h10v10") }
    val Hash = icon("hash") { s("M4 9h16", "M4 15h16", "M10 3 8 21", "M16 3l-2 18") }
    val Image = icon("image") { s("M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", circ(9f, 9f, 2f), "M21 15l-3.09-3.09a2 2 0 0 0-2.82 0L6 21") }
    val Volume = icon("volume") { s("M11 5L6 9H2v6h4l5 4V5z", "M19.07 4.93a10 10 0 0 1 0 14.14", "M15.54 8.46a5 5 0 0 1 0 7.07") }
    val Headphones = icon("headphones") { s("M3 18v-6a9 9 0 0 1 18 0v6", "M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3z", "M3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z") }
    val ChatCall = icon("chatcall") { s("M7.9 20A9 9 0 1 0 4 16.1L2 22Z", "M9.5 9.5c.5 2 2 3.5 4 4l1-1 1.5.8-.4 1.6c-3.4-.2-6.3-3.1-6.5-6.5l1.6-.4.8 1.5z") }
    val VideoOff = icon("videooff") { s("M23 7l-7 5 7 5V7z", "M3 5h11a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M1 1l22 22") }
    val Grid = icon("grid") { s("M3 3h7v7H3z", "M14 3h7v7h-7z", "M3 14h7v7H3z", "M14 14h7v7h-7z") }
    val Rotate = icon("rotate") { s("M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8", "M21 3v5h-5") }
    val Record = icon("record") { s(circ(12f, 12f, 10f)); f(circ(12f, 12f, 5f)) }
    val At = icon("at") { s(circ(12f, 12f, 4f), "M16 8v5a3 3 0 0 0 6 0v-1a10 10 0 1 0-4 8") }
    val Link = icon("link") { s("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71", "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71") }
    val Timer = icon("timer") { s("M10 2h4", "M12 14l3-3", circ(12f, 14f, 8f)) }
    val Minimize = icon("minimize") { s("M8 3v3a2 2 0 0 1-2 2H3", "M21 8h-3a2 2 0 0 1-2-2V3", "M3 16h3a2 2 0 0 1 2 2v3", "M16 21v-3a2 2 0 0 1 2-2h3") }
    val Expand = icon("expand") { s("M15 3h6v6", "M9 21H3v-6", "M21 3l-7 7", "M3 21l7-7") }
    val Wave = icon("wave") { s("M2 10v4", "M6 6v12", "M10 3v18", "M14 8v8", "M18 5v14", "M22 10v4") }
    val Layers = icon("layers") { s("M12 2 2 7l10 5 10-5-10-5z", "M2 17l10 5 10-5", "M2 12l10 5 10-5") }
}
