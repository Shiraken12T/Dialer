package dev.shiraken.aura.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import java.io.File
import kotlin.random.Random

/**
 * Illustrated profile pictures for the demo phone book, drawn once on first run so demo contacts
 * (and conference members) have real-looking photos instead of initials. Deterministic per name.
 */
internal object DemoPortraits {
    private const val SIZE = 384

    private val backgrounds = listOf(
        0xFFFFC371.toInt() to 0xFFFF5F6D.toInt(),
        0xFF89F7FE.toInt() to 0xFF66A6FF.toInt(),
        0xFFB8F5C8.toInt() to 0xFF3BB78F.toInt(),
        0xFFE0C3FC.toInt() to 0xFF8EC5FC.toInt(),
        0xFFFFDDE1.toInt() to 0xFFEE9CA7.toInt(),
        0xFFFDFCFB.toInt() to 0xFFE2D1C3.toInt(),
        0xFF2C3E50.toInt() to 0xFF4CA1AF.toInt(),
        0xFFF6D365.toInt() to 0xFFFDA085.toInt(),
    )
    private val skins = intArrayOf(0xFFF8D9C0.toInt(), 0xFFEFC3A0.toInt(), 0xFFD9A07A.toInt(), 0xFFB97A56.toInt(), 0xFF8D5A3B.toInt(), 0xFF6B4129.toInt())
    private val hairs = intArrayOf(0xFF1E1A18.toInt(), 0xFF3B2A20.toInt(), 0xFF6A4A32.toInt(), 0xFFB5833F.toInt(), 0xFFE2C27A.toInt(), 0xFF8C2F1F.toInt(), 0xFF5E5E66.toInt())
    private val shirts = intArrayOf(0xFF2D3142.toInt(), 0xFFEF8354.toInt(), 0xFF4F5D75.toInt(), 0xFF06A77D.toInt(), 0xFF7B2CBF.toInt(), 0xFFF2F2F2.toInt(), 0xFF1D3557.toInt(), 0xFFE63946.toInt())

    /** Returns the file path of [name]'s portrait, drawing it if needed; null if it can't be written. */
    fun pathFor(context: Context, key: String, name: String): String? = runCatching {
        val dir = File(context.filesDir, "demo_photos").apply { mkdirs() }
        val file = File(dir, "seed_$key.png")
        if (!file.exists()) {
            val bmp = draw(name)
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        file.absolutePath
    }.getOrNull()

    private fun draw(name: String): Bitmap {
        val r = Random(name.hashCode())
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = SIZE.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        val (bgA, bgB) = backgrounds[r.nextInt(backgrounds.size)]
        p.shader = LinearGradient(0f, 0f, s, s, bgA, bgB, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, s, s, p)
        p.shader = null
        // Soft light blobs behind the subject.
        p.color = 0x22FFFFFF
        c.drawCircle(s * r.nextFloat(), s * 0.3f * r.nextFloat(), s * 0.35f, p)
        c.drawCircle(s * r.nextFloat(), s * (0.6f + 0.3f * r.nextFloat()), s * 0.25f, p)

        val skin = skins[r.nextInt(skins.size)]
        val hair = hairs[r.nextInt(hairs.size)]
        val shirt = shirts[r.nextInt(shirts.size)]
        val longHair = r.nextFloat() < 0.45f
        val cx = s / 2f
        val headR = s * 0.17f
        val headY = s * 0.43f

        // Long hair falls behind the shoulders.
        if (longHair) {
            p.color = hair
            c.drawRoundRect(RectF(cx - headR * 1.25f, headY - headR, cx + headR * 1.25f, headY + headR * 2.1f), headR, headR, p)
        }
        // Shoulders.
        p.color = shirt
        c.drawRoundRect(RectF(cx - s * 0.36f, s * 0.72f, cx + s * 0.36f, s * 1.25f), s * 0.2f, s * 0.2f, p)
        p.color = darker(shirt, 0.82f)
        val collar = Path().apply { moveTo(cx - s * 0.08f, s * 0.72f); lineTo(cx, s * 0.8f); lineTo(cx + s * 0.08f, s * 0.72f); close() }
        c.drawPath(collar, p)
        // Neck.
        p.color = darker(skin, 0.9f)
        c.drawRoundRect(RectF(cx - headR * 0.42f, headY + headR * 0.6f, cx + headR * 0.42f, s * 0.75f), headR * 0.3f, headR * 0.3f, p)
        // Head and ears.
        p.color = skin
        c.drawCircle(cx - headR * 0.98f, headY + headR * 0.1f, headR * 0.2f, p)
        c.drawCircle(cx + headR * 0.98f, headY + headR * 0.1f, headR * 0.2f, p)
        c.drawOval(RectF(cx - headR, headY - headR * 1.1f, cx + headR, headY + headR * 1.05f), p)
        // Hair on top.
        p.color = hair
        val top = Path().apply {
            addArc(RectF(cx - headR * 1.08f, headY - headR * 1.25f, cx + headR * 1.08f, headY + headR * 0.6f), 180f, 180f)
            close()
        }
        c.drawPath(top, p)
        if (r.nextBoolean()) { // side part sweep
            c.drawOval(RectF(cx - headR * 1.05f, headY - headR * 1.0f, cx + headR * 0.2f, headY - headR * 0.25f), p)
        }
        // Face.
        p.color = 0xFF2B2B2B.toInt()
        val eyeY = headY + headR * 0.05f
        c.drawCircle(cx - headR * 0.38f, eyeY, headR * 0.085f, p)
        c.drawCircle(cx + headR * 0.38f, eyeY, headR * 0.085f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = headR * 0.07f
        p.strokeCap = Paint.Cap.ROUND
        p.color = darker(skin, 0.55f)
        c.drawArc(RectF(cx - headR * 0.32f, headY + headR * 0.2f, cx + headR * 0.32f, headY + headR * 0.62f), 20f, 140f, false, p)
        p.style = Paint.Style.FILL
        p.color = 0x33FF6F61
        c.drawCircle(cx - headR * 0.58f, headY + headR * 0.32f, headR * 0.16f, p)
        c.drawCircle(cx + headR * 0.58f, headY + headR * 0.32f, headR * 0.16f, p)
        if (r.nextFloat() < 0.25f) { // glasses
            p.style = Paint.Style.STROKE
            p.strokeWidth = headR * 0.06f
            p.color = 0xFF1B1B1B.toInt()
            c.drawCircle(cx - headR * 0.38f, eyeY, headR * 0.24f, p)
            c.drawCircle(cx + headR * 0.38f, eyeY, headR * 0.24f, p)
            c.drawLine(cx - headR * 0.14f, eyeY, cx + headR * 0.14f, eyeY, p)
            p.style = Paint.Style.FILL
        }
        return bmp
    }

    private fun darker(color: Int, f: Float): Int {
        val a = color ushr 24
        val rr = ((color shr 16 and 0xFF) * f).toInt()
        val g = ((color shr 8 and 0xFF) * f).toInt()
        val b = ((color and 0xFF) * f).toInt()
        return (a shl 24) or (rr shl 16) or (g shl 8) or b
    }
}
