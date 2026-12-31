package org.prolibertate.games.server

import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/**
 * Pure JVM RFC 6238 TOTP (HMAC-SHA1, 6 digits, 30-second step) implementation
 * with Base32 encoding/decoding and replay protection.
 */
object Totp {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val PERIOD_SECONDS = 30L
    private const val DIGITS = 6
    private val rng = SecureRandom()

    fun generateSecret(numBytes: Int = 20): String {
        val bytes = ByteArray(numBytes)
        rng.nextBytes(bytes)
        return base32Encode(bytes)
    }

    fun otpauthUri(issuer: String, accountName: String, secret: String): String {
        val encIssuer = URLEncoder.encode(issuer, StandardCharsets.UTF_8)
        val encLabel = URLEncoder.encode("$issuer:$accountName", StandardCharsets.UTF_8)
        return "otpauth://totp/$encLabel?secret=$secret&issuer=$encIssuer&algorithm=SHA1&digits=$DIGITS&period=$PERIOD_SECONDS"
    }

    /**
     * Verifies a 6-digit TOTP [code] against [secret] within ±1 time step.
     * Returns the matched time step (for replay protection) or `null` if invalid or replayed.
     */
    fun verify(
        secret: String,
        code: String,
        lastUsedStep: Long? = null,
        nowSeconds: Long = System.currentTimeMillis() / 1000L,
        window: Int = 1,
    ): Long? {
        val cleanCode = code.trim().replace(" ", "").replace("-", "")
        if (cleanCode.length != DIGITS || !cleanCode.all { it.isDigit() }) return null
        val key = base32Decode(secret)
        if (key.isEmpty()) return null
        val currentStep = nowSeconds / PERIOD_SECONDS
        for (offset in -window..window) {
            val step = currentStep + offset
            if (step < 0) continue
            if (lastUsedStep != null && step <= lastUsedStep) continue
            val expected = codeAtStep(key, step)
            if (MessageDigest.isEqual(
                    expected.toByteArray(StandardCharsets.US_ASCII),
                    cleanCode.toByteArray(StandardCharsets.US_ASCII),
                )
            ) {
                return step
            }
        }
        return null
    }

    fun codeAt(secret: String, nowSeconds: Long = System.currentTimeMillis() / 1000L): String =
        codeAtStep(base32Decode(secret), nowSeconds / PERIOD_SECONDS)

    private fun codeAtStep(key: ByteArray, step: Long): String {
        val msg = ByteBuffer.allocate(8).putLong(step).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(msg)
        val offset = hash[hash.lastIndex].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 10.0.pow(DIGITS).toInt()
        return otp.toString().padStart(DIGITS, '0')
    }

    private fun base32Encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder((data.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                out.append(BASE32_ALPHABET[(buffer shr (bitsLeft - 5)) and 0x1F])
                bitsLeft -= 5
            }
        }
        if (bitsLeft > 0) {
            out.append(BASE32_ALPHABET[(buffer shl (5 - bitsLeft)) and 0x1F])
        }
        return out.toString()
    }

    private fun base32Decode(encoded: String): ByteArray {
        val clean = encoded.uppercase().filter { it in BASE32_ALPHABET }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ArrayList<Byte>(clean.length * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val idx = BASE32_ALPHABET.indexOf(ch)
            if (idx < 0) continue
            buffer = (buffer shl 5) or idx
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }
}
