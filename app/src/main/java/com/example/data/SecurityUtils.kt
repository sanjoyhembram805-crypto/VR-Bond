package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

object SecurityUtils {
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val CODE_LENGTH = 10
    private val secureRandom = SecureRandom()

    fun generateSpaceCode(): String {
        val chars = CharArray(CODE_LENGTH) {
            CODE_ALPHABET[secureRandom.nextInt(CODE_ALPHABET.length)]
        }
        return String(chars)
    }

    fun normalizeSpaceCode(raw: String): String =
        raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(24)

    fun formatSpaceCodeForDisplay(code: String): String {
        val clean = normalizeSpaceCode(code)
        return if (clean.length == 10) {
            "${clean.substring(0, 4)}-${clean.substring(4, 7)}-${clean.substring(7, 10)}"
        } else {
            clean
        }
    }

    fun hashPin(pin: String): String {
        val salt = ByteArray(16)
        secureRandom.nextBytes(salt)
        val digest = sha256(salt, pin)
        val saltB64 = Base64.getEncoder().withoutPadding().encodeToString(salt)
        val hashB64 = Base64.getEncoder().withoutPadding().encodeToString(digest)
        return "$saltB64:$hashB64"
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        if (storedHash.isBlank() || !storedHash.contains(':')) return false
        val parts = storedHash.split(':', limit = 2)
        if (parts.size != 2) return false
        return try {
            val salt = Base64.getDecoder().decode(parts[0])
            val expected = Base64.getDecoder().decode(parts[1])
            val actual = sha256(salt, pin)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) {
            false
        }
    }

    private fun sha256(salt: ByteArray, secret: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(secret.toByteArray(Charsets.UTF_8))
        return md.digest()
    }
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
