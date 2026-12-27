package de.ambiente.licht

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.roundToInt

/** Stand eines Firmware-Updates per Bluetooth */
sealed class FwStatus {
    data object Idle : FwStatus()
    data class Running(val done: Int, val total: Int) : FwStatus()
    data object Finishing : FwStatus()
    data object Done : FwStatus()
    data class Failed(val msg: String) : FwStatus()
}

/**
 * Gemeinsamer Zustand für Handy-App und Android Auto (ein Prozess, eine BLE-Verbindung).
 */
class AmbienteRepo private constructor(private val ctx: Context) {
    companion object {
        @Volatile private var inst: AmbienteRepo? = null
        fun get(c: Context): AmbienteRepo =
            inst ?: synchronized(this) { inst ?: AmbienteRepo(c.applicationContext).also { inst = it } }

        /** Reservierte Preset-Plätze für die 6 Android-Auto-Farben */
        const val CAR_COLOR_FIRST = 126
        const val CAR_COLOR_COUNT = 6
        const val FAV_MAX = 6
        val DEFAULT_COLORS = listOf(0xFF0000, 0xFF6A00, 0x00FF00, 0x00FFC8, 0x0000FF, 0x7000FF)
        val DEFAULT_NAMES = listOf("Fußraum", "Türen", "Dashboard", "Mittelkonsole")
        fun isCarColor(id: Int) = id in CAR_COLOR_FIRST until CAR_COLOR_FIRST + CAR_COLOR_COUNT
        private const val FW_PAYLOAD_MAX = 240      // wie FW_PAYLOAD_MAX in der Firmware
        private const val FW_WINDOW = 8192          // unbestätigte Bytes (Puffer im ESP32: ~12 KB)
    }

