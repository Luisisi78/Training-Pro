package com.athleteperformancelab.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.PI
import kotlin.math.cos

/**
 * Cliente Huawei Watch Fit local, implementación clean-room en Kotlin a partir
 * de hechos de protocolo documentados (trama LPv2/TLV ya verificados en logs
 * reales por [HuaweiPacketDecoder]). No contiene código de Gadgetbridge.
 *
 * Este archivo es puro JVM (sin Android) para poder testearlo en CI:
 * codificación TLV/trama con troceo, criptografía completa (digest de
 * autenticación, bonding, HiChain, cifrado de paquetes) y parsers de
 * LinkParams, FitnessData, Workout y del .bin GPS.
 */

// ---------------------------------------------------------------- hex / TLV

fun ByteArray.toHexLower(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

fun String.hexToBytes(): ByteArray {
    val clean = trim().replace(" ", "").replace(":", "")
    require(clean.length % 2 == 0) { "hex de longitud impar" }
    return ByteArray(clean.length / 2) { i ->
        clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}

/** Longitud TLV: varint de grupos de 7 bits big-endian (bit alto = sigue). */
fun encodeTlvLength(length: Int): ByteArray {
    require(length >= 0)
    if (length == 0) return byteArrayOf(0)
    val groups = mutableListOf<Int>()
    var v = length
    while (v > 0) {
        groups += v and 0x7F
        v = v ushr 7
    }
    groups.reverse()
    return ByteArray(groups.size) { i ->
        (groups[i] or if (i < groups.lastIndex) 0x80 else 0).toByte()
    }
}

fun encodeTlv(tag: Int, value: ByteArray): ByteArray =
    byteArrayOf(tag.toByte()) + encodeTlvLength(value.size) + value

fun encodeTlvEmpty(tag: Int): ByteArray = encodeTlv(tag, ByteArray(0))

fun encodeTlvByte(tag: Int, value: Int): ByteArray = encodeTlv(tag, byteArrayOf(value.toByte()))

/** Entero big-endian de [size] bytes (1..8). */
fun encodeTlvInt(tag: Int, value: Long, size: Int): ByteArray {
    require(size in 1..8)
    val bytes = ByteArray(size) { i -> (value ushr (8 * (size - 1 - i))).toByte() }
    return encodeTlv(tag, bytes)
}

fun encodeTlvAscii(tag: Int, value: String): ByteArray =
    encodeTlv(tag, value.toByteArray(Charsets.US_ASCII))

/** Contenedor (tag >= 0x80) cuyo valor es la concatenación de TLV hijos. */
fun encodeTlvContainer(tag: Int, children: ByteArray): ByteArray = encodeTlv(tag, children)

fun List<HuaweiTlv>.tag(tag: Int): HuaweiTlv? = firstOrNull { it.tag == tag }

fun List<HuaweiTlv>.intValue(tag: Int): Long? = tag(tag)?.intBe()

/** Valor como entero con signo big-endian (1..8 bytes); null si no está. */
fun HuaweiTlv.signedBe(): Long? {
    if (value.isEmpty() || value.size > 8) return null
    var v = 0L
    for (b in value) v = (v shl 8) or (b.toLong() and 0xFF)
    val shift = 64 - value.size * 8
    return (v shl shift) shr shift
}

fun List<HuaweiTlv>.signedValue(tag: Int): Long? = tag(tag)?.signedBe()

// ------------------------------------------------------------------- tramas

object HuaweiFrames {
    const val DEFAULT_SLICE_SIZE = 0xF4

    /**
     * Codifica service/cmd/TLV en una o varias tramas listas para escribir en
     * FE01. Sin trocear si el TLV cabe en sliceSize-7; si no, fragmentos de
     * como mucho sliceSize bytes: slice 1/2/3, flag contador 0,1,2..., svc/cmd
     * solo en el primero, TLV troceado en sliceSize-9 (primero) y sliceSize-7
     * (resto). CRC16-XMODEM big-endian al final de cada trama.
     */
    fun encode(serviceId: Int, commandId: Int, tlvBytes: ByteArray, sliceSize: Int): List<ByteArray> {
        val slice = sliceSize.coerceAtLeast(20)
        if (tlvBytes.size <= slice - 7) {
            val declared = tlvBytes.size + 3 // slice + svc + cmd + TLV
            val frame = ByteArray(declared + 5)
            frame[0] = HuaweiPacketDecoder.MAGIC.toByte()
            frame[1] = (declared ushr 8).toByte()
            frame[2] = declared.toByte()
            frame[3] = 0 // slice 0: completa
            frame[4] = serviceId.toByte()
            frame[5] = commandId.toByte()
            tlvBytes.copyInto(frame, 6)
            putCrc(frame)
            return listOf(frame)
        }
        val chunks = mutableListOf<ByteArray>()
        var offset = 0
        var cap = slice - 9
        while (offset < tlvBytes.size) {
            val n = minOf(cap, tlvBytes.size - offset)
            chunks += tlvBytes.copyOfRange(offset, offset + n)
            offset += n
            cap = slice - 7
        }
        return chunks.mapIndexed { index, chunk ->
            val first = index == 0
            val last = index == chunks.lastIndex
            val declared = chunk.size + if (first) 4 else 2 // slice+flag+(svc+cmd)+chunk
            val frame = ByteArray(declared + 5)
            frame[0] = HuaweiPacketDecoder.MAGIC.toByte()
            frame[1] = (declared ushr 8).toByte()
            frame[2] = declared.toByte()
            frame[3] = (if (first) 1 else if (last) 3 else 2).toByte()
            frame[4] = (index and 0xFF).toByte() // flag contador
            var pos = 5
            if (first) {
                frame[pos++] = serviceId.toByte()
                frame[pos++] = commandId.toByte()
            }
            chunk.copyInto(frame, pos)
            putCrc(frame)
            frame
        }
    }

    private fun putCrc(frame: ByteArray) {
        val crc = HuaweiPacketDecoder.crc16Xmodem(frame, frame.size - 2)
        frame[frame.size - 2] = (crc ushr 8).toByte()
        frame[frame.size - 1] = crc.toByte()
    }
}

// ------------------------------------------------------------------- cripto

object HuaweiCrypto {
    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    fun xor(a: ByteArray, b: ByteArray): ByteArray =
        ByteArray(minOf(a.size, b.size)) { i -> (a[i].toInt() xor b[i].toInt()).toByte() }

    /** Secreto fijo del digest según authVersion (hecho de protocolo). */
    fun digestSecret(authVersion: Int): ByteArray = when (authVersion) {
        1, 4 -> "70fb6c24035fdb552f38898aeede3f69"
        2 -> "93acdef76acb09857dbfe5261aabcd78"
        else -> "9c2763a9cce134766de3ff6118200553"
    }.hexToBytes()

    fun aesEncrypt(key: ByteArray, iv: ByteArray, data: ByteArray, gcm: Boolean, aad: ByteArray? = null): ByteArray =
        aes(Cipher.ENCRYPT_MODE, key, iv, data, gcm, aad)

    fun aesDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray, gcm: Boolean, aad: ByteArray? = null): ByteArray =
        aes(Cipher.DECRYPT_MODE, key, iv, data, gcm, aad)

    private fun aes(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray, gcm: Boolean, aad: ByteArray?): ByteArray {
        val cipher = Cipher.getInstance(if (gcm) "AES/GCM/NoPadding" else "AES/CBC/PKCS5Padding")
        val keySpec = SecretKeySpec(key, "AES")
        if (gcm) cipher.init(mode, keySpec, GCMParameterSpec(128, iv))
        else cipher.init(mode, keySpec, IvParameterSpec(iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }

    /** HKDF-SHA256 (RFC 5869). */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(effectiveSalt, ikm)
        val out = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            t = hmacSha256(prk, t + info + byteArrayOf(counter.toByte()))
            val n = minOf(t.size, length - pos)
            t.copyInto(out, pos, 0, n)
            pos += n
            counter++
        }
        return out
    }

    fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, keyBits)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    /**
     * Digest de autenticación 01/13. Salida: HMAC(paso1, doubleNonce) || paso1
     * (64 bytes), salvo HiChainLite v2: HMAC(k, doubleNonce) || k.
     * challenge = salida[0..31], firstKey = salida[32..47].
     * [message] es 01 00 (v4: 04 00) para el challenge y 01 10 para verificar
     * la respuesta del reloj.
     */
    fun authDigest(
        lite: Boolean,
        authVersion: Int,
        authAlgo: Int,
        secretKey: ByteArray,
        pin: ByteArray?,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        message: ByteArray
    ): ByteArray {
        val doubleNonce = serverNonce + clientNonce
        if (lite && authVersion == 2) {
            val k = secretKey + message
            return hmacSha256(k, doubleNonce) + k
        }
        val step1: ByteArray = if (!lite) {
            hmacSha256(digestSecret(authVersion) + message, doubleNonce)
        } else {
            val pinBytes = requireNotNull(pin) { "HiChainLite sin PIN" }
            val secret = xor(digestSecret(authVersion), sha256(pinBytes.toHexLower().toByteArray(Charsets.US_ASCII)).copyOf(16))
            val m = secret + message
            if (authAlgo == 1) {
                pbkdf2Sha256(
                    password = m.toHexLower(),
                    salt = doubleNonce.toHexLower().toByteArray(Charsets.US_ASCII),
                    iterations = 1000,
                    keyBits = 256
                )
            } else {
                hmacSha256(m, doubleNonce)
            }
        }
        return hmacSha256(step1, doubleNonce) + step1
    }

    fun challengeMessage(authVersion: Int): ByteArray =
        if (authVersion == 4) byteArrayOf(4, 0) else byteArrayOf(1, 0)

    fun responseMessage(): ByteArray = byteArrayOf(1, 0x10)

    /**
     * Clave de bonding derivada de la MAC real (ruta normal). La aritmética
     * replica la semántica de bytes con signo de Java: (h1[i] >> 6) desplaza
     * con extensión de signo antes del & 0xFF final.
     */
    fun bondingKeyFromMac(mac: String, authVersion: Int): ByteArray {
        val (k1Hex, k2Hex) = if (authVersion == 1) {
            "6f756a796d777134636c763933373879" to "6231306a676664397937767375646139"
        } else {
            "558386fc632007aa86493522b86ae25c" to "33079bc57a886d3cf56137096f228000"
        }
        val k1 = k1Hex.hexToBytes()
        val k2 = k2Hex.hexToBytes()
        val mixed = ByteArray(16) { i -> ((k1[i].toInt() shl 4) xor k2[i].toInt()).toByte() }
        val h1 = sha256(mixed)
        val macKey = (mac.replace(":", "").uppercase() + "0000").toByteArray(Charsets.US_ASCII)
        require(macKey.size == 16) { "MAC no válida: $mac" }
        val final = ByteArray(16) { i -> ((h1[i].toInt() shr 6) xor macKey[i].toInt()).toByte() }
        return sha256(final).copyOf(16)
    }

    /** PIN de 01/2C: AES con clave digestSecret(authVersion). */
    fun decryptPin(ciphertext: ByteArray, iv: ByteArray, authVersion: Int, encryptMethod: Int): ByteArray =
        aesDecrypt(digestSecret(authVersion), iv, ciphertext, gcm = encryptMethod == 1)

    /** Sustituye el TLV claro por 7C=01, 7D=IV, 7E=ciphertext. */
    fun encryptPacketTlvs(plainTlv: ByteArray, secretKey: ByteArray, iv: ByteArray, gcm: Boolean): ByteArray =
        encodeTlvByte(0x7C, 1) + encodeTlv(0x7D, iv) +
            encodeTlv(0x7E, aesEncrypt(secretKey, iv, plainTlv, gcm))

    /** Descifra 7E con el IV 7D y devuelve el TLV claro; null si no viene cifrado. */
    fun decryptPacketTlvs(tlvs: List<HuaweiTlv>, secretKey: ByteArray, gcm: Boolean): ByteArray? {
        val marker = tlvs.tag(0x7C) ?: return null
        if (marker.intBe() != 1L) return null
        val iv = tlvs.tag(0x7D)?.value ?: return null
        val ciphertext = tlvs.tag(0x7E)?.value ?: return null
        return aesDecrypt(secretKey, iv, ciphertext, gcm)
    }
}

