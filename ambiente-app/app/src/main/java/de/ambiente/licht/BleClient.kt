package de.ambiente.licht

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Verbindung zum ESP32 über BLE.
 * RX (schreiben): Befehlszeilen. TX (Benachrichtigung): JSON-Zeilen, an '\n' zusammengesetzt.
 * Merkt sich das Gerät und verbindet sich nach einem Abbruch selbst neu.
 */
@SuppressLint("MissingPermission")
class BleClient(private val ctx: Context) {

    enum class Conn { IDLE, SCANNING, CONNECTING, PAIRING, READY }

    companion object {
        private const val TAG = "AmbienteBle"
        val SVC: UUID = UUID.fromString("8a1c0001-5b6e-4f43-9d2a-6d1f0a7e0001")
        val RX: UUID = UUID.fromString("8a1c0002-5b6e-4f43-9d2a-6d1f0a7e0001")
        val TX: UUID = UUID.fromString("8a1c0003-5b6e-4f43-9d2a-6d1f0a7e0001")
        val FW: UUID = UUID.fromString("8a1c0004-5b6e-4f43-9d2a-6d1f0a7e0001")   // Firmware-Daten
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val PREFS = "ble"
        private const val KEY_ADDR = "addr"
    }

    private val _conn = MutableStateFlow(Conn.IDLE)
    val conn = _conn.asStateFlow()
    private val _lines = MutableSharedFlow<String>(extraBufferCapacity = 128)
    val lines = _lines.asSharedFlow()

    private val main = Handler(Looper.getMainLooper())
    private val manager = ctx.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? get() = manager?.adapter
    private val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var tx: BluetoothGattCharacteristic? = null
    private var fw: BluetoothGattCharacteristic? = null
    private var mtu = 23
    private val _fwSupported = MutableStateFlow(false)
    /** ESP32-Firmware kann Updates per Bluetooth empfangen */
    val fwSupported = _fwSupported.asStateFlow()
    /** Nutzdaten pro Schreibvorgang (MTU − 3) */
    val maxWrite: Int get() = mtu - 3
    private var wanted = false          // Nutzer möchte verbunden sein
    private var pairFails = 0
    private val _pairRejected = MutableStateFlow(false)
    /** ESP32 hat die Kopplung mehrmals abgelehnt (Kopplungsfenster zu): nicht mehr selbst neu versuchen */
    val pairRejected = _pairRejected.asStateFlow()
    private var scanning = false
    private val rxBuf = StringBuilder()

    // Schreibvorgänge nacheinander (BLE erlaubt nur einen gleichzeitig)
    private class Out(val data: Boolean, val bytes: ByteArray)
    private val queue = ArrayDeque<Out>()
    private var writing = false

