package de.ambiente.licht

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize

/**
 * Auto von oben mit den vier Lichtzonen, gezeichnet nach dem Entwurf (Koordinaten 390 × 400).
 * Kanalnummern: 1 Fußraum, 2 Türen, 3 Dashboard, 4 Mittelkonsole.
 */
object Zones {
    const val FOOTWELL = 1
    const val DOORS = 2
    const val DASHBOARD = 3
    const val CONSOLE = 4
    /** Anzeige-Reihenfolge (Einstellungen): Dashboard, Türen, Mittelkonsole, Fußraum */
    val DISPLAY_ORDER = listOf(DASHBOARD, DOORS, CONSOLE, FOOTWELL)
}

private const val W = 390f
private const val H = 400f

/** Farben eines Presets, wie sie auf dem Streifen erscheinen */
fun presetColors(p: Preset?): List<Color> = when {
    p == null -> listOf(Amb.Muted)
    p.type == Effects.RAINBOW -> listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)
    p.type == Effects.GRADIENT && p.colors.size >= 2 -> p.colors.map { rgb(it) }
    else -> listOf(rgb(p.colors.firstOrNull() ?: 0))
}

/** Hauptfarbe, z. B. für Leuchtpunkte */
fun presetMainColor(p: Preset?): Color = presetColors(p).let { it[it.size / 2] }

private fun brush(cols: List<Color>, from: Offset, to: Offset): Brush =
    if (cols.size == 1) SolidColor(cols[0]) else Brush.linearGradient(cols, from, to)

@Composable
fun CarZones(
    s: LightState, presets: List<Preset>, names: List<String>,
    selected: Int, dim: Boolean, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    // Wie die Firmware: bei Sync gelten Preset und An/Aus von Kanal 1, die Helligkeit bleibt je Kanal
    fun ch(n: Int) = s.channels.getOrNull(n - 1)
    fun eff(n: Int) = if (s.sync) s.channels.firstOrNull() else ch(n)
    fun preset(n: Int) = eff(n)?.let { c -> presets.firstOrNull { it.id == c.preset } }
    fun lit(n: Int) = eff(n)?.on == true && (ch(n)?.bri ?: 0) > 0
    fun name(n: Int) = names.getOrElse(n - 1) { "Kanal $n" }
    fun sub(n: Int): String {
        val c = ch(n) ?: return ""
        return if (eff(n)?.on != true) "Aus" else "${preset(n)?.name ?: "?"} · ${c.bri * 100 / 255} %"
    }
    val allMarked = s.sync

    BoxWithConstraints(modifier.fillMaxWidth().alpha(if (dim) 0.4f else 1f)) {
        val k = minOf(maxWidth.value / W, 1.2f)            // dp je Entwurfs-Einheit
        val height = (H * k).dp
        val left = ((maxWidth.value - W * k) / 2f)
        Box(Modifier.fillMaxWidth().height(height)) {
            // Leuchten (weichgezeichnet) und scharfe Lichter, Tippen auf eine Zone wählt sie
            Canvas(Modifier.matchParentSize().blur((9f * k).dp, BlurredEdgeTreatment.Unbounded).alpha(0.9f)) {
                inDesign { drawZones(::preset, ::lit, glow = true) }
            }
            Canvas(Modifier.matchParentSize().pointerInput(s.sync) {
                detectTapGestures { pos ->
                    val u = size.height / H
                    val x = (pos.x - (size.width - W * u) / 2f) / u
                    val y = pos.y / u
                    hitZone(x, y)?.let(onSelect)
                }
            }) {
                inDesign { drawCar(); drawZones(::preset, ::lit, glow = false); drawLeaders() }
            }
            // Beschriftungen als Tasten (100 × 48 dp)
            ZoneLabel(name(Zones.DASHBOARD), sub(Zones.DASHBOARD), allMarked || selected == Zones.DASHBOARD, true,
                Modifier.offset((left + 4 * k).dp, (110 * k).dp)) { onSelect(Zones.DASHBOARD) }
            ZoneLabel(name(Zones.CONSOLE), sub(Zones.CONSOLE), allMarked || selected == Zones.CONSOLE, true,
                Modifier.offset((left + 4 * k).dp, (242 * k).dp)) { onSelect(Zones.CONSOLE) }
            ZoneLabel(name(Zones.FOOTWELL), sub(Zones.FOOTWELL), allMarked || selected == Zones.FOOTWELL, false,
                Modifier.offset((left + 286 * k).dp, (110 * k).dp)) { onSelect(Zones.FOOTWELL) }
            ZoneLabel(name(Zones.DOORS), sub(Zones.DOORS), allMarked || selected == Zones.DOORS, false,
                Modifier.offset((left + 286 * k).dp, (242 * k).dp)) { onSelect(Zones.DOORS) }
        }
    }
}

@Composable
private fun ZoneLabel(title: String, sub: String, selected: Boolean, alignEnd: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.size(100.dp, 48.dp).clip(shape)
            .background(if (selected) Amb.Card else Color.Transparent)
            .then(if (selected) Modifier.border(2.dp, Amb.Amber, shape) else Modifier)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        // Feste Breite aus dem Entwurf: lange Namen werden verkleinert statt abgeschnitten
        val align = if (alignEnd) TextAlign.End else TextAlign.Start
        val t = MaterialTheme.typography.labelMedium.copy(color = Amb.Text, textAlign = align)
        val st = MaterialTheme.typography.labelSmall.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.92f,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, color = Amb.TextMuted, textAlign = align)
        BasicText(title, Modifier.fillMaxWidth(), style = t, maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = t.fontSize, stepSize = 0.5.sp))
        BasicText(sub, Modifier.fillMaxWidth(), style = st, maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = st.fontSize, stepSize = 0.5.sp))
    }
}

