package com.athleteperformancelab.bluetooth

/**
 * Parser del estándar Bluetooth SIG Heart Rate Measurement (0x2A37).
 * Flags byte (bit 0): 0=uint8 HR, 1=uint16 HR.
 * Bit 1-2: sensor contact status.
 * Bit 3: energy expended present.
 * Bit 4: RR intervals present.
 */
object HeartRateMeasurementParser {

    fun parse(data: ByteArray): HrPacket? {
        if (data.isEmpty()) return null
        val flags = data[0].toInt() and 0xFF
        val hr16 = (flags and 0x01) != 0
        val contactSupported = ((flags shr 1) and 0x03) == 0x03
        val contactDetected = ((flags shr 1) and 0x03) == 0x02
        val energyPresent = (flags and 0x08) != 0
        val rrPresent = (flags and 0x10) != 0

        var offset = 1
        if (offset >= data.size) return null

        val bpm: Int
        if (hr16) {
            if (offset + 1 >= data.size) return null
            bpm = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            offset += 2
        } else {
            bpm = data[offset].toInt() and 0xFF
            offset += 1
        }

        var energy: Int? = null
        if (energyPresent) {
            if (offset + 1 >= data.size) return null
            energy = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            offset += 2
        }

        val rrList = mutableListOf<Int>()
        if (rrPresent) {
            while (offset + 1 < data.size) {
                val raw = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
                // RR está en unidades de 1/1024 s -> ms
                rrList.add((raw * 1000.0 / 1024.0).toInt())
                offset += 2
            }
        }

        return HrPacket(
            bpm = bpm,
            rrIntervalsMs = rrList,
            sensorContactSupported = contactSupported,
            sensorContactDetected = contactDetected,
            energyExpended = energy
        )
    }
}
