package de.ambiente.licht

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// ------------------------------------------------------------------ Gerüst

@Composable
fun AmbienteApp(vm: AmbienteViewModel, onConnect: () -> Unit) {
    val conn by vm.ble.conn.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val presets by vm.presets.collectAsStateWithLifecycle()
    val pending by vm.pendingCount.collectAsStateWithLifecycle()
    val online = conn == BleClient.Conn.READY
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        containerColor = Amb.Background,
        topBar = { TopBar(conn, onConnect, vm) { settings = true } },
        bottomBar = { BottomNav(tab) { tab = it } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        if (settings) SettingsDialog(state, online, vm) { settings = false }
        Column(Modifier.padding(pad).fillMaxSize()) {
            val s = state
            // Live: verbunden normal, offline mit dem zuletzt bekannten Zustand gedimmt.
            // Die übrigen Reiter auch offline mit den zuletzt bekannten Daten.
            val needsEsp = tab == 0 && s == null || tab == 1 && presets.isEmpty() || tab == 2 && s == null
            if (!online && !needsEsp && tab != 0) OfflineBanner(pending)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (needsEsp) NotConnected(conn, onConnect, vm, offlineHint = tab != 0 && !online)
                else when (tab) {
                    0 -> LiveScreen(s!!, presets, online, conn, onConnect, vm)
                    1 -> PresetScreen(presets, online, vm)
                    2 -> AnimationScreen(s!!, vm)
                    else -> AutoScreen(presets, vm)
                }
            }
        }
    }
}

@Composable
private fun TopBar(conn: BleClient.Conn, onConnect: () -> Unit, vm: AmbienteViewModel, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(start = 20.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Ambiente", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        ConnectionChip(conn, onConnect, vm)
        IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Settings, "Einstellungen", tint = Amb.TextMuted)
        }
    }
}