    val ble = BleClient(ctx)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = ctx.getSharedPreferences("auto", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<LightState?>(null)
    val state = _state.asStateFlow()
    private val _all = MutableStateFlow<List<Preset>>(emptyList())
    /** Presets ohne die reservierten Auto-Farben */
    val presets: StateFlow<List<Preset>> = _all.map { l -> l.filterNot { isCarColor(it.id) } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val _favorites = MutableStateFlow(loadFavorites())
    val favorites = _favorites.asStateFlow()
    private val _carColors = MutableStateFlow(loadColors())
    val carColors = _carColors.asStateFlow()

    private val _names = MutableStateFlow(loadNames())
    val channelNames = _names.asStateFlow()

    private val incoming = mutableListOf<Preset>()

    // ------------------------------------------------------------------ Firmware-Update per Bluetooth
    /** Mitgelieferte Firmware (assets/firmware.bin) und ihre Version, null = keine dabei */
    private val fwImage: ByteArray? by lazy { runCatching { ctx.assets.open("firmware.bin").use { it.readBytes() } }.getOrNull() }
    val bundledFwVersion: Int? by lazy { fwImage?.let { parseFwVersion(it) } }
    private val _fw = MutableStateFlow<FwStatus>(FwStatus.Idle)
    val fwStatus = _fw.asStateFlow()
    private var fwSent = 0
    private var fwAcked = 0
    private var colorsSynced = false

    // ------------------------------------------------------------------ Offline: Zwischenspeicher und Warteschlange
    /** Presets, wie der ESP32 sie zuletzt gemeldet hat (ohne ausstehende Änderungen) */
    private var espPresets: List<Preset> = loadCachedPresets()
    /** Ausstehende Befehle: Schlüssel (p<id>, start, end, leds<k>) → Befehl; gleicher Schlüssel überschreibt */
    private val _pending = MutableStateFlow(loadPending())
    val pendingCount: StateFlow<Int> = _pending.map { it.size }.stateIn(scope, SharingStarted.Eagerly, 0)
    /** plist-Antworten, die noch kommen, bevor die Warteschlange als übertragen gilt */
    private var flushPlists = 0
    private val online get() = ble.conn.value == BleClient.Conn.READY

    init {
        _all.value = withPending(espPresets)
        _state.value = prefs.getString("cache_state", null)
            ?.let { runCatching { withPending(Protocol.parseState(JSONObject(it))) }.getOrNull() }
        scope.launch {
            ble.lines.collect { line ->
                val o = runCatching { JSONObject(line) }.getOrNull() ?: return@collect
                when (o.optString("t")) {
                    "state" -> runCatching {
                        val s = Protocol.parseState(o)
                        prefs.edit().putString("cache_state", line).apply()
                        _state.value = withPending(s)
                    }
                    "preset" -> runCatching { incoming.add(Protocol.parsePreset(o)) }
                    "fw" -> onFwMessage(o)
                    "ok" -> if (o.optString("cmd") == "fwbegin" && _fw.value is FwStatus.Running) fwPump()
                    "plist_end" -> {
                        espPresets = incoming.sortedBy { it.id }; incoming.clear()
                        prefs.edit().putString("cache_presets", JSONArray(espPresets.map { Protocol.presetJson(it) }).toString()).apply()
                        if (flushPlists > 0 && --flushPlists == 0) {
                            val n = _pending.value.size
                            savePending(emptyMap())
                            _messages.tryEmit("$n Offline-Änderung(en) übertragen")
                        }
                        _all.value = withPending(espPresets)
                        syncCarColors()
                    }
                    "err" -> if (o.optString("cmd").startsWith("fw") && fwBusy) fwFail(o.optString("msg"))
                             else _messages.tryEmit("Fehler: " + o.optString("msg"))
                }
            }
        }
        scope.launch {
            ble.conn.collect {
                if (it == BleClient.Conn.READY) flushPending()
                else {
                    incoming.clear(); colorsSynced = false; flushPlists = 0
                    if (fwBusy) fwFail("Verbindung getrennt")
                }
            }
        }
    }

    /** Beim Verbinden: ausstehende Befehle senden, danach Liste und Zustand neu holen */
    private fun flushPending() {
        val p = _pending.value
        if (p.isEmpty()) return
        p.values.forEach { ble.send(it) }
        ble.send("plist"); ble.send("state")
        flushPlists = 2   // die erste plist-Antwort stammt noch vom Verbindungsaufbau
    }

    /** Einstellung senden, ohne Verbindung für später vormerken */
    private fun config(key: String, cmd: String) {
        if (online) { ble.send(cmd); dropPending(key) } else putPending(key, cmd)
    }

    private fun putPending(key: String, cmd: String) = savePending(LinkedHashMap(_pending.value).apply { remove(key); put(key, cmd) })
    private fun dropPending(key: String) { if (key in _pending.value) savePending(_pending.value - key) }

    private fun savePending(m: Map<String, String>) {
        _pending.value = LinkedHashMap(m)
        prefs.edit().putString("pending", JSONArray(m.map { (k, v) -> JSONArray().put(k).put(v) }).toString()).apply()
    }

    private fun loadPending(): Map<String, String> = runCatching {
        val a = JSONArray(prefs.getString("pending", "[]"))
        LinkedHashMap<String, String>().apply { for (i in 0 until a.length()) a.getJSONArray(i).let { put(it.getString(0), it.getString(1)) } }
    }.getOrDefault(LinkedHashMap())

    private fun loadCachedPresets(): List<Preset> = runCatching {
        val a = JSONArray(prefs.getString("cache_presets", "[]"))
        (0 until a.length()).map { Protocol.parsePreset(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    /** Ausstehende Preset-Änderungen über die Liste des ESP32 legen */
    private fun withPending(list: List<Preset>): List<Preset> {
        val m = list.associateBy { it.id }.toMutableMap()
        _pending.value.forEach { (k, cmd) ->
            if (!k.startsWith("p")) return@forEach
            val id = k.removePrefix("p").toIntOrNull() ?: return@forEach
            val p = Protocol.parsePresetCommand(cmd)
            if (p != null) m[id] = p else m.remove(id)
        }
        return m.values.sortedBy { it.id }
    }

    /** Ausstehende Animations- und LED-Einstellungen über den Zustand legen */
    private fun withPending(s: LightState): LightState {
        var r = s
        _pending.value.forEach { (k, cmd) ->
            val f = cmd.split(' ').mapNotNull { it.toIntOrNull() }
            when {
                k == "start" && f.size == 2 -> r = r.copy(startAnim = f[0], startMs = f[1])
                k == "end" && f.size == 2 -> r = r.copy(endAnim = f[0], endMs = f[1])
                k.startsWith("leds") && f.size == 2 -> r = r.copy(channels = r.channels.mapIndexed { i, c -> if (i + 1 == f[0]) c.copy(leds = f[1]) else c })
            }
        }
        return r
    }

    fun hasPermissions(): Boolean {
        val perms = if (Build.VERSION.SDK_INT >= 31)
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        return perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    }

    fun connect() { if (hasPermissions()) ble.connect() }
    fun disconnect() = ble.disconnect()
    fun searchNew() { if (hasPermissions()) ble.searchNew() }

    // ------------------------------------------------------------------ Befehle (Kanal 0 = alle)
    fun setPreset(ch: Int, id: Int) {
        ble.send("preset $ch $id")
        optimistic { s -> s.copy(channels = s.channels.mapIndexed { i, c -> if (ch == 0 || s.sync || i + 1 == ch) c.copy(preset = id) else c }) }
    }

    fun setBrightness(ch: Int, v: Int) {
        val b = v.coerceIn(0, 255)
        ble.send("bri $ch $b")
        optimistic { s -> s.copy(channels = s.channels.mapIndexed { i, c -> if (ch == 0 || i + 1 == ch) c.copy(bri = b) else c }) }
    }

    /** Helligkeit in Prozentschritten ändern; Kanal 0 = jeden Kanal einzeln (eigene Helligkeit bleibt erhalten) */
    fun stepBrightness(ch: Int, deltaPct: Int) {
        val s = _state.value ?: return
        val targets = if (ch == 0) (1..s.channels.size).toList() else listOf(ch)
        targets.forEach { n ->
            val cur = s.channels[n - 1].bri
            val pct = ((cur * 100f / 255f).roundToInt() + deltaPct).coerceIn(0, 100)
            setBrightness(n, (pct * 255f / 100f).roundToInt())
        }
    }

    fun setPower(ch: Int, on: Boolean) {
        ble.send("power $ch ${if (on) 1 else 0}")
        optimistic { s -> s.copy(channels = s.channels.mapIndexed { i, c -> if (ch == 0 || s.sync || i + 1 == ch) c.copy(on = on) else c }) }
    }

    fun setSync(on: Boolean) { ble.send("sync ${if (on) 1 else 0}"); optimistic { it.copy(sync = on) } }

    /** Sync ausschalten, ohne dass sich das Licht ändert: alle Kanäle übernehmen vorher Preset und An/Aus von Kanal 1. */
    fun breakSync() {
        val s = _state.value ?: return
        if (!s.sync) return
        val c1 = s.channels[0]
        for (n in 2..s.channels.size) {
            val c = s.channels[n - 1]
            if (c.preset != c1.preset || (c1.on && !c.on)) ble.send("preset $n ${c1.preset}")   // setzt auch „an“
            if (!c1.on) ble.send("power $n 0")
        }
        optimistic { st -> st.copy(channels = st.channels.map { it.copy(preset = c1.preset, on = c1.on) }) }
        setSync(false)
    }
    fun setStart(type: Int, ms: Int) {
        config("start", "start $type $ms")
        optimistic { it.copy(startAnim = type, startMs = ms) }
    }

    fun setEnd(type: Int, ms: Int) {
        val m = ms.coerceAtMost(Transitions.END_MAX_MS)
        config("end", "end $type $m")
        optimistic { it.copy(endAnim = type, endMs = m) }
    }
    fun enableOta() = ble.send("ota")

    private val fwBusy get() = _fw.value is FwStatus.Running || _fw.value == FwStatus.Finishing

    /** Mitgelieferte Firmware per Bluetooth übertragen */
    fun startFirmwareUpdate() {
        val img = fwImage ?: return
        if (!online || !ble.fwSupported.value || fwBusy) return
        fwSent = 0; fwAcked = 0
        _fw.value = FwStatus.Running(0, img.size)
        val sha = MessageDigest.getInstance("SHA-256").digest(img).joinToString("") { "%02x".format(it) }
        ble.send("fwbegin ${img.size} $sha")      // Daten folgen nach dem "ok"
    }

    fun resetFirmwareStatus() { if (!fwBusy) _fw.value = FwStatus.Idle }

    private fun onFwMessage(o: JSONObject) {
        val img = fwImage ?: return
        when {
            o.has("err") -> fwFail(o.getString("err"))
            o.optInt("done") == 1 -> _fw.value = FwStatus.Done
            o.has("rx") && _fw.value is FwStatus.Running -> {
                fwAcked = o.getInt("rx")
                if (o.optInt("resync") == 1) fwSent = fwAcked     // Lücke: ab hier neu senden
                _fw.value = FwStatus.Running(fwAcked, img.size)
                if (fwAcked >= img.size) { _fw.value = FwStatus.Finishing; ble.send("fwend") } else fwPump()
            }
        }
    }

    /** Daten nachschieben, höchstens FW_WINDOW Bytes unbestätigt */
    private fun fwPump() {
        val img = fwImage ?: return
        val payload = minOf(FW_PAYLOAD_MAX, ble.maxWrite - 4)
        while (fwSent < img.size && fwSent - fwAcked < FW_WINDOW) {
            val n = minOf(payload, img.size - fwSent)
            val chunk = ByteArray(4 + n)
            for (i in 0 until 4) chunk[i] = (fwSent shr (8 * i)).toByte()      // Offset, little endian
            System.arraycopy(img, fwSent, chunk, 4, n)
            if (!ble.sendData(chunk)) return
            fwSent += n
        }
    }

    private fun fwFail(msg: String) {
        if (online && _fw.value is FwStatus.Running) ble.send("fwabort")
        _fw.value = FwStatus.Failed(msg)
    }

    private fun parseFwVersion(img: ByteArray): Int? {
        val mark = "AMBIENTE_FW_VERSION=".toByteArray()
        outer@ for (i in 0..img.size - mark.size) {
            for (j in mark.indices) if (img[i + j] != mark[j]) continue@outer
            var k = i + mark.size; var v = 0; var digits = 0
            while (k < img.size && img[k] in '0'.code.toByte()..'9'.code.toByte()) { v = v * 10 + (img[k] - '0'.code.toByte()); k++; digits++ }
            return if (digits > 0) v else null
        }
        return null
    }

    /** LED-Anzahl eines Kanals (1..4), 1..300 */
    fun setLedCount(ch: Int, n: Int) {
        val v = n.coerceIn(1, 300)
        config("leds$ch", "leds $ch $v")
        optimistic { s -> s.copy(channels = s.channels.mapIndexed { i, c -> if (i + 1 == ch) c.copy(leds = v) else c }) }
    }

    private fun optimistic(f: (LightState) -> LightState) { _state.value?.let { _state.value = f(it) } }

    // ------------------------------------------------------------------ eigene Presets
    fun freePresetId(): Int? {
        val used = _all.value.map { it.id }.toSet()
        return (USER_PRESET_FIRST until CAR_COLOR_FIRST).firstOrNull { it !in used }
    }

    fun savePreset(p: Preset, applyAll: Boolean) {
        val cmd = Protocol.presetCommand(p)
        if (online) {
            ble.send(cmd); dropPending("p${p.id}")
            if (applyAll) setPreset(0, p.id)
            ble.send("plist")
        } else {
            putPending("p${p.id}", cmd)
            _all.value = withPending(espPresets)
            _messages.tryEmit("Gespeichert – wird beim nächsten Verbinden übertragen")
        }
    }

    fun deletePreset(id: Int) {
        if (online) {
            ble.send("pdel $id"); dropPending("p$id")
            ble.send("plist")
        } else {
            // Nur offline angelegt? Dann reicht es, die Vormerkung zu verwerfen
            if (espPresets.any { it.id == id }) putPending("p$id", "pdel $id") else dropPending("p$id")
            _all.value = withPending(espPresets)
        }
        setFavorites(_favorites.value - id)
    }

    // ------------------------------------------------------------------ Android Auto: Favoriten und Farben
    /** Favoriten, wie Android Auto sie zeigt: gewählte, sonst die ersten 6 */
    fun effectiveFavorites(): List<Preset> {
        val list = presets.value
        val chosen = _favorites.value.mapNotNull { id -> list.find { it.id == id } }
        return if (chosen.isNotEmpty()) chosen.take(FAV_MAX) else list.take(FAV_MAX)
    }

    fun setFavorites(ids: List<Int>) {
        val l = ids.distinct().take(FAV_MAX)
        _favorites.value = l
        prefs.edit().putString("fav", l.joinToString(",")).apply()
    }

    fun setCarColor(index: Int, rgb: Int) {
        val l = _carColors.value.toMutableList().also { it[index] = rgb and 0xFFFFFF }
        _carColors.value = l
        prefs.edit().putString("colors", l.joinToString(",") { "%06X".format(it) }).apply()
        if (ble.conn.value == BleClient.Conn.READY) { ble.send(carColorCommand(index)); ble.send("plist") }
    }

    /** Name eines Kanals (1..4) */
    fun channelName(ch: Int): String = _names.value.getOrElse(ch - 1) { "Kanal $ch" }

    fun setChannelName(ch: Int, name: String) {
        val l = _names.value.toMutableList()
        if (ch !in 1..l.size) return
        l[ch - 1] = name.trim().ifEmpty { DEFAULT_NAMES[ch - 1] }.replace("|", "")
        _names.value = l
        prefs.edit().putString("names", l.joinToString("|")).apply()
    }

    fun applyCarColor(ch: Int, index: Int) {
        val id = CAR_COLOR_FIRST + index
        if (!colorsSynced) ble.send(carColorCommand(index))
        setPreset(ch, id)
    }

    private fun carColorCommand(i: Int) = Protocol.presetCommand(
        Preset(CAR_COLOR_FIRST + i, "AA Farbe ${i + 1}", Effects.SOLID, 0, false, 128, true, listOf(_carColors.value[i])))

    /** Einmal pro Verbindung: reservierte Plätze auf dem ESP32 an die Farben der App angleichen */
    private fun syncCarColors() {
        if (colorsSynced) return
        colorsSynced = true
        var sent = false
        _carColors.value.forEachIndexed { i, c ->
            val p = _all.value.find { it.id == CAR_COLOR_FIRST + i }
            if (p == null || p.type != Effects.SOLID || p.colors.firstOrNull() != c) { ble.send(carColorCommand(i)); sent = true }
        }
        if (sent) ble.send("plist")
    }

    private fun loadFavorites(): List<Int> =
        prefs.getString("fav", "")!!.split(',').mapNotNull { it.trim().toIntOrNull() }

    private fun loadNames(): List<String> {
        val l = prefs.getString("names", null)?.split('|')
        return if (l != null && l.size == DEFAULT_NAMES.size) l else DEFAULT_NAMES
    }

    private fun loadColors(): List<Int> {
        val l = prefs.getString("colors", null)?.split(',')?.mapNotNull { it.trim().toIntOrNull(16) }
        return if (l != null && l.size == CAR_COLOR_COUNT) l else DEFAULT_COLORS
    }
}
