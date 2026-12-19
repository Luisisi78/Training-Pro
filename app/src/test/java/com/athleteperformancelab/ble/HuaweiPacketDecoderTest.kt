package com.athleteperformancelab.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tramas reales del sniffing del Huawei Watch Fit de Lis (2026-12-18). */
class HuaweiPacketDecoderTest {
    private fun hex(s: String): ByteArray =
        s.trim().split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun clearMusicFrame() {
        val f = HuaweiPacketDecoder.decode(hex("5A 00 06 00 25 03 01 01 64 DA 86"))
        assertTrue(f.crcOk)
        assertEquals(0, f.slice)
        assertEquals(0x25, f.serviceId)
        assertEquals(0x03, f.commandId)
        assertFalse(f.encrypted)
        assertEquals(100L, f.tlvs.single().intBe())
        assertTrue(f.describe().contains("MusicControl"))
    }

    @Test fun encryptedWorkoutFrameMarkedNotInterpreted() {
        val f = HuaweiPacketDecoder.decode(hex(
            "5A 00 4A 00 17 0A 7C 01 01 7D 10 3F 07 7E 1C A4 52 00 F4 B6 D7 27 EC DD 33 11 FA " +
            "7E 30 9A B5 66 3F B0 7A 74 62 DC C9 67 E2 83 85 36 19 30 AC D6 41 B7 98 75 7E 5E " +
            "B6 09 C4 20 97 0F F0 32 1D 88 5F 75 AD F2 7C 2D 92 7D AE 88 70 46 F4 FA 9B"))
        assertTrue(f.crcOk)
        assertEquals(0x17, f.serviceId)
        assertEquals(0x0A, f.commandId)
        assertTrue(f.encrypted)
        assertEquals(16, f.tlvs.first { it.tag == 0x7D }.value.size)
        assertEquals(48, f.tlvs.first { it.tag == 0x7E }.value.size)
        assertTrue(f.describe().contains("Workout"))
        assertTrue(f.describe().contains("no interpretable"))
    }

    @Test fun clearFileDownloadNestedGpsPdr() {
        val f = HuaweiPacketDecoder.decode(hex(
            "5A 00 25 00 0A 01 8B 20 8C 1E 09 02 00 42 0D 15 36 36 5F 67 70 73 2E 62 69 6E 3B " +
            "36 36 5F 70 64 72 2E 62 69 6E 0E 01 01 15 01"))
        assertTrue(f.crcOk)
        assertEquals(0x0A, f.serviceId)
        assertFalse(f.encrypted)
        val text = f.describe()
        assertTrue(text.contains("66_gps.bin;66_pdr.bin"))
        assertTrue(text.contains("09=66"))
    }

    @Test fun clearFileParameters() {
        val f = HuaweiPacketDecoder.decode(hex(
            "5A 00 19 00 0A 02 01 05 31 2E 30 2E 30 02 01 01 03 02 00 DC 04 02 08 AC 05 02 27 10 E0 9E"))
        assertTrue(f.crcOk)
        val text = f.describe()
        assertTrue(text.contains("1.0.0"))
        assertTrue(text.contains("03=220"))
        assertTrue(text.contains("05=10000"))
    }

    @Test fun slicedFitnessDataReassembles() {
        val reassembler = HuaweiReassembler()
        val first = reassembler.feed(hex(
            "5A 00 71 01 00 07 03 7C 01 01 7D 10 DB 48 96 5C DD AF D6 ED 96 FF 12 57 B4 09 BB 57 " +
            "7E 81 30 F1 FF CD F2 0F 02 6E 2B AB 08 48 44 62 56 76 B3 7B 4D E3 53 CF 86 C9 C6 78 " +
            "01 72 F0 92 FA A1 9E 76 5E 19 5E F0 E2 E7 94 4B A0 A8 A3 88 99 32 90 10 90 AA 45 9B " +
            "2E D1 64 57 ED 4A 93 A9 90 37 AB 24 AC F3 87 5F D3 38 11 0D E9 E1 F1 68 88 B0 C2 3D " +
            "B8 08 4A B1 CF E9"))
        assertEquals(1, first.slice)
        assertEquals(0x07, first.serviceId)
        val whole = reassembler.feed(hex(
            "5A 00 5D 03 01 C8 BD C1 2D DF 08 C5 68 D1 AB BF 84 2A 36 0C 76 FB C7 08 56 81 9E 6E " +
            "AD E7 CD 90 28 DD 55 D1 B2 19 6D EC 7A C9 50 59 07 57 A3 1E A2 3B B9 23 E1 33 C0 F9 " +
            "4B EE A9 04 FA 19 F3 FF 60 C9 0F 9E 25 B6 71 25 05 5F A5 39 AC 55 3B A2 BC 76 90 BE " +
            "9E 15 54 18 2B F7 17 86 B0 F7 0C 45 56 90"))
        assertEquals(0x07, whole.serviceId)
        assertEquals(0x03, whole.commandId)
        assertTrue(whole.encrypted)
        assertTrue(whole.tlvParseComplete)
        // 7E varint 81 30 = 176 bytes cifrados.
        assertEquals(176, whole.tlvs.first { it.tag == 0x7E }.value.size)
    }

    @Test fun statusFrame7f() {
        val f = HuaweiPacketDecoder.decode(hex("5A 00 09 00 25 02 7F 04 00 01 86 A0 BB 14"))
        assertTrue(f.crcOk)
        assertTrue(f.describe().contains("7F estado 00 01 86 A0"))
    }

    @Test fun badCrcAndBadLengthReported() {
        val bad = HuaweiPacketDecoder.decode(hex("5A 00 06 00 25 03 01 01 64 DA 87"))
        assertFalse(bad.crcOk)
        assertTrue(bad.describe().contains("CRC NO coincide"))
        val short = HuaweiPacketDecoder.decode(hex("5A 00 06 00 25 03"))
        assertTrue(short.error != null)
    }

    @Test fun interpreterRoutesFe02() {
        val text = GattInterpreter.interpret(
            "0000fe02-0000-1000-8000-00805f9b34fb",
            hex("5A 00 06 00 25 03 01 01 64 DA 86"))
        assertTrue(text.contains("Huawei"))
        assertTrue(text.contains("01=100"))
    }
}
