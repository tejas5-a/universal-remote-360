package com.remote360.app.protocol.smarthome

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Lightweight, zero-dependency MQTT 3.1.1 wire packet encoder/decoder.
 * Supports CONNECT, CONNACK, PUBLISH (QoS 0/1), SUBSCRIBE, PINGREQ, PINGRESP, DISCONNECT.
 */
object MqttPacketCodec {

    fun encodeUtf8(value: String): ByteArray {
        val bytes = value.toByteArray(Charsets.UTF_8)
        return byteArrayOf(((bytes.size shr 8) and 0xFF).toByte(), (bytes.size and 0xFF).toByte()) + bytes
    }

    fun encodeRemainingLength(length: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var x = length
        do {
            var encodedByte = x % 128
            x /= 128
            if (x > 0) encodedByte = encodedByte or 128
            out.write(encodedByte)
        } while (x > 0)
        return out.toByteArray()
    }

    fun buildConnect(
        clientId: String,
        username: String? = null,
        password: String? = null,
        keepAliveSeconds: Int = 30
    ): ByteArray {
        var flags = 0x02 // clean session
        if (!username.isNullOrEmpty()) flags = flags or 0x80
        if (!password.isNullOrEmpty()) flags = flags or 0x40

        val variableHeader = ByteArrayOutputStream().apply {
            write(encodeUtf8("MQTT"))
            write(0x04) // protocol level 4 (MQTT 3.1.1)
            write(flags)
            write((keepAliveSeconds shr 8) and 0xFF)
            write(keepAliveSeconds and 0xFF)
        }.toByteArray()

        val payload = ByteArrayOutputStream().apply {
            write(encodeUtf8(clientId))
            if (!username.isNullOrEmpty()) write(encodeUtf8(username))
            if (!password.isNullOrEmpty()) write(encodeUtf8(password))
        }.toByteArray()

        val body = variableHeader + payload
        return byteArrayOf(0x10) + encodeRemainingLength(body.size) + body
    }

    fun buildPublish(
        topic: String,
        message: String,
        qos: Int = 0,
        retained: Boolean = false,
        packetId: Int = 1
    ): ByteArray {
        val fixedHeader = 0x30 or ((qos.coerceIn(0, 1) shl 1)) or (if (retained) 1 else 0)
        val body = ByteArrayOutputStream().apply {
            write(encodeUtf8(topic))
            if (qos >= 1) {
                write((packetId shr 8) and 0xFF)
                write(packetId and 0xFF)
            }
            write(message.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return byteArrayOf(fixedHeader.toByte()) + encodeRemainingLength(body.size) + body
    }

    fun buildPingReq(): ByteArray = byteArrayOf(0xC0.toByte(), 0x00)

    fun buildDisconnect(): ByteArray = byteArrayOf(0xE0.toByte(), 0x00)

    /**
     * Parses a CONNACK return code: 0 = accepted, 1..5 = rejected.
     */
    fun readConnAckReturnCode(input: InputStream): Int? {
        val header = input.read()
        if (header != 0x20) return null
        val len = input.read()
        if (len != 2) return null
        input.read() // session present flags
        return input.read().takeIf { it >= 0 }
    }

    fun connAckErrorMessage(code: Int): String = when (code) {
        0 -> "Accepted"
        1 -> "Unacceptable MQTT protocol version"
        2 -> "Client identifier rejected"
        3 -> "Broker unavailable"
        4 -> "Bad username or password"
        5 -> "Not authorized"
        else -> "Broker rejected connection (code=$code)"
    }
}
