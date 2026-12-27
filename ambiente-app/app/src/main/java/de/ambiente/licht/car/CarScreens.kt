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
                combine(repo.ble.conn, repo.state, repo.presets, repo.favorites, repo.carColors) { a, b, c, d, e -> listOf(a, b, c, d, e) }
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
        return CarIcon.Builder(IconCompat.createWithBitmap(swatch(type, cols))).build()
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
        // Ab Car-API 4: Auto von oben als großes Bild wie auf der Live-Seite der Handy-App
        return if (api >= 4) carPane() else zoneGrid()
    }

    private fun carPane(): Template {
        val s = repo.state.value!!
        val img = CarBitmap.render(s, ::presetInfo, scale = 3f)
        val pane = Pane.Builder().setImage(CarIcon.Builder(IconCompat.createWithBitmap(img)).build())
        DISPLAY_ORDER.forEach { n ->
            val c = s.channels[n - 1]
            val e = if (s.sync) s.channels[0] else c
            pane.addRow(Row.Builder()
                .setTitle(repo.channelName(n))
                .addText(if (e.on) "${presetName(e.preset)} · ${pct(c.bri)} %" else "Aus")
                .setImage(if (e.on) swatchIcon(e.preset) else icon(R.drawable.ic_car_bulb, GREY), Row.IMAGE_TYPE_SMALL)
                .build())
        }
        pane.addAction(Action.Builder().setTitle("Zonen").setIcon(icon(R.drawable.ic_car_bulb, ON_AMBER))
            .setBackgroundColor(AMBER)
            .setOnClickListener { screenManager.push(ZoneListScreen(carContext)) }.build())
        pane.addAction(Action.Builder().setTitle(if (s.sync) "Sync an" else "Sync aus")
            .setIcon(icon(R.drawable.ic_car_sync, if (s.sync) AMBER else GREY))
            .setOnClickListener { repo.setSync(!s.sync) }.build())
        val b = PaneTemplate.Builder(pane.build())
        val all = action(R.drawable.ic_car_all) { screenManager.push(ChannelScreen(carContext, 0)) }
        if (api >= 7) b.setHeader(Header.Builder().setTitle("Ambiente").setStartHeaderAction(Action.APP_ICON).addEndHeaderAction(all).build())
        else { b.setTitle("Ambiente"); b.setHeaderAction(Action.APP_ICON) }
        return b.build()
    }

    /** Bisherige Kachel-Startseite für ältere Autoradios (Car-API < 4) */
    private fun zoneGrid(): Template {
        val s = repo.state.value!!
        val items = ItemList.Builder()
        s.channels.forEachIndexed { i, c ->
            items.addItem(GridItem.Builder()
                .setTitle(repo.channelName(i + 1))
                .setText(if (c.on) "${presetName(c.preset)} · ${pct(c.bri)} %" else "aus")
                .setImage(if (c.on) swatchIcon(c.preset) else icon(R.drawable.ic_car_bulb, GREY))
                .setOnClickListener { screenManager.push(ChannelScreen(carContext, if (s.sync) 0 else i + 1)) }
                .build())
        }
        items.addItem(GridItem.Builder().setTitle("Alle").setText(if (s.channels.any { it.on }) "an" else "aus")
            .setImage(icon(R.drawable.ic_car_all)).setOnClickListener { screenManager.push(ChannelScreen(carContext, 0)) }.build())
        items.addItem(GridItem.Builder().setTitle("Sync").setText(if (s.sync) "an" else "aus")
            .setImage(icon(R.drawable.ic_car_sync, if (s.sync) AMBER else GREY)).setOnClickListener { repo.setSync(!s.sync) }.build())
        val b = GridTemplate.Builder().setSingleList(items.build())
        b.setTitle("Ambiente"); b.setHeaderAction(Action.APP_ICON)
        return b.build()
    }
}

/** Auswahl der Zone, die gesteuert werden soll (Reihenfolge wie im Auto: Dashboard, Türen, Mittelkonsole, Fußraum) */
class ZoneListScreen(ctx: CarContext) : LiveScreen(ctx) {
    override fun onGetTemplate(): Template {
        notReady()?.let { return it }
        val s = repo.state.value!!
        val list = ItemList.Builder()
        DISPLAY_ORDER.forEach { n ->
            val c = s.channels[n - 1]
            val e = if (s.sync) s.channels[0] else c
            list.addItem(Row.Builder()
                .setTitle(repo.channelName(n))
                .addText(if (e.on) "${presetName(e.preset)} · ${pct(c.bri)} %" else "Aus")
                .setImage(if (e.on) swatchIcon(e.preset) else icon(R.drawable.ic_car_bulb, GREY))
                .setBrowsable(true)
                .setOnClickListener { screenManager.push(ChannelScreen(carContext, if (s.sync) 0 else n)) }
                .build())
        }
        list.addItem(Row.Builder().setTitle("Alle").addText(if (s.channels.any { it.on }) "an" else "aus")
            .setImage(icon(R.drawable.ic_car_all, AMBER)).setBrowsable(true)
            .setOnClickListener { screenManager.push(ChannelScreen(carContext, 0)) }.build())
        val b = ListTemplate.Builder().setSingleList(list.build())
        val title = if (s.sync) "Zonen · Sync an" else "Zonen"
        if (api >= 7) b.setHeader(Header.Builder().setTitle(title).setStartHeaderAction(Action.BACK).build())
        else { b.setTitle(title); b.setHeaderAction(Action.BACK) }
        return b.build()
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
                .setImage(CarIcon.Builder(IconCompat.createWithBitmap(swatch(p.type, p.colors))).build(), GridItem.IMAGE_TYPE_LARGE)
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
                .setImage(CarIcon.Builder(IconCompat.createWithBitmap(swatch(Effects.SOLID, listOf(c)))).build(), GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener {
                    repo.applyCarColor(ch, i)
                    if (repo.state.value?.let { s -> (if (ch == 0) s.channels else listOf(s.channels[ch - 1])).none { it.on } } == true)
                        repo.setPower(ch, true)
                    screenManager.pop()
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
