package com.remote360.app.protocol.androidtv

import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/**
 * Computes the Android TV Remote v2 (Polo) pairing secret hash:
 * SHA-256(clientModulus || clientExponent || serverModulus || serverExponent || nonceBytes)
 * where nonceBytes are bytes 1..2 of the 6-character hex PIN displayed on the TV.
 */
object AndroidTvPairingSecret {

    fun isValidHexPin(pin: String): Boolean {
        val normalized = pin.trim().uppercase()
        return normalized.length == 6 && normalized.all { it in '0'..'9' || it in 'A'..'F' }
    }

    fun computeExpectedHash(
        clientPubKey: RSAPublicKey,
        serverPubKey: RSAPublicKey,
        pinHex: String
    ): ByteArray {
        require(isValidHexPin(pinHex)) { "PIN must be a 6-character hexadecimal code shown on TV" }
        val pinBytes = hexToBytes(pinHex.trim())
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(stripLeadingZero(clientPubKey.modulus))
        digest.update(stripLeadingZero(clientPubKey.publicExponent))
        digest.update(stripLeadingZero(serverPubKey.modulus))
        digest.update(stripLeadingZero(serverPubKey.publicExponent))
        digest.update(pinBytes.copyOfRange(1, pinBytes.size))
        return digest.digest()
    }

    fun stripLeadingZero(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return if (raw.size > 1 && raw[0].toInt() == 0) raw.copyOfRange(1, raw.size) else raw
    }

    private fun hexToBytes(hex: String): ByteArray {
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