/**
 * IV de paquetes tras autenticar: tipo de soporte 4 = aleatorio 16; si no,
 * aleatorio 12 || contador BE32 (anterior+1, wrap 0xFFFFFFFF -> 1; semilla de
 * BondParams, HiChain parte de 0).
 */
class HuaweiIvGenerator(
    private val deviceSupportType: Int?,
    seedCounter: Long,
    private val random: SecureRandom = SecureRandom()
) {
    private var counter: Long = seedCounter and 0xFFFFFFFFL

    @Synchronized
    fun next(): ByteArray {
        if (deviceSupportType == 4) return ByteArray(16).also { random.nextBytes(it) }
        counter = if (counter == 0xFFFFFFFFL) 1 else counter + 1
        val iv = ByteArray(16)
        random.nextBytes(iv)
        iv[12] = (counter ushr 24).toByte()
        iv[13] = (counter ushr 16).toByte()
        iv[14] = (counter ushr 8).toByte()
        iv[15] = counter.toByte()
        return iv
    }
}

// ------------------------------------------------------------- LinkParams

data class HuaweiLinkParams(
    val protocolVersion: Long?,
    val sliceSize: Int,
    val mtu: Long?,
    val interval: Long?,
    val authVersion: Int,
    val serverNonce: ByteArray,
    val deviceSupportType: Int?,
    val authAlgo: Int,
    val bondState: Long?,
    val encryptMethod: Int
) {
    override fun equals(other: Any?): Boolean =
        other is HuaweiLinkParams && authVersion == other.authVersion &&
            serverNonce.contentEquals(other.serverNonce) && sliceSize == other.sliceSize
    override fun hashCode(): Int = 31 * authVersion + serverNonce.contentHashCode()
}

