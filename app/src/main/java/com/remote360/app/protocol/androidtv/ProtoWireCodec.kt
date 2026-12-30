package com.remote360.app.protocol.androidtv

import java.io.ByteArrayOutputStream

/**
 * Minimal Protocol Buffers wire encoder/decoder for Android TV Remote v2
 * (PairingMessage on port 6467 and RemoteMessage on port 6466).
 *
 * Uses standard varint framing matching Google's androidtvremote2 specification.
 */
object ProtoWireCodec {

    fun encodeVarint(value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                break
            } else {
                out.write(((v.toInt() and 0x7F) or 0x80))
                v = v ushr 7
            }
        }
        return out.toByteArray()
    }

    fun decodeVarint(bytes: ByteArray, offset: Int = 0): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var idx = offset
        while (idx < bytes.size && shift < 64) {
            val b = bytes[idx].toInt() and 0xFF
            result = result or ((b.toLong() and 0x7FL) shl shift)
            idx++
            if ((b and 0x80) == 0) return result to idx
            shift += 7
        }
        return null
    }

    fun frameMessage(payload: ByteArray): ByteArray {
        val lenBytes = encodeVarint(payload.size.toLong())
        return lenBytes + payload
    }

    fun fieldVarint(fieldNumber: Int, value: Long): ByteArray {
        val tag = (fieldNumber shl 3) or 0
        return encodeVarint(tag.toLong()) + encodeVarint(value)
    }

    fun fieldBytes(fieldNumber: Int, value: ByteArray): ByteArray {
        val tag = (fieldNumber shl 3) or 2
        return encodeVarint(tag.toLong()) + encodeVarint(value.size.toLong()) + value
    }

    fun fieldString(fieldNumber: Int, value: String): ByteArray =
        fieldBytes(fieldNumber, value.toByteArray(Charsets.UTF_8))

    /**
     * Parses top-level wire fields into fieldNumber -> raw payload bytes or varint bytes.
     */
    fun parseFields(data: ByteArray): Map<Int, List<ProtoFieldValue>> {
        val map = mutableMapOf<Int, MutableList<ProtoFieldValue>>()
        var idx = 0
        while (idx < data.size) {
            val (tag, nextIdx) = decodeVarint(data, idx) ?: break
            idx = nextIdx
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when (wireType) {
                0 -> {
                    val (v, after) = decodeVarint(data, idx) ?: break
                    idx = after
                    map.getOrPut(fieldNum) { mutableListOf() }.add(ProtoFieldValue.Varint(v))
                }
                2 -> {
                    val (len, afterLen) = decodeVarint(data, idx) ?: break
                    val end = (afterLen + len.toInt()).coerceAtMost(data.size)
                    val slice = data.copyOfRange(afterLen, end)
                    idx = end
                    map.getOrPut(fieldNum) { mutableListOf() }.add(ProtoFieldValue.Bytes(slice))
                }
                5 -> {
                    idx = (idx + 4).coerceAtMost(data.size)
                }
                1 -> {
                    idx = (idx + 8).coerceAtMost(data.size)
                }
                else -> break
            }
        }
        return map
    }

    sealed class ProtoFieldValue {
        data class Varint(val value: Long) : ProtoFieldValue()
        data class Bytes(val value: ByteArray) : ProtoFieldValue()
    }
}

/**
 * Android TV Remote v2 PairingMessage builders (port 6467).
 */
object AndroidTvPairingMessages {
    const val PROTOCOL_VERSION = 2
    const val STATUS_OK = 200L

    fun pairingRequest(serviceName: String = "androidtvremote", clientName: String = "360 Remote"): ByteArray {
        val inner = ProtoWireCodec.fieldString(1, serviceName) +
            ProtoWireCodec.fieldString(2, clientName)
        return ProtoWireCodec.fieldVarint(1, PROTOCOL_VERSION.toLong()) +
            ProtoWireCodec.fieldVarint(2, STATUS_OK) +
            ProtoWireCodec.fieldBytes(10, inner)
    }

    fun pairingOption(): ByteArray {
        // Encoding: HEXADECIMAL (3), symbol_length = 6
        val encoding = ProtoWireCodec.fieldVarint(1, 3L) +
            ProtoWireCodec.fieldVarint(2, 6L)
        val inner = ProtoWireCodec.fieldBytes(1, encoding) +
            ProtoWireCodec.fieldVarint(3, 1L) // preferred_role: ROLE_TYPE_INPUT
        return ProtoWireCodec.fieldVarint(1, PROTOCOL_VERSION.toLong()) +
            ProtoWireCodec.fieldVarint(2, STATUS_OK) +
            ProtoWireCodec.fieldBytes(20, inner)
    }

