package de.ambiente.licht.car

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.*
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.ambiente.licht.AmbienteRepo
import de.ambiente.licht.BleClient
import de.ambiente.licht.Effects
import de.ambiente.licht.Preset
import de.ambiente.licht.R
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class AmbienteCarService : CarAppService() {
    // Nur für den eigenen Gebrauch (Installation per USB, nicht über den Play Store)
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen {
            AmbienteRepo.get(carContext).connect()
            return HomeScreen(carContext)
        }
    }
}

/** Basis: zeichnet neu, sobald sich Verbindung, Zustand, Presets oder Auto-Einstellungen ändern. */
/** Akzentfarbe der Handy-App (Bernstein) und Grau für „aus“ */
val AMBER: CarColor = CarColor.createCustom(0xFFFFB86B.toInt(), 0xFFFFB86B.toInt())
val AMBER_DARK: CarColor = CarColor.createCustom(0xFF3A2E1E.toInt(), 0xFF3A2E1E.toInt())
val ON_AMBER: CarColor = CarColor.createCustom(0xFF1A1206.toInt(), 0xFF1A1206.toInt())
val GREY: CarColor = CarColor.createCustom(0xFF606060.toInt(), 0xFF606060.toInt())
/** Anzeige-Reihenfolge der Kanäle: Dashboard 3, Türen 2, Mittelkonsole 4, Fußraum 1 */
val DISPLAY_ORDER = listOf(3, 2, 4, 1)

abstract class LiveScreen(ctx: CarContext) : Screen(ctx) {
    protected val repo = AmbienteRepo.get(ctx)
    protected val api get() = carContext.carAppApiLevel

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(listOf(repo.ble.conn, repo.ble.pairRejected, repo.state, repo.presets, repo.favorites, repo.carColors)) { it.toList() }
                    .distinctUntilChanged().drop(1).collect { invalidate() }
            }
        }
    }

    protected fun gridLimit(): Int = runCatching {
        carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_GRID)
    }.getOrDefault(6)

    protected fun icon(res: Int, color: CarColor? = null): CarIcon {
        val b = CarIcon.Builder(IconCompat.createWithResource(carContext, res))
        if (color != null) b.setTint(color)
        return b.build()
    }

    protected fun action(res: Int, onClick: () -> Unit): Action =
        Action.Builder().setIcon(icon(res)).setOnClickListener(onClick).build()

    /** Kein Zustand → Hinweis statt Bedienung */
    protected fun notReady(): Template? {
        val s = repo.state.value
        val conn = repo.ble.conn.value
        if (conn == BleClient.Conn.READY && s != null) return null
        val text = when {
            !repo.hasPermissions() -> "Bitte die Ambiente-App einmal auf dem Handy öffnen und Bluetooth erlauben."
            conn == BleClient.Conn.IDLE && repo.ble.pairRejected.value ->
                "Kopplung abgelehnt. Zündung aus und wieder an, dann in der Ambiente-App auf dem Handy koppeln."
            conn == BleClient.Conn.IDLE -> "Nicht verbunden."
            conn == BleClient.Conn.PAIRING -> "Koppeln – bitte auf dem Handy bestätigen."
            else -> "Verbinde mit Ambiente …"
        }
        val b = MessageTemplate.Builder(text).setTitle("Ambiente").setHeaderAction(Action.APP_ICON)
        if (conn == BleClient.Conn.IDLE && repo.hasPermissions())
            b.addAction(Action.Builder().setTitle("Verbinden").setOnClickListener { repo.connect() }.build())
        else if (conn != BleClient.Conn.IDLE) b.setLoading(true)
        return b.build()
    }

    protected fun pct(bri: Int) = (bri * 100f / 255f).roundToInt()

    protected fun presetName(id: Int): String =
        repo.presets.value.find { it.id == id }?.name
            ?: if (AmbienteRepo.isCarColor(id)) "Farbe ${id - AmbienteRepo.CAR_COLOR_FIRST + 1}" else "?"

    /** Effekt und LED-Farben eines Presets, auch für die 6 Auto-Farben */
    protected fun presetInfo(id: Int): Pair<Int, List<Int>>? {
        if (AmbienteRepo.isCarColor(id)) return Effects.SOLID to listOf(repo.carColors.value[id - AmbienteRepo.CAR_COLOR_FIRST])
        return repo.presets.value.find { it.id == id }?.let { it.type to it.colors }
    }

    /** Farbmuster des aktuellen Presets (Auto-Farbe oder Preset) */
    protected fun swatchIcon(id: Int): CarIcon {
        val (type, cols) = presetInfo(id) ?: (Effects.SOLID to listOf(0x808080))
        return CarIcon.Builder(IconCompat.createWithBitmap(circle(type, cols, true))).build()
    }

    protected fun mainColor(p: Preset?): CarColor {
        val c = p?.colors?.firstOrNull() ?: 0xFFFFFF
        val argb = 0xFF000000.toInt() or c
        return CarColor.createCustom(argb, argb)
    }
}