/** Respuesta 01/01. Tag 05 obligatorio: byte1 authVersion, bytes 2..17 serverNonce. */
fun parseLinkParams(tlvs: List<HuaweiTlv>): HuaweiLinkParams? {
    val tag05 = tlvs.tag(0x05)?.value ?: return null
    if (tag05.size < 17) return null
    return HuaweiLinkParams(
        protocolVersion = tlvs.intValue(0x01),
        sliceSize = tlvs.intValue(0x02)?.toInt()?.takeIf { it > 0 } ?: HuaweiFrames.DEFAULT_SLICE_SIZE,
        mtu = tlvs.intValue(0x03),
        interval = tlvs.intValue(0x04),
        authVersion = tag05[0].toInt() and 0xFF,
        serverNonce = tag05.copyOfRange(1, 17),
        deviceSupportType = tlvs.intValue(0x07)?.toInt(),
        authAlgo = tlvs.intValue(0x08)?.toInt() ?: 0,
        bondState = tlvs.intValue(0x09),
        encryptMethod = tlvs.intValue(0x0C)?.toInt() ?: 0
    )
}

/**
 * authType de la respuesta SecurityNegotiation 01/33: tag01==1 -> 0x186A0;
 * tag01==4 -> pw=4; tag02 presente -> ese byte (^4 si pw); tag7F sobrescribe.
 */
