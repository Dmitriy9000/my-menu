package app.mymenu.data.scale

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ScaleState {
    data object Idle : ScaleState
    data object Searching : ScaleState
    data class Connecting(val attempt: Int) : ScaleState
    data object SendingProfile : ScaleState
    data object Measuring : ScaleState
    data class Done(val result: ScaleResult, val address: String?, val name: String?) : ScaleState
    data class Failed(val error: ScaleError, val detail: String? = null) : ScaleState
}

/** Failure reasons; the UI maps them to localized messages. [ScaleState.Failed.detail] carries status codes. */
enum class ScaleError { BLUETOOTH_OFF, NOT_FOUND, SCAN_FAILED, CONNECT_FAILED, NO_RESPONSE, TIMEOUT, DISCONNECTED, NOT_H20, READ_ERROR }

data class UserParams(val male: Boolean, val age: Int, val heightCm: Double, val knownAddress: String?)

/**
 * Talks to an InBody H20-family scale. Session flow:
 * scan -> connect -> discover UART -> enable notifications -> after 1 s send personal info
 * without height -> after 2 s send it with height -> scale acks ("HC") -> measures -> sends
 * one long "HC" result frame.
 *
 * All BLE callbacks are funnelled onto the main thread.
 */
@Singleton
@SuppressLint("MissingPermission")
class H20ScaleClient @Inject constructor(@ApplicationContext context: Context) {
    private val app = context.applicationContext
    private val adapter get() = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<ScaleState>(ScaleState.Idle)
    val state: StateFlow<ScaleState> = _state.asStateFlow()

    private var params: UserParams? = null
    private var device: BluetoothDevice? = null
    private var deviceName: String? = null
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var assembler = FrameAssembler()
    private var attempts = 0
    private var scanning = false
    private var profileSent = false
    private var active = false

    val isBluetoothOn: Boolean get() = adapter?.isEnabled == true