@Composable
private fun BottomNav(tab: Int, onTab: (Int) -> Unit) {
    Column {
        HorizontalDivider(color = Color(0xFF1D212C), thickness = 1.dp)
        NavigationBar(containerColor = Amb.NavBar, tonalElevation = 0.dp) {
            val items = listOf("Live" to Icons.Filled.Lightbulb, "Presets" to Icons.Filled.Palette,
                "Animation" to Icons.Filled.Animation, "Auto" to Icons.Filled.DirectionsCar)
            items.forEachIndexed { i, (label, icon) ->
                NavigationBarItem(
                    selected = tab == i, onClick = { onTab(i) }, icon = { Icon(icon, null) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (tab == i) FontWeight.SemiBold else FontWeight.Medium)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Amb.AmberLight, selectedTextColor = Amb.AmberLight, indicatorColor = Amb.AmberIndicator,
                        unselectedIconColor = Amb.TextMuted, unselectedTextColor = Amb.TextMuted,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ConnectionChip(conn: BleClient.Conn, onConnect: () -> Unit, vm: AmbienteViewModel) {
    val rejected by vm.ble.pairRejected.collectAsStateWithLifecycle()
    val (text, color) = when {
        conn == BleClient.Conn.IDLE && rejected -> "Kopplung abgelehnt" to Amb.Amber
        else -> when (conn) {
        BleClient.Conn.READY -> "Verbunden" to Amb.Online
        BleClient.Conn.IDLE -> "Getrennt" to Amb.Muted
        BleClient.Conn.PAIRING -> "Koppeln…" to Amb.Amber
        else -> "Verbinde…" to Amb.Amber
        }
    }
    // 30 dp sichtbar, 48 dp Touch-Fläche
    Box(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
            .clickable { if (conn == BleClient.Conn.IDLE) onConnect() else if (conn == BleClient.Conn.READY) vm.disconnect() },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(Amb.Card).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).glow(color, 6.dp, 4.dp, if (conn == BleClient.Conn.IDLE) 0f else 0.9f).clip(CircleShape).background(color))
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun OfflineBanner(pending: Int) {
    Surface(color = Amb.CardRaised, modifier = Modifier.fillMaxWidth()) {
        Text(
            "Offline – Änderungen werden beim nächsten Verbinden übertragen" + if (pending > 0) " ($pending ausstehend)" else "",
            style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}

/** Ganzer Bildschirm „Nicht verbunden“ (noch keine Daten vom ESP32) */
@Composable
private fun NotConnected(conn: BleClient.Conn, onConnect: () -> Unit, vm: AmbienteViewModel, offlineHint: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        AmbCard { ConnectContent(conn, onConnect, vm, offlineHint) }
    }
}

@Composable
private fun ConnectContent(conn: BleClient.Conn, onConnect: () -> Unit, vm: AmbienteViewModel, offlineHint: Boolean = false) {
    val rejected by vm.ble.pairRejected.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            conn == BleClient.Conn.IDLE && rejected -> {
                Text("Kopplung abgelehnt", style = MaterialTheme.typography.titleMedium)
                Text("Neue Handys lassen sich nur in der ersten Minute nach Zündung an koppeln. Zündung aus und wieder an, dann „Erneut koppeln“ tippen und die PIN eingeben.",
                    style = MaterialTheme.typography.bodyMedium, color = Amb.TextMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Button(onClick = onConnect, modifier = Modifier.heightIn(min = 48.dp)) { Text("Erneut koppeln", style = MaterialTheme.typography.labelLarge) }
            }
            else -> when (conn) {
            BleClient.Conn.IDLE -> {
                Text("Nicht verbunden", style = MaterialTheme.typography.titleMedium)
                Text("Zündung an? Der ESP32 ist nur bei eingeschalteter Zündung erreichbar.",
                    style = MaterialTheme.typography.bodyMedium, color = Amb.TextMuted, textAlign = TextAlign.Center)
                if (offlineHint) Text("Nach der ersten Verbindung lässt sich das hier auch offline einstellen.",
                    style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Button(onClick = onConnect, modifier = Modifier.heightIn(min = 48.dp)) { Text("Verbinden", style = MaterialTheme.typography.labelLarge) }
            }
            BleClient.Conn.PAIRING -> {
                CircularProgressIndicator(color = Amb.Amber)
                Text("Koppeln – die PIN aus der Firmware (BLE_PASSKEY) eingeben, wenn Android danach fragt. Neue Handys lassen sich nur in der ersten Minute nach Zündung an koppeln.",
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            else -> {
                CircularProgressIndicator(color = Amb.Amber)
                Text(if (conn == BleClient.Conn.SCANNING) "Suche Ambiente…" else "Verbinde…", style = MaterialTheme.typography.bodyMedium)
            }
            }
        }
        TextButton(onClick = { vm.searchNew() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Neu suchen") }
    }
}

// ------------------------------------------------------------------ Live

@Composable
private fun LiveScreen(s: LightState, presets: List<Preset>, online: Boolean, conn: BleClient.Conn, onConnect: () -> Unit, vm: AmbienteViewModel) {
    val names by vm.channelNames.collectAsStateWithLifecycle()
    val carColors by vm.carColors.collectAsStateWithLifecycle()
    var zone by rememberSaveable { mutableIntStateOf(Zones.DASHBOARD) }
    // Die Farben aus dem Tab „Auto“ sind Presets 126–131; zum Nachschlagen von Name und Farbe mitführen
    val colorPresets = carColors.mapIndexed { i, c -> carColorPreset(i, c) }
    val lookup = presets + colorPresets
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        CarZones(s, lookup, names, selected = zone, dim = !online, onSelect = { zone = it })
        // Alle Zonen gemeinsam steuern (ersetzt das frühere Sync)
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.Center) {
            AmbChip("Alle Zonen", zone == 0, { zone = if (zone == 0) Zones.DASHBOARD else 0 })
        }
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!online) {
                AmbCard { ConnectContent(conn, onConnect, vm) }
                return@Column
            }
            if (zone == 0) {
                // Alle Zonen: an, wenn eine an ist; Preset nur, wenn alle dasselbe haben; ein Regler setzt alle gleich, angezeigt wird die hellste
                val chs = s.channels.ifEmpty { return@Column }
                val same = chs.map { it.preset }.distinct().singleOrNull() ?: -1
                val c = Channel(chs.any { it.on }, same, chs.maxOf { it.bri })
                ZoneCard("Alle Zonen", c, presets, colorPresets, bri = c.bri,
                    onPower = { vm.setPower(0, it) }, onPreset = { vm.setPreset(0, it) }, onColor = { vm.applyCarColor(0, it) },
                    onBri = { vm.setBrightness(0, it) })
            } else {
                val c = s.channels.getOrNull(zone - 1) ?: return@Column
                ZoneCard(names.getOrElse(zone - 1) { "Kanal $zone" }, c, presets, colorPresets, bri = c.bri,
                    onPower = { vm.setPower(zone, it) }, onPreset = { vm.setPreset(zone, it) }, onColor = { vm.applyCarColor(zone, it) },
                    onBri = { vm.setBrightness(zone, it) })
            }
            Text(
                when (s.mode) { 0 -> "ESP32: Ruhe (Zündung aus)"; 1 -> "ESP32: Start-Animation"; 2 -> "ESP32: Betrieb"; else -> "ESP32: End-Animation" },
                style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted, modifier = Modifier.padding(start = 6.dp, top = 2.dp),
            )
        }
    }
}

fun carColorPreset(i: Int, c: Int) =
    Preset(AmbienteRepo.CAR_COLOR_FIRST + i, "Farbe ${i + 1}", Effects.SOLID, 0, false, 128, true, listOf(c))

/** Karte der gewählten Zone: Schalter, Presets, Schnellfarben, Helligkeit. Ausgeschaltet nur der Schalter. */
@Composable
private fun ZoneCard(
    title: String, c: Channel, presets: List<Preset>, colors: List<Preset>, bri: Int,
    onPower: (Boolean) -> Unit, onPreset: (Int) -> Unit, onColor: (Int) -> Unit, onBri: (Int) -> Unit,
) {
    val p = (presets + colors).firstOrNull { it.id == c.preset }
    AmbCard(border = if (c.on) Amb.AmberBorder else null) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlowDot(if (c.on) presetMainColor(p) else null)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize * 1.06f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (c.on) "${p?.name ?: if (c.preset < 0) "verschieden" else "?"} · ${bri * 100 / 255} %" else "Aus",
                    style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LabeledSwitch("An/Aus", c.on, onPower)
        }
        if (c.on) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presets, key = { it.id }) { pr ->
                    AmbChip(pr.name, pr.id == c.preset, { onPreset(pr.id) },
                        leading = { Swatch(pr, Modifier.size(16.dp), CircleShape) })
                }
            }
            // Schnellauswahl: die 6 Farben aus dem Tab „Auto“
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                colors.forEachIndexed { i, cp ->
                    val col = rgb(cp.colors.first())
                    val sel = cp.id == c.preset
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = cp.name) { onColor(i) },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (sel) 40.dp else 36.dp).glow(col, 8.dp, 20.dp, if (sel) 0.6f else 0.35f)
                            .clip(CircleShape).background(col)
                            .border(if (sel) 3.dp else 1.dp, if (sel) Amb.Amber else Amb.Line, CircleShape))
                    }
                }
            }
            BrightnessRow(bri, onBri)
        }
    }
}

