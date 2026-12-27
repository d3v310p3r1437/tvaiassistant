package com.example.companion

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the "Утас холбох" screen shows. */
data class CompanionUiState(
    val running: Boolean = false,
    val address: String? = null,
    val pairingUrl: String? = null,
    val tokenExpiresAt: Long = 0,
    val devices: List<PairedDevice> = emptyList(),
    val problem: String? = null
)

/** SharedPreferences-backed [KeyValueStore]. */
class PrefsStore(context: Context, name: String = "tv_companion") : KeyValueStore {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String?) {
        prefs.edit().putString(key, value).apply()
    }
}

/**
 * Starts and stops the phone server with the assistant screen, and keeps the pairing QR and the
 * list of paired phones up to date.
 */
class CompanionManager(
    private val context: Context,
    private val onCommand: suspend (PairedDevice, CompanionCommand) -> CommandResult
) {
    private val TAG = "CompanionManager"
    val pairing = PairingStore(PrefsStore(context))
    private var server: CompanionServer? = null

    private val _ui = MutableStateFlow(CompanionUiState(devices = pairing.devices()))
    val ui: StateFlow<CompanionUiState> = _ui.asStateFlow()

    @Synchronized
    fun start() {
        if (server != null) return
        val address = CompanionServer.lanAddress()
        if (address == null) {
            _ui.value = _ui.value.copy(running = false, problem = "ТВ дотоод сүлжээнд (Wi-Fi эсвэл кабель) холбогдоогүй байна.")
            return
        }
        for (port in CompanionServer.DEFAULT_PORT until CompanionServer.DEFAULT_PORT + 10) {
            val candidate = CompanionServer(context, pairing, port, onCommand) { refreshDevices() }
            try {
                candidate.startServing()
                server = candidate
                _ui.value = _ui.value.copy(running = true, address = "$address:$port", problem = null)
                newCode()
                return
            } catch (e: Exception) {
                Log.w(TAG, "Port $port unavailable", e)
            }
        }
        _ui.value = _ui.value.copy(running = false, problem = "Утасны холболтын серверийг эхлүүлж чадсангүй.")
    }

    @Synchronized
    fun stop() {
        server?.stopServing()
        server = null
        _ui.value = _ui.value.copy(running = false, pairingUrl = null)
    }

    /** Shows a fresh one-time QR code. The old one stops working. */
    fun newCode() {
        val s = server ?: return
        val address = _ui.value.address ?: return
        val token = pairing.newToken()
        val host = address.substringBefore(':')
        _ui.value = _ui.value.copy(
            pairingUrl = CompanionServer.pairingUrl(host, s.listeningPort, token.value),
            tokenExpiresAt = token.expiresAt
        )
    }

    fun removeDevice(id: String) {
        pairing.remove(id)
        refreshDevices()
    }

    /** Adds a line to the conversation shown on paired phones. */
    fun publish(fromUser: Boolean, text: String) {
        server?.publish(fromUser, text)
    }

    private fun refreshDevices() {
        val devices = pairing.devices()
        // A used code is gone; show a new one so the next phone can pair.
        val tokenGone = pairing.currentToken() == null
        _ui.value = _ui.value.copy(devices = devices)
        if (tokenGone) newCode()
    }
}
