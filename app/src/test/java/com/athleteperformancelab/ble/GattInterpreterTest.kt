package com.athleteperformancelab.ble

import org.junit.Assert.assertTrue
import org.junit.Test

class GattInterpreterTest {
    private fun uuid(short: String) = "0000$short-0000-1000-8000-00805f9b34fb"

    @Test fun heartRate() {
        // flags=0x10 (RR presente), bpm=72, RR=1024 -> 1000 ms
        val text = GattInterpreter.interpret(uuid("2a37"), byteArrayOf(0x10, 72, 0x00, 0x04))
        assertTrue(text.contains("72 ppm"))
        assertTrue(text.contains("1000"))
    }

    @Test fun battery() {
        assertTrue(GattInterpreter.interpret(uuid("2a19"), byteArrayOf(87)).contains("87%"))
    }

    @Test fun temperature() {
        // 3650 = 36.50 °C en sint16 LE /100
        val text = GattInterpreter.interpret(uuid("2a6e"), byteArrayOf(0x42, 0x0E))
        assertTrue(text.contains("36.50"))
    }

    @Test fun unknownShowsHexBytesAndIntegers() {
        val bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val text = GattInterpreter.interpret("12345678-1234-5678-1234-56789abcdef0", bytes)
        assertTrue(text.contains("bytes=1,2,3,4"))
        assertTrue(text.contains("u16LE=513"))
        assertTrue(bytes.toSniffHex() == "01 02 03 04")
    }

    @Test fun asciiString() {
        val text = GattInterpreter.interpret(uuid("2a29"), "XOSS".toByteArray())
        assertTrue(text.contains("XOSS"))
    }
}
