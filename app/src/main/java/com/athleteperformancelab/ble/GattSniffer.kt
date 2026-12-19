package com.athleteperformancelab.ble

import android.Manifest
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
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.io.BufferedWriter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

data class KnownBleDevice(
    val name: String,
    val address: String,
    val connected: Boolean,
    val bonded: Boolean
)

data class SniffEvent(
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val address: String,
    val serviceUuid: String = "",
    val characteristicUuid: String = "",
    val operation: String,
    val payloadHex: String = "",
    val interpretation: String = "",
    /** "RX" recibido, "TX" escrito por esta app, "" evento de estado. */
    val direction: String = "",
    val length: Int = 0,
    /** Agrupación para diff/contadores, p. ej. "Huawei 17/07" o "0xFE02". */
    val commandKey: String = "",
    /** Detalle byte por byte / inventario / AD, multilínea; va completo al archivo. */
    val detail: String = ""
) {
    fun toLine(): String = listOf(
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(timestampEpochMs)),
        address, operation, serviceUuid, characteristicUuid, payloadHex, interpretation
    ).joinToString(" | ")

    /** Bloque completo para el .txt de sesión (sin límite de memoria). */
    fun toDeepText(): String = buildString {
        append(toLine())
        if (direction.isNotEmpty() || length > 0 || commandKey.isNotEmpty())
            append("\n  dir=$direction len=$length cmd=$commandKey epochMs=$timestampEpochMs")
        if (detail.isNotEmpty())
            detail.lineSequence().forEach { append("\n  ").append(it) }
    }

    fun toJsonl(): String {
        fun q(v: String) = "\"" + DeepCapture.jsonEscape(v) + "\""
        return "{" +
            "\"ts\":$timestampEpochMs," +
            "\"address\":${q(address)},\"operation\":${q(operation)}," +
            "\"direction\":${q(direction)},\"service\":${q(serviceUuid)}," +
            "\"characteristic\":${q(characteristicUuid)},\"command\":${q(commandKey)}," +
            "\"length\":$length,\"hex\":${q(payloadHex)}," +
            "\"interpretation\":${q(interpretation)},\"detail\":${q(detail)}}"
    }
}

/** Decodificación de características GATT estándar + lectura genérica de desconocidas. */
object GattInterpreter {
    private val names = mapOf(
        "2a00" to "Device Name", "2a01" to "Appearance", "2a19" to "Battery Level",
        "2a24" to "Model Number", "2a25" to "Serial Number", "2a26" to "Firmware Revision",
        "2a27" to "Hardware Revision", "2a28" to "Software Revision", "2a29" to "Manufacturer Name",
        "2a37" to "Heart Rate Measurement", "2a38" to "Body Sensor Location",
        "2a39" to "Heart Rate Control Point", "2a5b" to "CSC Measurement",
        "2a53" to "RSC Measurement", "2a63" to "Cycling Power Measurement",
        "2a6d" to "Pressure", "2a6e" to "Temperature", "2a6f" to "Humidity",
        "2a9d" to "Weight Measurement", "2ac2" to "Barometric Pressure Trend",
        "fe02" to "Huawei FE02 (LPv2)"
    )

    fun shortUuid(uuid: String): String {
        val u = uuid.lowercase(Locale.US)
        return if (u.startsWith("0000") && u.endsWith("-0000-1000-8000-00805f9b34fb"))
            "0x" + u.substring(4, 8).uppercase(Locale.US) else uuid
    }

    fun name(uuid: String): String = names[shortUuid(uuid).removePrefix("0x").lowercase(Locale.US)] ?: "Desconocida/propietaria"

