package com.athleteperformancelab.ble

import java.util.Locale

/**
 * Decodificador de tramas Huawei (servicio 0xFE86, característica 0xFE02),
 * formato LPv2 tal como lo usa Gadgetbridge:
 *
 *   5A | longitud u16 BE | slice | [flag] | serviceId | commandId | TLV | CRC16-XMODEM
 *
 * - La longitud cuenta slice + (flag si hay slice) + payload; total = longitud + 5.
 * - slice 0 = trama completa. slice 1 = primera parte, 2 = intermedia, 3 = última;
 *   en tramas con slice hay un byte flag extra tras el slice y solo la primera
 *   parte lleva serviceId/commandId: el payload se reensambla concatenando.
 * - TLV: tag 1 byte, longitud varint (grupos de 7 bits big-endian), valor.
 * - Cifrado: TLV 7C=01 marca payload cifrado; 7D = IV (16 bytes) y
 *   7E = texto cifrado (múltiplo de 16). Sin la clave de sesión negociada en la
 *   autenticación (HiChain/bonding con la app oficial o Gadgetbridge) ese bloque
 *   NO es interpretable: aquí solo se marca, nunca se inventa su contenido.
 */
data class HuaweiTlv(val tag: Int, val value: ByteArray) {
    val children: List<HuaweiTlv>? by lazy {
        // Contenedores: tags >= 0x80 cuyo valor parsea exacto como TLVs anidados.
        if (tag < 0x80) null else HuaweiPacketDecoder.parseTlvs(value)
    }

    fun intBe(): Long? {
        if (value.isEmpty() || value.size > 4) return null
        return value.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
    }

    fun printableString(): String? {
        // 1 byte imprimible (p. ej. 0x64=100='d') es un entero, no un string.
        if (value.size < 2) return null
        if (!value.all { (it.toInt() and 0xFF) in 32..126 }) return null
        return value.toString(Charsets.US_ASCII)
    }

    override fun equals(other: Any?): Boolean =
        other is HuaweiTlv && tag == other.tag && value.contentEquals(other.value)
    override fun hashCode(): Int = 31 * tag + value.contentHashCode()
}

data class HuaweiFrame(
    val declaredLength: Int,
    val slice: Int,
    val crcOk: Boolean,
    /** null en slices de continuación (2/3): el service/cmd va en la primera parte. */
    val serviceId: Int?,
    val commandId: Int?,
    val tlvs: List<HuaweiTlv>,
    val tlvParseComplete: Boolean,
    /** Payload tras slice/flag (service+cmd+TLV en trama completa o primera parte). */
    val payload: ByteArray,
    val error: String? = null
) {
    val encrypted: Boolean get() = tlvs.any { it.tag == 0x7C && it.intBe() == 1L }
    val isContinuation: Boolean get() = slice == 2 || slice == 3
    val isCompletePacket: Boolean get() = slice == 0

    fun describe(): String {
        if (error != null) return "Huawei FE02: $error"
        val head = buildString {
            append("Huawei")
            if (serviceId != null && commandId != null) {
                append(" svc 0x%02X".format(serviceId))
                HuaweiPacketDecoder.serviceName(serviceId)?.let { append(" ($it)") }
                append(" cmd 0x%02X".format(commandId))
            }
            when (slice) {
                1 -> append(" · slice 1 (primera parte)")
                2 -> append(" · slice 2 (continuación)")
                3 -> append(" · slice 3 (última parte)")
            }
            append(if (crcOk) " · CRC OK" else " · CRC NO coincide")
        }
        if (isContinuation) return "$head · ${payload.size} bytes de continuación"
        val body = tlvs.joinToString(" · ") { describeTlv(it) }
        val tail = if (!tlvParseComplete) " · TLV truncado/no parseable del todo" else ""
        return if (body.isEmpty()) head + tail else "$head · $body$tail"
    }

    private fun describeTlv(tlv: HuaweiTlv): String = when (tlv.tag) {
        0x7C -> "7C=${tlv.intBe() ?: "?"} (marca de cifrado)"
        0x7D -> "7D IV ${tlv.value.size}B"
        0x7E -> "7E cifrado ${tlv.value.size}B (sin clave/sesión autenticada no interpretable)"
        0x7F -> "7F estado ${tlv.value.toSniffHex()}"
        else -> {
            val kids = tlv.children
            when {
                kids != null -> "%02X[%s]".format(tlv.tag, kids.joinToString(", ") { describeTlv(it) })
                tlv.printableString() != null -> "%02X=\"%s\"".format(tlv.tag, tlv.printableString())
                tlv.intBe() != null -> "%02X=%d".format(tlv.tag, tlv.intBe())
                else -> "%02X %dB %s".format(tlv.tag, tlv.value.size, tlv.value.toSniffHex())
            }
        }
    }

    override fun equals(other: Any?): Boolean =
        other is HuaweiFrame && declaredLength == other.declaredLength && slice == other.slice &&
            serviceId == other.serviceId && commandId == other.commandId && payload.contentEquals(other.payload)
    override fun hashCode(): Int = payload.contentHashCode()
}