fun parseAuthType(tlvs: List<HuaweiTlv>): Int {
    var authType = 0
    var pw = 0
    when (tlvs.intValue(0x01)) {
        1L -> authType = 0x186A0
        4L -> pw = 4
    }
    tlvs.tag(0x02)?.value?.firstOrNull()?.let { authType = (it.toInt() and 0xFF) xor pw }
    tlvs.intValue(0x7F)?.let { authType = it.toInt() }
    return authType
}

enum class HuaweiAuthPath { HICHAIN, HICHAIN_LITE, NORMAL }

/** Despacho de autenticación según deviceSupportType/authType. */
fun decideAuthPath(deviceSupportType: Int?, authType: Int?): HuaweiAuthPath {
    if (deviceSupportType == null || deviceSupportType !in 1..4) return HuaweiAuthPath.NORMAL
    return when (authType) {
        0x186A0, 5, 6 -> HuaweiAuthPath.HICHAIN
        1, 2 -> HuaweiAuthPath.HICHAIN_LITE
        // authType no documentado: se intenta la ruta normal (authkey + bonding).
        else -> HuaweiAuthPath.NORMAL
    }
}

// ------------------------------------------------------------------ Fitness

data class HuaweiFitnessTotals(val steps: Long, val kcal: Long, val distanceMeters: Long)

/** Respuesta 07/03: 81{83{05 pasos i32, 06 kcal i16, 07 distancia m i32} repetido}, sumando. */
fun parseFitnessTotals(tlvs: List<HuaweiTlv>): HuaweiFitnessTotals {
    var steps = 0L
    var kcal = 0L
    var distance = 0L
    fun consume83(children: List<HuaweiTlv>) {
        steps += children.signedValue(0x05) ?: 0
        kcal += children.signedValue(0x06) ?: 0
        distance += children.signedValue(0x07) ?: 0
    }
    for (tlv in tlvs) {
        when (tlv.tag) {
            0x81 -> tlv.children?.filter { it.tag == 0x83 }?.forEach { it.children?.let(::consume83) }
            0x83 -> tlv.children?.let(::consume83)
        }
    }
    return HuaweiFitnessTotals(steps, kcal, distance)
}

/** Respuesta 07/0A: 81{02 count i16} = número de páginas de muestras. */
fun parseFitnessPageCount(tlvs: List<HuaweiTlv>): Int =
    tlvs.tag(0x81)?.children?.signedValue(0x02)?.toInt() ?: 0

data class HuaweiFitnessSample(
    val timestampEpochSec: Long,
    val stepsPerMin: Int? = null,
    val kcalPerMin: Int? = null,
    val distancePerMin: Int? = null,
    val heartRateBpm: Int? = null,
    val spo2Percent: Int? = null,
    val restingHeartRateBpm: Int? = null
)

/** Respuesta 07/0B: 81{02 index, 03 baseTs i32, 84{05 offsetMin u8, 06 data} repetido}. */
fun parseFitnessSamples(tlvs: List<HuaweiTlv>): List<HuaweiFitnessSample> {
    val out = mutableListOf<HuaweiFitnessSample>()
    for (container in tlvs.filter { it.tag == 0x81 }) {
        val children = container.children ?: continue
        val baseTs = children.signedValue(0x03) ?: continue
        for (entry in children.filter { it.tag == 0x84 }) {
            val fields = entry.children ?: continue
            val offsetMin = fields.intValue(0x05)?.toInt() ?: continue
            val data = fields.tag(0x06)?.value ?: continue
            parseMinuteData(data, baseTs + 60L * offsetMin)?.let { out += it }
        }
    }
    return out.sortedBy { it.timestampEpochSec }
}