    fun interpret(characteristicUuid: String, bytes: ByteArray): String {
        if (bytes.isEmpty()) return "(sin datos)"
        val short = shortUuid(characteristicUuid).removePrefix("0x").lowercase(Locale.US)
        val specific = when (short) {
            "fe02" -> if (HuaweiPacketDecoder.isHuaweiFrame(bytes))
                HuaweiPacketDecoder.decode(bytes).describe() else null
            "2a37" -> HeartRatePacketDecoder.decode(bytes)?.let { p ->
                "FC ${p.bpm} ppm" + if (p.rrMilliseconds.isNotEmpty())
                    " · RR ${p.rrMilliseconds.joinToString { "%.0f".format(it) }} ms" else ""
            }
            "2a19" -> "Batería ${bytes[0].toInt() and 0xFF}%"
            "2a38" -> "Ubicación sensor: ${bytes[0].toInt() and 0xFF}"
            "2a6e" -> if (bytes.size >= 2) "Temperatura ${"%.2f".format(s16le(bytes, 0) / 100.0)} °C" else null
            "2a6f" -> if (bytes.size >= 2) "Humedad ${"%.2f".format(u16le(bytes, 0) / 100.0)}%" else null
            "2a6d" -> if (bytes.size >= 4) "Presión ${"%.1f".format(u32le(bytes, 0) / 10.0)} Pa" else null
            "2a00", "2a24", "2a25", "2a26", "2a27", "2a28", "2a29" ->
                bytes.toString(Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }?.let { "\"$it\"" }
            else -> null
        }
        return specific ?: generic(bytes)
    }

