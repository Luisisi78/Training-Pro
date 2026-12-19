package com.athleteperformancelab.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

/** Cliente Huawei clean-room: tramas/TLV/cripto/parsers con datos sintéticos según spec. */
class HuaweiProtocolTest {

    @Test fun tlvVarintLengthRoundtrip() {
        val value = ByteArray(200) { (it and 0xFF).toByte() }
        val encoded = encodeTlv(0x01, value)
        // 200 = 0x81 0x48 en varint 7-bit BE.
        assertEquals(0x81.toByte(), encoded[1])
        assertEquals(0x48.toByte(), encoded[2])
        val parsed = HuaweiPacketDecoder.parseTlvs(encoded)!!
        assertEquals(1, parsed.size)
        assertArrayEquals(value, parsed[0].value)
        assertEquals(0, HuaweiPacketDecoder.parseTlvs(encodeTlvEmpty(0x81))!![0].value.size)
    }

    @Test fun singleFrameDecodesWithCrc() {
        val tlv = encodeTlvByte(0x01, 7) + encodeTlvAscii(0x02, "hola")
        val frames = HuaweiFrames.encode(0x07, 0x03, tlv, 0xF4)
        assertEquals(1, frames.size)
        val decoded = HuaweiPacketDecoder.decode(frames[0])
        assertTrue(decoded.crcOk)
        assertEquals(0, decoded.slice)
        assertEquals(0x07, decoded.serviceId)
        assertEquals(0x03, decoded.commandId)
        assertEquals(7L, decoded.tlvs.intValue(0x01))
        assertEquals("hola", decoded.tlvs.tag(0x02)!!.value.toString(Charsets.US_ASCII))
    }

    @Test fun slicedFramesReassemble() {
        val bigValue = ByteArray(600) { (it % 251).toByte() }
        val tlv = encodeTlv(0x01, bigValue)
        val frames = HuaweiFrames.encode(0x01, 0x28, tlv, 0xF4)
        assertTrue(frames.size >= 3)
        assertTrue(frames.all { it.size <= 0xF4 })
        assertEquals(1, frames.first()[3].toInt())
        assertEquals(3, frames.last()[3].toInt())
        // flag contador 0,1,2...
        frames.forEachIndexed { index, frame -> assertEquals(index, frame[4].toInt() and 0xFF) }
        val reassembler = HuaweiReassembler()
        var whole: HuaweiFrame? = null
        for (frame in frames) {
            val decoded = HuaweiPacketDecoder.decode(frame)
            assertTrue(decoded.crcOk)
            whole = reassembler.feed(frame)
        }
        assertEquals(0x01, whole!!.serviceId)
        assertEquals(0x28, whole.commandId)
        assertArrayEquals(bigValue, whole.tlvs.tag(0x01)!!.value)
    }

    @Test fun aesPacketRoundtripGcmAndCbc() {
        val plain = encodeTlvByte(0x01, 42) + encodeTlvAscii(0x02, "fitness")
        val key16 = ByteArray(16) { it.toByte() }
        val key32 = ByteArray(32) { it.toByte() }
        val iv = ByteArray(16) { (it + 9).toByte() }
        for ((key, gcm) in listOf(key16 to false, key16 to true, key32 to true)) {
            val wrapped = HuaweiCrypto.encryptPacketTlvs(plain, key, iv, gcm)
            val tlvs = HuaweiPacketDecoder.parseTlvs(wrapped)!!
            assertEquals(1L, tlvs.intValue(0x7C))
            assertArrayEquals(iv, tlvs.tag(0x7D)!!.value)
            assertArrayEquals(plain, HuaweiCrypto.decryptPacketTlvs(tlvs, key, gcm))
        }
        assertNull(HuaweiCrypto.decryptPacketTlvs(
            HuaweiPacketDecoder.parseTlvs(plain)!!, key16, false))
    }