    fun pairingConfiguration(): ByteArray {
        val encoding = ProtoWireCodec.fieldVarint(1, 3L) +
            ProtoWireCodec.fieldVarint(2, 6L)
        val inner = ProtoWireCodec.fieldBytes(1, encoding) +
            ProtoWireCodec.fieldVarint(2, 1L) // ROLE_TYPE_INPUT
        return ProtoWireCodec.fieldVarint(1, PROTOCOL_VERSION.toLong()) +
            ProtoWireCodec.fieldVarint(2, STATUS_OK) +
            ProtoWireCodec.fieldBytes(30, inner)
    }

    fun pairingSecret(secretHash: ByteArray): ByteArray {
        val inner = ProtoWireCodec.fieldBytes(1, secretHash)
        return ProtoWireCodec.fieldVarint(1, PROTOCOL_VERSION.toLong()) +
            ProtoWireCodec.fieldVarint(2, STATUS_OK) +
            ProtoWireCodec.fieldBytes(40, inner)
    }

    fun extractStatus(message: ByteArray): Long {
        val fields = ProtoWireCodec.parseFields(message)
        return (fields[2]?.firstOrNull() as? ProtoWireCodec.ProtoFieldValue.Varint)?.value ?: -1L
    }
}

/**
 * Android TV Remote v2 RemoteMessage builders (port 6466).
 */
object AndroidTvRemoteMessages {
    const val DIRECTION_START_LONG = 1L
    const val DIRECTION_END_LONG = 2L
    const val DIRECTION_SHORT = 3L

    // Android KeyEvent codes
    const val KEYCODE_HOME = 3
    const val KEYCODE_BACK = 4
    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_DPAD_CENTER = 23
    const val KEYCODE_VOLUME_UP = 24
    const val KEYCODE_VOLUME_DOWN = 25
    const val KEYCODE_POWER = 26
    const val KEYCODE_MENU = 82
    const val KEYCODE_MEDIA_PLAY_PAUSE = 85
    const val KEYCODE_MEDIA_STOP = 86
    const val KEYCODE_MEDIA_NEXT = 87
    const val KEYCODE_MEDIA_PREVIOUS = 88
    const val KEYCODE_MEDIA_REWIND = 89
    const val KEYCODE_MEDIA_FAST_FORWARD = 90
    const val KEYCODE_MEDIA_PLAY = 126
    const val KEYCODE_MEDIA_PAUSE = 127
    const val KEYCODE_VOLUME_MUTE = 164
    const val KEYCODE_INFO = 165
    const val KEYCODE_CHANNEL_UP = 166
    const val KEYCODE_CHANNEL_DOWN = 167
    const val KEYCODE_SETTINGS = 176
    const val KEYCODE_TV_INPUT = 178

    fun configureMessage(clientModel: String = "360 Remote", packageName: String = "com.remote360.app"): ByteArray {
        val deviceInfo = ProtoWireCodec.fieldString(1, clientModel) +
            ProtoWireCodec.fieldString(2, "360") +
            ProtoWireCodec.fieldVarint(3, 1L) +
            ProtoWireCodec.fieldString(4, "1.0.0") +
            ProtoWireCodec.fieldString(5, packageName) +
            ProtoWireCodec.fieldString(6, "1.0.0")
        val config = ProtoWireCodec.fieldVarint(1, 622L) + // active features bitmask
            ProtoWireCodec.fieldBytes(2, deviceInfo)
        return ProtoWireCodec.fieldBytes(1, config)
    }

    fun keyInject(keyCode: Int, direction: Long = DIRECTION_SHORT): ByteArray {
        val inner = ProtoWireCodec.fieldVarint(1, keyCode.toLong()) +
            ProtoWireCodec.fieldVarint(2, direction)
        return ProtoWireCodec.fieldBytes(10, inner)
    }

    fun pingResponse(val1: Long): ByteArray {
        val inner = ProtoWireCodec.fieldVarint(1, val1)
        return ProtoWireCodec.fieldBytes(9, inner)
    }

    fun appLinkLaunch(appUri: String): ByteArray {
        val inner = ProtoWireCodec.fieldString(1, appUri)
        return ProtoWireCodec.fieldBytes(90, inner)
    }

    fun imeBatchEdit(text: String): ByteArray {
        val editInfo = ProtoWireCodec.fieldVarint(1, 1L) +
            ProtoWireCodec.fieldBytes(
                2,
                ProtoWireCodec.fieldString(3, text)
            )
        return ProtoWireCodec.fieldBytes(21, editInfo)
    }

    fun extractPingVal(message: ByteArray): Long? {
        val fields = ProtoWireCodec.parseFields(message)
        val pingBytes = (fields[8]?.firstOrNull() as? ProtoWireCodec.ProtoFieldValue.Bytes)?.value ?: return null
        val inner = ProtoWireCodec.parseFields(pingBytes)
        return (inner[1]?.firstOrNull() as? ProtoWireCodec.ProtoFieldValue.Varint)?.value ?: 0L
    }
}
