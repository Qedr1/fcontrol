package ru.fcontrol.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class PinRecord_T4(val salt: String, val verifier: String)

object PinVerifier_T4 {
    const val LENGTH = 4
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun create(pin: String): PinRecord_T4 {
        require(pin.length == LENGTH && pin.all(Char::isDigit))
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        return PinRecord_T4(
            salt = Base64.encodeToString(salt, Base64.NO_WRAP),
            verifier = Base64.encodeToString(derive(pin, salt), Base64.NO_WRAP),
        )
    }

    fun verify(pin: String, record: PinRecord_T4): Boolean {
        val salt = Base64.decode(record.salt, Base64.NO_WRAP)
        val expected = Base64.decode(record.verifier, Base64.NO_WRAP)
        return MessageDigest.isEqual(expected, derive(pin, salt))
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