/**
 * data: bitmap1, si &0x80 bitmap2; valores en orden de bit creciente, BE.
 * bitmap1: 01 desc. i16, 02 pasos/min i16, 04 kcal/min i16, 08 dist/min i16,
 * 10 desc. i16, 20 desc. u8, 40 FC u8. bitmap2 u8: 01 SpO2, 02 FC reposo.
 */
fun parseMinuteData(data: ByteArray, timestampEpochSec: Long): HuaweiFitnessSample? {
    if (data.isEmpty()) return null
    val cursor = BeCursor(data)
    val bitmap1 = cursor.u8() ?: return null
    val bitmap2 = if (bitmap1 and 0x80 != 0) cursor.u8() ?: return null else 0
    var steps: Int? = null
    var kcal: Int? = null
    var distance: Int? = null
    var heartRate: Int? = null
    var spo2: Int? = null
    var resting: Int? = null
    // (bit, tamaño) en orden creciente; tamaño -1 = u8, -2 = i16.
    val fields1 = listOf(0x01 to -2, 0x02 to -2, 0x04 to -2, 0x08 to -2, 0x10 to -2, 0x20 to -1, 0x40 to -1)
    for ((bit, kind) in fields1) {
        if (bitmap1 and bit == 0) continue
        val value = if (kind == -2) cursor.i16() else cursor.u8()
        if (value == null) break
        when (bit) {
            0x02 -> steps = value
            0x04 -> kcal = value
            0x08 -> distance = value
            0x40 -> heartRate = value
        }
    }
    for (bit in listOf(0x01, 0x02)) {
        if (bitmap2 and bit == 0) continue
        val value = cursor.u8() ?: break
        if (bit == 0x01) spo2 = value else resting = value
    }
    return HuaweiFitnessSample(timestampEpochSec, steps, kcal, distance, heartRate, spo2, resting)
}

/** Lector big-endian con límites; devuelve null si no quedan bytes. */
internal class BeCursor(private val bytes: ByteArray) {
    var pos = 0
        private set
    val remaining: Int get() = bytes.size - pos

    fun u8(): Int? = if (remaining >= 1) bytes[pos++].toInt() and 0xFF else null
    fun i16(): Int? {
        if (remaining < 2) return null
        val v = ((bytes[pos].toInt() and 0xFF) shl 8) or (bytes[pos + 1].toInt() and 0xFF)
        pos += 2
        return v.toShort().toInt()
    }
    fun u16(): Int? = i16()?.and(0xFFFF)
    fun i32(): Int? {
        if (remaining < 4) return null
        var v = 0
        repeat(4) { v = (v shl 8) or (bytes[pos++].toInt() and 0xFF) }
        return v
    }
    fun bytes(n: Int): ByteArray? {
        if (n < 0 || remaining < n) return null
        val out = bytes.copyOfRange(pos, pos + n)
        pos += n
        return out
    }
    fun skip(n: Int): Boolean {
        if (n < 0 || remaining < n) return false
        pos += n
        return true
    }
}

// ------------------------------------------------------------------ Workout

/** Respuesta 17/15: tag01 int, bit 0x02 = newSteps. */
fun parseWorkoutNewSteps(tlvs: List<HuaweiTlv>): Boolean =
    ((tlvs.intValue(0x01) ?: 0) and 0x02L) != 0L

data class HuaweiWorkoutListEntry(
    val number: Int,
    val dataCount: Int,
    val paceCount: Int,
    val segments: Int,
    val spo2Count: Int,
    val sections: Int,
    val trajectories: Int
)

/** Respuesta 17/07: 81{02 count, 85{06 number,07 data,08 pace,09 seg,0C spO2,0D sec,0E traj} repetido}. */
fun parseWorkoutList(tlvs: List<HuaweiTlv>): List<HuaweiWorkoutListEntry> {
    val out = mutableListOf<HuaweiWorkoutListEntry>()
    for (container in tlvs.filter { it.tag == 0x81 }) {
        val children = container.children ?: continue
        for (entry in children.filter { it.tag == 0x85 }) {
            val f = entry.children ?: continue
            val number = f.signedValue(0x06)?.toInt() ?: continue
            val dataCount = f.signedValue(0x07)?.toInt() ?: 0
            if (number == 0 && dataCount == 0) continue
            out += HuaweiWorkoutListEntry(
                number = number,
                dataCount = dataCount,
                paceCount = f.signedValue(0x08)?.toInt() ?: 0,
                segments = f.signedValue(0x09)?.toInt() ?: 0,
                spo2Count = f.signedValue(0x0C)?.toInt() ?: 0,
                sections = f.signedValue(0x0D)?.toInt() ?: 0,
                trajectories = f.intValue(0x0E)?.toInt() ?: 0
            )
        }
    }
    return out
}

