package de.ambiente.licht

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// ------------------------------------------------------------------ Gerüst

@OptIn(ExperimentalMaterial3Api::class)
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
        topBar = { TopAppBar(title = { Text("Ambiente") }, actions = {
            ConnectionChip(conn, onConnect, vm)
            IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Settings, "Einstellungen") }
        }) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Lightbulb, null) }, label = { Text("Live") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Filled.Palette, null) }, label = { Text("Presets") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Filled.Animation, null) }, label = { Text("Animation") })
                NavigationBarItem(tab == 3, { tab = 3 }, { Icon(Icons.Filled.DirectionsCar, null) }, label = { Text("Auto") })
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        if (settings) SettingsDialog(state, online, vm) { settings = false }
        Column(Modifier.padding(pad).fillMaxSize()) {
            val s = state
            // Live nur mit Verbindung; Einstellungen auch offline mit den zuletzt bekannten Daten
            val needsEsp = tab == 0 && !online || tab == 0 && s == null || tab == 1 && presets.isEmpty() || tab == 2 && s == null
            if (!online && !needsEsp) OfflineBanner(pending)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (needsEsp) NotConnected(conn, onConnect, vm, offlineHint = tab != 0 && !online)
                else when (tab) {
                    0 -> LightScreen(s!!, presets, vm)
                    1 -> PresetScreen(presets, online, vm)
                    2 -> AnimationScreen(s!!, vm)
                    else -> AutoScreen(presets, vm)
                }
            }
        }
    }
}

@Composable
private fun ConnectionChip(conn: BleClient.Conn, onConnect: () -> Unit, vm: AmbienteViewModel) {
    val (text, color) = when (conn) {
        BleClient.Conn.READY -> "Verbunden" to Color(0xFF2E7D32)
        BleClient.Conn.IDLE -> "Getrennt" to Color(0xFF9E9E9E)
        BleClient.Conn.PAIRING -> "Koppeln…" to Color(0xFFF9A825)
        else -> "Verbinde…" to Color(0xFFF9A825)
    }
    AssistChip(
        onClick = { if (conn == BleClient.Conn.IDLE) onConnect() else if (conn == BleClient.Conn.READY) vm.disconnect() },
        label = { Text(text) },
        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(color)) },
        modifier = Modifier.padding(end = 8.dp),
    )
}

@Composable
private fun OfflineBanner(pending: Int) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Text(
            "Offline – Änderungen werden beim nächsten Verbinden übertragen" + if (pending > 0) " ($pending ausstehend)" else "",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun NotConnected(conn: BleClient.Conn, onConnect: () -> Unit, vm: AmbienteViewModel, offlineHint: Boolean = false) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        when (conn) {
            BleClient.Conn.IDLE -> {
                Text("Nicht verbunden", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("Zündung an? Der ESP32 ist nur bei eingeschalteter Zündung erreichbar.", style = MaterialTheme.typography.bodyMedium)
                if (offlineHint) {
                    Spacer(Modifier.height(8.dp))
                    Text("Nach der ersten Verbindung lässt sich das hier auch offline einstellen.", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = onConnect) { Text("Verbinden") }
            }
            BleClient.Conn.PAIRING -> {
                CircularProgressIndicator(); Spacer(Modifier.height(16.dp))
                Text("Koppeln – die PIN aus der Firmware (BLE_PASSKEY) eingeben, wenn Android danach fragt. Neue Handys lassen sich nur in der ersten Minute nach Zündung an koppeln.")
            }
            else -> {
                CircularProgressIndicator(); Spacer(Modifier.height(16.dp))
                Text(if (conn == BleClient.Conn.SCANNING) "Suche Ambiente…" else "Verbinde…")
            }
        }
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = { vm.searchNew() }) { Text("Neu suchen") }
    }
}

// ------------------------------------------------------------------ Licht