@Composable
private fun LabeledSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Amb.TextMuted, maxLines = 1, softWrap = false)
        AmbSwitch(checked, onChange)
    }
}

@Composable
private fun BrightnessRow(value: Int, onChange: (Int) -> Unit) {
    // Lokaler Wert beim Ziehen; gesendet wird beim Loslassen
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: value.toFloat()
    AmbSliderRow("Helligkeit", shown, 0f..255f, "${(shown * 100 / 255).toInt()} %",
        onValueChange = { drag = it }, onValueChangeFinished = { drag?.let { onChange(it.toInt()) }; drag = null })
}

/** Farbfeld eines Presets mit seinen echten LED-Farben */
@Composable
fun Swatch(p: Preset, modifier: Modifier, shape: Shape = RoundedCornerShape(8.dp)) {
    val cols = presetColors(p)
    val brush = if (cols.size == 1) SolidColor(cols[0]) else Brush.horizontalGradient(cols)
    Box(modifier.clip(shape).background(brush))
}

/** Farbfeld mit Leuchten */
@Composable
private fun GlowSwatch(p: Preset, w: Dp, h: Dp, corner: Dp) {
    Swatch(p, Modifier.size(w, h).glow(presetMainColor(p), 10.dp, corner, 0.4f), RoundedCornerShape(corner))
}

fun rgb(c: Int) = Color(0xFF000000 or (c.toLong() and 0xFFFFFF))

// ------------------------------------------------------------------ Animation

