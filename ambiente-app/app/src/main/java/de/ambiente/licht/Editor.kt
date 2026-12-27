package de.ambiente.licht

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PresetEditor(initial: Preset, canApply: Boolean = true, onDismiss: () -> Unit, onSave: (Preset, Boolean) -> Unit) {
    var p by remember { mutableStateOf(initial) }
    var pickIndex by remember { mutableStateOf<Int?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Amb.Background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Abbrechen") }
                    Text("Preset bearbeiten", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = p.name, onValueChange = { p = p.copy(name = it.take(15)) },
                    label = { Text("Name (max. 15 Zeichen)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )

                Text("Effekt", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Effects.NAMES.forEachIndexed { i, n ->
                        AmbChip(n, selected = p.type == i, onClick = {
                            p = p.copy(type = i, colors = when {
                                i == Effects.RAINBOW -> p.colors
                                i != Effects.GRADIENT && p.colors.size > 1 -> p.colors.take(1)
                                i == Effects.GRADIENT && p.colors.size < 2 -> p.colors + 0xFF0000
                                else -> p.colors
                            }.ifEmpty { listOf(0x0000FF) })
                        })
                    }
                }

                if (p.type != Effects.RAINBOW) {
                    Text(if (p.type == Effects.GRADIENT) "Farben (2–4)" else "Farbe", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        p.colors.forEachIndexed { i, c ->
                            Box(Modifier.size(52.dp).clip(CircleShape).background(rgb(c))
                                .border(2.dp, Amb.Line, CircleShape).clickable { pickIndex = i })
                        }
                        if (p.type == Effects.GRADIENT && p.colors.size < 4) {
                            OutlinedIconButton(onClick = { p = p.copy(colors = p.colors + p.colors.last()) }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.Add, "Farbe hinzufügen") }
                        }
                    }
                    if (p.type == Effects.GRADIENT && p.colors.size > 2) {
                        TextButton(onClick = { p = p.copy(colors = p.colors.dropLast(1)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Letzte Farbe entfernen") }
                    }
                }

                Text("Vorschau", fontWeight = FontWeight.SemiBold)
                PreviewBar(p)

                if (p.type != Effects.SOLID) {
                    LabeledSlider("Geschwindigkeit", p.speed, 0, 255, if (p.speed == 0) "steht" else "${p.speed}") { p = p.copy(speed = it) }
                }
                if (p.type == Effects.GRADIENT) {
                    LabeledSlider("Übergang", p.softness, 1, 255, if (p.softness >= 255) "weich" else "${p.softness * 100 / 255} %") { p = p.copy(softness = it) }
                }
                if (p.type != Effects.SOLID) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Richtung umkehren", Modifier.weight(1f))
                        AmbSwitch(p.reverse, { p = p.copy(reverse = it) })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { onSave(p, false) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Speichern") }
                    if (canApply) Button(onClick = { onSave(p, true) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Speichern & anwenden") }
                }
            }
        }
    }

    pickIndex?.let { i ->
        ColorPickerDialog(p.colors[i], onDismiss = { pickIndex = null }) { c ->
            p = p.copy(colors = p.colors.toMutableList().also { it[i] = c }); pickIndex = null
        }
    }
}

/** Statische Vorschau – Verlauf mit der Übergangsbreite wie auf dem ESP32 */
@Composable
private fun PreviewBar(p: Preset) {
    val n = 60
    val cols = (0 until n).map { i -> Color(previewColor(p, i.toFloat() / (n - 1))) }
    Row(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp))) {
        cols.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(it)) }
    }
}

private fun previewColor(p: Preset, pos: Float): Int {
    if (p.type == Effects.RAINBOW) return android.graphics.Color.HSVToColor(floatArrayOf(pos * 360f, 1f, 1f))
    val cs = p.colors.ifEmpty { listOf(0) }
    if (p.type != Effects.GRADIENT || cs.size == 1) return 0xFF000000.toInt() or cs[0]
    val scaled = pos * (cs.size - 1)
    val seg = scaled.toInt().coerceAtMost(cs.size - 2)
    var frac = scaled - seg
    if (p.softness in 1..254) frac = ((frac - 0.5f) * 255f / p.softness + 0.5f).coerceIn(0f, 1f)
    val a = cs[seg]; val b = cs[seg + 1]
    fun ch(c: Int, s: Int) = (c shr s) and 0xFF
    fun mix(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * frac).toInt()
    return 0xFF000000.toInt() or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

@Composable
private fun LabeledSlider(label: String, value: Int, min: Int, max: Int, shown: String, onChange: (Int) -> Unit) {
    Column {
        Row { Text(label, Modifier.weight(1f), color = Amb.TextMuted); Text(shown, style = MaterialTheme.typography.bodyMedium) }
        Slider(value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = min.toFloat()..max.toFloat(), colors = ambSliderColors())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(0xFF000000.toInt() or initial, it) } }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    val current = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)) and 0xFFFFFF
    val quick = listOf(0xFF0000, 0xFF6A00, 0xFFD000, 0x00FF00, 0x00FFC8, 0x00A0FF, 0x0000FF, 0x7000FF, 0xFF00C8, 0xFFFFFF, 0xFFA046)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Farbe wählen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp)).background(rgb(current)))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quick.forEach { c ->
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable {
                                val t = FloatArray(3); android.graphics.Color.colorToHSV(0xFF000000.toInt() or c, t)
                                h = t[0]; s = t[1]; v = t[2]
                            }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(rgb(c)).border(1.dp, Amb.Line, CircleShape))
                        }
                    }
                }
                Text("Farbton")
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(
                    Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) })))
                Slider(value = h, onValueChange = { h = it }, valueRange = 0f..360f, colors = ambSliderColors())
                Text("Sättigung")
                Slider(value = s, onValueChange = { s = it }, colors = ambSliderColors())
                Text("Helligkeit")
                Slider(value = v, onValueChange = { v = it }, colors = ambSliderColors())
                Text("#%06X".format(current), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onPick(current) }) { Text("Übernehmen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