    fun generic(bytes: ByteArray): String {
        val parts = mutableListOf<String>()
        parts += "bytes=${bytes.joinToString(",") { (it.toInt() and 0xFF).toString() }}"
        if (bytes.all { (it.toInt() and 0xFF) in 32..126 }) parts += "ascii=\"${bytes.toString(Charsets.US_ASCII)}\""
        if (bytes.size >= 2) parts += "u16LE=${u16le(bytes, 0)} u16BE=${u16be(bytes, 0)} i16LE=${s16le(bytes, 0)}"
        if (bytes.size >= 4) {
            parts += "u32LE=${u32le(bytes, 0)}"
            val f = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).float
            if (f.isFinite() && f != 0f) parts += "f32LE=$f"
        }
        if (bytes.size == 1) parts += "u8=${bytes[0].toInt() and 0xFF}"
        return parts.joinToString(" · ")
    }

    private fun u16le(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
    private fun u16be(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
    private fun s16le(b: ByteArray, i: Int) = u16le(b, i).toShort().toInt()
    private fun u32le(b: ByteArray, i: Int): Long =
        (0..3).fold(0L) { acc, k -> acc or ((b[i + k].toLong() and 0xFF) shl (8 * k)) }
}

fun ByteArray.toSniffHex(): String = joinToString(" ") { "%02X".format(it) }

/**
 * Sniffing profundo de la conexión GATT que establece ESTA app + anuncios BLE
 * del mismo dispositivo:
 * - inventario completo al descubrir servicios (servicios, características,
 *   propiedades, permisos, descriptores) y lectura de valores iniciales
 *   (características legibles y descriptores legibles);
 * - cada notificación/lectura/escritura con timestamp ms, dirección, UUID,
 *   longitud, hex byte por byte con offsets, volcado con ASCII, diff contra
 *   el paquete anterior del mismo comando y decodificación Huawei LPv2/TLV/CRC
 *   con reensamblado de slices;
 * - anuncios BLE (RSSI, TX power, manufacturer/service data crudos, AD);
 * - sesión larga en archivo (.txt profundo + .jsonl) sin límite práctico de
 *   memoria, con contadores paquetes/bytes por comando.
 *
 * Límite: solo ve la conexión de esta app y anuncios públicos. No intercepta
 * tráfico de otras apps (p. ej. Huawei Health) ni rompe cifrado: los bloques
 * 7E de Huawei sin clave de sesión siguen no interpretables.
 */
class GattSniffer(private val context: Context) {
    private val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter get() = manager.adapter
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private val huaweiReassembler = HuaweiReassembler()

    var onStatus: ((String) -> Unit)? = null
    var onEvent: ((SniffEvent) -> Unit)? = null
    var onStats: ((String) -> Unit)? = null

    val stats = SniffStats()
    @Volatile var sessionTxtFile: File? = null; private set
    @Volatile var sessionJsonlFile: File? = null; private set

    private val fileExecutor = Executors.newSingleThreadExecutor()
    private var txtWriter: BufferedWriter? = null
    private var jsonlWriter: BufferedWriter? = null
    private var sessionAddress: String? = null

    /** Último payload por clave de comando, para el diff byte por byte. */
    private val lastByCommand = HashMap<String, ByteArray>()
    private var lastAdvertisement: ByteArray? = null
    private var lastAdvertisementAtMs = 0L
    private var suppressedAdvertisements = 0L

    private sealed interface Op { val characteristic: BluetoothGattCharacteristic }
    private data class Subscribe(override val characteristic: BluetoothGattCharacteristic) : Op
    private data class Read(override val characteristic: BluetoothGattCharacteristic) : Op
    private data class ReadDescriptor(
        override val characteristic: BluetoothGattCharacteristic,
        val descriptor: BluetoothGattDescriptor
    ) : Op
    private val queue = ArrayDeque<Op>()
    private var pending: Op? = null
    private var timeout: Runnable? = null
    private var rssiPoll: Runnable? = null

    private fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun hasScanPermission(): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    /** Dispositivos ya conectados (GATT) + emparejados, sin duplicados. */
    fun knownDevices(): List<KnownBleDevice> {
        if (!hasConnectPermission()) { status("Falta permiso BLUETOOTH_CONNECT"); return emptyList() }
        val byAddress = LinkedHashMap<String, KnownBleDevice>()
        fun add(device: BluetoothDevice, connected: Boolean) {
            val bonded = try { device.bondState == BluetoothDevice.BOND_BONDED } catch (_: SecurityException) { false }
            val name = try { device.name } catch (_: SecurityException) { null }
            val previous = byAddress[device.address]
            byAddress[device.address] = KnownBleDevice(
                name = name ?: previous?.name?.takeIf { it != "Dispositivo BLE" } ?: "Dispositivo BLE",
                address = device.address,
                connected = connected || previous?.connected == true,
                bonded = bonded || previous?.bonded == true
            )
        }
        try { manager.getConnectedDevices(BluetoothProfile.GATT).forEach { add(it, connected = true) } }
        catch (e: Exception) { status("No se pudieron leer conectados: ${e.message}") }
        try { adapter?.bondedDevices?.forEach { add(it, connected = false) } }
        catch (e: Exception) { status("No se pudieron leer emparejados: ${e.message}") }
        return byAddress.values.sortedWith(compareByDescending<KnownBleDevice> { it.connected }.thenBy { it.name })
    }

    fun startSniffing(address: String) {
        if (!hasConnectPermission()) { status("Falta permiso BLUETOOTH_CONNECT"); return }
        disconnect()
        val device = try { adapter?.getRemoteDevice(address) } catch (e: Exception) { null }
        if (device == null) { status("Bluetooth apagado o dispositivo no disponible"); return }
        sessionAddress = address
        stats.reset(); lastByCommand.clear()
        lastAdvertisement = null; suppressedAdvertisements = 0
        openSessionFiles(address)
        emit(SniffEvent(address = address, operation = "sesión",
            interpretation = "captura profunda iniciada; archivo ${sessionTxtFile?.name} + .jsonl; " +
                "solo conexión de esta app + anuncios, sin romper cifrado"))
        status("Conectando a $address…")
        startAdvertisementScan(address)
        try {
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) { status("Permiso denegado: ${e.message}") }
    }

    fun disconnect() {
        val wasActive = sessionAddress != null
        queue.clear(); pending = null; cancelTimeout(); stopRssiPoll()
        stopAdvertisementScan()
        try { gatt?.disconnect(); gatt?.close() } catch (_: Exception) { }
        gatt = null
        if (wasActive) {
            emit(SniffEvent(address = sessionAddress ?: "", operation = "resumen",
                interpretation = stats.describe() +
                    if (suppressedAdvertisements > 0)
                        " · anuncios idénticos omitidos: $suppressedAdvertisements" else ""))
            sessionAddress = null
            closeSessionFiles()
        }
    }

    // ---- Archivo de sesión (txt profundo + jsonl, append, flush por evento) ----
    private fun openSessionFiles(address: String) {
        try {
            val dir = File(context.filesDir, "sniffing").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val base = "sniff-$stamp-${address.replace(":", "")}"
            sessionTxtFile = File(dir, "$base.txt")
            sessionJsonlFile = File(dir, "$base.jsonl")
            txtWriter = sessionTxtFile!!.bufferedWriter()
            jsonlWriter = sessionJsonlFile!!.bufferedWriter()
        } catch (e: Exception) {
            sessionTxtFile = null; sessionJsonlFile = null
            status("No se pudo abrir archivo de sesión: ${e.message}")
        }
    }

    private fun closeSessionFiles() {
        val txt = txtWriter; val jsonl = jsonlWriter
        txtWriter = null; jsonlWriter = null
        fileExecutor.execute {
            try { txt?.flush(); txt?.close() } catch (_: Exception) { }
            try { jsonl?.flush(); jsonl?.close() } catch (_: Exception) { }
        }
    }

    private fun writeToSession(event: SniffEvent) {
        val txt = txtWriter; val jsonl = jsonlWriter
        if (txt == null && jsonl == null) return
        fileExecutor.execute {
            try { txt?.write(event.toDeepText()); txt?.newLine(); txt?.flush() } catch (_: Exception) { }
            try { jsonl?.write(event.toJsonl()); jsonl?.newLine(); jsonl?.flush() } catch (_: Exception) { }
        }
    }

    private fun cancelTimeout() { timeout?.let { main.removeCallbacks(it) }; timeout = null }

    private fun status(text: String) = main.post { onStatus?.invoke(text) }

    private fun emit(event: SniffEvent) {
        writeToSession(event)
        main.post { onEvent?.invoke(event); onStats?.invoke(stats.describe()) }
    }

    /**
     * Evento con payload: registra contadores, calcula diff contra el anterior
     * del mismo comando y adjunta el detalle byte por byte completo.
     */
    private fun emitPayload(
        address: String, operation: String, direction: String,
        serviceUuid: String, characteristicUuid: String,
        value: ByteArray, interpretation: String, extraDetail: String = ""
    ) {
        val key = DeepCapture.commandKey(characteristicUuid, value)
        stats.record(key, value.size)
        val previous = synchronized(lastByCommand) {
            val prev = lastByCommand[key]
            lastByCommand[key] = value.copyOf()
            prev
        }
        val detail = buildString {
            append("byte por byte: ").append(DeepCapture.byteByByte(value))
            append("\n").append(DeepCapture.hexDump(value))
            append("\nascii: ").append(DeepCapture.ascii(value))
            append("\ndiff vs anterior [$key]: ")
            append(if (previous == null) "primer paquete de este comando"
                   else DeepCapture.describeDiff(previous, value))
            if (extraDetail.isNotEmpty()) append("\n").append(extraDetail)
        }
        emit(SniffEvent(address = address, serviceUuid = serviceUuid,
            characteristicUuid = characteristicUuid, operation = operation,
            payloadHex = value.toSniffHex(), interpretation = interpretation,
            direction = direction, length = value.size, commandKey = key, detail = detail))
    }

    // ---- Anuncios BLE del dispositivo mientras dura el sniffing ----
    private var scanCallback: ScanCallback? = null

    private fun startAdvertisementScan(address: String) {
        if (!hasScanPermission()) {
            emit(SniffEvent(address = address, operation = "anuncios",
                interpretation = "sin permiso BLUETOOTH_SCAN: no se capturan anuncios"))
            return
        }
        val scanner = try { adapter?.bluetoothLeScanner } catch (_: Exception) { null }
        if (scanner == null) {
            emit(SniffEvent(address = address, operation = "anuncios",
                interpretation = "escáner BLE no disponible"))
            return
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleAdvertisement(result)
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { handleAdvertisement(it) }
            }
            override fun onScanFailed(errorCode: Int) {
                emit(SniffEvent(address = address, operation = "anuncios",
                    interpretation = "escaneo falló (código $errorCode)"))
            }
        }
        scanCallback = callback
        try {
            scanner.startScan(
                listOf(ScanFilter.Builder().setDeviceAddress(address).build()),
                ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setReportDelay(0)
                    .build(),
                callback
            )
        } catch (e: Exception) {
            emit(SniffEvent(address = address, operation = "anuncios",
                interpretation = "no se pudo escanear: ${e.message}"))
        }
    }

    private fun stopAdvertisementScan() {
        val callback = scanCallback ?: return
        scanCallback = null
        try { adapter?.bluetoothLeScanner?.stopScan(callback) } catch (_: Exception) { }
    }

    private fun handleAdvertisement(result: ScanResult) {
        val record = result.scanRecord?.bytes ?: ByteArray(0)
        val now = System.currentTimeMillis()
        // Anuncios idénticos a ráfagas: se registra 1 cada 2 s y se cuentan los
        // omitidos, para que una sesión larga no inunde el archivo.
        if (lastAdvertisement?.contentEquals(record) == true && now - lastAdvertisementAtMs < 2000) {
            suppressedAdvertisements++
            return
        }
        lastAdvertisement = record.copyOf(); lastAdvertisementAtMs = now
        val name = try { result.scanRecord?.deviceName } catch (_: SecurityException) { null }
        val txPower = result.txPower
        val detail = buildString {
            append("RSSI ${result.rssi} dBm")
            if (txPower != Int.MIN_VALUE) append(" · TX power $txPower dBm")
            append(" · PHY primaria ${result.primaryPhy} secundaria ${result.secondaryPhy}")
            append(" · conectable ${result.isConnectable}")
            if (!name.isNullOrEmpty()) append(" · nombre \"$name\"")
            append("\n").append(DeepCapture.describeAdvertisement(record))
        }
        emitPayload(result.device.address, "anuncio", "RX", "", "advertisement",
            record, "anuncio BLE ${record.size}B RSSI ${result.rssi} dBm", detail)
    }

    // ---- RSSI de la conexión, cada 5 s ----
    private fun startRssiPoll(g: BluetoothGatt) {
        stopRssiPoll()
        val poll = object : Runnable {
            override fun run() {
                try { g.readRemoteRssi() } catch (_: Exception) { }
                main.postDelayed(this, 5000)
            }
        }
        rssiPoll = poll
        main.postDelayed(poll, 5000)
    }

    private fun stopRssiPoll() { rssiPoll?.let { main.removeCallbacks(it) }; rssiPoll = null }

    private fun inventoryDetail(g: BluetoothGatt): String = buildString {
        g.services.orEmpty().forEach { service ->
            append("servicio ${service.uuid} (${GattInterpreter.shortUuid(service.uuid.toString())})" +
                " tipo=${if (service.type == 0) "primario" else "secundario"}\n")
            service.characteristics.forEach { c ->
                append("  característica ${c.uuid} (${GattInterpreter.shortUuid(c.uuid.toString())}" +
                    " ${GattInterpreter.name(c.uuid.toString())})" +
                    " props=${DeepCapture.propertyNames(c.properties)}" +
                    " permisos=${DeepCapture.permissionNames(c.permissions)}\n")
                c.descriptors.forEach { d ->
                    append("    descriptor ${d.uuid} (${GattInterpreter.shortUuid(d.uuid.toString())})" +
                        " permisos=${DeepCapture.permissionNames(d.permissions)}\n")
                }
            }
            service.includedServices.orEmpty().forEach {
                append("  servicio incluido ${it.uuid}\n")
            }
        }
    }.trimEnd()

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                emit(SniffEvent(address = g.device.address, operation = "conectado",
                    interpretation = "bond=${g.device.bondState} tipo=${g.device.type}"))
                status("Conectado; descubriendo servicios…")
                try { g.requestMtu(517) } catch (_: Exception) { }
                try { g.discoverServices() } catch (e: SecurityException) { status("Sin permiso: ${e.message}") }
                startRssiPoll(g)
            } else {
                emit(SniffEvent(address = g.device.address, operation = "desconectado",
                    interpretation = "estado=$newState código=$statusCode"))
                status("Sniffing detenido (estado $newState, código $statusCode)")
                queue.clear(); pending = null; cancelTimeout(); stopRssiPoll()
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, statusCode: Int) {
            emit(SniffEvent(address = g.device.address, operation = "mtu",
                interpretation = "MTU=$mtu código=$statusCode"))
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, statusCode: Int) {
            if (statusCode == BluetoothGatt.GATT_SUCCESS)
                emit(SniffEvent(address = g.device.address, operation = "rssi",
                    interpretation = "RSSI conexión $rssi dBm"))
        }

        override fun onConnectionUpdated(g: BluetoothGatt, interval: Int, latency: Int, timeout: Int, statusCode: Int) {
            emit(SniffEvent(address = g.device.address, operation = "parámetros conexión",
                interpretation = "intervalo=${interval * 1.25} ms latencia=$latency timeout=${timeout * 10} ms código=$statusCode"))
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            if (statusCode != BluetoothGatt.GATT_SUCCESS) { status("Descubrimiento falló: $statusCode"); return }
            var subscribable = 0; var readable = 0; var descriptors = 0
            val all = g.services.orEmpty().flatMap { it.characteristics }
            all.forEach { c ->
                if (c.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                        BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) { queue.add(Subscribe(c)); subscribable++ }
            }
            all.forEach { c ->
                if (c.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) { queue.add(Read(c)); readable++ }
            }
            // Valores iniciales de descriptores (CCCD y demás legibles).
            all.forEach { c ->
                c.descriptors.forEach { d -> queue.add(ReadDescriptor(c, d)); descriptors++ }
            }
            emit(SniffEvent(address = g.device.address, operation = "inventario",
                interpretation = "${g.services?.size ?: 0} servicios · ${all.size} características · " +
                    "$subscribable suscribibles · $readable legibles · $descriptors descriptores",
                detail = inventoryDetail(g)))
            status("Escuchando: $subscribable suscripciones, $readable lecturas, $descriptors descriptores…")
            next(g)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, statusCode: Int) {
            val op = pending as? Subscribe ?: return
            if (op.characteristic.uuid != descriptor.characteristic.uuid) return
            pending = null; cancelTimeout()
            @Suppress("DEPRECATION")
            val written = descriptor.value ?: ByteArray(0)
            emitPayload(g.device.address, "suscripción", "TX",
                op.characteristic.service.uuid.toString(), op.characteristic.uuid.toString(),
                written,
                "${GattInterpreter.name(op.characteristic.uuid.toString())} · CCCD ${descriptor.uuid} · " +
                    if (statusCode == BluetoothGatt.GATT_SUCCESS) "OK, escuchando" else "falló ($statusCode)")
            next(g)
        }

        @Deprecated("Compatibilidad < API 33")
        override fun onDescriptorRead(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, statusCode: Int) {
            @Suppress("DEPRECATION") handleDescriptorRead(g, descriptor, descriptor.value ?: ByteArray(0), statusCode)
        }

        override fun onDescriptorRead(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, statusCode: Int, value: ByteArray) {
            handleDescriptorRead(g, descriptor, value, statusCode)
        }

        @Deprecated("Compatibilidad < API 33")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, statusCode: Int) {
            @Suppress("DEPRECATION") handleRead(g, c, c.value ?: ByteArray(0), statusCode)
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, statusCode: Int) {
            handleRead(g, c, value, statusCode)
        }

        @Deprecated("Compatibilidad < API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION") handleChanged(g, c, c.value ?: ByteArray(0))
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handleChanged(g, c, value)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, statusCode: Int) {
            @Suppress("DEPRECATION") handleWrite(g, c, c.value ?: ByteArray(0), statusCode)
        }

    }

    private fun handleDescriptorRead(g: BluetoothGatt, d: BluetoothGattDescriptor, value: ByteArray, statusCode: Int) {
        val op = pending as? ReadDescriptor
        if (op != null && op.descriptor.uuid == d.uuid &&
            op.characteristic.uuid == d.characteristic.uuid) { pending = null; cancelTimeout() }
        else if (op != null) return
        emitPayload(g.device.address, "lectura descriptor", "RX",
            d.characteristic.service.uuid.toString(), d.characteristic.uuid.toString(), value,
            "descriptor ${d.uuid} (${GattInterpreter.shortUuid(d.uuid.toString())})" +
                if (statusCode == BluetoothGatt.GATT_SUCCESS) "" else " · falló ($statusCode)")
        next(g)
    }

    private fun handleRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, statusCode: Int) {
        val op = pending as? Read
        if (op != null && op.characteristic.uuid == c.uuid) { pending = null; cancelTimeout() } else if (op != null) return
        emitPayload(g.device.address, "lectura", "RX", c.service.uuid.toString(),
            c.uuid.toString(), value,
            if (statusCode == BluetoothGatt.GATT_SUCCESS)
                "${GattInterpreter.name(c.uuid.toString())}: ${GattInterpreter.interpret(c.uuid.toString(), value)}"
                else "falló ($statusCode)")
        next(g)
    }

    private fun handleWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, statusCode: Int) {
        emitPayload(g.device.address, "escritura", "TX", c.service.uuid.toString(),
            c.uuid.toString(), value,
            "${GattInterpreter.name(c.uuid.toString())} · código=$statusCode")
    }

    private fun handleChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
        // Huawei FE02: decodifica la trama y reensambla slices 1→2→3; al llegar
        // la última parte la interpretación es la del paquete lógico completo.
        var extra = ""
        val interpretation = if (GattInterpreter.shortUuid(c.uuid.toString()) == "0xFE02" &&
            HuaweiPacketDecoder.isHuaweiFrame(value)) {
            val frame = huaweiReassembler.feed(value)
            if (frame.slice == 0 && value[3].toInt() == 3) {
                extra = "paquete reensamblado de slices:\n" +
                    "byte por byte: ${DeepCapture.byteByByte(frame.payload)}\n" +
                    DeepCapture.hexDump(frame.payload)
            }
            frame.describe() + if (extra.isNotEmpty()) " (reensamblado)" else ""
        } else "${GattInterpreter.name(c.uuid.toString())}: ${GattInterpreter.interpret(c.uuid.toString(), value)}"
        emitPayload(g.device.address, "notificación", "RX", c.service.uuid.toString(),
            c.uuid.toString(), value, interpretation, extra)
    }

    /** GATT admite una operación a la vez: cola secuencial suscribir → leer. */
    private fun next(g: BluetoothGatt) {
        if (pending != null) return
        val op = queue.poll() ?: run { status("Sniffing activo: esperando datos…"); return }
        pending = op
        val watchdog = Runnable {
            if (pending === op) {
                pending = null
                emit(SniffEvent(address = g.device.address,
                    characteristicUuid = op.characteristic.uuid.toString(),
                    operation = "timeout", interpretation = "sin respuesta en 5 s, sigo con la siguiente"))
                next(g)
            }
        }
        timeout = watchdog
        main.postDelayed(watchdog, 5000)
        val c = op.characteristic
        try {
            when (op) {
                is Subscribe -> {
                    g.setCharacteristicNotification(c, true)
                    val cccd = c.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                    if (cccd == null) {
                        pending = null; cancelTimeout()
                        emit(SniffEvent(address = g.device.address, serviceUuid = c.service.uuid.toString(),
                            characteristicUuid = c.uuid.toString(), operation = "suscripción",
                            interpretation = "sin descriptor CCCD, no se puede escuchar"))
                        next(g); return
                    }
                    @Suppress("DEPRECATION")
                    cccd.value = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    @Suppress("DEPRECATION")
                    if (!g.writeDescriptor(cccd)) { pending = null; cancelTimeout(); next(g) }
                }
                is Read -> if (!g.readCharacteristic(c)) { pending = null; cancelTimeout(); next(g) }
                is ReadDescriptor -> if (!g.readDescriptor(op.descriptor)) {
                    pending = null; cancelTimeout(); next(g)
                }
            }
        } catch (e: Exception) {
            pending = null; cancelTimeout()
            emit(SniffEvent(address = g.device.address, characteristicUuid = c.uuid.toString(),
                operation = "error", interpretation = e.message ?: e.javaClass.simpleName))
            next(g)
        }
    }
}
