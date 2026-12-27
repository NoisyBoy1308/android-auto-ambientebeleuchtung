package de.ambiente.licht

import org.json.JSONObject

data class Channel(val on: Boolean, val preset: Int, val bri: Int, val leds: Int = 0)

data class LightState(
    val mode: Int,
    val ignition: Boolean,
    val sync: Boolean,
    val ota: Boolean,
    val channels: List<Channel>,
    val startAnim: Int,
    val startMs: Int,
    val endAnim: Int,
    val endMs: Int,
    val fw: Int = 0,          // Firmware-Version des ESP32 (0 = ältere Firmware ohne Angabe)
)

data class Preset(
    val id: Int,
    val name: String,
    val type: Int,
    val speed: Int,
    val reverse: Boolean,
    val softness: Int,
    val own: Boolean,
    val colors: List<Int>,   // 0xRRGGBB
)

object Effects {
    val NAMES = listOf("Farbe", "Verlauf", "Atmen", "Komet", "Regenbogen")
    const val RAINBOW = 4
    const val GRADIENT = 1
    const val SOLID = 0
}

object Transitions {
    val NAMES = listOf("Keine", "Blende", "Wischen", "Mitte", "Ränder")
    const val END_MAX_MS = 2500
    const val START_MAX_MS = 5000
}

const val USER_PRESET_FIRST = 100
const val USER_PRESET_MAX = 32
const val STANDARD_PRESET = 8

object Protocol {
    fun parseState(o: JSONObject): LightState {
        val ch = o.getJSONArray("ch")
        val list = (0 until ch.length()).map {
            val c = ch.getJSONObject(it)
            Channel(c.getInt("on") != 0, c.getInt("p"), c.getInt("bri"), c.optInt("n", 0))
        }
        val s = o.getJSONObject("start")
        val e = o.getJSONObject("end")
        return LightState(
            mode = o.getInt("mode"),
            ignition = o.getInt("ign") != 0,
            sync = o.getInt("sync") != 0,
            ota = o.getInt("ota") != 0,
            channels = list,
            startAnim = s.getInt("a"), startMs = s.getInt("ms"),
            endAnim = e.getInt("a"), endMs = e.getInt("ms"),
            fw = o.optInt("fw", 0),
        )
    }

    fun parsePreset(o: JSONObject): Preset {
        val cols = o.getJSONArray("colors")
        return Preset(
            id = o.getInt("id"),
            name = o.getString("name"),
            type = o.getInt("type"),
            speed = o.getInt("speed"),
            reverse = o.getInt("rev") != 0,
            softness = o.getInt("soft"),
            own = o.getInt("own") != 0,
            colors = (0 until cols.length()).map { cols.getString(it).toInt(16) },
        )
    }

    /** Gegenstück zu parsePreset für den lokalen Zwischenspeicher */
    fun presetJson(p: Preset): JSONObject = JSONObject()
        .put("id", p.id).put("name", p.name).put("type", p.type).put("speed", p.speed)
        .put("rev", if (p.reverse) 1 else 0).put("soft", p.softness).put("own", if (p.own) 1 else 0)
        .put("colors", org.json.JSONArray(p.colors.map { "%06X".format(it and 0xFFFFFF) }))

    /** Liest einen pset-Befehl zurück (für ausstehende Offline-Änderungen) */
    fun parsePresetCommand(cmd: String): Preset? {
        val f = cmd.split(' ', limit = 8)
        if (f.size < 8 || f[0] != "pset") return null
        return runCatching {
            Preset(f[1].toInt(), f[7], f[2].toInt(), f[3].toInt(), f[4] == "1", f[5].toInt(), true,
                f[6].split(',').map { it.toInt(16) })
        }.getOrNull()
    }

    /** "pset <id> <typ> <speed> <rev> <soft> <RRGGBB,..> <Name>" */
    fun presetCommand(p: Preset): String {
        val cols = if (p.colors.isEmpty()) "000000" else p.colors.joinToString(",") { "%06X".format(it and 0xFFFFFF) }
        val name = p.name.replace('"', '\'').replace('\\', '/').trim().take(15).ifEmpty { "Preset ${p.id}" }
        return "pset ${p.id} ${p.type} ${p.speed} ${if (p.reverse) 1 else 0} ${p.softness} $cols $name"
    }
}
