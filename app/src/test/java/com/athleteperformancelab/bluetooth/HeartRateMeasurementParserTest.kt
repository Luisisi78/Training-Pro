package com.athleteperformancelab.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRateMeasurementParserTest {
    @Test fun `uint8 hr only`() {
        // flags 0x00, hr 72
        val data = byteArrayOf(0x00, 72)
        val p = HeartRateMeasurementParser.parse(data)!!
        assertEquals(72, p.bpm)
        assertTrue(p.rrIntervalsMs.isEmpty())
    }

    @Test fun `uint8 hr with rr`() {
        // flags 0x10 (rr present), hr 72, rr 800 (raw = 800*1024/1000 = 819.2  819)
        val rrRaw = 819
        val data = byteArrayOf(
            0x10, 72,
            (rrRaw and 0xFF).toByte(),
            ((rrRaw shr 8) and 0xFF).toByte()
        )
        val p = HeartRateMeasurementParser.parse(data)!!
        assertEquals(72, p.bpm)
        assertEquals(1, p.rrIntervalsMs.size)
        // 819 * 1000/1024 = 799.8  int 799
        assertEquals(799, p.rrIntervalsMs[0])
    }

    @Test fun `uint16 hr`() {
        // flags 0x01, hr 300 = 0x012C
        val data = byteArrayOf(0x01, 0x2C, 0x01)
        val p = HeartRateMeasurementParser.parse(data)!!
        assertEquals(300, p.bpm)
    }
    @Test fun `empty data returns null`() {
        assertNull(HeartRateMeasurementParser.parse(ByteArray(0)))
    }

    @Test fun `truncated returns null`() {
        // flags says rr present but only 1 byte follows
        val data = byteArrayOf(0x10, 72)
        val p = HeartRateMeasurementParser.parse(data)
        assertNotNull(p)
        assertFalse(p!!.rrIntervalsMs.isNotEmpty())
    }
}
