package com.athleteperformancelab.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepCaptureTest {

    @Test
    fun byteByByteConOffsets() {
        assertEquals(
            "00:5A 01:00 02:06 03:00 04:25",
            DeepCapture.byteByByte(byteArrayOf(0x5A, 0x00, 0x06, 0x00, 0x25))
        )
    }

    @Test
    fun hexDumpConAsciiYOffsets() {
        val dump = DeepCapture.hexDump("HUAWEI".toByteArray() + byteArrayOf(0x00, 0xFF.toByte()))
        assertTrue(dump.startsWith("0000  48 55 41 57 45 49 00 FF"))
        assertTrue(dump.contains("|HUAWEI..|"))
        assertEquals("(0 bytes)", DeepCapture.hexDump(ByteArray(0)))
    }

    @Test
    fun diffResaltaBytesQueCambian() {
        val a = byteArrayOf(0x5A, 0x00, 0x06, 0x00, 0x25, 0x03, 0x01, 0x01, 0x64)
        val b = byteArrayOf(0x5A, 0x00, 0x06, 0x00, 0x25, 0x03, 0x01, 0x01, 0x01)
        val changes = DeepCapture.diff(a, b)
        assertEquals(1, changes.size)
        assertEquals(8, changes[0].offset)
        assertEquals(0x64, changes[0].before)
        assertEquals(0x01, changes[0].after)
        assertTrue(DeepCapture.describeDiff(a, b).contains("[8] 64->01"))
        assertTrue(DeepCapture.describeDiff(a, a).contains("idéntico"))
        // Longitudes distintas: byte ausente como -- (con la flecha -> queda --->)
        assertTrue(DeepCapture.describeDiff(a, a + 0x7F).contains("[9] --->7F"))
    }

    @Test
    fun commandKeyHuaweiYGenerico() {
        // Trama real MusicControl del log 2026-12-18.
        val frame = byteArrayOf(
            0x5A, 0x00, 0x06, 0x00, 0x25, 0x03, 0x01, 0x01, 0x64,
            0xDA.toByte(), 0x86.toByte()
        )
        assertEquals(
            "Huawei 25/03",
            DeepCapture.commandKey("0000fe02-0000-1000-8000-00805f9b34fb", frame)
        )
        assertEquals(
            "0x2A37",
            DeepCapture.commandKey("00002a37-0000-1000-8000-00805f9b34fb", byteArrayOf(0x00, 0x48))
        )
    }

    @Test
    fun anuncioAdManufacturerYServiceData() {
        // Flags + nombre "Fit" + manufacturer companyId 0x027D (Huawei) + service data FE86
        val record = byteArrayOf(
            0x02, 0x01, 0x06,
            0x04, 0x09, 'F'.code.toByte(), 'i'.code.toByte(), 't'.code.toByte(),
            0x05, 0xFF.toByte(), 0x7D, 0x02, 0x01, 0x02,
            0x05, 0x16, 0x86.toByte(), 0xFE.toByte(), 0xAA.toByte(), 0xBB.toByte(),
            0x00 // relleno: el parseo se detiene
        )
        val ads = DeepCapture.parseAdvertisement(record)
        assertEquals(4, ads.size)
        val text = DeepCapture.describeAdvertisement(record)
        assertTrue(text.contains("Nombre completo"))
        assertTrue(text.contains("\"Fit\""))
        assertTrue(text.contains("companyId=0x027D"))
        assertTrue(text.contains("uuid=0xFE86"))
    }

    @Test
    fun propiedadesYPermisos() {
        assertEquals("READ|NOTIFY", DeepCapture.propertyNames(0x02 or 0x10))
        assertEquals("WRITE_NO_RESPONSE|WRITE", DeepCapture.propertyNames(0x04 or 0x08))
        assertEquals("ninguna", DeepCapture.propertyNames(0))
        assertEquals("READ|WRITE_ENCRYPTED", DeepCapture.permissionNames(0x01 or 0x20))
    }

    @Test
    fun contadoresPorComando() {
        val stats = SniffStats()
        stats.record("Huawei 25/03", 11)
        stats.record("Huawei 25/03", 11)
        stats.record("Huawei 17/07", 47)
        assertEquals(3, stats.totalPackets)
        assertEquals(69, stats.totalBytes)
        assertTrue(stats.describe().contains("Huawei 25/03: 2 paq · 22 B"))
    }

    @Test
    fun jsonlEscapaYContieneCampos() {
        val event = SniffEvent(
            timestampEpochMs = 123L, address = "40:B6:E7:24:3A:D4",
            operation = "notificación", direction = "RX", length = 3,
            commandKey = "Huawei 25/03", payloadHex = "5A 00 06",
            interpretation = "comillas \" y salto", detail = "línea1\nlínea2"
        )
        val json = event.toJsonl()
        assertTrue(json.contains("\"ts\":123"))
        assertTrue(json.contains("\"command\":\"Huawei 25/03\""))
        assertTrue(json.contains("\\\""))
        assertTrue(json.contains("línea1\\nlínea2"))
        assertTrue(event.toDeepText().contains("dir=RX len=3"))
    }
}
