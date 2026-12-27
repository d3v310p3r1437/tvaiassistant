package com.example.relay

import android.util.Log
import com.example.companion.CommandResult
import com.example.companion.CompanionCommand
import com.example.companion.KeyValueStore
import com.example.companion.PairedDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class RelayStatus { UNAVAILABLE, OFF, CONNECTING, READY, ERROR }

/** What the "Интернэтээр" part of the "Утас холбох" screen shows. */
data class RelayUiState(
    val status: RelayStatus = RelayStatus.OFF,
    val message: String? = null,
    val pairingUrl: String? = null,
    val codeExpiresAt: Long = 0,
    val phones: List<PairedDevice> = emptyList()
)

/** The Firebase project the relay uses: the phone page is on its Hosting site, messages in its database. */
data class RelayConfig(val projectId: String, val databaseUrl: String)

/** Realtime Database operations the relay needs; [FirebaseRelayBackend] is the real one. */
interface RelayBackend {
    /** Signs in (anonymously) and returns the user id. */
    suspend fun signIn(): String
    /** Makes [uid] the owner of [tvId] if nobody is; true when [uid] owns it afterwards. */
    suspend fun claim(tvId: String, uid: String): Boolean
    suspend fun setPairing(tvId: String, code: String, expiresAt: Long)
    /** Marks the TV online; the database marks it offline by itself if the connection drops. */
    suspend fun setOnline(tvId: String, online: Boolean)
    fun watchPhones(tvId: String, onChange: (List<PairedDevice>) -> Unit, onError: (String) -> Unit): AutoCloseable
    fun watchInbox(tvId: String, onMessage: (key: String, raw: Map<String, Any?>) -> Unit, onError: (String) -> Unit): AutoCloseable
    suspend fun deleteInbox(tvId: String, key: String)
    suspend fun removePhone(tvId: String, uid: String)
    /** Adds a line to the conversation phones see, keeping the last [RelayProtocol.MAX_OUTBOX]. */
    suspend fun pushOutbox(tvId: String, fromUser: Boolean, text: String)
    /** Server time, so code expiry and staleness do not depend on the TV's clock. */
    fun serverNow(): Long
}

/**
 * Lets paired phones reach the TV through Firebase from any network, including voice recorded on
 * the phone. Runs while the assistant screen is visible, like the local-network server.
 */