// ---------------------------------------------------------------------- Startseite

class HomeScreen(ctx: CarContext) : LiveScreen(ctx) {
    override fun onGetTemplate(): Template {
        notReady()?.let { return it }
        val s = repo.state.value!!
        val list = ItemList.Builder()
        // Je Zone ein Mini-Auto von oben, in dem nur diese Zone in ihrer aktuellen Farbe leuchtet
        DISPLAY_ORDER.forEach { n ->
            val c = s.channels[n - 1]
            val e = if (s.sync) s.channels[0] else c
            list.addItem(Row.Builder()
                .setTitle(repo.channelName(n))
                .addText(if (e.on) "${presetName(e.preset)} · ${pct(c.bri)} %" else "Aus")
                .setImage(carIcon(s, n), Row.IMAGE_TYPE_LARGE)
                .setBrowsable(true)
                // Einzelne Zone gewählt: Sync aus, damit sie sich einzeln einstellen lässt
                .setOnClickListener { repo.breakSync(); screenManager.push(ChannelScreen(carContext, n)) }
                .build())
        }
        list.addItem(Row.Builder()
            .setTitle("Alle")
            .addText(if (s.channels.any { it.on }) "an" else "aus")
            .setImage(carIcon(s, null), Row.IMAGE_TYPE_LARGE)
            .setBrowsable(true)
            .setOnClickListener { screenManager.push(ChannelScreen(carContext, 0)) }
            .build())

        val b = ListTemplate.Builder().setSingleList(list.build())
        // Sync nur in der Handy-App; das Antippen einer Zone schaltet ihn aus
        val title = if (s.sync) "Ambiente · Sync an" else "Ambiente"
        if (api >= 7) b.setHeader(Header.Builder().setTitle(title).setStartHeaderAction(Action.APP_ICON).build())
        else { b.setTitle(title); b.setHeaderAction(Action.APP_ICON) }
        return b.build()
    }

    /** Farbkreis der Zone (bei Sync die Farbe von Kanal 1); „Alle“ zeigt die Farben aller Zonen, aus = grauer Ring */
    private fun carIcon(s: de.ambiente.licht.LightState, only: Int?): CarIcon {
        val chans = if (only == null) DISPLAY_ORDER.map { s.channels[it - 1] } else listOf(s.channels[only - 1])
        val lit = chans.map { if (s.sync) s.channels[0] else it }.filter { it.on }
        val infos = lit.map { presetInfo(it.preset) ?: (Effects.SOLID to listOf(0x808080)) }
        val bmp = when {
            infos.isEmpty() -> circle(Effects.SOLID, emptyList(), on = false)
            infos.size == 1 -> circle(infos[0].first, infos[0].second, on = true)
            else -> circle(Effects.SOLID, infos.map { it.second.firstOrNull() ?: 0x808080 }.distinct(), on = true)
        }
        return CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build()
    }
}

// ---------------------------------------------------------------------- Kanal (0 = alle)

