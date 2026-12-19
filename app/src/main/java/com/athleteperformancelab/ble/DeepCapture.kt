package com.athleteperformancelab.ble

import java.util.Locale

/**
 * Captura profunda byte por byte (lógica pura, sin Android, testeable):
 * volcado con offsets y ASCII, diff contra el paquete anterior del mismo
 * comando, parseo de estructuras AD de anuncios BLE, nombres de
 * propiedades/permisos GATT, contadores por comando y serialización JSONL.
 *
 * Límite honesto: esto describe mejor los bytes que la conexión GATT de ESTA
 * app y su escáner ya reciben. No rompe cifrado (los bloques 7E de Huawei
 * siguen sin clave de sesión) ni captura tráfico de otras apps.
 */
object DeepCapture {

    /** "00:5A 01:00 02:06 ..." — cada byte con su offset decimal. */
    fun byteByByte(bytes: ByteArray): String =
        bytes.mapIndexed { i, b -> "%02d:%02X".format(Locale.US, i, b) }.joinToString(" ")

    /** Volcado clásico 16 bytes/línea: offset hex, hex y columna ASCII. */
    fun hexDump(bytes: ByteArray): String {
        if (bytes.isEmpty()) return "(0 bytes)"
        return bytes.toList().chunked(16).mapIndexed { row, chunk ->
            val hex = chunk.joinToString(" ") { "%02X".format(Locale.US, it) }.padEnd(47)
            val ascii = chunk.joinToString("") {
                val v = it.toInt() and 0xFF
                if (v in 32..126) v.toChar().toString() else "."
            }
            "%04X  %s  |%s|".format(Locale.US, row * 16, hex, ascii)
        }.joinToString("\n")
    }

    fun ascii(bytes: ByteArray): String = bytes.joinToString("") {
        val v = it.toInt() and 0xFF
        if (v in 32..126) v.toChar().toString() else "."
    }

    data class ByteChange(val offset: Int, val before: Int?, val after: Int?)

    /** Bytes que cambian entre dos paquetes; null = byte ausente (longitudes distintas). */
    fun diff(previous: ByteArray, current: ByteArray): List<ByteChange> {
        val out = mutableListOf<ByteChange>()
        for (i in 0 until maxOf(previous.size, current.size)) {
            val a = previous.getOrNull(i)?.toInt()?.and(0xFF)
            val b = current.getOrNull(i)?.toInt()?.and(0xFF)
            if (a != b) out += ByteChange(i, a, b)
        }
        return out
    }

    fun describeDiff(previous: ByteArray, current: ByteArray): String {
        if (previous.contentEquals(current)) return "idéntico al anterior (${current.size}B)"
        val changes = diff(previous, current)
        val shown = changes.take(32).joinToString(" ") { c ->
            "[${c.offset}] %s->%s".format(
                Locale.US,
                c.before?.let { "%02X".format(Locale.US, it) } ?: "--",
                c.after?.let { "%02X".format(Locale.US, it) } ?: "--"
            )
        }
        val more = if (changes.size > 32) " … +${changes.size - 32} más" else ""
        return "${changes.size}/${maxOf(previous.size, current.size)} bytes cambian: $shown$more"
    }

    /** Clave de agrupación para diff/contadores: Huawei svc/cmd o UUID corto. */
    fun commandKey(characteristicUuid: String, bytes: ByteArray): String {
        if (GattInterpreter.shortUuid(characteristicUuid) == "0xFE02" &&
            HuaweiPacketDecoder.isHuaweiFrame(bytes)) {
            val frame = HuaweiPacketDecoder.decode(bytes)
            if (frame.serviceId != null && frame.commandId != null)
                return "Huawei %02X/%02X".format(Locale.US, frame.serviceId, frame.commandId)
            return "Huawei slice${frame.slice}"
        }
        return GattInterpreter.shortUuid(characteristicUuid)
    }

    // ---- Propiedades/permisos GATT (valores de BluetoothGattCharacteristic) ----
    fun propertyNames(properties: Int): String {
        val names = listOf(
            0x01 to "BROADCAST", 0x02 to "READ", 0x04 to "WRITE_NO_RESPONSE",
            0x08 to "WRITE", 0x10 to "NOTIFY", 0x20 to "INDICATE",
            0x40 to "SIGNED_WRITE", 0x80 to "EXTENDED_PROPS"
        ).filter { properties and it.first != 0 }.map { it.second }
        return if (names.isEmpty()) "ninguna" else names.joinToString("|")
    }

