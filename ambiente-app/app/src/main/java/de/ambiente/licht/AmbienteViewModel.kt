package de.ambiente.licht

import android.app.Application
import androidx.lifecycle.AndroidViewModel

/** Dünne Hülle für die Handy-Oberfläche; alles Wesentliche liegt in AmbienteRepo. */
class AmbienteViewModel(app: Application) : AndroidViewModel(app) {
    val repo = AmbienteRepo.get(app)
    val ble get() = repo.ble
    val state get() = repo.state
    val presets get() = repo.presets
    val messages get() = repo.messages
    val favorites get() = repo.favorites
    val carColors get() = repo.carColors
    fun applyCarColor(ch: Int, index: Int) = repo.applyCarColor(ch, index)
    val channelNames get() = repo.channelNames
    val pendingCount get() = repo.pendingCount
    fun setChannelName(ch: Int, name: String) = repo.setChannelName(ch, name)

    fun connect() = repo.connect()
    fun disconnect() = repo.disconnect()
    fun searchNew() = repo.searchNew()
    fun setPreset(ch: Int, id: Int) = repo.setPreset(ch, id)
    fun setBrightness(ch: Int, v: Int) = repo.setBrightness(ch, v)
    fun setPower(ch: Int, on: Boolean) = repo.setPower(ch, on)
    fun setReverse(ch: Int, on: Boolean) = repo.setReverse(ch, on)
    fun setStart(type: Int, ms: Int) = repo.setStart(type, ms)
    fun setEnd(type: Int, ms: Int) = repo.setEnd(type, ms)
    fun enableOta() = repo.enableOta()
    val fwStatus get() = repo.fwStatus
    val bundledFwVersion get() = repo.bundledFwVersion
    val fwSupported get() = repo.ble.fwSupported
    fun startFirmwareUpdate() = repo.startFirmwareUpdate()
    fun resetFirmwareStatus() = repo.resetFirmwareStatus()
    fun setLedCount(ch: Int, n: Int) = repo.setLedCount(ch, n)
    fun freePresetId() = repo.freePresetId()
    fun savePreset(p: Preset, applyAll: Boolean) = repo.savePreset(p, applyAll)
    fun deletePreset(id: Int) = repo.deletePreset(id)
    fun setFavorites(ids: List<Int>) = repo.setFavorites(ids)
    fun setCarColor(i: Int, c: Int) = repo.setCarColor(i, c)
}
