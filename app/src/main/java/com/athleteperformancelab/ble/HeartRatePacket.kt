package com.athleteperformancelab.ble

data class HeartRatePacket(
    val bpm: Int,
    val rrMilliseconds: List<Double>
)

object HeartRatePacketDecoder {
    /**
     * Bluetooth Heart Rate Measurement (0x2A37).
     * RR units are 1/1024 second. Returns null for malformed packets.
     */
    fun decode(bytes: ByteArray): HeartRatePacket? {
        if (bytes.size < 2) return null
        val flags = bytes[0].toInt() and 0xFF
        val uint16 = (flags and 0x01) != 0
        val energyPresent = (flags and 0x08) != 0
        val rrPresent = (flags and 0x10) != 0
        var index = 1

        val bpm: Int
        if (uint16) {
            if (bytes.size < index + 2) return null
            bpm = (bytes[index].toInt() and 0xFF) or
                ((bytes[index + 1].toInt() and 0xFF) shl 8)
            index += 2
        } else {
            bpm = bytes[index].toInt() and 0xFF
            index += 1
        }

        if (energyPresent) {
            if (bytes.size < index + 2) return null
            index += 2
        }

        val rr = mutableListOf<Double>()
        if (rrPresent) {
            while (index + 1 < bytes.size) {
                val raw = (bytes[index].toInt() and 0xFF) or
                    ((bytes[index + 1].toInt() and 0xFF) shl 8)
                rr += raw * 1000.0 / 1024.0
                index += 2
            }
        }
        return HeartRatePacket(bpm, rr)
    }
}
