package com.remote360.app.protocol.infrared

import com.remote360.app.domain.model.IrEncodingProtocol
import com.remote360.app.domain.model.IrSignal

/**
 * Encodes manufacturer IR codes into alternating microsecond mark/space timing arrays
 * suitable for Android's ConsumerIrManager.transmit(frequencyHz, patternUs).
 */
object IrSignalEncoder {

    fun encode(signal: IrSignal): IntArray {
        if (signal.rawPatternUs.isNotEmpty()) {
            return signal.rawPatternUs.toIntArray()
        }
        return when (signal.protocol) {
            IrEncodingProtocol.NEC -> encodeNec(signal.address.toInt(), signal.command.toInt())
            IrEncodingProtocol.SAMSUNG32 -> encodeSamsung32(signal.address.toInt(), signal.command.toInt())
            IrEncodingProtocol.SONY_SIRC_12 -> encodeSonySirc(signal.address.toInt(), signal.command.toInt(), totalBits = 12)
            IrEncodingProtocol.SONY_SIRC_15 -> encodeSonySirc(signal.address.toInt(), signal.command.toInt(), totalBits = 15)
            IrEncodingProtocol.SONY_SIRC_20 -> encodeSonySirc(signal.address.toInt(), signal.command.toInt(), totalBits = 20)
            IrEncodingProtocol.RC5 -> encodeRc5(signal.address.toInt(), signal.command.toInt())
            IrEncodingProtocol.RC6, IrEncodingProtocol.KASEIKYO -> encodeNec(signal.address.toInt(), signal.command.toInt())
            IrEncodingProtocol.RAW_TIMING -> IntArray(0)
        }
    }

    /**
     * Standard NEC 32-bit protocol (38 kHz):
     * Leader: 9000us mark, 4500us space.
     * Bit 0: 560us mark, 560us space. Bit 1: 560us mark, 1690us space.
     * LSB first: address, ~address, command, ~command.
     */
    fun encodeNec(address: Int, command: Int): IntArray {
        val pulses = mutableListOf(9000, 4500)
        val addrByte = address and 0xFF
        val addrInv = addrByte.inv() and 0xFF
        val cmdByte = command and 0xFF
        val cmdInv = cmdByte.inv() and 0xFF
        val frame = listOf(addrByte, addrInv, cmdByte, cmdInv)
        for (byte in frame) {
            for (bit in 0..7) {
                pulses += 560
                pulses += if (((byte shr bit) and 1) == 1) 1690 else 560
            }
        }
        pulses += 560 // stop mark
        return pulses.toIntArray()
    }

    /**
     * Samsung 32-bit protocol (38 kHz):
     * Leader: 4500us mark, 4500us space.
     * LSB first: addressLow, addressHigh, command, ~command.
     */
    fun encodeSamsung32(address16: Int, command: Int): IntArray {
        val pulses = mutableListOf(4500, 4500)
        val addrLo = address16 and 0xFF
        val addrHi = (address16 shr 8) and 0xFF
        val cmdByte = command and 0xFF
        val cmdInv = cmdByte.inv() and 0xFF
        for (byte in listOf(addrLo, addrHi, cmdByte, cmdInv)) {
            for (bit in 0..7) {
                pulses += 560
                pulses += if (((byte shr bit) and 1) == 1) 1690 else 560
            }
        }
        pulses += 560
        return pulses.toIntArray()
    }

    /**
     * Sony SIRC 12/15/20-bit protocol (40 kHz):
     * Leader: 2400us mark, 600us space.
     * Bit 0: 600us mark, 600us space. Bit 1: 1200us mark, 600us space.
     * Command (7 bits LSB first) followed by address (5/8/13 bits LSB first).
     */
    fun encodeSonySirc(address: Int, command: Int, totalBits: Int = 12): IntArray {
        val pulses = mutableListOf(2400, 600)
        val addressBits = (totalBits - 7).coerceAtLeast(5)
        for (bit in 0 until 7) {
            pulses += if (((command shr bit) and 1) == 1) 1200 else 600
            pulses += 600
        }
        for (bit in 0 until addressBits) {
            pulses += if (((address shr bit) and 1) == 1) 1200 else 600
            pulses += 600
        }
        return pulses.toIntArray()
    }

    /**
     * Philips RC5 bi-phase Manchester encoding (36 kHz, 889us half-bit).
     */
    fun encodeRc5(address: Int, command: Int, toggle: Int = 0): IntArray {
        val raw = (1 shl 13) or (1 shl 12) or ((toggle and 1) shl 11) or
            ((address and 0x1F) shl 6) or (command and 0x3F)
        val halfBit = 889
        val levels = mutableListOf<Boolean>()
        for (i in 13 downTo 0) {
            val bit = (raw shr i) and 1
            if (bit == 1) {
                levels += false // space
                levels += true  // mark
            } else {
                levels += true  // mark
                levels += false // space
            }
        }
        // Run-length encode starting on a mark
        val startIdx = levels.indexOfFirst { it }.takeIf { it >= 0 } ?: return IntArray(0)
        val result = mutableListOf<Int>()
        var current = true
        var count = 0
        for (i in startIdx until levels.size) {
            if (levels[i] == current) {
                count++
            } else {
                result += count * halfBit
                current = levels[i]
                count = 1
            }
        }
        if (count > 0) result += count * halfBit
        return result.toIntArray()
    }
}