class RelayManager(
    private val config: RelayConfig?,
    private val backend: RelayBackend?,
    private val store: KeyValueStore,
    private val scope: CoroutineScope,
    private val onCommand: suspend (PairedDevice, CompanionCommand) -> CommandResult,
    private val newId: () -> String = { RelayProtocol.newId() }
) {
    private val TAG = "RelayManager"
    private val _ui = MutableStateFlow(
        if (config == null || backend == null) RelayUiState(RelayStatus.UNAVAILABLE, UNAVAILABLE_MESSAGE) else RelayUiState()
    )
    val ui: StateFlow<RelayUiState> = _ui.asStateFlow()

    private var job: Job? = null
    private var tvId: String? = null
    private val watchers = mutableListOf<AutoCloseable>()
    private var knownPhones: Set<String>? = null
    private var phonesById: Map<String, PairedDevice> = emptyMap()
    private var inbox: Channel<Pair<String, Map<String, Any?>>>? = null

    fun start() {
        if (config == null) return
        val be = backend ?: return
        if (job?.isActive == true) return
        _ui.value = _ui.value.copy(status = RelayStatus.CONNECTING, message = null)
        job = scope.launch {
            try {
                val uid = be.signIn()
                val id = ownTvId(be, uid)
                tvId = id
                be.setOnline(id, true)
                val queue = Channel<Pair<String, Map<String, Any?>>>(Channel.UNLIMITED)
                inbox = queue
                watchers += be.watchPhones(id, ::onPhones) { fail(it) }
                watchers += be.watchInbox(id, { key, raw -> queue.trySend(key to raw) }) { fail(it) }
                _ui.value = _ui.value.copy(status = RelayStatus.READY)
                newCode()
                for ((key, raw) in queue) handle(be, id, key, raw)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Relay failed", e)
                fail(CONNECT_FAILED)
            }
        }
    }

    fun stop() {
        val be = backend ?: return
        val id = tvId
        watchers.forEach { runCatching { it.close() } }
        watchers.clear()
        inbox?.close()
        inbox = null
        job?.cancel()
        job = null
        knownPhones = null
        if (id != null) scope.launch { runCatching { be.setOnline(id, false) } }
        if (_ui.value.status != RelayStatus.UNAVAILABLE) {
            _ui.value = _ui.value.copy(status = RelayStatus.OFF, pairingUrl = null)
        }
    }

    /** Shows a fresh one-time QR. The old code stops working. */
    fun newCode() {
        val cfg = config ?: return
        val be = backend ?: return
        val id = tvId ?: return
        if (_ui.value.status != RelayStatus.READY) return
        val code = newId()
        val expiresAt = be.serverNow() + RelayProtocol.CODE_TTL_MS
        scope.launch {
            try {
                be.setPairing(id, code, expiresAt)
                _ui.value = _ui.value.copy(
                    pairingUrl = RelayProtocol.pairingUrl(cfg.projectId, id, code, cfg.databaseUrl),
                    codeExpiresAt = expiresAt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not set a pairing code", e)
                fail(CONNECT_FAILED)
            }
        }
    }

    fun removePhone(uid: String) {
        val be = backend ?: return
        val id = tvId ?: return
        scope.launch { runCatching { be.removePhone(id, uid) } }
    }

    /** Adds a line to the conversation on paired phones. */
    fun publish(fromUser: Boolean, text: String) {
        val be = backend ?: return
        val id = tvId ?: return
        if (_ui.value.status != RelayStatus.READY || text.isBlank()) return
        scope.launch { runCatching { be.pushOutbox(id, fromUser, text.take(1000)) } }
    }

    private suspend fun ownTvId(be: RelayBackend, uid: String): String {
        val saved = store.get(KEY_TV).takeIf { store.get(KEY_UID) == uid && RelayProtocol.isValidId(it) }
        if (saved != null && be.claim(saved, uid)) return saved
        // New sign-in (app data cleared) or an id someone else holds: start over with a new id.
        repeat(3) {
            val id = newId()
            if (be.claim(id, uid)) {
                store.put(KEY_UID, uid)
                store.put(KEY_TV, id)
                return id
            }
        }
        throw IllegalStateException("Could not claim a TV id")
    }

    private fun onPhones(phones: List<PairedDevice>) {
        val sorted = phones.sortedBy { it.pairedAt }
        phonesById = sorted.associateBy { it.id }
        val previous = knownPhones
        knownPhones = sorted.map { it.id }.toSet()
        _ui.value = _ui.value.copy(phones = sorted)
        if (sorted.size > RelayProtocol.MAX_PHONES) {
            sorted.drop(RelayProtocol.MAX_PHONES).forEach { removePhone(it.id) }
        }
        // A phone used the code: replace it, so the old QR cannot pair anything else.
        if (previous != null && sorted.any { it.id !in previous }) newCode()
    }

    private suspend fun handle(be: RelayBackend, id: String, key: String, raw: Map<String, Any?>) {
        // Delete first, so a message that crashes the handler is not run again.
        runCatching { be.deleteInbox(id, key) }
        when (val parsed = RelayProtocol.parse(raw, be.serverNow())) {
            is ParseResult.Invalid -> Log.w(TAG, "Ignored inbox message: ${parsed.reason}")
            ParseResult.Stale -> be.pushOutbox(id, false, STALE_MESSAGE)
            is ParseResult.Ok -> {
                val phone = phonesById[parsed.message.from] ?: return
                val result = try {
                    onCommand(phone, parsed.message.command)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Command failed", e)
                    CommandResult(false, "Алдаа гарлаа.")
                }
                if (!result.alreadyPublished) runCatching { be.pushOutbox(id, false, result.message) }
            }
        }
    }

    private fun fail(message: String) {
        _ui.value = _ui.value.copy(status = RelayStatus.ERROR, message = message, pairingUrl = null)
    }

    companion object {
        private const val KEY_TV = "relay.tv"
        private const val KEY_UID = "relay.uid"
        const val UNAVAILABLE_MESSAGE =
            "Интернэтээр холбогдох боломж Firebase (Realtime Database-тэй) тохируулсны дараа нээгдэнэ. README-ийг үзнэ үү."
        const val CONNECT_FAILED =
            "Firebase-д холбогдож чадсангүй. Интернэт, Anonymous нэвтрэлт болон Realtime Database-ийн дүрмийг шалгана уу."
        const val STALE_MESSAGE = "2 минутаас өмнө илгээсэн тушаалыг гүйцэтгээгүй (ТВ дээр туслах нээлттэй биш байсан)."
    }
}
