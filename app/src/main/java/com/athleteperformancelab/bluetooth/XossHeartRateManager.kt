package com.athleteperformancelab.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import com.athleteperformancelab.data.local.entity.HeartRateSample
import com.athleteperformancelab.data.local.entity.RRInterval
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class XossHeartRateManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<XossConnectionState>(XossConnectionState.Idle)
    val state: StateFlow<XossConnectionState> = _state

    private val _hrSamples = MutableSharedFlow<HeartRateSample>(extraBufferCapacity = 256)
    val hrSamples: SharedFlow<HeartRateSample> = _hrSamples

    private val _rrSamples = MutableSharedFlow<RRInterval>(extraBufferCapacity = 512)
    val rrSamples: SharedFlow<RRInterval> = _rrSamples

    private val _rrSupported = MutableStateFlow(false)
    val rrSupported: StateFlow<Boolean> = _rrSupported

    private val bluetoothManager: BluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager.adapter

    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private var sourceDeviceAddress: String = "xoss_unknown"

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val name = device.name ?: return
            if (name.contains("XOSS", ignoreCase = true) || name.contains("X2", ignoreCase = true)) {
                stopScan()
                connectToDevice(device)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _state.value = XossConnectionState.Error("Scan failed: $errorCode")
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (adapter == null || !adapter.isEnabled) {
            _state.value = XossConnectionState.Error("Bluetooth no disponible")
            return
        }
        if (scanning) return
        scanning = true
        _state.value = XossConnectionState.Scanning

        val filters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(android.os.ParcelUuid(BleUuids.HEART_RATE_SERVICE))
                .build()
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        adapter.bluetoothLeScanner?.startScan(filters, settings, scanCallback)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!scanning) return
        scanning = false
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        if (_state.value is XossConnectionState.Scanning) {
            _state.value = XossConnectionState.Idle
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice) {
        sourceDeviceAddress = device.address
        _state.value = XossConnectionState.Connecting
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    _state.value = XossConnectionState.Connected
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    _state.value = XossConnectionState.Disconnected("status=$status")
                    gatt.close()
                    this@XossHeartRateManager.gatt = null
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val hrService = gatt.getService(BleUuids.HEART_RATE_SERVICE) ?: run {
                _state.value = XossConnectionState.Error("Heart Rate Service no encontrado")
                return
            }
            val measurement = hrService.getCharacteristic(BleUuids.HEART_RATE_MEASUREMENT) ?: return
            enableNotifications(gatt, measurement)

            // Leer Body Sensor Location si existe
            hrService.getCharacteristic(BleUuids.BODY_SENSOR_LOCATION)?.let {
                gatt.readCharacteristic(it)
            }
        }

        @SuppressLint("MissingPermission")
        private fun enableNotifications(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            gatt.setCharacteristicNotification(characteristic, true)
            val cccd = characteristic.getDescriptor(BleUuids.CCCD) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(cccd)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == BleUuids.HEART_RATE_MEASUREMENT) {
                handleMeasurement(value)
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == BleUuids.HEART_RATE_MEASUREMENT) {
                @Suppress("DEPRECATION")
                handleMeasurement(characteristic.value ?: return)
            }
        }
    }

    private fun handleMeasurement(data: ByteArray) {
        val packet = HeartRateMeasurementParser.parse(data) ?: return
        val now = System.currentTimeMillis()

        if (packet.rrIntervalsMs.isNotEmpty()) {
            _rrSupported.value = true
        }

        scope.launch {
            _hrSamples.emit(
                HeartRateSample(
                    timestampUtcMs = now,
                    bpm = packet.bpm,
                    sourceDeviceId = "xoss_x2_pro"
                )
            )
            packet.rrIntervalsMs.forEachIndexed { index, rr ->
                _rrSamples.emit(
                    RRInterval(
                        timestampUtcMs = now + index,
                        rrMs = rr,
                        sourceDeviceId = "xoss_x2_pro"
                    )
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        _state.value = XossConnectionState.Idle
    }
}