    val savedAddress: String? get() = prefs.getString(KEY_ADDR, null)
    val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val state = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)
            val prev = i.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, -1)
            Log.d(TAG, "Bond-Status $prev -> $state")
            if (state == BluetoothDevice.BOND_NONE && prev == BluetoothDevice.BOND_BONDING && wanted) {
                pairFails++
                if (pairFails >= 3) { Log.w(TAG, "Kopplung abgelehnt, keine weiteren Versuche"); _pairRejected.value = true }
            }
            if (state == BluetoothDevice.BOND_BONDED && _conn.value == Conn.PAIRING) {
                main.postDelayed({ enableNotifications() }, 300)
            }
        }
    }

    init {
        val f = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(bondReceiver, f, Context.RECEIVER_EXPORTED)
        else ctx.registerReceiver(bondReceiver, f)
    }

    /** Verbinden (vom Nutzer ausgelöst): gespeichertes Gerät direkt, sonst suchen. Setzt eine abgelehnte Kopplung zurück. */
    fun connect() {
        pairFails = 0
        _pairRejected.value = false
        connectAuto()
    }

    private fun connectAuto() {
        wanted = true
        if (_conn.value != Conn.IDLE || _pairRejected.value) return
        val addr = savedAddress
        if (addr != null) connectTo(adapter?.getRemoteDevice(addr) ?: return) else startScan()
    }

    /** Neu suchen (z. B. anderes Gerät), gespeichertes vergessen. */
    fun searchNew() {
        disconnect()
        pairFails = 0
        _pairRejected.value = false
        prefs.edit().remove(KEY_ADDR).apply()
        wanted = true
        startScan()
    }

    fun disconnect() {
        wanted = false
        stopScan()
        main.removeCallbacksAndMessages(null)
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        reset()
    }

    fun send(line: String) {
        if (_conn.value != Conn.READY) return
        queue.addLast(Out(false, (line + "\n").toByteArray()))
        pump()
    }

    /** Firmware-Daten an die FW-Characteristic (ohne Antwort, Flusskontrolle macht der Aufrufer) */
    fun sendData(bytes: ByteArray): Boolean {
        if (_conn.value != Conn.READY || fw == null) return false
        queue.addLast(Out(true, bytes))
        pump()
        return true
    }

    // ------------------------------------------------------------------ Suche
    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            Log.d(TAG, "gefunden ${r.device.address} ${r.scanRecord?.deviceName}")
            stopScan()
            prefs.edit().putString(KEY_ADDR, r.device.address).apply()
            connectTo(r.device)
        }
        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "Suche fehlgeschlagen $errorCode")
            stopScan(); _conn.value = Conn.IDLE; retryLater()
        }
    }

    private fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        _conn.value = Conn.SCANNING
        scanning = true
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SVC)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filter), settings, scanCb)
        main.postDelayed({ if (scanning) { stopScan(); _conn.value = Conn.IDLE; retryLater() } }, 15000)
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCb) }
    }

    // ------------------------------------------------------------------ Verbindung
    private fun connectTo(dev: BluetoothDevice) {
        _conn.value = Conn.CONNECTING
        gatt?.close()
        gatt = dev.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE)
    }

    private fun reset() {
        rx = null; tx = null; fw = null; mtu = 23
        _fwSupported.value = false
        queue.clear(); writing = false
        rxBuf.clear()
        _conn.value = Conn.IDLE
    }

    private fun retryLater() {
        if (!wanted || _pairRejected.value) return
        main.postDelayed({ if (wanted && _conn.value == Conn.IDLE) connectAuto() }, 3000)
    }

    private fun enableNotifications() {
        val g = gatt ?: return
        val t = tx ?: return
        g.setCharacteristicNotification(t, true)
        val d = t.getDescriptor(CCCD) ?: return
        val v = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, v)
        else { @Suppress("DEPRECATION") run { d.value = v; g.writeDescriptor(d) } }
    }

    private fun pump() {
        if (writing) return
        val g = gatt ?: return
        val next = queue.firstOrNull() ?: return
        val ch = (if (next.data) fw else rx) ?: run { queue.removeFirst(); return pump() }
        val type = if (next.data) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        writing = true
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, next.bytes, type) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run { ch.writeType = type; ch.value = next.bytes; g.writeCharacteristic(ch) }
        }
        if (ok) queue.removeFirst()
        else { writing = false; main.postDelayed({ pump() }, if (next.data) 10L else 50L) }   // Stack voll: kurz warten
    }

    private fun onData(bytes: ByteArray) {
        rxBuf.append(String(bytes, Charsets.UTF_8))
        while (true) {
            val i = rxBuf.indexOf("\n")
            if (i < 0) break
            val line = rxBuf.substring(0, i).trim()
            rxBuf.delete(0, i + 1)
            if (line.isNotEmpty()) _lines.tryEmit(line)
        }
        if (rxBuf.length > 4096) rxBuf.clear()
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                Log.d(TAG, "Verbindung status=$status state=$newState")
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    g.requestMtu(247)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    g.close()
                    if (gatt == g) gatt = null
                    reset()
                    retryLater()
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            main.post {
                if (status == BluetoothGatt.GATT_SUCCESS) this@BleClient.mtu = mtu
                // Android speichert die Dienstliste gekoppelter Geräte zwischen. Nach einem Firmware-Update
                // mit neuen Characteristics wäre sie veraltet, deshalb vor dem Suchen verwerfen.
                val refreshed = runCatching { g.javaClass.getMethod("refresh").invoke(g) as Boolean }.getOrDefault(false)
                Log.d(TAG, "GATT-Cache verworfen: $refreshed")
                main.postDelayed({ g.discoverServices() }, if (refreshed) 300L else 0L)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                val svc = g.getService(SVC)
                rx = svc?.getCharacteristic(RX)
                tx = svc?.getCharacteristic(TX)
                fw = svc?.getCharacteristic(FW)          // fehlt bei älterer Firmware
                _fwSupported.value = fw != null
                if (rx == null || tx == null) { Log.w(TAG, "Dienst fehlt"); g.disconnect(); return@post }
                enableNotifications()
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            main.post {
                Log.d(TAG, "CCCD status=$status")
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    _conn.value = Conn.READY
                    pairFails = 0
                    _pairRejected.value = false
                    send("plist")
                    send("state")
                } else {
                    // Verschlüsselung nötig: Android koppelt (PIN-Abfrage), danach erneut versuchen
                    _conn.value = Conn.PAIRING
                    if (g.device.bondState == BluetoothDevice.BOND_NONE) g.device.createBond()
                    else if (g.device.bondState == BluetoothDevice.BOND_BONDED) main.postDelayed({ enableNotifications() }, 500)
                }
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            main.post { writing = false; pump() }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val copy = value.copyOf()
            main.post { onData(copy) }
        }

        @Deprecated("Android < 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION") val copy = c.value?.copyOf() ?: return
            main.post { onData(copy) }
        }
    }
}
