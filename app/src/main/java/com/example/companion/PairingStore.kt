package com.example.companion

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/** Where pairing data is kept. The app backs it with SharedPreferences; tests use a map. */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

/** A phone that has been paired with this TV. Only a hash of its secret is stored. */
data class PairedDevice(val id: String, val name: String, val pairedAt: Long, val secretHash: String)

/** A one-time pairing code shown in the QR. */
data class PairingToken(val value: String, val expiresAt: Long)

/**
 * Pairing for the phone companion.
 *
 * The TV shows a QR with a random one-time token that expires after [TOKEN_TTL_MS]. The phone
 * sends it back once and gets its own long random secret, which it keeps and sends with every
 * request. The TV stores only a SHA-256 of that secret. Any paired phone can be removed on the TV,
 * and each phone can remove itself.
 */
class PairingStore(
    private val store: KeyValueStore,
    private val random: SecureRandom = SecureRandom(),
    private val clock: () -> Long = System::currentTimeMillis
) {
    private var activeToken: PairingToken? = null

    @Synchronized
    fun newToken(): PairingToken {
        val token = PairingToken(randomString(16), clock() + TOKEN_TTL_MS)
        activeToken = token
        return token
    }

    @Synchronized
    fun currentToken(): PairingToken? = activeToken?.takeIf { it.expiresAt > clock() }

    /** Exchanges a valid one-time token for a device secret. Returns null for a bad or used token. */
    @Synchronized
    fun redeem(token: String, deviceName: String): Pair<PairedDevice, String>? {
        val active = activeToken ?: return null
        if (active.expiresAt <= clock()) return null
        if (!constantTimeEquals(active.value, token)) return null
        activeToken = null // one use only

        val devices = devices()
        if (devices.size >= MAX_DEVICES) return null
        val secret = randomString(32)
        val device = PairedDevice(
            id = randomString(6),
            name = cleanName(deviceName),
            pairedAt = clock(),
            secretHash = hash(secret)
        )
        save(devices + device)
        return device to secret
    }

    @Synchronized
    fun authenticate(secret: String?): PairedDevice? {
        if (secret.isNullOrBlank()) return null
        val h = hash(secret)
        return devices().firstOrNull { constantTimeEquals(it.secretHash, h) }
    }

    @Synchronized
    fun remove(deviceId: String): Boolean {
        val devices = devices()
        val left = devices.filterNot { it.id == deviceId }
        if (left.size == devices.size) return false
        save(left)
        return true
    }

    @Synchronized
    fun devices(): List<PairedDevice> {
        val raw = store.get(KEY_DEVICES) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PairedDevice(o.getString("id"), o.getString("name"), o.getLong("pairedAt"), o.getString("hash"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(devices: List<PairedDevice>) {
        val arr = JSONArray()
        devices.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("pairedAt", it.pairedAt).put("hash", it.secretHash))
        }
        store.put(KEY_DEVICES, arr.toString())
    }

    private fun randomString(bytes: Int): String {
        val b = ByteArray(bytes)
        random.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val TOKEN_TTL_MS = 5 * 60_000L
        const val MAX_DEVICES = 8
        private const val KEY_DEVICES = "companion_devices"

        fun hash(secret: String): String =
            MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).joinToString("") { "%02x".format(it) }

        fun cleanName(name: String): String =
            name.replace(Regex("[\\p{Cntrl}<>\"']"), "").trim().take(40).ifBlank { "Утас" }

        fun constantTimeEquals(a: String, b: String): Boolean =
            MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
    }
}
