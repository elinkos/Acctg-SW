package com.example.core

import java.security.MessageDigest
import java.security.SecureRandom

object SecurityUtil {
    private const val HASH_PREFIX = "sha256-iter"
    private const val DEFAULT_ITERATIONS = 10_000

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashPin(pin: String, salt: String, iterations: Int = DEFAULT_ITERATIONS): String {
        val safeIterations = iterations.coerceAtLeast(1)
        val digest = MessageDigest.getInstance("SHA-256")
        var current = "$salt:$pin".toByteArray(Charsets.UTF_8)
        repeat(safeIterations) {
            digest.reset()
            digest.update(salt.toByteArray(Charsets.UTF_8))
            digest.update(':'.code.toByte())
            current = digest.digest(current)
        }
        val hex = current.joinToString("") { "%02x".format(it) }
        return listOf(HASH_PREFIX, safeIterations.toString(), hex).joinToString("$")
    }

    private fun legacyHashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, salt: String, expectedHash: String): Boolean {
        if (salt.isBlank() || expectedHash.isBlank()) return false
        val prefixWithSep = "$HASH_PREFIX$"
        val computed = if (expectedHash.startsWith(prefixWithSep)) {
            val parts = expectedHash.split("$")
            val iterations = parts.getOrNull(1)?.toIntOrNull() ?: return false
            hashPin(pin, salt, iterations)
        } else {
            // Backward compatibility for legacy single-round SHA-256 hashes
            legacyHashPin(pin, salt)
        }
        return MessageDigest.isEqual(
            computed.toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8),
        )
    }
}