@Composable
private fun LightScreen(s: LightState, presets: List<Preset>, vm: AmbienteViewModel) {
    val names by vm.channelNames.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alle Kanäle gleich (Sync)", fontWeight = FontWeight.SemiBold)
                    Text("Preset und An/Aus für alle, Helligkeit bleibt je Kanal", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = s.sync, onCheckedChange = { vm.setSync(it) })
            }
        }
        if (s.sync) {
            val c = s.channels.firstOrNull() ?: return@Column
            ChannelCard("Alle Kanäle", c, presets, showBrightness = false,
                onPower = { vm.setPower(0, it) }, onPreset = { vm.setPreset(0, it) }, onBri = {})
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text("Helligkeit", fontWeight = FontWeight.SemiBold)
                    s.channels.forEachIndexed { i, ch -> BrightnessRow(names.getOrElse(i) { "Kanal ${i + 1}" }, ch.bri) { vm.setBrightness(i + 1, it) } }
                }
            }
        } else {
            s.channels.forEachIndexed { i, ch ->
                ChannelCard(names.getOrElse(i) { "Kanal ${i + 1}" }, ch, presets, showBrightness = true,
                    onPower = { vm.setPower(i + 1, it) }, onPreset = { vm.setPreset(i + 1, it) }, onBri = { vm.setBrightness(i + 1, it) })
            }
        }
        Text(
            when (s.mode) { 0 -> "ESP32: Ruhe (Zündung aus)"; 1 -> "ESP32: Start-Animation"; 2 -> "ESP32: Betrieb"; else -> "ESP32: End-Animation" },
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun ChannelCard(
    title: String, c: Channel, presets: List<Preset>, showBrightness: Boolean,
    onPower: (Boolean) -> Unit, onPreset: (Int) -> Unit, onBri: (Int) -> Unit,
) {
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(checked = c.on, onCheckedChange = onPower)
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presets, key = { it.id }) { p ->
                    PresetChip(p, selected = p.id == c.preset) { onPreset(p.id) }
                }
            }
            if (showBrightness) BrightnessRow("Helligkeit", c.bri, onBri)
        }
    }
}

@Composable
private fun PresetChip(p: Preset, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        Modifier.width(92.dp).clip(RoundedCornerShape(12.dp)).border(if (selected) 3.dp else 1.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Swatch(p, Modifier.fillMaxWidth().height(28.dp))
        Spacer(Modifier.height(4.dp))
        Text(p.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun Swatch(p: Preset, modifier: Modifier) {
    val brush = when {
        p.type == Effects.RAINBOW -> Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))
        p.colors.size >= 2 -> Brush.horizontalGradient(p.colors.map { rgb(it) })
        else -> Brush.horizontalGradient(List(2) { rgb(p.colors.firstOrNull() ?: 0) })
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(brush))
}

fun rgb(c: Int) = Color(0xFF000000 or (c.toLong() and 0xFFFFFF))

@Composable
private fun BrightnessRow(label: String, value: Int, onChange: (Int) -> Unit) {
    // Lokaler Wert beim Ziehen; gesendet wird beim Loslassen
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: value.toFloat()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = shown, onValueChange = { drag = it }, valueRange = 0f..255f,
            onValueChangeFinished = { drag?.let { onChange(it.toInt()) }; drag = null },
            modifier = Modifier.weight(1f),
        )
        Text("${(shown * 100 / 255).toInt()} %", Modifier.width(48.dp), style = MaterialTheme.typography.bodySmall)
    }
}

// ------------------------------------------------------------------ Animation

