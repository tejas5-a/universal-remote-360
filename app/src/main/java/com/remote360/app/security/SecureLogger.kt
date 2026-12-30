package com.remote360.app.security

import android.util.Log

/**
 * Redacts credentials, tokens, pairing PINs, PSKs, and Authorization headers before logging.
 */
object SecureLogger {
    private const val TAG_PREFIX = "R360/"

    private val sensitivePatterns = listOf(
        Regex("""(?i)(authorization\s*:\s*(?:bearer|basic|token)\s+)([^\s"',}&]+)"""),
        Regex("""(?i)(bearer\s+)([^\s"',}&]+)"""),
        Regex("""(?i)(token|client[-_]?key|psk|x-auth-psk|password|secret|pin|api[-_]?key)(\s*[:=]\s*["']?)([^"',\s}&]+)"""),
        Regex("""(?i)("client-key"\s*:\s*")([^"]+)(")"""),
        Regex("""(?i)(token=)([^&\s]+)""")
    )

    fun redact(message: String): String {
        var sanitized = message
        sanitized = sensitivePatterns[0].replace(sanitized) { "${it.groupValues[1]}[REDACTED]" }
        sanitized = sensitivePatterns[1].replace(sanitized) { "${it.groupValues[1]}[REDACTED]" }
        sanitized = sensitivePatterns[2].replace(sanitized) { "${it.groupValues[1]}${it.groupValues[2]}[REDACTED]" }
        sanitized = sensitivePatterns[3].replace(sanitized) { "${it.groupValues[1]}[REDACTED]${it.groupValues[3]}" }
        sanitized = sensitivePatterns[4].replace(sanitized) { "${it.groupValues[1]}[REDACTED]" }
        return sanitized
    }

    fun d(tag: String, message: String) {
        try {
            Log.d("$TAG_PREFIX$tag", redact(message))
        } catch (_: Throwable) {
            // Safe fallback in pure JVM unit tests
        }
    }

    fun i(tag: String, message: String) {
        try {
            Log.i("$TAG_PREFIX$tag", redact(message))
        } catch (_: Throwable) {
        }
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        try {
            Log.w("$TAG_PREFIX$tag", redact(message), throwable?.let { RuntimeException(redact(it.message ?: it.javaClass.simpleName)) })
        } catch (_: Throwable) {
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        try {
            Log.e("$TAG_PREFIX$tag", redact(message), throwable?.let { RuntimeException(redact(it.message ?: it.javaClass.simpleName)) })
        } catch (_: Throwable) {
        }
    }
}
