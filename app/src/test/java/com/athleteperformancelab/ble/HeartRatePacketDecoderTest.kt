package com.athleteperformancelab.ble

import org.junit.Assert.*
import org.junit.Test

class HeartRatePacketDecoderTest {
    @Test fun decodesUint8HeartRate() {
        val packet = HeartRatePacketDecoder.decode(byteArrayOf(0x00, 0x5A))
        assertNotNull(packet)
        assertEquals(90, packet!!.bpm)
        assertTrue(packet.rrMilliseconds.isEmpty())
    }

    @Test fun decodesHeartRateAndRr() {
        // flags: RR present; HR=72; RR=1024 ticks = 1000 ms
        val packet = HeartRatePacketDecoder.decode(byteArrayOf(0x10, 0x48, 0x00, 0x04))
        assertNotNull(packet)
        assertEquals(72, packet!!.bpm)
        assertEquals(1, packet.rrMilliseconds.size)
        assertEquals(1000.0, packet.rrMilliseconds[0], 0.001)
    }

    @Test fun rejectsMalformedPacket() {
        assertNull(HeartRatePacketDecoder.decode(byteArrayOf()))
    }
}