    @Test fun hkdfRfc5869Vector() {
        val okm = HuaweiCrypto.hkdfSha256(
            ikm = ByteArray(22) { 0x0B },
            salt = ByteArray(13) { it.toByte() },
            info = ByteArray(10) { (0xF0 + it).toByte() },
            length = 42
        )
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            okm.toHexLower()
        )
    }

    @Test fun pbkdf2Vector() {
        val derived = HuaweiCrypto.pbkdf2Sha256("password", "salt".toByteArray(), 1000, 256)
        assertEquals("632c2812e46d4604102ba7618e9d6d7d2f8128f6266b4a03264d2a0460b7dcb3", derived.toHexLower())
    }

    @Test fun authDigestVectors() {
        val serverNonce = ByteArray(16) { it.toByte() }
        val clientNonce = ByteArray(16) { (16 + it).toByte() }
        val msg = byteArrayOf(1, 0)
        // Normal v1.
        assertEquals(
            "1d9205858f993a450c15f861245daadad5d280f15cb4b9bbd9815f1cb11d2feace6" +
                "bc3b801b125d7f0c2d0c447ea7f50092931fde884cc7aa970582e134b2a7e",
            HuaweiCrypto.authDigest(false, 1, 0, ByteArray(16), null, serverNonce, clientNonce, msg).toHexLower()
        )
        // Lite v2: salida HMAC(k, doubleNonce) || k.
        assertEquals(
            "7fe3ffcbddc52c793807548e45a1076bc234cb53dea72f03b65d405812b28ef4" +
                "000102030405060708090a0b0c0d0e0f0100",
            HuaweiCrypto.authDigest(true, 2, 0, ByteArray(16) { it.toByte() }, null,
                serverNonce, clientNonce, msg).toHexLower()
        )
        // Lite v1 authAlgo 0 (HMAC) y 1 (PBKDF2), PIN "123456".
        val pin = "123456".toByteArray(Charsets.US_ASCII)
        assertEquals(
            "7fed798ae1937ec069a66f571adb31a9021785b45b069cd82a0879fcec7bbe3" +
                "e5961c58d0414b3b1af242ae9fa8e61e0e281efa4961bfb96634de86d853aaf30",
            HuaweiCrypto.authDigest(true, 1, 0, ByteArray(16), pin, serverNonce, clientNonce, msg).toHexLower()
        )
        assertEquals(
            "707077519e199414bd7aee27f04f12e5e9e9444aa45fa13198c353a278989595" +
                "f2b8fd147bf7e40e3af0b53e0da9fc2605ea4e314c6f4c1cf48c1f6b79670c28",
            HuaweiCrypto.authDigest(true, 1, 1, ByteArray(16), pin, serverNonce, clientNonce, msg).toHexLower()
        )
    }

    @Test fun bondingKeyFromMacVectors() {
        // Semántica de bytes con signo de Java en (h1[i] >> 6).
        assertEquals("082e13090d65ac6657704b68276f2725",
            HuaweiCrypto.bondingKeyFromMac("AA:BB:CC:DD:EE:FF", 1).toHexLower())
        assertEquals("82dc2deb9b4f0f4dca928ba5bdb0b5c5",
            HuaweiCrypto.bondingKeyFromMac("AA:BB:CC:DD:EE:FF", 2).toHexLower())
    }

    @Test fun pinDecryptRoundtrip() {
        val pin = "123456".toByteArray(Charsets.US_ASCII)
        val iv = ByteArray(16) { (it * 3).toByte() }
        val ciphertext = HuaweiCrypto.aesEncrypt(HuaweiCrypto.digestSecret(1), iv, pin, gcm = false)
        assertArrayEquals(pin, HuaweiCrypto.decryptPin(ciphertext, iv, 1, encryptMethod = 0))
        val gcmCiphertext = HuaweiCrypto.aesEncrypt(HuaweiCrypto.digestSecret(2), iv, pin, gcm = true)
        assertArrayEquals(pin, HuaweiCrypto.decryptPin(gcmCiphertext, iv, 2, encryptMethod = 1))
    }

    @Test fun ivGeneratorCounterWrapAndType4() {
        val gen = HuaweiIvGenerator(2, 0xFFFFFFFEL, SecureRandom(byteArrayOf(1, 2, 3)))
        val first = gen.next()
        assertEquals(0xFF.toByte(), first[12]); assertEquals(0xFF.toByte(), first[15])
        val second = gen.next() // wrap FFFFFFFF -> 1
        assertEquals(0.toByte(), second[12]); assertEquals(1.toByte(), second[15])
        val type4 = HuaweiIvGenerator(4, 0L, SecureRandom(byteArrayOf(9)))
        assertEquals(16, type4.next().size)
    }

    @Test fun linkParamsAndAuthTypeParsing() {
        val nonce = ByteArray(16) { (it + 1).toByte() }
        val tlvs = HuaweiPacketDecoder.parseTlvs(
            encodeTlvInt(0x01, 2, 1) + encodeTlvInt(0x02, 0xF4, 2) +
                encodeTlv(0x05, byteArrayOf(3) + nonce) +
                encodeTlvByte(0x07, 2) + encodeTlvByte(0x08, 1) +
                encodeTlvByte(0x09, 1) + encodeTlvByte(0x0C, 1)
        )!!
        val link = parseLinkParams(tlvs)!!
        assertEquals(3, link.authVersion)
        assertArrayEquals(nonce, link.serverNonce)
        assertEquals(0xF4, link.sliceSize)
        assertEquals(2, link.deviceSupportType)
        assertEquals(1, link.authAlgo)
        assertEquals(1, link.encryptMethod)
        assertNull(parseLinkParams(HuaweiPacketDecoder.parseTlvs(encodeTlvByte(0x01, 1))!!))

        fun authType(bytes: ByteArray) = parseAuthType(HuaweiPacketDecoder.parseTlvs(bytes)!!)
        assertEquals(0x186A0, authType(encodeTlvByte(0x01, 1)))
        assertEquals(7, authType(encodeTlvByte(0x01, 4) + encodeTlvByte(0x02, 3))) // 3 ^ 4
        assertEquals(2, authType(encodeTlvByte(0x02, 2)))
        assertEquals(0x186A0, authType(encodeTlvByte(0x02, 1) + encodeTlvInt(0x7F, 0x186A0, 3)))

        assertEquals(HuaweiAuthPath.HICHAIN, decideAuthPath(2, 0x186A0))
        assertEquals(HuaweiAuthPath.HICHAIN, decideAuthPath(4, 5))
        assertEquals(HuaweiAuthPath.HICHAIN_LITE, decideAuthPath(1, 1))
        assertEquals(HuaweiAuthPath.HICHAIN_LITE, decideAuthPath(3, 2))
        assertEquals(HuaweiAuthPath.NORMAL, decideAuthPath(9, 1))
        assertEquals(HuaweiAuthPath.NORMAL, decideAuthPath(null, null))
    }

    @Test fun fitnessTotalsAndSamplesParsing() {
        val totalsBytes = encodeTlvContainer(0x81,
            encodeTlvContainer(0x83,
                encodeTlvInt(0x05, 1000, 4) + encodeTlvInt(0x06, 50, 2) + encodeTlvInt(0x07, 800, 4)) +
            encodeTlvContainer(0x83,
                encodeTlvInt(0x05, 500, 4) + encodeTlvInt(0x06, 25, 2) + encodeTlvInt(0x07, 400, 4)))
        val totals = parseFitnessTotals(HuaweiPacketDecoder.parseTlvs(totalsBytes)!!)
        assertEquals(1500L, totals.steps)
        assertEquals(75L, totals.kcal)
        assertEquals(1200L, totals.distanceMeters)

        assertEquals(3, parseFitnessPageCount(HuaweiPacketDecoder.parseTlvs(
            encodeTlvContainer(0x81, encodeTlvInt(0x02, 3, 2)))!!))

        // data: bitmap1 0xC2 (bitmap2 + FC + pasos), bitmap2 0x03 (SpO2 + FC reposo);
        // valores en orden de bit: pasos i16=100, FC u8=150, SpO2=98, reposo=55.
        val data = byteArrayOf(0xC2.toByte(), 0x03, 0x00, 100, 150.toByte(), 98, 55)
        val samplesBytes = encodeTlvContainer(0x81,
            encodeTlvInt(0x02, 0, 2) + encodeTlvInt(0x03, 1_700_000_000L, 4) +
                encodeTlvContainer(0x84, encodeTlvByte(0x05, 5) + encodeTlv(0x06, data)))
        val samples = parseFitnessSamples(HuaweiPacketDecoder.parseTlvs(samplesBytes)!!)
        assertEquals(1, samples.size)
        assertEquals(1_700_000_300L, samples[0].timestampEpochSec)
        assertEquals(100, samples[0].stepsPerMin)
        assertEquals(150, samples[0].heartRateBpm)
        assertEquals(98, samples[0].spo2Percent)
        assertEquals(55, samples[0].restingHeartRateBpm)
    }

    @Test fun workoutListTotalsPaceParsing() {
        val listBytes = encodeTlvContainer(0x81,
            encodeTlvInt(0x02, 2, 2) +
            encodeTlvContainer(0x85,
                encodeTlvInt(0x06, 7, 2) + encodeTlvInt(0x07, 360, 2) + encodeTlvInt(0x08, 5, 2) +
                    encodeTlvInt(0x09, 1, 1) + encodeTlvInt(0x0C, 0, 1) + encodeTlvInt(0x0D, 1, 1) +
                    encodeTlvByte(0x0E, 1)) +
            encodeTlvContainer(0x85, encodeTlvInt(0x06, 0, 2) + encodeTlvInt(0x07, 0, 2)))
        val entries = parseWorkoutList(HuaweiPacketDecoder.parseTlvs(listBytes)!!)
        assertEquals(1, entries.size) // number 0 && dataCount 0 ignorado
        assertEquals(7, entries[0].number)
        assertEquals(360, entries[0].dataCount)
        assertEquals(5, entries[0].paceCount)

        assertTrue(parseWorkoutNewSteps(HuaweiPacketDecoder.parseTlvs(encodeTlvByte(0x01, 0x02))!!))
        assertFalse(parseWorkoutNewSteps(HuaweiPacketDecoder.parseTlvs(encodeTlvByte(0x01, 0x01))!!))

        val totalsBytes = encodeTlvContainer(0x81,
            encodeTlvInt(0x02, 7, 2) + encodeTlvInt(0x03, 1, 1) +
                encodeTlvInt(0x04, 1_700_000_000L, 4) + encodeTlvInt(0x05, 1_700_001_800L, 4) +
                encodeTlvInt(0x06, 300, 2) + encodeTlvInt(0x07, 5000, 4) + encodeTlvInt(0x08, 6000, 4) +
                encodeTlvInt(0x09, 1800, 4) + encodeTlvInt(0x12, 1750, 4) +
                encodeTlvInt(0x0B, 123, 2) + encodeTlvInt(0x1B, 45, 2) +
                encodeTlv(0x0C, byteArrayOf(90, 180.toByte())) +
                encodeTlvByte(0x14, 1) + encodeTlvInt(0x10, 1_000_000L, 4) + encodeTlvInt(0x0E, 35, 2))
        val totals = parseWorkoutTotals(HuaweiPacketDecoder.parseTlvs(totalsBytes)!!)!!
        assertEquals(7, totals.number)
        assertEquals(5000L, totals.distanceMeters)
        assertEquals(12.3, totals.elevationGainM!!, 0.001)
        assertEquals(90, totals.heartRateMin)
        assertEquals(180, totals.heartRateMax)
        assertEquals(1, totals.type)
        assertEquals(53.4, totals.vo2Max!!, 0.1)
        assertEquals(3.5, totals.aerobicEffect!!, 0.001)

        val paceBytes = encodeTlvContainer(0x81,
            encodeTlvContainer(0x83,
                encodeTlvInt(0x04, 1, 2) + encodeTlvInt(0x05, 1, 1) +
                    encodeTlvInt(0x06, 330, 4) + encodeTlvInt(0x07, 10, 2) + encodeTlvInt(0x09, 0, 1)))
        val pace = parseWorkoutPace(HuaweiPacketDecoder.parseTlvs(paceBytes)!!)
        assertEquals(1, pace.size)
        assertEquals(330L, pace[0].paceSecPerKm)
    }

    @Test fun workoutSamplesParsing() {
        // Header: workout 7, dataIndex 0, ts, interval 5, dataCount 2,
        // dataLength 10, bitmap bits 0 (FC) + 1 (velocidad) + 6 (interno).
        val header = ByteBuffer.allocate(14).order(ByteOrder.BIG_ENDIAN)
            .putShort(7).putShort(0).putInt(1_700_000_000).put(5)
            .putShort(2).put(10).putShort(0x43).array()
        // Registro: FC u8, velocidad i16/10, interno 7B (cadencia, zancada, contacto, SpO2).
        val record1 = byteArrayOf(150.toByte(), 0x00, 35, 0x00, 180.toByte(), 0x00, 110, 0x00, 240.toByte(), 97)
        val record2 = byteArrayOf(155.toByte(), 0x00, 36, 0x00, 181.toByte(), 0x00, 111, 0x00, 238.toByte(), 96)
        val innerBitmap = (1 shl 0) or (1 shl 1) or (1 shl 2) or (1 shl 18)
        val bytes = encodeTlvContainer(0x81,
            encodeTlvInt(0x02, 7, 2) + encodeTlvInt(0x03, 0, 2) +
                encodeTlv(0x04, header) + encodeTlv(0x05, record1 + record2) +
                encodeTlvInt(0x08, 7, 1) + encodeTlvInt(0x09, innerBitmap.toLong(), 4))
        val samples = parseWorkoutSamples(HuaweiPacketDecoder.parseTlvs(bytes)!!)
        assertEquals(2, samples.size)
        assertEquals(1_700_000_000L, samples[0].timestampEpochSec)
        assertEquals(1_700_000_005L, samples[1].timestampEpochSec)
        assertEquals(150, samples[0].heartRateBpm)
        assertEquals(3.5, samples[0].speedMps!!, 0.001)
        assertEquals(180, samples[0].cadence)
        assertEquals(110, samples[0].strideCm)
        assertEquals(240, samples[0].groundContactMs)
        assertEquals(97, samples[0].spo2Percent)
        assertEquals(155, samples[1].heartRateBpm)
    }

    @Test fun gpsBinParsingWithAndWithoutAltitude() {
        fun build(fileType: Int, headerSize: Int, recordSize: Int): ByteArray {
            val bytes = ByteArray(headerSize + recordSize * 2)
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            bytes[0x20] = fileType.toByte()
            buffer.position(0x21)
            buffer.putInt(1_700_000_000)
            buffer.putDouble(-99.6) // lonStart
            buffer.putDouble(19.3) // latStart
            if (recordSize == 19) buffer.putDouble(2600.0) // altStart
            var offset = headerSize
            repeat(2) { index ->
                buffer.position(offset)
                buffer.putShort(5) // timeDelta
                buffer.putShort(0) // desconocido
                buffer.putFloat(10f) // lonDelta m
                buffer.putFloat(20f) // latDelta m
                buffer.put(0); buffer.put(0)
                buffer.put((if (index == 1) 1 else 0).toByte()) // pause
                if (recordSize == 19) {
                    buffer.putShort(5) // alt
                    buffer.putShort(0)
                }
                offset += recordSize
            }
            return bytes
        }
        val withAlt = parseGpsBin(build(3, 70, 19))!!
        assertEquals(2, withAlt.points.size)
        assertEquals(1_700_000_005L, withAlt.points[0].timestampEpochSec)
        assertTrue(withAlt.points[0].latitude > 19.3)
        assertTrue(withAlt.points[0].longitude > -99.6)
        assertEquals(5, withAlt.points[0].altitudeRaw)
        assertFalse(withAlt.points[0].paused)
        assertTrue(withAlt.points[1].paused)
        assertEquals(2600.0, withAlt.altitudeStart!!, 0.001)

        val withoutAlt = parseGpsBin(build(0, 62, 15))!!
        assertEquals(2, withoutAlt.points.size)
        assertNull(withoutAlt.points[0].altitudeRaw)
        assertNull(parseGpsBin(ByteArray(10)))
    }

    @Test fun hiChainEnvelopeAndJsonExtraction() {
        val fakeId = "0123456789abcdef0123456789abcdef"
        val auth = HuaweiHiChain.envelope(
            HuaweiHiChain.OP_AUTH, 1, 1_700_000_000_000L, fakeId,
            listOf("isoSalt" to HuaweiHiChain.jsonString("abcd"), "peerUserType" to "0")
        )
        assertTrue(auth.contains(HuaweiHiChain.GROUP_ID))
        assertTrue(auth.contains("\"message\":1"))
        assertTrue(auth.contains("\"requestId\":\"1700000000000\""))
        assertTrue(auth.contains("\"peerDeviceId\":\"$fakeId\""))
        assertEquals("abcd", HuaweiHiChain.stringField(auth, "isoSalt"))
        assertEquals(0L, HuaweiHiChain.longField(auth, "peerUserType"))
        assertEquals(0L, HuaweiHiChain.errorCode(auth))
        assertEquals(7L, HuaweiHiChain.errorCode("{\"payload\":{\"errorCode\":7}}"))

        val bind = HuaweiHiChain.envelope(
            HuaweiHiChain.OP_BIND, 1, 1_700_000_000_000L, fakeId,
            listOf("keyLength" to "32")
        )
        assertTrue(bind.contains("\"message\":17")) // 1 | 0x10
        assertTrue(bind.contains("\"isDeviceLevel\":false"))
    }
}
