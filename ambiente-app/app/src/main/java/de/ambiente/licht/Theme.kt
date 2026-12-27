package de.ambiente.licht

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ------------------------------------------------------------------ Farben (Entwurf „Lichtzonen“)

object Amb {
    val Background = Color(0xFF0B0D12)
    val Card = Color(0xFF151821)
    val CardRaised = Color(0xFF1D212C)
    val NavBar = Color(0xFF11131A)
    val Inset = Color(0xFF0E1016)          // Eingabefelder, Innenraum des Autos
    val Body = Color(0xFF12151C)           // Karosserie
    val Line = Color(0xFF2A2F3C)           // Rahmen, inaktive Regler
    val LineStrong = Color(0xFF4A5162)
    val Muted = Color(0xFF6B7385)
    val Leader = Color(0xFF3A4050)         // Hinweislinien am Auto
    val Text = Color(0xFFECEEF3)
    val TextMuted = Color(0xFF9AA1B2)
    val Amber = Color(0xFFFFB86B)          // Akzent
    val AmberLight = Color(0xFFFFD4A3)
    val AmberTint = Color(0xFF221C14)      // Hintergrund gewählter Elemente
    val AmberIndicator = Color(0xFF3A2E1E)
    val AmberBorder = Color(0xFF4A3C28)
    val OnAmber = Color(0xFF1A1206)
    val Online = Color(0xFF4CAF50)
    val Error = Color(0xFFFF6B6B)
}

private val colors = darkColorScheme(
    primary = Amb.Amber, onPrimary = Amb.OnAmber,
    primaryContainer = Amb.AmberIndicator, onPrimaryContainer = Amb.AmberLight,
    secondary = Amb.Amber, onSecondary = Amb.OnAmber,
    secondaryContainer = Amb.AmberIndicator, onSecondaryContainer = Amb.AmberLight,
    tertiary = Amb.AmberLight, onTertiary = Amb.OnAmber,
    background = Amb.Background, onBackground = Amb.Text,
    surface = Amb.Background, onSurface = Amb.Text,
    surfaceVariant = Amb.CardRaised, onSurfaceVariant = Amb.TextMuted,
    surfaceContainerLowest = Amb.Background, surfaceContainerLow = Amb.NavBar,
    surfaceContainer = Amb.NavBar, surfaceContainerHigh = Amb.Card, surfaceContainerHighest = Amb.Card,
    inverseSurface = Amb.Text, inverseOnSurface = Amb.Background, inversePrimary = Amb.AmberBorder,
    outline = Amb.LineStrong, outlineVariant = Amb.Line,
    error = Amb.Error, onError = Amb.OnAmber,
)

// ------------------------------------------------------------------ Schrift: Inter (variabel, SIL OFL 1.1)

private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

private fun style(size: Int, weight: Int, line: Int, spacing: Float = 0f) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = FontWeight(weight), lineHeight = line.sp, letterSpacing = spacing.sp)

private val typography = Typography(
    headlineSmall = style(24, 700, 30, -0.5f),   // „Ambiente“, „Einstellungen“
    titleLarge = style(20, 700, 26, -0.3f),
    titleMedium = style(17, 600, 22),            // Kartenüberschriften
    titleSmall = style(16, 600, 22),
    bodyLarge = style(15, 400, 21),
    bodyMedium = style(14, 400, 20),
    bodySmall = style(13, 400, 18),
    labelLarge = style(14, 600, 20),
    labelMedium = style(13, 500, 18),
    labelSmall = style(12, 500, 16),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Immer dunkel: die App wird meist nachts im Auto benutzt. */
@Composable
fun AmbienteTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = typography, shapes = shapes, content = content)

// ------------------------------------------------------------------ Bausteine

/** Farbiges Leuchten hinter einer Fläche, wie eine LED (Schatten in der Farbe selbst). */
fun Modifier.glow(color: Color, radius: Dp = 12.dp, corner: Dp = 12.dp, alpha: Float = 0.45f) = drawBehind {
    val paint = android.graphics.Paint().apply {
        this.color = color.copy(alpha = alpha).toArgb()
        setShadowLayer(radius.toPx(), 0f, 0f, color.copy(alpha = alpha).toArgb())
    }
    drawIntoCanvas {
        it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, corner.toPx(), corner.toPx(), paint)
    }
}