data class HuaweiWorkoutTotals(
    val number: Int,
    val status: Long?,
    val startEpochSec: Long?,
    val endEpochSec: Long?,
    val kcal: Long?,
    val distanceMeters: Long?,
    val steps: Long?,
    val totalTimeSec: Long?,
    val durationSec: Long?,
    val elevationGainM: Double?,
    val elevationLossM: Double?,
    val heartRateMin: Int?,
    val heartRateMax: Int?,
    val type: Int?,
    val vo2Max: Double?,
    val aerobicEffect: Double?
)

/** Respuesta 17/08: 81{02 number,03 status,04 start,05 end,06 kcal,07 dist m,08 pasos,09 totalTime s,12 duration,0B elev/10,1B pérdida/10,0C FCmin/max,14 tipo,10 maxMET,0E efecto/10}. */
fun parseWorkoutTotals(tlvs: List<HuaweiTlv>): HuaweiWorkoutTotals? {
    val f = tlvs.tag(0x81)?.children ?: return null
    val hrBytes = f.tag(0x0C)?.value
    return HuaweiWorkoutTotals(
        number = f.signedValue(0x02)?.toInt() ?: return null,
        status = f.signedValue(0x03),
        startEpochSec = f.signedValue(0x04),
        endEpochSec = f.signedValue(0x05),
        kcal = f.signedValue(0x06),
        distanceMeters = f.signedValue(0x07),
        steps = f.signedValue(0x08),
        totalTimeSec = f.signedValue(0x09),
        durationSec = f.signedValue(0x12),
        elevationGainM = f.signedValue(0x0B)?.div(10.0),
        elevationLossM = f.signedValue(0x1B)?.div(10.0),
        heartRateMin = hrBytes?.getOrNull(0)?.toInt()?.and(0xFF),
        heartRateMax = hrBytes?.getOrNull(1)?.toInt()?.and(0xFF),
        type = f.intValue(0x14)?.toInt(),
        vo2Max = f.signedValue(0x10)?.let { it * 3.5 / 65536.0 },
        aerobicEffect = f.signedValue(0x0E)?.div(10.0)
    )
}

data class HuaweiWorkoutSample(
    val timestampEpochSec: Long,
    val heartRateBpm: Int? = null,
    val speedMps: Double? = null,
    val stepRate: Int? = null,
    val swolf: Int? = null,
    val strokeRate: Int? = null,
    val altitudeM: Double? = null,
    val kcal: Int? = null,
    val jumps: Int? = null,
    val power: Int? = null,
    val cadence: Int? = null,
    val strideCm: Int? = null,
    val groundContactMs: Int? = null,
    val spo2Percent: Int? = null
)

// Tamaños por bit del registro de muestras 17/0A (bit6 = bloque interno).
private val WORKOUT_RECORD_SIZES = intArrayOf(1, 2, 1, 2, 2, 4, -1, 2, 2, 2)

// Tamaños por bit del bloque interno (innerBitmap).
private val WORKOUT_INNER_SIZES = intArrayOf(2, 2, 2, 1, 2, 1, 1, 1, 1, 2, 2, 1, 2, 2, 2, 2, 1, 1, 1, 2, 2, 1, 2)

/**
 * Respuesta 17/0A: 81{02 number,03 page,04 header14,05 raw,08 innerLen,09 innerBitmap}.
 * Header BE: workout i16, dataIndex i16, timestamp i32, interval u8,
 * dataCount i16, dataLength u8, bitmap i16. ts = timestamp + interval*k.
 * Registro por bits de bitmap: 0 FC u8, 1 velocidad i16/10 m/s, 2 stepRate u8,
 * 3 SWOLF, 4 ritmo brazada, 5 altitud i32/10, 6 interno, 7 kcal, 8 saltos, 9 potencia.
 * Interno: bit0 cadencia i16, bit1 zancada cm i16, bit2 contacto ms i16, bit18 SpO2 u8.
 */