class ChannelScreen(ctx: CarContext, private val ch: Int) : LiveScreen(ctx) {
    override fun onGetTemplate(): Template {
        notReady()?.let { return it }
        val s = repo.state.value!!
        val chans = if (ch == 0) s.channels else listOf(s.channels[ch - 1])
        val on = chans.any { it.on }
        val current = chans.first().preset
        val bri = if (ch == 0) chans.map { pct(it.bri) }.average().roundToInt() else pct(chans.first().bri)
        val title = if (ch == 0) "Alle" else repo.channelName(ch)
        val briText = if (on) "\u2600 $bri %" else "aus"

        val items = ItemList.Builder()
        val extraTiles = api < 7
        val limit = gridLimit() - if (extraTiles) 2 else 0
        repo.effectiveFavorites().take(limit.coerceAtLeast(1)).forEach { p ->
            items.addItem(GridItem.Builder()
                .setTitle(p.name)
                .apply { if (p.id == current && on) setText("aktiv") }
                .setImage(CarIcon.Builder(IconCompat.createWithBitmap(circle(p.type, p.colors, true))).build(), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener { repo.setPreset(ch, p.id); if (!on) repo.setPower(ch, true) }
                .build())
        }

        val minus = action(R.drawable.ic_car_minus) { repo.stepBrightness(ch, -5) }
        val plus = action(R.drawable.ic_car_plus) { repo.stepBrightness(ch, +5) }
        val colorsAction = Action.Builder().setIcon(icon(R.drawable.ic_car_palette, AMBER)).setBackgroundColor(AMBER_DARK)
            .setOnClickListener { screenManager.push(ColorScreen(carContext, ch)) }.build()
        val powerAction = Action.Builder().setIcon(icon(R.drawable.ic_car_power, if (on) ON_AMBER else null))
            .setBackgroundColor(if (on) AMBER else GREY)
            .setOnClickListener { repo.setPower(ch, !on) }.build()

        if (extraTiles) {
            items.addItem(GridItem.Builder().setTitle("Farben").setImage(icon(R.drawable.ic_car_palette))
                .setOnClickListener { screenManager.push(ColorScreen(carContext, ch)) }.build())
            items.addItem(GridItem.Builder().setTitle(if (on) "Aus" else "An").setImage(icon(R.drawable.ic_car_power))
                .setOnClickListener { repo.setPower(ch, !on) }.build())
        }

        val b = GridTemplate.Builder().setSingleList(items.build())
        if (api >= 8) b.setItemSize(GridTemplate.ITEM_SIZE_LARGE)
        if (api >= 7) {
            b.setHeader(Header.Builder().setTitle("$title · $briText").setStartHeaderAction(Action.BACK)
                .addEndHeaderAction(minus).addEndHeaderAction(plus).build())
            b.addAction(colorsAction)
            b.addAction(powerAction)
        } else {
            b.setTitle("$title · $briText")
            b.setHeaderAction(Action.BACK)
            @Suppress("DEPRECATION")
            b.setActionStrip(ActionStrip.Builder().addAction(minus).addAction(plus).build())
        }
        return b.build()
    }
}

// ---------------------------------------------------------------------- Farben

class ColorScreen(ctx: CarContext, private val ch: Int) : LiveScreen(ctx) {
    override fun onGetTemplate(): Template {
        notReady()?.let { return it }
        val items = ItemList.Builder()
        repo.carColors.value.forEachIndexed { i, c ->
            items.addItem(GridItem.Builder()
                .setTitle("Farbe ${i + 1}")
                .setImage(CarIcon.Builder(IconCompat.createWithBitmap(circle(Effects.SOLID, listOf(c), true))).build(), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    repo.applyCarColor(ch, i)
                    if (repo.state.value?.let { s -> (if (ch == 0) s.channels else listOf(s.channels[ch - 1])).none { it.on } } == true)
                        repo.setPower(ch, true)
                    // auf der Farben-Seite bleiben, zurück nur über die Zurück-Taste
                }
                .build())
        }
        val title = if (ch == 0) "Farbe – alle" else "Farbe – ${repo.channelName(ch)}"
        val b = GridTemplate.Builder().setSingleList(items.build())
        if (api >= 8) b.setItemSize(GridTemplate.ITEM_SIZE_LARGE)
        if (api >= 7) b.setHeader(Header.Builder().setTitle(title).setStartHeaderAction(Action.BACK).build())
        else { b.setTitle(title); b.setHeaderAction(Action.BACK) }
        return b.build()
    }
}

// ---------------------------------------------------------------------- Vorschaubild

/** Farbkreis: einfarbig oder Verlauf; aus = nur grauer Ring */
fun circle(type: Int, colors: List<Int>, on: Boolean): Bitmap {
    val size = 128
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val r = size / 2f - 6f
    if (!on) {
        cv.drawCircle(size / 2f, size / 2f, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 8f; color = 0xFF606060.toInt() })
        return bmp
    }
    val cols = when {
        type == Effects.RAINBOW -> intArrayOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFFF00FF.toInt())
        colors.size >= 2 -> colors.map { 0xFF000000.toInt() or it }.toIntArray()
        else -> (colors.firstOrNull() ?: 0x808080).let { intArrayOf(0xFF000000.toInt() or it, 0xFF000000.toInt() or it) }
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(size / 2f - r, 0f, size / 2f + r, 0f, cols, null, Shader.TileMode.CLAMP)
    }
    cv.drawCircle(size / 2f, size / 2f, r, paint)
    return bmp
}

fun swatch(type: Int, colors: List<Int>): Bitmap {
    val size = 128
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val cols = when {
        type == Effects.RAINBOW -> intArrayOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFFF00FF.toInt())
        colors.size >= 2 -> colors.map { 0xFF000000.toInt() or it }.toIntArray()
        else -> (colors.firstOrNull() ?: 0).let { intArrayOf(0xFF000000.toInt() or it, 0xFF000000.toInt() or it) }
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, size.toFloat(), 0f, cols, null, Shader.TileMode.CLAMP)
    }
    cv.drawRoundRect(RectF(4f, 4f, size - 4f, size - 4f), 28f, 28f, paint)
    return bmp
}