/** Karte im Stil des Entwurfs */
@Composable
fun AmbCard(modifier: Modifier = Modifier, border: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = Amb.Card, contentColor = Amb.Text),
        border = border?.let { BorderStroke(1.dp, it) },
    ) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
}

@Composable
fun CardTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted)
    }
}

/** Auswahl-Chip: 40 dp sichtbar, 48 dp Touch-Fläche */
@Composable
fun AmbChip(
    text: String, selected: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(modifier.heightIn(min = 48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(40.dp).clip(shape)
                .background(if (selected) Amb.AmberTint else Color.Transparent)
                .border(if (selected) 2.dp else 1.dp, if (selected) Amb.Amber else Amb.Line, shape)
                .padding(start = if (leading != null) 8.dp else 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            leading?.invoke()
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
fun AmbSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) = Switch(
    checked = checked, onCheckedChange = onCheckedChange, modifier = modifier,
    colors = SwitchDefaults.colors(
        checkedThumbColor = Amb.OnAmber, checkedTrackColor = Amb.Amber, checkedBorderColor = Amb.Amber,
        uncheckedThumbColor = Amb.Muted, uncheckedTrackColor = Color.Transparent, uncheckedBorderColor = Amb.LineStrong,
    ),
)

@Composable
fun ambSliderColors() = SliderDefaults.colors(
    thumbColor = Amb.Amber, activeTrackColor = Amb.Amber, inactiveTrackColor = Amb.Line,
    activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
)

/** Regler im Stil des Entwurfs: dicke Spur, senkrechter Griff, ohne Endpunkt */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmbSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null,
) {
    val c = ambSliderColors()
    val interaction = remember { MutableInteractionSource() }
    // Nur die Variante mit SliderState erlaubt eigene Spur und Griff; der Wert kommt weiter vom Aufrufer
    val state = remember(steps, range) { SliderState(value = value, steps = steps, valueRange = range) }
    SideEffect { state.value = value }
    Slider(
        state = state, onValueChange = { state.value = it; onValueChange(it) },
        onValueChangeFinished = onValueChangeFinished, colors = c, modifier = modifier, interactionSource = interaction,
        thumb = { SliderDefaults.Thumb(interactionSource = interaction, colors = c) },
        track = { st -> SliderDefaults.Track(sliderState = st, colors = c, drawStopIndicator = null) },
    )
}

/** Regler mit Beschriftung links und Wert rechts, wie im Entwurf */
@Composable
fun AmbSliderRow(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String,
    onValueChange: (Float) -> Unit, onValueChangeFinished: (() -> Unit)? = null, steps: Int = 0, labelWidth: Dp = 64.dp,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.widthIn(min = labelWidth), style = MaterialTheme.typography.bodyMedium, color = Amb.TextMuted,
            maxLines = 1, softWrap = false)
        AmbSlider(value, onValueChange, Modifier.weight(1f), range, steps, onValueChangeFinished)
        Text(shown, Modifier.widthIn(min = 44.dp), style = MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** Runde Taste mit getöntem Hintergrund (48 dp); das Symbol bringt seine Beschreibung selbst mit */
@Composable
fun AmbRoundButton(onClick: () -> Unit, tint: Color = Amb.Text, background: Color = Amb.CardRaised,
                   enabled: Boolean = true, icon: @Composable () -> Unit) {
    FilledIconButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = background, contentColor = tint),
    ) { icon() }
}

/** Getönte Akzent-Taste (z. B. Firmware-Update) */
@Composable
fun AmbTonalButton(text: String, onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) = OutlinedButton(
    onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp),
    shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, if (enabled) Amb.AmberBorder else Amb.Line),
    colors = ButtonDefaults.outlinedButtonColors(containerColor = Amb.AmberTint, contentColor = Amb.Amber),
) { Text(text, style = MaterialTheme.typography.labelLarge) }

/** Leuchtpunkt: gefüllt mit Glühen (an) oder Ring (aus) */
@Composable
fun GlowDot(color: Color?, size: Dp = 14.dp) {
    if (color != null) Box(Modifier.size(size).glow(color, 8.dp, size / 2, 0.9f).clip(CircleShape).background(color))
    else Box(Modifier.size(size).border(2.dp, Amb.Muted, CircleShape))
}