fun parseWorkoutSamples(tlvs: List<HuaweiTlv>): List<HuaweiWorkoutSample> {
    val f = tlvs.tag(0x81)?.children ?: return emptyList()
    val header = f.tag(0x04)?.value ?: return emptyList()
    if (header.size < 14) return emptyList()
    val raw = f.tag(0x05)?.value ?: return emptyList()
    val innerLen = f.intValue(0x08)?.toInt() ?: 0
    val innerBitmap = f.intValue(0x09)?.toInt() ?: 0

    val h = BeCursor(header)
    h.i16() // workout number
    h.i16() // dataIndex
    val timestamp = h.i32()?.toLong() ?: return emptyList()
    val interval = h.u8() ?: return emptyList()
    val dataCount = h.i16() ?: return emptyList()
    val dataLength = h.u8() ?: return emptyList()
    val bitmap = h.u16() ?: return emptyList()
    if (dataCount <= 0 || dataLength <= 0) return emptyList()

    val out = mutableListOf<HuaweiWorkoutSample>()
    for (k in 0 until dataCount) {
        val start = k * dataLength
        if (start + dataLength > raw.size) break
        val cursor = BeCursor(raw.copyOfRange(start, start + dataLength))
        var heartRate: Int? = null
        var speed: Double? = null
        var stepRate: Int? = null
        var swolf: Int? = null
        var strokeRate: Int? = null
        var altitude: Double? = null
        var kcal: Int? = null
        var jumps: Int? = null
        var power: Int? = null
        var cadence: Int? = null
        var stride: Int? = null
        var contact: Int? = null
        var spo2: Int? = null
        for (bit in WORKOUT_RECORD_SIZES.indices) {
            if (bitmap and (1 shl bit) == 0) continue
            when (bit) {
                0 -> heartRate = cursor.u8()
                1 -> speed = cursor.i16()?.div(10.0)
                2 -> stepRate = cursor.u8()
                3 -> swolf = cursor.i16()
                4 -> strokeRate = cursor.i16()
                5 -> altitude = cursor.i32()?.div(10.0)
                6 -> {
                    val inner = cursor.bytes(innerLen)
                    if (inner != null) {
                        val ic = BeCursor(inner)
                        for (innerBit in WORKOUT_INNER_SIZES.indices) {
                            if (innerBitmap and (1 shl innerBit) == 0) continue
                            val size = WORKOUT_INNER_SIZES[innerBit]
                            val value = when (size) {
                                1 -> ic.u8()
                                2 -> ic.i16()
                                else -> { ic.skip(size); null }
                            } ?: break
                            when (innerBit) {
                                0 -> cadence = value
                                1 -> stride = value
                                2 -> contact = value
                                18 -> spo2 = value
                            }
                        }
                    }
                }
                7 -> kcal = cursor.i16()
                8 -> jumps = cursor.i16()
                9 -> power = cursor.i16()
            }
        }
        out += HuaweiWorkoutSample(
            timestampEpochSec = timestamp + interval.toLong() * k,
            heartRateBpm = heartRate,
            speedMps = speed,
            stepRate = stepRate,
            swolf = swolf,
            strokeRate = strokeRate,
            altitudeM = altitude,
            kcal = kcal,
            jumps = jumps,
            power = power,
            cadence = cadence,
            strideCm = stride,
            groundContactMs = contact,
            spo2Percent = spo2
        )
    }
    return out
}

data class HuaweiPacePoint(
    val distanceKm: Int?,
    val type: Long?,
    val paceSecPerKm: Long?,
    val pointIndex: Long?,
    val correction: Long?
)

/** Respuesta 17/0C: 81{83{04 distancia km i16,05 tipo,06 ritmo s/km i32,07 pointIndex,09 correction} repetido}. */
fun parseWorkoutPace(tlvs: List<HuaweiTlv>): List<HuaweiPacePoint> {
    val out = mutableListOf<HuaweiPacePoint>()
    for (container in tlvs.filter { it.tag == 0x81 }) {
        val children = container.children ?: continue
        for (entry in children.filter { it.tag == 0x83 }) {
            val f = entry.children ?: continue
            out += HuaweiPacePoint(
                distanceKm = f.signedValue(0x04)?.toInt(),
                type = f.signedValue(0x05),
                paceSecPerKm = f.signedValue(0x06),
                pointIndex = f.signedValue(0x07),
                correction = f.signedValue(0x09)
            )
        }
    }
    return out
}

// ---------------------------------------------------------------------- GPS

data class HuaweiGpsPoint(
    val timestampEpochSec: Long,
    val latitude: Double,
    val longitude: Double,
    /** Altitud cruda del registro (i16) si el archivo la trae; escala no verificada. */
    val altitudeRaw: Int?,
    val paused: Boolean
)

data class HuaweiGpsTrack(
    val startEpochSec: Long,
    val latitudeStart: Double,
    val longitudeStart: Double,
    val altitudeStart: Double?,
    val points: List<HuaweiGpsPoint>
)

/**
 * Parser del .bin GPS de workout (la descarga del archivo es fase siguiente).
 * Little-endian: saltar 0x20, fileType u8; si (fileType&3)!=3: ts i32,
 * lonStart f64, latStart f64, header 62; si ==3 además altStart f64, header 70.
 * Registros 15B (19B con altitud): timeDelta i16, desconocido i16,
 * lonDelta f32 m, latDelta f32 m, u8, u8, pause u8 [+alt i16, desconocido i16].
 */
