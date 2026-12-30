package com.example.core

import java.security.SecureRandom
import java.util.UUID

/**
 * Generates RFC 9562 UUIDv7 strings (48-bit Unix epoch ms + version 7 + random).
 * Time-ordered and globally unique across devices for future multi-platform sync.
 */
object UuidV7 {
    private val random = SecureRandom()

    fun generate(timestampMillis: Long = System.currentTimeMillis()): String {
        val msbRand = random.nextLong()
        val lsbRand = random.nextLong()

        val msb = ((timestampMillis and 0xFFFFFFFFFFFFL) shl 16) or
            (0x7L shl 12) or
            (msbRand and 0x0FFFL)
        val lsb = (Long.MIN_VALUE) or // variant bits 10xx (0x8000...)
            (lsbRand and 0x3FFFFFFFFFFFFFFFL)

        return UUID(msb, lsb).toString()
    }
}
