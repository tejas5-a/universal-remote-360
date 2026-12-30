package com.remote360.app.security

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Prevents scanning or controlling unauthorized public IP ranges.
 * Local TV / IR / IoT discovery and control are restricted to private/local networks.
 */
object NetworkSafetyGuard {
    fun isValidLocalHost(host: String): Boolean {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.equals("localhost", ignoreCase = true) || trimmed.endsWith(".local", ignoreCase = true)) {
            return true
        }
        return isPrivateOrLocalIpLiteral(trimmed)
    }

    fun isPrivateOrLocalIpLiteral(ip: String): Boolean {
        val cleaned = ip.trim().removeSurrounding("[", "]")
        val v4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(cleaned)
        if (v4Match != null) {
            val octets = v4Match.groupValues.drop(1).map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val (a, b, _, _) = octets
            return when {
                a == 10 -> true // 10.0.0.0/8
                a == 172 && b in 16..31 -> true // 172.16.0.0/12
                a == 192 && b == 168 -> true // 192.168.0.0/16
                a == 169 && b == 254 -> true // 169.254.0.0/16 link-local
                a == 127 -> true // loopback (for local tests / bridges)
                else -> false
            }
        }
        return try {
            val addr = InetAddress.getByName(cleaned)
            isLocalAddress(addr)
        } catch (_: Exception) {
            false
        }
    }

    fun isLocalAddress(address: InetAddress): Boolean {
        return when (address) {
            is Inet4Address -> address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress
            is Inet6Address -> address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress || isUniqueLocalV6(address)
            else -> false
        }
    }

    private fun isUniqueLocalV6(address: Inet6Address): Boolean {
        val bytes = address.address
        if (bytes.isEmpty()) return false
        val first = bytes[0].toInt() and 0xFF
        return (first and 0xFE) == 0xFC // fc00::/7 ULA
    }

    fun isValidPort(port: Int): Boolean = port in 1..65535
}