fun parseGpsBin(bytes: ByteArray): HuaweiGpsTrack? {
    if (bytes.size < 0x21) return null
    val fileType = bytes[0x20].toInt() and 0xFF
    val withAltitude = (fileType and 3) == 3
    val headerSize = if (withAltitude) 70 else 62
    if (bytes.size < headerSize) return null
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    buffer.position(0x21)
    val startTs = buffer.int.toLong()
    val lonStart = buffer.double
    val latStart = buffer.double
    val altStart = if (withAltitude) buffer.double else null

    val recordSize = if (withAltitude) 19 else 15
    val earthR = 6378245.0
    val k = PI / 180.0
    var t = startTs
    var sumLon = 0.0
    var sumLat = 0.0
    val points = mutableListOf<HuaweiGpsPoint>()
    var offset = headerSize
    while (offset + recordSize <= bytes.size) {
        buffer.position(offset)
        val timeDelta = buffer.short.toInt()
        buffer.short // desconocido
        val lonDelta = buffer.float
        val latDelta = buffer.float
        buffer.get() // desconocido
        buffer.get() // desconocido
        val pause = buffer.get().toInt() and 0xFF
        val altitudeRaw = if (withAltitude) {
            val alt = buffer.short.toInt()
            buffer.short // desconocido
            alt
        } else null
        t += timeDelta
        sumLon += lonDelta
        sumLat += latDelta
        val lat = latStart + sumLat / (earthR * k)
        val lon = lonStart + sumLon / (earthR * cos(latStart * k) * k)
        points += HuaweiGpsPoint(t, lat, lon, altitudeRaw, pause != 0)
        offset += recordSize
    }
    return HuaweiGpsTrack(startTs, latStart, lonStart, altStart, points)
}

// ------------------------------------------------------------------ HiChain

/**
 * HiChain (01/28): TLV 01=JSON, 02=operationCode, 03=requestId BE64 epoch ms.
 * op1 = auth (solo primera conexión, confirmación en el reloj),
 * op2 = bind (siempre). Binarios del payload como hex minúsculas.
 */
object HuaweiHiChain {
    const val GROUP_ID = "7B0BC0CBCE474F6C238D9661C63400B797B166EA7849B3A370FC73A9A236E989"
    const val OP_AUTH = 1
    const val OP_BIND = 2

    fun jsonString(value: String): String = "\"" + escape(value) + "\""

    fun escape(value: String): String = buildString {
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }

    /**
     * Envelope HiChain. [payloadFields] son pares clave -> valor JSON ya
     * codificado (usa [jsonString] para strings, números tal cual).
     * op2 lleva message |= 0x10 e isDeviceLevel=false; op1 lleva requestId
     * string, grupo health y peerDeviceId/connDeviceId = fakeAndroidId.
     */
    fun envelope(
        operation: Int,
        message: Int,
        requestIdMs: Long,
        fakeAndroidId: String,
        payloadFields: List<Pair<String, String>>
    ): String {
        val payload = buildString {
            append("{\"version\":{\"minVersion\":\"1.0.0\",\"currentVersion\":\"2.0.16\"}")
            for ((key, value) in payloadFields) {
                append(",").append(jsonString(key)).append(":").append(value)
            }
            append("}")
        }
        return if (operation == OP_AUTH) {
            "{\"authForm\":0,\"requestId\":${jsonString(requestIdMs.toString())}," +
                "\"groupId\":${jsonString(GROUP_ID)},\"groupName\":\"health_group_name\"," +
                "\"groupOp\":2,\"groupType\":256," +
                "\"peerDeviceId\":${jsonString(fakeAndroidId)}," +
                "\"connDeviceId\":${jsonString(fakeAndroidId)}," +
                "\"appId\":\"com.huawei.health\",\"ownerName\":\"\"," +
                "\"payload\":$payload,\"groupAndModuleVersion\":\"2.0.1\",\"message\":$message}"
        } else {
            "{\"authForm\":0,\"isDeviceLevel\":false,\"payload\":$payload," +
                "\"groupAndModuleVersion\":\"2.0.1\",\"message\":${message or 0x10}}"
        }
    }

    /** Extrae un campo string del JSON (payload anidado incluido); null si no está. */
    fun stringField(json: String, key: String): String? =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1)

    /** Extrae un campo numérico entero del JSON; null si no está. */
    fun longField(json: String, key: String): Long? =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*(-?\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()

    /** errorCode != 0 en el payload aborta el flujo HiChain. */
    fun errorCode(json: String): Long = longField(json, "errorCode") ?: 0L
}