@Composable
private fun AnimationScreen(s: LightState, vm: AmbienteViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TransitionCard("Start-Animation (Zündung an)", Amb.Amber, s.startAnim, s.startMs, Transitions.START_MAX_MS) { t, ms -> vm.setStart(t, ms) }
        TransitionCard("End-Animation (Zündung aus)", null, s.endAnim, s.endMs, Transitions.END_MAX_MS) { t, ms -> vm.setEnd(t, ms) }
        Text("Die End-Animation ist auf 2,5 s begrenzt, weil der ESP32 3 s nach Zündung aus abgeschaltet wird.",
            style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransitionCard(title: String, dot: Color?, type: Int, ms: Int, maxMs: Int, onChange: (Int, Int) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: ms.toFloat()
    AmbCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlowDot(dot)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Transitions.NAMES.forEachIndexed { i, n -> AmbChip(n, i == type, { onChange(i, ms) }) }
        }
        AmbSliderRow("Dauer", shown.coerceAtMost(maxMs.toFloat()), 0f..maxMs.toFloat(), "%.1f s".format(shown / 1000f),
            onValueChange = { drag = it }, onValueChangeFinished = { drag?.let { onChange(type, it.toInt()) }; drag = null },
            steps = maxMs / 100 - 1)
    }
}

// ------------------------------------------------------------------ Presets

@Composable
private fun PresetScreen(presets: List<Preset>, online: Boolean, vm: AmbienteViewModel) {
    var editing by remember { mutableStateOf<Preset?>(null) }
    var confirmDelete by remember { mutableStateOf<Preset?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 88.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(presets, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Amb.Card)
                        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlowSwatch(p, 44.dp, 44.dp, 12.dp)
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Effects.NAMES.getOrElse(p.type) { "?" } + if (p.own) " · eigenes" else " · eingebaut",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal), color = Amb.TextMuted)
                    }
                    if (online) AmbRoundButton(onClick = { vm.setPreset(0, p.id) }, tint = Amb.Amber, background = Amb.AmberTint) {
                        Icon(Icons.Filled.PlayArrow, "Auf alle anwenden")
                    }
                    if (p.own) {
                        IconButton(onClick = { editing = p }, Modifier.size(48.dp)) { Icon(Icons.Filled.Edit, "Bearbeiten", tint = Amb.TextMuted) }
                        IconButton(onClick = { confirmDelete = p }, Modifier.size(48.dp)) { Icon(Icons.Filled.Delete, "Löschen", tint = Amb.TextMuted) }
                    } else {
                        IconButton(onClick = {
                            vm.freePresetId()?.let { id -> editing = p.copy(id = id, own = true, name = (p.name + " 2").take(15)) }
                        }, Modifier.size(48.dp)) { Icon(Icons.Filled.ContentCopy, "Kopieren", tint = Amb.TextMuted) }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = {
                val id = vm.freePresetId()
                if (id != null) editing = Preset(id, "Mein Preset", Effects.GRADIENT, 0, false, 128, true, listOf(0x0000FF, 0xFF0000))
            },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Neues Preset", style = MaterialTheme.typography.labelLarge) },
            containerColor = Amb.Amber, contentColor = Amb.OnAmber, shape = MaterialTheme.shapes.medium,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
    editing?.let { p ->
        PresetEditor(p, canApply = online, onDismiss = { editing = null }, onSave = { np, apply -> vm.savePreset(np, apply); editing = null })
    }
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("„${p.name}“ löschen?") },
            text = { Text("Kanäle mit diesem Preset wechseln auf „Standard“.") },
            confirmButton = { TextButton(onClick = { vm.deletePreset(p.id); confirmDelete = null }) { Text("Löschen") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Abbrechen") } },
        )
    }
}

// ------------------------------------------------------------------ Android Auto

