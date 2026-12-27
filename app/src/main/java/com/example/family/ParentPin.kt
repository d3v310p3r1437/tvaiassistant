package com.example.family

import com.example.companion.KeyValueStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The parent PIN (4–6 digits). Only a salted PBKDF2 hash is kept. After 5 wrong tries in a row it
 * locks for a minute, doubling each time up to 15 minutes, so a child cannot guess it by trying.
 */
class ParentPin(
    private val store: KeyValueStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom()
) {
    sealed interface Check {
        data object Ok : Check
        data object NotSet : Check
        data class Wrong(val triesLeft: Int) : Check
        data class Locked(val untilMs: Long) : Check
    }

    fun isSet(): Boolean = store.get(KEY_HASH) != null

    /** Sets or changes the PIN. When one is set, [currentPin] must be right. */
    fun set(newPin: String, currentPin: String?): Boolean {
        if (!isValidFormat(newPin)) return false
        if (isSet() && (currentPin == null || verify(currentPin) != Check.Ok)) return false
        val salt = ByteArray(16).also(random::nextBytes)
        store.put(KEY_SALT, salt.hex())
        store.put(KEY_HASH, hash(newPin, salt).hex())
        resetFailures()
        return true
    }

    fun clear(currentPin: String): Boolean {
        if (verify(currentPin) != Check.Ok) return false
        store.put(KEY_HASH, null)
        store.put(KEY_SALT, null)
        resetFailures()
        return true
    }

    fun verify(pin: String): Check {
        val expected = store.get(KEY_HASH)?.unhex() ?: return Check.NotSet
        val salt = store.get(KEY_SALT)?.unhex() ?: return Check.NotSet
        val now = clock()
        val lockedUntil = store.get(KEY_LOCKED_UNTIL)?.toLongOrNull() ?: 0L
        if (now < lockedUntil) return Check.Locked(lockedUntil)
        if (isValidFormat(pin) && MessageDigest.isEqual(expected, hash(pin, salt))) {
            resetFailures()
            return Check.Ok
        }
        val fails = (store.get(KEY_FAILS)?.toIntOrNull() ?: 0) + 1
        store.put(KEY_FAILS, fails.toString())
        if (fails >= MAX_TRIES) {
            val lockouts = (store.get(KEY_LOCKOUTS)?.toIntOrNull() ?: 0) + 1
            store.put(KEY_LOCKOUTS, lockouts.toString())
            store.put(KEY_FAILS, "0")
            val until = now + lockoutMs(lockouts)
            store.put(KEY_LOCKED_UNTIL, until.toString())
            return Check.Locked(until)
        }
        return Check.Wrong(MAX_TRIES - fails)
    }

    private fun resetFailures() {
        store.put(KEY_FAILS, "0")
        store.put(KEY_LOCKOUTS, "0")
        store.put(KEY_LOCKED_UNTIL, null)
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        // PBKDF2WithHmacSHA1 is the PBKDF2 every supported Android version (API 24+) has.
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        const val MAX_TRIES = 5
        private const val ITERATIONS = 20_000
        private const val KEY_HASH = "pin.hash"
        private const val KEY_SALT = "pin.salt"
        private const val KEY_FAILS = "pin.fails"
        private const val KEY_LOCKOUTS = "pin.lockouts"
        private const val KEY_LOCKED_UNTIL = "pin.lockedUntil"

        fun isValidFormat(pin: String): Boolean = pin.length in 4..6 && pin.all { it in '0'..'9' }

        fun lockoutMs(lockouts: Int): Long = (60_000L shl (lockouts - 1).coerceIn(0, 4)).coerceAtMost(15 * 60_000L)

        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
        private fun String.unhex(): ByteArray? =
            if (length % 2 != 0) null else ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}