    fun start(params: UserParams) {
        reset()
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
            ?: return fail(ScaleError.BLUETOOTH_OFF)
        this.params = params
        active = true
        _state.value = ScaleState.Searching
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCallback)
        scanning = true
        handler.postDelayed(scanTimeout, SCAN_TIMEOUT_MS)
    }

    fun cancel() {
        reset()
        _state.value = ScaleState.Idle
    }

    /** Debug helper: run the result path with a synthetic frame. */
    fun simulate() {
        reset()
        val r = H20Protocol.parseResult(H20Protocol.sampleResultFrame())
        _state.value = ScaleState.Done(r, null, "Simulated")
    }

    private fun reset() {
        handler.removeCallbacksAndMessages(null)
        stopScan()
        closeGatt()
        active = false
        attempts = 0
        profileSent = false
        device = null
        writeChar = null
        assembler = FrameAssembler()
    }

    private fun fail(error: ScaleError, detail: String? = null) {
        Log.w(TAG, "fail: $error $detail")
        reset()
        _state.value = ScaleState.Failed(error, detail)
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    private fun closeGatt() {
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null
    }

    private val scanTimeout = Runnable {
        fail(ScaleError.NOT_FOUND)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handler.post { onFound(result) }
        }

        override fun onScanFailed(errorCode: Int) {
            handler.post { fail(ScaleError.SCAN_FAILED, "code $errorCode") }
        }
    }

    private fun onFound(result: ScanResult) {
        if (!scanning || device != null) return
        val name = result.scanRecord?.deviceName ?: result.device.name
        val known = params?.knownAddress
        val match = if (known != null) result.device.address == known else H20Protocol.isH20Name(name)
        if (!match) return
        Log.i(TAG, "found $name ${result.device.address} rssi=${result.rssi}")
        stopScan()
        handler.removeCallbacks(scanTimeout)
        device = result.device
        deviceName = name
        connect()
    }

    private fun connect() {
        val d = device ?: return
        attempts++
        _state.value = ScaleState.Connecting(attempts)
        closeGatt()
        gatt = d.connectGatt(app, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        handler.removeCallbacks(connectTimeout)
        handler.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS)
    }

    private val connectTimeout = Runnable {
        closeGatt()
        retryOrFail(null)
    }

    private fun retryOrFail(detail: String?) {
        if (attempts < MAX_ATTEMPTS) {
            handler.postDelayed({ if (active) connect() }, 1000)
        } else {
            fail(ScaleError.CONNECT_FAILED, detail)
        }
    }

    private val ackTimeout = Runnable {
        fail(ScaleError.NO_RESPONSE)
    }

    private val measureTimeout = Runnable {
        fail(ScaleError.TIMEOUT)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post { onConnectionChanged(g, status, newState) }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post { onServices(g, status) }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            handler.post { if (g == gatt) sendProfile() }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val copy = value.copyOf()
            handler.post { if (g == gatt) onBytes(copy) }
        }
    }

    private fun onConnectionChanged(g: BluetoothGatt, status: Int, newState: Int) {
        if (g != gatt || !active) return
        Log.i(TAG, "connection status=$status state=$newState")
        if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
            handler.removeCallbacks(connectTimeout)
            g.discoverServices()
        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
            handler.removeCallbacks(connectTimeout)
            closeGatt()
            if (_state.value == ScaleState.Measuring) {
                fail(ScaleError.DISCONNECTED)
            } else {
                retryOrFail("status $status")
            }
        }
    }

    private fun onServices(g: BluetoothGatt, status: Int) {
        if (g != gatt) return
        if (status != BluetoothGatt.GATT_SUCCESS) {
            closeGatt(); retryOrFail("service discovery, status $status"); return
        }
        val service = g.getService(H20Protocol.NUS_SERVICE) ?: g.getService(H20Protocol.ALT_SERVICE)
            ?: return fail(ScaleError.NOT_H20)
        val isNus = service.uuid == H20Protocol.NUS_SERVICE
        writeChar = service.getCharacteristic(if (isNus) H20Protocol.NUS_RX_WRITE else H20Protocol.ALT_CHAR)
        val notify = service.getCharacteristic(if (isNus) H20Protocol.NUS_TX_NOTIFY else H20Protocol.ALT_CHAR)
        if (writeChar == null || notify == null) return fail(ScaleError.NOT_H20, "UART characteristics missing")

        g.setCharacteristicNotification(notify, true)
        val cccd = notify.getDescriptor(H20Protocol.CCCD) ?: return sendProfile()
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        g.writeDescriptor(cccd, value)
    }

    private fun sendProfile() {
        if (profileSent) return
        profileSent = true
        val p = params ?: return
        _state.value = ScaleState.SendingProfile
        handler.postDelayed({ write(H20Protocol.personalInfoFrame(p.male, p.age, null)) }, 1000)
        handler.postDelayed({
            write(H20Protocol.personalInfoFrame(p.male, p.age, p.heightCm))
            handler.postDelayed(ackTimeout, ACK_TIMEOUT_MS)
        }, 2000)
    }

    private fun write(bytes: ByteArray) {
        val g = gatt ?: return
        val c = writeChar ?: return
        Log.d(TAG, "TX ${bytes.toHex()}")
        bytes.toList().chunked(20).forEach { chunk ->
            val data = chunk.toByteArray()
            g.writeCharacteristic(c, data, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
        }
    }

    private fun onBytes(bytes: ByteArray) {
        if (!active) return
        Log.d(TAG, "RX ${bytes.toHex()}")
        handler.removeCallbacks(ackTimeout)
        for (frame in assembler.feed(bytes)) {
            val msg = try {
                H20Protocol.classify(frame)
            } catch (e: Exception) {
                Log.e(TAG, "parse error for ${frame.toHex()}", e)
                return fail(ScaleError.READ_ERROR)
            }
            when (msg) {
                is H20Protocol.Message.Ack -> {
                    _state.value = ScaleState.Measuring
                    handler.removeCallbacks(measureTimeout)
                    handler.postDelayed(measureTimeout, MEASURE_TIMEOUT_MS)
                }
                is H20Protocol.Message.Result -> {
                    val address = device?.address
                    val name = deviceName
                    reset()
                    _state.value = ScaleState.Done(msg.result, address, name)
                    return
                }
                is H20Protocol.Message.Other -> Log.i(TAG, "ignoring command ${msg.command}")
            }
        }
    }

    companion object {
        private const val TAG = "H20Scale"
        private const val SCAN_TIMEOUT_MS = 60_000L
        private const val CONNECT_TIMEOUT_MS = 8_000L
        private const val ACK_TIMEOUT_MS = 5_000L
        private const val MEASURE_TIMEOUT_MS = 120_000L
        private const val MAX_ATTEMPTS = 3
    }
}