/** Zeichnet in Entwurfs-Koordinaten (390 × 400), mittig und auf die Höhe skaliert */
private inline fun DrawScope.inDesign(block: DrawScope.() -> Unit) {
    val u = size.height / H
    withTransform({ translate((size.width - W * u) / 2f, 0f); scale(u, u, Offset.Zero) }, block)
}

private fun hitZone(x: Float, y: Float): Int? = when {
    x in 130f..260f && y in 94f..122f -> Zones.DASHBOARD
    x in 140f..250f && y in 124f..150f -> Zones.FOOTWELL
    x in 178f..212f && y in 150f..282f -> Zones.CONSOLE
    (x in 100f..132f || x in 258f..290f) && y in 124f..286f -> Zones.DOORS
    else -> null
}

private fun DrawScope.drawCar() {
    val amber = Amb.Amber
    drawRoundRect(Amb.Body, Offset(110f, 10f), Size(170f, 380f), CornerRadius(64f))
    drawRoundRect(amber.copy(alpha = .6f), Offset(110f, 10f), Size(170f, 380f), CornerRadius(64f), style = Stroke(2f))
    drawRoundRect(Amb.Inset, Offset(128f, 100f), Size(134f, 210f), CornerRadius(20f))
    drawRoundRect(amber.copy(alpha = .4f), Offset(128f, 100f), Size(134f, 210f), CornerRadius(20f), style = Stroke(1.5f))
    drawPath(Path().apply { moveTo(130f, 88f); quadraticTo(195f, 66f, 260f, 88f) }, amber.copy(alpha = .5f), style = Stroke(1.5f))
    drawPath(Path().apply { moveTo(132f, 324f); quadraticTo(195f, 344f, 258f, 324f) }, amber.copy(alpha = .5f), style = Stroke(1.5f))
}

private fun DrawScope.drawLeaders() {
    val c = Amb.Leader
    drawLine(c, Offset(104f, 134f), Offset(140f, 110f), 1f)
    drawLine(c, Offset(104f, 266f), Offset(191f, 266f), 1f)
    drawLine(c, Offset(286f, 134f), Offset(238f, 138f), 1f)
    drawLine(c, Offset(286f, 266f), Offset(277f, 272f), 1f)
}

/** Lichtzonen: glow = großes, weiches Leuchten; sonst die schmalen Lichtleisten. Aus = grauer Umriss. */
private fun DrawScope.drawZones(preset: (Int) -> Preset?, lit: (Int) -> Boolean, glow: Boolean) {
    fun zone(n: Int, horizontal: Boolean, r: Rect, rx: Float, ellipse: Boolean = false) {
        if (!lit(n)) {
            if (glow) return
            val st = Stroke(1.2f)
            if (ellipse) drawOval(Amb.Leader, r.topLeft, r.size, style = st)
            else drawRoundRect(Amb.Leader, r.topLeft, r.size, CornerRadius(rx), style = st)
            return
        }
        val cols = presetColors(preset(n)).let { if (glow) it else it.map { c -> lighten(c) } }
        val b = if (horizontal) brush(cols, Offset(r.left, r.center.y), Offset(r.right, r.center.y))
                else brush(cols, Offset(r.center.x, r.top), Offset(r.center.x, r.bottom))
        if (ellipse) drawOval(b, r.topLeft, r.size) else drawRoundRect(b, r.topLeft, r.size, CornerRadius(rx))
    }
    if (glow) {
        zone(Zones.DASHBOARD, true, Rect(136f, 102f, 254f, 118f), 8f)
        zone(Zones.FOOTWELL, true, Rect(145f, 128f, 185f, 148f), 0f, ellipse = true)
        zone(Zones.FOOTWELL, true, Rect(205f, 128f, 245f, 148f), 0f, ellipse = true)
        zone(Zones.DOORS, false, Rect(110f, 130f, 124f, 280f), 7f)
        zone(Zones.DOORS, false, Rect(266f, 130f, 280f, 280f), 7f)
        zone(Zones.CONSOLE, false, Rect(187f, 150f, 203f, 274f), 8f)
    } else {
        zone(Zones.DASHBOARD, true, Rect(140f, 105f, 250f, 112f), 3.5f)
        zone(Zones.FOOTWELL, true, Rect(152f, 134f, 178f, 142f), 0f, ellipse = true)
        zone(Zones.FOOTWELL, true, Rect(212f, 134f, 238f, 142f), 0f, ellipse = true)
        zone(Zones.DOORS, false, Rect(113f, 134f, 119f, 276f), 3f)
        zone(Zones.DOORS, false, Rect(271f, 134f, 277f, 276f), 3f)
        zone(Zones.CONSOLE, false, Rect(191f, 154f, 199f, 270f), 4f)
    }
}

/** Kern der Lichtleiste etwas heller als das Leuchten, wie im Entwurf */
private fun lighten(c: Color) = Color(
    red = c.red + (1f - c.red) * 0.22f, green = c.green + (1f - c.green) * 0.22f, blue = c.blue + (1f - c.blue) * 0.22f,
)
