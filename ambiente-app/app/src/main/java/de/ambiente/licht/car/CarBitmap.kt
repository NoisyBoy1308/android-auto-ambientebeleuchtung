package de.ambiente.licht.car

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import de.ambiente.licht.Effects
import de.ambiente.licht.LightState

/**
 * Das Auto von oben wie auf der Live-Seite der Handy-App, als Bild für Android Auto
 * (Android Auto erlaubt keine eigene Zeichenfläche, nur Bilder in den Vorlagen).
 * Gleiche Geometrie wie CarView.kt (Entwurfs-Koordinaten 390 × 400), zugeschnitten auf die Karosserie.
 * Kanäle: 1 Fußraum, 2 Türen, 3 Dashboard, 4 Mittelkonsole.
 */
object CarBitmap {
    private const val X0 = 96f          // Ausschnitt: x 96…294, y 0…400
    private const val W = 198f
    private const val H = 400f

    private const val BODY = 0xFF12151C.toInt()
    private const val INSET = 0xFF0E1016.toInt()
    private const val AMBER = 0xFFFFB86B.toInt()
    private const val OFF = 0xFF3A4050.toInt()

    /** @param only nur diese Zone leuchten lassen, null = alle
     *  @param colorsOf liefert die LED-Farben (0xRRGGBB) und den Effekt-Typ eines Presets, null = unbekannt */
    fun render(s: LightState, colorsOf: (Int) -> Pair<Int, List<Int>>?, scale: Float = 2f, dim: Boolean = false, only: Int? = null): Bitmap {
        val bmp = Bitmap.createBitmap((W * scale).toInt(), (H * scale).toInt(), Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.scale(scale, scale)
        cv.translate(-X0, 0f)

        // Wie die Firmware: bei Sync gelten Preset und An/Aus von Kanal 1, die Helligkeit bleibt je Kanal
        fun eff(n: Int) = if (s.sync) s.channels.firstOrNull() else s.channels.getOrNull(n - 1)
        // only = nur diese Zone leuchtet (Mini-Auto je Zeile), die anderen nur als Umriss
        fun lit(n: Int) = (only == null || only == n) && eff(n)?.on == true && (s.channels.getOrNull(n - 1)?.bri ?: 0) > 0
        fun cols(n: Int): IntArray {
            val info = eff(n)?.let { colorsOf(it.preset) } ?: return intArrayOf(0xFF6B7385.toInt())
            val (type, c) = info
            return when {
                type == Effects.RAINBOW -> intArrayOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFFF00FF.toInt())
                type == Effects.GRADIENT && c.size >= 2 -> c.map { 0xFF000000.toInt() or it }.toIntArray()
                else -> intArrayOf(0xFF000000.toInt() or (c.firstOrNull() ?: 0))
            }
        }

        // Karosserie und Innenraum
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        fill.color = BODY; cv.drawRoundRect(RectF(110f, 10f, 280f, 390f), 64f, 64f, fill)
        stroke.color = withAlpha(AMBER, .6f); stroke.strokeWidth = 2f; cv.drawRoundRect(RectF(110f, 10f, 280f, 390f), 64f, 64f, stroke)
        fill.color = INSET; cv.drawRoundRect(RectF(128f, 100f, 262f, 310f), 20f, 20f, fill)
        stroke.color = withAlpha(AMBER, .4f); stroke.strokeWidth = 1.5f; cv.drawRoundRect(RectF(128f, 100f, 262f, 310f), 20f, 20f, stroke)
        stroke.color = withAlpha(AMBER, .5f)
        cv.drawPath(Path().apply { moveTo(130f, 88f); quadTo(195f, 66f, 260f, 88f) }, stroke)
        cv.drawPath(Path().apply { moveTo(132f, 324f); quadTo(195f, 344f, 258f, 324f) }, stroke)

        fun zone(n: Int, horizontal: Boolean, glow: RectF, core: RectF, rGlow: Float, rCore: Float, oval: Boolean = false) {
            if (!lit(n)) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f; color = OFF }
                if (oval) cv.drawOval(core, p) else cv.drawRoundRect(core, rCore, rCore, p)
                return
            }
            val c = cols(n)
            fun paint(r: RectF, cs: IntArray) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                if (cs.size == 1) color = cs[0]
                else shader = if (horizontal) LinearGradient(r.left, 0f, r.right, 0f, cs, null, Shader.TileMode.CLAMP)
                              else LinearGradient(0f, r.top, 0f, r.bottom, cs, null, Shader.TileMode.CLAMP)
            }
            val g = paint(glow, c).apply { maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL); alpha = 230 }
            if (oval) cv.drawOval(glow, g) else cv.drawRoundRect(glow, rGlow, rGlow, g)
            val k = paint(core, c.map { lighten(it) }.toIntArray())
            if (oval) cv.drawOval(core, k) else cv.drawRoundRect(core, rCore, rCore, k)
        }
        zone(3, true, RectF(136f, 102f, 254f, 118f), RectF(140f, 105f, 250f, 112f), 8f, 3.5f)
        zone(1, true, RectF(145f, 128f, 185f, 148f), RectF(152f, 134f, 178f, 142f), 0f, 0f, oval = true)
        zone(1, true, RectF(205f, 128f, 245f, 148f), RectF(212f, 134f, 238f, 142f), 0f, 0f, oval = true)
        zone(2, false, RectF(110f, 130f, 124f, 280f), RectF(113f, 134f, 119f, 276f), 7f, 3f)
        zone(2, false, RectF(266f, 130f, 280f, 280f), RectF(271f, 134f, 277f, 276f), 7f, 3f)
        zone(4, false, RectF(187f, 150f, 203f, 274f), RectF(191f, 154f, 199f, 270f), 8f, 4f)

        if (dim) cv.drawColor(0x99000000.toInt())
        return bmp
    }

    private fun withAlpha(c: Int, a: Float) = ((a * 255).toInt() shl 24) or (c and 0xFFFFFF)

    /** Kern der Lichtleiste etwas heller als das Leuchten, wie in der App */
    private fun lighten(c: Int): Int {
        fun l(v: Int) = (v + (255 - v) * 0.22f).toInt()
        return (0xFF shl 24) or (l((c shr 16) and 0xFF) shl 16) or (l((c shr 8) and 0xFF) shl 8) or l(c and 0xFF)
    }
}