    fun permissionNames(permissions: Int): String {
        val names = listOf(
            0x01 to "READ", 0x02 to "READ_ENCRYPTED", 0x04 to "READ_ENCRYPTED_MITM",
            0x10 to "WRITE", 0x20 to "WRITE_ENCRYPTED", 0x40 to "WRITE_ENCRYPTED_MITM",
            0x80 to "WRITE_SIGNED", 0x100 to "WRITE_SIGNED_MITM"
        ).filter { permissions and it.first != 0 }.map { it.second }
        return if (names.isEmpty()) "ninguno" else names.joinToString("|")
    }

    // ---- Anuncios BLE: estructuras AD (longitud, tipo, datos) ----
    data class AdStructure(val type: Int, val data: ByteArray) {
        fun describe(): String {
            val name = adTypeName(type)
            val extra = when (type) {
                0x08, 0x09 -> " \"${data.toString(Charsets.UTF_8)}\""
                0xFF -> if (data.size >= 2)
                    " companyId=0x%04X datos=%s".format(
                        Locale.US,
                        (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8),
                        data.copyOfRange(2, data.size).toSniffHex()
                    ) else ""
                0x16, 0x20, 0x21 -> if (data.size >= 2)
                    " uuid=0x%02X%02X datos=%s".format(
                        Locale.US, data[1], data[0],
                        data.copyOfRange(2, data.size).toSniffHex()
                    ) else ""
                0x02, 0x03, 0x04, 0x05, 0x06, 0x07 -> " uuids=${data.toSniffHex()}"
                0x0A -> if (data.isNotEmpty()) " txPower=${data[0].toInt()} dBm" else ""
                0x01 -> if (data.isNotEmpty()) " flags=0x%02X".format(Locale.US, data[0]) else ""
                else -> " ${data.toSniffHex()}"
            }
            return "AD 0x%02X %s (%dB)%s".format(Locale.US, type, name, data.size, extra)
        }

        override fun equals(other: Any?): Boolean =
            other is AdStructure && type == other.type && data.contentEquals(other.data)
        override fun hashCode(): Int = 31 * type + data.contentHashCode()
    }

    fun adTypeName(type: Int): String = when (type) {
        0x01 -> "Flags"; 0x02 -> "UUID16 incompletos"; 0x03 -> "UUID16 completos"
        0x04 -> "UUID32 incompletos"; 0x05 -> "UUID32 completos"
        0x06 -> "UUID128 incompletos"; 0x07 -> "UUID128 completos"
        0x08 -> "Nombre corto"; 0x09 -> "Nombre completo"; 0x0A -> "TX Power"
        0x16 -> "Service Data 16"; 0x20 -> "Service Data 32"; 0x21 -> "Service Data 128"
        0xFF -> "Manufacturer Specific"
        else -> "tipo desconocido"
    }

    /** Parseo tolerante: se detiene ante longitud 0 o estructura truncada. */
    fun parseAdvertisement(record: ByteArray): List<AdStructure> {
        val out = mutableListOf<AdStructure>()
        var i = 0
        while (i < record.size) {
            val length = record[i].toInt() and 0xFF
            if (length == 0 || i + 1 + length > record.size) break
            out += AdStructure(
                record[i + 1].toInt() and 0xFF,
                record.copyOfRange(i + 2, i + 1 + length)
            )
            i += 1 + length
        }
        return out
    }

    fun describeAdvertisement(record: ByteArray): String =
        parseAdvertisement(record).joinToString("\n") { it.describe() }
            .ifEmpty { "(sin estructuras AD parseables)" }

    // ---- JSONL ----
    fun jsonEscape(text: String): String = buildString {
        for (c in text) when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\")
            '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c.code < 0x20) append("\\u%04x".format(Locale.US, c.code)) else append(c)
        }
    }
}

/** Contadores de sesión: paquetes y bytes por clave de comando/operación. */
class SniffStats {
    data class Counter(var packets: Long = 0, var bytes: Long = 0)

    private val counters = LinkedHashMap<String, Counter>()
    var totalPackets: Long = 0; private set
    var totalBytes: Long = 0; private set

    @Synchronized
    fun record(key: String, byteCount: Int) {
        val counter = counters.getOrPut(key) { Counter() }
        counter.packets++; counter.bytes += byteCount
        totalPackets++; totalBytes += byteCount
    }

    @Synchronized
    fun snapshot(): Map<String, Counter> =
        counters.mapValues { Counter(it.value.packets, it.value.bytes) }

    @Synchronized
    fun describe(): String {
        if (counters.isEmpty()) return "sin paquetes aún"
        val lines = counters.entries.sortedByDescending { it.value.packets }
            .map { "${it.key}: ${it.value.packets} paq · ${it.value.bytes} B" }
        return "total $totalPackets paq · $totalBytes B | " + lines.joinToString(" | ")
    }

    @Synchronized
    fun reset() { counters.clear(); totalPackets = 0; totalBytes = 0 }
}