object HuaweiPacketDecoder {
    const val MAGIC = 0x5A

    /** Nombres contrastados con Gadgetbridge; el resto se deja sin nombre. */
    fun serviceName(serviceId: Int): String? = when (serviceId) {
        0x01 -> "DeviceConfig/auth"
        0x07 -> "FitnessData"
        0x0A -> "descarga de archivos (efemérides GPS/PDR)"
        0x17 -> "Workout"
        0x25 -> "MusicControl"
        else -> null
    }

    fun crc16Xmodem(data: ByteArray, length: Int = data.size): Int {
        var crc = 0
        for (i in 0 until length) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x1021) and 0xFFFF
                      else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }

    fun isHuaweiFrame(bytes: ByteArray): Boolean =
        bytes.size >= 6 && (bytes[0].toInt() and 0xFF) == MAGIC

    /** Decodifica una notificación FE02 suelta (sin reensamblar slices). */
    fun decode(bytes: ByteArray): HuaweiFrame {
        fun fail(msg: String) = HuaweiFrame(0, 0, false, null, null, emptyList(), false, ByteArray(0), msg)
        if (bytes.size < 6) return fail("trama demasiado corta (${bytes.size}B)")
        if ((bytes[0].toInt() and 0xFF) != MAGIC)
            return fail("sin magic 5A (empieza %02X)".format(bytes[0]))
        val declared = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[2].toInt() and 0xFF)
        if (declared + 5 != bytes.size)
            return fail("longitud declarada $declared no cuadra con ${bytes.size} bytes recibidos")
        val storedCrc = ((bytes[bytes.size - 2].toInt() and 0xFF) shl 8) or
            (bytes[bytes.size - 1].toInt() and 0xFF)
        val crcOk = crc16Xmodem(bytes, bytes.size - 2) == storedCrc
        val slice = bytes[3].toInt() and 0xFF
        val payloadStart = if (slice in 1..3) 5 else 4 // slice + byte flag
        if (payloadStart > bytes.size - 2) return fail("cabecera truncada")
        val payload = bytes.copyOfRange(payloadStart, bytes.size - 2)
        if (slice == 2 || slice == 3)
            return HuaweiFrame(declared, slice, crcOk, null, null, emptyList(), true, payload)
        return frameFromPayload(declared, slice, crcOk, payload)
    }

    /** Construye la trama lógica desde el payload ya reensamblado (service+cmd+TLV). */
    fun frameFromPayload(declaredLength: Int, slice: Int, crcOk: Boolean, payload: ByteArray): HuaweiFrame {
        if (payload.size < 2)
            return HuaweiFrame(declaredLength, slice, crcOk, null, null, emptyList(), false, payload,
                "payload sin service/cmd")
        val tlvBytes = payload.copyOfRange(2, payload.size)
        val tlvs = parseTlvs(tlvBytes)
        return HuaweiFrame(
            declaredLength, slice, crcOk,
            payload[0].toInt() and 0xFF, payload[1].toInt() and 0xFF,
            tlvs ?: emptyList(), tlvs != null, payload
        )
    }

    /** TLV Huawei: tag, longitud varint 7-bit BE, valor. null si no parsea exacto. */
    fun parseTlvs(bytes: ByteArray): List<HuaweiTlv>? {
        val out = mutableListOf<HuaweiTlv>()
        var i = 0
        while (i < bytes.size) {
            val tag = bytes[i++].toInt() and 0xFF
            var length = 0
            var lengthBytes = 0
            while (true) {
                if (i >= bytes.size || lengthBytes >= 4) return null
                val b = bytes[i++].toInt() and 0xFF
                lengthBytes++
                length = (length shl 7) or (b and 0x7F)
                if (b and 0x80 == 0) break
            }
            if (length < 0 || i + length > bytes.size) return null
            out += HuaweiTlv(tag, bytes.copyOfRange(i, i + length))
            i += length
        }
        return out
    }
}

/**
 * Reensambla paquetes partidos en slices (1 → 2 → 3). Devuelve la trama lógica
 * completa cuando llega la última parte, o la trama suelta si no hay slice.
 */
class HuaweiReassembler {
    private var partial: ByteArray? = null

    fun feed(bytes: ByteArray): HuaweiFrame {
        val frame = HuaweiPacketDecoder.decode(bytes)
        return when (frame.slice) {
            1 -> { partial = frame.payload; frame }
            2 -> { partial = (partial ?: ByteArray(0)) + frame.payload; frame }
            3 -> {
                val whole = (partial ?: ByteArray(0)) + frame.payload
                partial = null
                HuaweiPacketDecoder.frameFromPayload(whole.size + 1, 0, frame.crcOk, whole)
            }
            else -> { partial = null; frame }
        }
    }

    fun reset() { partial = null }
}

fun ByteArray.toHuaweiHex(): String =
    joinToString(" ") { "%02X".format(Locale.US, it) }
