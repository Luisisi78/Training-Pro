package com.athleteperformancelab.ble

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** Observes BLE advertisements and GATT operations performed by this app only. */
data class BleObservedDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val advertisedServices: List<String>,
    val manufacturerDataHex: String
)

data class GattCharacteristicInfo(
    val serviceUuid: String,
    val characteristicUuid: String,
    val properties: String,
    val readable: Boolean,
    val notifiable: Boolean,
    val indicatable: Boolean
)

data class BluetoothLogEvent(
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val deviceAddress: String,
    val direction: String,
    val operation: String,
    val uuid: String,
    val status: String,
    val payloadHex: String = ""
) {
    fun csv(): String = listOf(
        timestampEpochMs.toString(), deviceAddress, direction, operation, uuid, status, payloadHex
    ).joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" }
}

class BluetoothProtocolAnalyzer(private val context: Context) {
    private val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter: BluetoothAdapter? get() = manager.adapter
    private var scanCallback: ScanCallback? = null
    private var gatt: BluetoothGatt? = null
    private val mutableEvents = CopyOnWriteArrayList<BluetoothLogEvent>()
    val events: List<BluetoothLogEvent> get() = mutableEvents.toList()
    var onDevice: ((BleObservedDevice) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null
    var onServices: ((List<GattCharacteristicInfo>) -> Unit)? = null
    var onEvent: ((BluetoothLogEvent) -> Unit)? = null

    private fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun startScan() {
        if (Build.VERSION.SDK_INT >= 31 && !has(Manifest.permission.BLUETOOTH_SCAN)) {
            onStatus?.invoke("Falta permiso BLUETOOTH_SCAN")
            return
        }
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            onStatus?.invoke("Bluetooth apagado o BLE no disponible")
            return
        }
        stopScan()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord
                val device = result.device
                val name = try { device.name ?: record?.deviceName ?: "Dispositivo BLE" }
                    catch (_: SecurityException) { record?.deviceName ?: "Dispositivo BLE" }
                val services = record?.serviceUuids?.map { it.uuid.toString() } ?: emptyList()
                val manufacturer = record?.manufacturerSpecificData
                val manufacturerHex = if (manufacturer == null) "" else buildString {
                    for (i in 0 until manufacturer.size()) {
                        val id = manufacturer.keyAt(i)
                        append("id=").append(id).append(":")
                        append(manufacturer.valueAt(i).toHex()).append(";")
                    }
                }
                onDevice?.invoke(BleObservedDevice(name, device.address, result.rssi, services, manufacturerHex))
            }
            override fun onScanFailed(errorCode: Int) { onStatus?.invoke("Falló escaneo BLE: $errorCode") }
        }
        scanCallback = callback
        try {
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
            onStatus?.invoke("Escaneando anuncios BLE cercanos…")
        } catch (e: SecurityException) { onStatus?.invoke("Permiso BLE denegado: ${e.message}") }
    }

    fun stopScan() {
        val callback = scanCallback ?: return
        try { adapter?.bluetoothLeScanner?.stopScan(callback) } catch (_: Exception) { }
        scanCallback = null
    }

    fun connect(address: String) {
        if (Build.VERSION.SDK_INT >= 31 && !has(Manifest.permission.BLUETOOTH_CONNECT)) {
            onStatus?.invoke("Falta permiso BLUETOOTH_CONNECT")
            return
        }
        disconnect()
        try {
            val device = adapter?.getRemoteDevice(address) ?: run {
                onStatus?.invoke("Dispositivo no disponible")
                return
            }
            onStatus?.invoke("Conectando a $address…")
            gatt = if (Build.VERSION.SDK_INT >= 23) {
                device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            } else device.connectGatt(context, false, callback)
        } catch (e: Exception) { onStatus?.invoke("No se pudo conectar: ${e.message}") }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            addEvent(g.device.address, "system", "connection", "", if (newState == BluetoothGatt.STATE_CONNECTED) "connected" else "state=$newState status=$status")
            onStatus?.invoke(if (newState == BluetoothGatt.STATE_CONNECTED) "Conectado; descubriendo servicios GATT…" else "Conexión BLE finalizada (estado $newState, código $status)")
            if (newState == BluetoothGatt.STATE_CONNECTED) g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                onStatus?.invoke("Descubrimiento GATT falló: $status")
                return
            }
            val info = mutableListOf<GattCharacteristicInfo>()
            g.services.orEmpty().forEach { service ->
                service.characteristics.forEach { c ->
                    val p = c.properties
                    val item = GattCharacteristicInfo(
                        service.uuid.toString(), c.uuid.toString(), propertyNames(p),
                        p and BluetoothGattCharacteristic.PROPERTY_READ != 0,
                        p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0,
                        p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
                    )
                    info += item
                    addEvent(g.device.address, "system", "characteristic_discovered", c.uuid.toString(), "properties=${item.properties}")
                }
            }
            onServices?.invoke(info)
            onStatus?.invoke("GATT listo: ${info.size} características encontradas")
        }

        @Deprecated("Legacy callback retained for compatibility")
        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            addEvent(g.device.address, "in", "read_response", characteristic.uuid.toString(), "status=$status", characteristic.value?.toHex().orEmpty())
        }

        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            addEvent(g.device.address, "in", "read_response", characteristic.uuid.toString(), "status=$status", value.toHex())
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            addEvent(g.device.address, "in", "notification", characteristic.uuid.toString(), "received", characteristic.value?.toHex().orEmpty())
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            addEvent(g.device.address, "in", "notification", characteristic.uuid.toString(), "received", value.toHex())
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            addEvent(g.device.address, "out", "descriptor_write", descriptor.uuid.toString(), "status=$status", descriptor.value?.toHex().orEmpty())
        }
    }

    fun readCharacteristic(serviceUuid: String, characteristicUuid: String) {
        val current = gatt ?: run { onStatus?.invoke("Primero conecta un dispositivo"); return }
        val characteristic = current.getService(UUID.fromString(serviceUuid))?.getCharacteristic(UUID.fromString(characteristicUuid))
            ?: run { onStatus?.invoke("Característica GATT no encontrada"); return }
        if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0) {
            onStatus?.invoke("La característica no declara permiso READ")
            return
        }
        try {
            val accepted = current.readCharacteristic(characteristic)
            addEvent(current.device.address, "out", "read_request", characteristic.uuid.toString(), "accepted=$accepted")
            onStatus?.invoke("Solicitud de lectura enviada: ${characteristic.uuid}")
        } catch (e: Exception) { onStatus?.invoke("Error de lectura: ${e.message}") }
    }

    fun subscribe(serviceUuid: String, characteristicUuid: String) {
        val current = gatt ?: run { onStatus?.invoke("Primero conecta un dispositivo"); return }
        val characteristic = current.getService(UUID.fromString(serviceUuid))?.getCharacteristic(UUID.fromString(characteristicUuid))
            ?: run { onStatus?.invoke("Característica GATT no encontrada"); return }
        if (characteristic.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) == 0) {
            onStatus?.invoke("La característica no admite notificaciones ni indicaciones")
            return
        }
        enableUpdates(current, characteristic)
        onStatus?.invoke("Suscripción solicitada: ${characteristic.uuid}")
    }

    private fun enableUpdates(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        try {
            g.setCharacteristicNotification(c, true)
            val cccd = c.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")) ?: return
            cccd.value = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            g.writeDescriptor(cccd)
        } catch (e: Exception) {
            addEvent(g.device.address, "system", "subscribe", c.uuid.toString(), "error=${e.message}")
        }
    }

    fun disconnect() {
        try { gatt?.disconnect(); gatt?.close() } catch (_: Exception) { }
        gatt = null
    }

    fun clearEvents() = mutableEvents.clear()

    private fun addEvent(address: String, direction: String, operation: String, uuid: String, status: String, payload: String = "") {
        val event = BluetoothLogEvent(
            deviceAddress = address, direction = direction, operation = operation,
            uuid = uuid, status = status, payloadHex = payload
        )
        mutableEvents += event
        onEvent?.invoke(event)
    }

    private fun propertyNames(p: Int): String = buildList {
        if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NO_RESPONSE")
        if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
        if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
        if (p and BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE != 0) add("SIGNED_WRITE")
    }.joinToString(" | ")

    companion object {
        fun csvHeader() = "timestamp_epoch_ms,device_address,direction,operation,uuid,status,payload_hex"
        fun readableTimestamp(epochMs: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(epochMs))
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }
