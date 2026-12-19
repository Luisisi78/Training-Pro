package com.athleteperformancelab.ble

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

data class BleCandidate(val name: String, val address: String, val device: BluetoothDevice)

class BleScanner(private val context: Context) {
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var scanner: BluetoothLeScanner? = null
    private var activeCallback: ScanCallback? = null

    /**
     * Unfiltered scan is intentional: some HR straps do not advertise the service UUID
     * in the advertisement even though they expose Heart Rate Service after GATT connect.
     */
    fun scan(onDevice: (BleCandidate) -> Unit, onError: (String) -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN)
            != PackageManager.PERMISSION_GRANTED) {
            onError("Falta permiso Bluetooth Scan")
            return
        }
        scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            onError("Bluetooth LE no disponible o apagado")
            return
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            stop()
            activeCallback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val d = result.device
                    val name = try { d.name ?: result.scanRecord?.deviceName ?: "Sensor BLE" }
                    catch (_: SecurityException) { "Sensor BLE" }
                    onDevice(BleCandidate(name, d.address, d))
                }
                override fun onScanFailed(errorCode: Int) {
                    onError("Error de escaneo BLE: $errorCode")
                }
            }
            scanner?.startScan(null, settings, activeCallback)
        } catch (e: SecurityException) {
            onError("Permiso Bluetooth no concedido")
        }
    }

    fun stop() {
        try {
            activeCallback?.let { scanner?.stopScan(it) }
        } catch (_: Exception) {
        } finally {
            activeCallback = null
        }
    }
}