@Composable
private fun AutoScreen(presets: List<Preset>, vm: AmbienteViewModel) {
    val fav by vm.favorites.collectAsStateWithLifecycle()
    val colors by vm.carColors.collectAsStateWithLifecycle()
    var pick by remember { mutableStateOf<Int?>(null) }
    val chosen = fav.filter { id -> presets.any { it.id == id } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            AmbCard {
                CardTitle("Farben in Android Auto", "Antippen zum Ändern")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    colors.forEachIndexed { i, c ->
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable { pick = i }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(44.dp).glow(rgb(c), 10.dp, 22.dp, 0.4f).clip(CircleShape).background(rgb(c))
                                .border(1.dp, Amb.Line, CircleShape))
                        }
                    }
                }
            }
        }
        item {
            CardTitle("Favoriten in Android Auto (${chosen.size}/${AmbienteRepo.FAV_MAX})",
                if (chosen.isEmpty()) "Keine gewählt – Android Auto zeigt die ersten 6 Presets." else "Reihenfolge = Reihenfolge der Auswahl",
                Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 4.dp))
        }
        items(presets, key = { it.id }) { p ->
            val idx = chosen.indexOf(p.id)
            val on = idx >= 0
            val full = chosen.size >= AmbienteRepo.FAV_MAX && !on
            val shape = RoundedCornerShape(14.dp)
            // Gewählt: Bernstein-Rahmen, getönter Hintergrund und Nummer (= Reihenfolge in Android Auto)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(if (on) Amb.AmberTint else Amb.Card)
                    .then(if (on) Modifier.border(2.dp, Amb.Amber, shape) else Modifier)
                    .clickable(enabled = !full) { vm.setFavorites(if (on) chosen - p.id else chosen + p.id) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.alpha(if (full) 0.4f else 1f)) { GlowSwatch(p, 36.dp, 24.dp, 8.dp) }
                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = if (full) Amb.Text.copy(alpha = 0.4f) else Amb.Text)
                if (on) Box(Modifier.size(28.dp).clip(CircleShape).background(Amb.Amber), contentAlignment = Alignment.Center) {
                    Text("${idx + 1}", color = Amb.OnAmber, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    pick?.let { i ->
        ColorPickerDialog(colors[i], onDismiss = { pick = null }) { c -> vm.setCarColor(i, c); pick = null }
    }
}

// ------------------------------------------------------------------ Einstellungen

@Composable
private fun SettingsDialog(s: LightState?, ready: Boolean, vm: AmbienteViewModel, onClose: () -> Unit) {
    val names by vm.channelNames.collectAsStateWithLifecycle()
    // Anzeige-Reihenfolge Dashboard, Türen, Mittelkonsole, Fußraum – die Kanalnummern bleiben
    val order = Zones.DISPLAY_ORDER.filter { it <= names.size }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Amb.Background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 8.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onClose, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                    Text("Einstellungen", style = MaterialTheme.typography.headlineSmall)
                }
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!ready) Text("Offline – Änderungen werden beim nächsten Verbinden übertragen.",
                        style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted, modifier = Modifier.padding(horizontal = 6.dp))
                    AmbCard {
                        CardTitle("Kanalnamen", "Werden in der App und in Android Auto angezeigt.")
                        order.forEach { ch -> NameRow(ch, names[ch - 1]) { vm.setChannelName(ch, it) } }
                    }
                    if (s == null) {
                        Text("LED-Anzahl und Firmware erscheinen nach der ersten Verbindung mit dem ESP32.",
                            style = MaterialTheme.typography.bodyMedium, color = Amb.TextMuted, modifier = Modifier.padding(horizontal = 6.dp))
                        return@Column
                    }
                    AmbCard {
                        CardTitle("LED-Anzahl je Kanal", "1–300 LEDs. Wird sofort übernommen und im ESP32 gespeichert.")
                        Zones.DISPLAY_ORDER.filter { it <= s.channels.size }.forEach { ch ->
                            LedCountRow(names.getOrElse(ch - 1) { "Kanal $ch" }, s.channels[ch - 1].leds) { vm.setLedCount(ch, it) }
                        }
                    }
                    AmbCard {
                        CardTitle("Richtung je Kanal", "Kehrt Verläufe und Bewegungen dieses Kanals um, zusätzlich zur Richtung im Preset.")
                        Zones.DISPLAY_ORDER.filter { it <= s.channels.size }.forEach { ch ->
                            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(names.getOrElse(ch - 1) { "Kanal $ch" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                LabeledSwitch("Umkehren", s.channels[ch - 1].reverse) { vm.setReverse(ch, it) }
                            }
                        }
                    }
                    FirmwareCard(s, ready, vm)
                    AmbCard {
                        CardTitle("Verbindung")
                        OutlinedButton(onClick = { vm.searchNew(); onClose() }, Modifier.heightIn(min = 48.dp),
                            border = BorderStroke(1.dp, Amb.LineStrong), colors = ButtonDefaults.outlinedButtonColors(contentColor = Amb.Text)) { Text("Anderen ESP32 suchen") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LedCountRow(label: String, value: Int, onSet: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(if (value > 0) value.toString() else "") }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in 1..300
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        AmbRoundButton(onClick = { if (value > 1) onSet(value - 1) }) { Icon(Icons.Filled.Remove, "weniger") }
        BasicTextField(
            value = text, onValueChange = { t -> text = t.filter { it.isDigit() }.take(3) }, singleLine = true,
            textStyle = MaterialTheme.typography.titleSmall.copy(color = if (text.isNotEmpty() && !valid) Amb.Error else Amb.Amber, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(Amb.Amber),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(56.dp).heightIn(min = 48.dp).wrapContentHeight(Alignment.CenterVertically),
        )
        AmbRoundButton(onClick = { if (value < 300) onSet(value + 1) }) { Icon(Icons.Filled.Add, "mehr") }
        TextButton(onClick = { parsed?.let(onSet) }, enabled = valid && parsed != value, modifier = Modifier.size(52.dp, 48.dp),
            contentPadding = PaddingValues(0.dp)) { Text("OK", style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun NameRow(ch: Int, value: String, onSet: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = text, onValueChange = { text = it.take(20) }, singleLine = true,
            label = { Text("Kanal $ch") }, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.small,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Amb.Inset, focusedContainerColor = Amb.Inset,
                unfocusedBorderColor = Amb.Line, focusedBorderColor = Amb.Amber, unfocusedLabelColor = Amb.TextMuted,
            ))
        TextButton(onClick = { onSet(text) }, enabled = text.trim().isNotEmpty() && text.trim() != value,
            modifier = Modifier.size(52.dp, 48.dp), contentPadding = PaddingValues(0.dp)) { Text("OK", style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun FirmwareCard(s: LightState, ready: Boolean, vm: AmbienteViewModel) {
    val status by vm.fwStatus.collectAsStateWithLifecycle()
    val supported by vm.fwSupported.collectAsStateWithLifecycle()
    val bundled = vm.bundledFwVersion
    var confirm by remember { mutableStateOf(false) }
    val busy = status is FwStatus.Running || status == FwStatus.Finishing
    AmbCard {
        CardTitle("Firmware", "ESP32: " + (if (s.fw > 0) "Version ${s.fw}" else "ältere Version") +
                " · in der App: " + (bundled?.let { "Version $it" } ?: "keine"))
        when (val f = status) {
            is FwStatus.Running -> {
                LinearProgressIndicator(progress = { f.done.toFloat() / f.total }, modifier = Modifier.fillMaxWidth(),
                    color = Amb.Amber, trackColor = Amb.Line)
                Text("${f.done * 100 / f.total} % – Zündung anlassen, die LEDs atmen blau.", style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted)
            }
            FwStatus.Finishing -> Text("Prüfen und aktivieren …", style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted)
            FwStatus.Done -> Text("Update erfolgreich. Die LEDs blinken 3× grün, dann startet der ESP32 neu.",
                style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted)
            is FwStatus.Failed -> Text("Update fehlgeschlagen: ${f.msg}. Die bisherige Firmware läuft weiter.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            FwStatus.Idle -> {}
        }
        if (ready && bundled != null && supported) {
            AmbTonalButton(if (bundled > s.fw) "Auf Version $bundled aktualisieren" else "Version $bundled erneut aufspielen",
                onClick = { confirm = true }, enabled = !busy)
        }
        if (ready && bundled != null && !supported) {
            Text("Die Firmware auf dem ESP32 kann noch kein Update per Bluetooth. Einmal über den Hotspot oder USB aktualisieren.",
                style = MaterialTheme.typography.bodySmall, color = Amb.TextMuted)
        }
        if (ready) OutlinedButton(onClick = { vm.enableOta() }, enabled = !s.ota && !busy, modifier = Modifier.heightIn(min = 48.dp),
            border = BorderStroke(1.dp, Amb.LineStrong), colors = ButtonDefaults.outlinedButtonColors(contentColor = Amb.Text)) {
            Text(if (s.ota) "Update-Hotspot ist an" else "Update-Hotspot einschalten")
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Firmware aktualisieren?") },
        text = { Text("Version $bundled wird per Bluetooth übertragen. Das dauert etwa 1–2 Minuten. " +
                "Zündung währenddessen anlassen. Bei einem Abbruch läuft die bisherige Firmware weiter.") },
        confirmButton = { TextButton(onClick = { confirm = false; vm.resetFirmwareStatus(); vm.startFirmwareUpdate() }) { Text("Starten") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } },
    )
}