@Composable
private fun AnimationScreen(s: LightState, vm: AmbienteViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TransitionCard("Start-Animation (Zündung an)", s.startAnim, s.startMs, Transitions.START_MAX_MS) { t, ms -> vm.setStart(t, ms) }
        TransitionCard("End-Animation (Zündung aus)", s.endAnim, s.endMs, Transitions.END_MAX_MS) { t, ms -> vm.setEnd(t, ms) }
        Text("Die End-Animation ist auf 2,5 s begrenzt, weil der ESP32 3 s nach Zündung aus abgeschaltet wird.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransitionCard(title: String, type: Int, ms: Int, maxMs: Int, onChange: (Int, Int) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: ms.toFloat()
    Card {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Transitions.NAMES.forEachIndexed { i, n ->
                    FilterChip(selected = i == type, onClick = { onChange(i, ms) }, label = { Text(n) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Dauer", Modifier.width(64.dp))
                Slider(value = shown.coerceAtMost(maxMs.toFloat()), onValueChange = { drag = it }, valueRange = 0f..maxMs.toFloat(), steps = maxMs / 100 - 1,
                    onValueChangeFinished = { drag?.let { onChange(type, it.toInt()) }; drag = null }, modifier = Modifier.weight(1f))
                Text("%.1f s".format(shown / 1000f), Modifier.width(52.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ Presets

@Composable
private fun PresetScreen(presets: List<Preset>, online: Boolean, vm: AmbienteViewModel) {
    var editing by remember { mutableStateOf<Preset?>(null) }
    var confirmDelete by remember { mutableStateOf<Preset?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 88.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(presets, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Swatch(p, Modifier.size(56.dp, 32.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Text(Effects.NAMES.getOrElse(p.type) { "?" } + if (p.own) " · eigenes" else " · eingebaut",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (online) IconButton(onClick = { vm.setPreset(0, p.id) }) { Icon(Icons.Filled.PlayArrow, "Auf alle anwenden") }
                        if (p.own) {
                            IconButton(onClick = { editing = p }) { Icon(Icons.Filled.Edit, "Bearbeiten") }
                            IconButton(onClick = { confirmDelete = p }) { Icon(Icons.Filled.Delete, "Löschen") }
                        } else {
                            IconButton(onClick = {
                                vm.freePresetId()?.let { id -> editing = p.copy(id = id, own = true, name = (p.name + " 2").take(15)) }
                            }) { Icon(Icons.Filled.ContentCopy, "Kopieren") }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = {
                val id = vm.freePresetId()
                if (id != null) editing = Preset(id, "Mein Preset", Effects.GRADIENT, 0, false, 128, true, listOf(0x0000FF, 0xFF0000))
            },
            icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Neues Preset") },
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text("Farben in Android Auto", fontWeight = FontWeight.SemiBold)
                    Text("Antippen zum Ändern", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        colors.forEachIndexed { i, c ->
                            Box(Modifier.size(44.dp).clip(CircleShape).background(rgb(c))
                                .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable { pick = i })
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                Text("Favoriten in Android Auto (${chosen.size}/${AmbienteRepo.FAV_MAX})", fontWeight = FontWeight.SemiBold)
                Text(if (chosen.isEmpty()) "Keine gewählt – Android Auto zeigt die ersten 6 Presets." else "Reihenfolge = Reihenfolge der Auswahl",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        items(presets, key = { it.id }) { p ->
            val idx = chosen.indexOf(p.id)
            val full = chosen.size >= AmbienteRepo.FAV_MAX && idx < 0
            Card(Modifier.fillMaxWidth().clickable(enabled = !full) {
                vm.setFavorites(if (idx >= 0) chosen - p.id else chosen + p.id)
            }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Swatch(p, Modifier.size(56.dp, 32.dp))
                    Text(p.name, Modifier.weight(1f).padding(horizontal = 12.dp),
                        color = if (full) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f) else MaterialTheme.colorScheme.onSurface)
                    if (idx >= 0) Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Text("${idx + 1}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium)
                    }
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
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBack, "Zurück") }
                    Text("Einstellungen", style = MaterialTheme.typography.titleLarge)
                }
                if (!ready) Text("Offline – Änderungen werden beim nächsten Verbinden übertragen.", style = MaterialTheme.typography.bodySmall)
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Kanalnamen", fontWeight = FontWeight.SemiBold)
                        Text("Werden in der App und in Android Auto angezeigt.", style = MaterialTheme.typography.bodySmall)
                        names.forEachIndexed { i, n -> NameRow(i + 1, n) { vm.setChannelName(i + 1, it) } }
                    }
                }
                if (s == null) {
                    Text("LED-Anzahl und Firmware erscheinen nach der ersten Verbindung mit dem ESP32.")
                    return@Column
                }
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("LED-Anzahl je Kanal", fontWeight = FontWeight.SemiBold)
                        Text("1–300 LEDs. Wird sofort übernommen und im ESP32 gespeichert.", style = MaterialTheme.typography.bodySmall)
                        s.channels.forEachIndexed { i, c -> LedCountRow(names.getOrElse(i) { "Kanal ${i + 1}" }, c.leds) { vm.setLedCount(i + 1, it) } }
                    }
                }
                FirmwareCard(s, ready, vm)
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Verbindung", fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = { vm.searchNew(); onClose() }) { Text("Anderen ESP32 suchen") }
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
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(110.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        IconButton(onClick = { if (value > 1) onSet(value - 1) }) { Icon(Icons.Filled.Remove, "weniger") }
        OutlinedTextField(
            value = text, onValueChange = { t -> text = t.filter { it.isDigit() }.take(3) },
            singleLine = true, isError = text.isNotEmpty() && !valid, modifier = Modifier.width(88.dp),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        )
        IconButton(onClick = { if (value < 300) onSet(value + 1) }) { Icon(Icons.Filled.Add, "mehr") }
        TextButton(onClick = { parsed?.let(onSet) }, enabled = valid && parsed != value) { Text("OK") }
    }
}

@Composable
private fun NameRow(ch: Int, value: String, onSet: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = text, onValueChange = { text = it.take(20) }, singleLine = true,
            label = { Text("Kanal $ch") }, modifier = Modifier.weight(1f))
        TextButton(onClick = { onSet(text) }, enabled = text.trim().isNotEmpty() && text.trim() != value) { Text("OK") }
    }
}

@Composable
private fun FirmwareCard(s: LightState, ready: Boolean, vm: AmbienteViewModel) {
    val status by vm.fwStatus.collectAsStateWithLifecycle()
    val supported by vm.fwSupported.collectAsStateWithLifecycle()
    val bundled = vm.bundledFwVersion
    var confirm by remember { mutableStateOf(false) }
    val busy = status is FwStatus.Running || status == FwStatus.Finishing
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Firmware", fontWeight = FontWeight.SemiBold)
            Text("ESP32: " + (if (s.fw > 0) "Version ${s.fw}" else "ältere Version") +
                    " · in der App: " + (bundled?.let { "Version $it" } ?: "keine"),
                style = MaterialTheme.typography.bodySmall)
            when (val f = status) {
                is FwStatus.Running -> {
                    LinearProgressIndicator(progress = { f.done.toFloat() / f.total }, modifier = Modifier.fillMaxWidth())
                    Text("${f.done * 100 / f.total} % – Zündung anlassen, die LEDs atmen blau.", style = MaterialTheme.typography.bodySmall)
                }
                FwStatus.Finishing -> Text("Prüfen und aktivieren …", style = MaterialTheme.typography.bodySmall)
                FwStatus.Done -> Text("Update erfolgreich. Die LEDs blinken 3× grün, dann startet der ESP32 neu.",
                    style = MaterialTheme.typography.bodySmall)
                is FwStatus.Failed -> Text("Update fehlgeschlagen: ${f.msg}. Die bisherige Firmware läuft weiter.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                FwStatus.Idle -> {}
            }
            if (ready && bundled != null && supported) {
                Button(onClick = { confirm = true }, enabled = !busy) {
                    Text(if (bundled > s.fw) "Auf Version $bundled aktualisieren" else "Version $bundled erneut aufspielen")
                }
            }
            if (ready && bundled != null && !supported) {
                Text("Die Firmware auf dem ESP32 kann noch kein Update per Bluetooth. Einmal über den Hotspot oder USB aktualisieren.",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (ready) OutlinedButton(onClick = { vm.enableOta() }, enabled = !s.ota && !busy) {
                Text(if (s.ota) "Update-Hotspot ist an" else "Update-Hotspot einschalten")
            }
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
