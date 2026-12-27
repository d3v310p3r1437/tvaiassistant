package com.example.relay

import com.example.companion.CommandResult
import com.example.companion.CompanionCommand
import com.example.companion.KeyValueStore
import com.example.companion.PairedDevice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class RelayStore : KeyValueStore {
    val map = mutableMapOf<String, String?>()
    override fun get(key: String) = map[key]
    override fun put(key: String, value: String?) {
        map[key] = value
    }
}

private class FakeBackend : RelayBackend {
    var uid = "tv-uid"
    var now = 10_000_000L
    val owners = mutableMapOf<String, String>()
    var pairing: Pair<String, Long>? = null
    var online: Boolean? = null
    var phonesCallback: ((List<PairedDevice>) -> Unit)? = null
    var inboxCallback: ((String, Map<String, Any?>) -> Unit)? = null
    val deleted = mutableListOf<String>()
    val removed = mutableListOf<String>()
    val outbox = mutableListOf<Pair<Boolean, String>>()

    override suspend fun signIn() = uid
    override suspend fun claim(tvId: String, uid: String): Boolean = owners.getOrPut(tvId) { uid } == uid
    override suspend fun setPairing(tvId: String, code: String, expiresAt: Long) {
        pairing = code to expiresAt
    }
    override suspend fun setOnline(tvId: String, online: Boolean) {
        this.online = online
    }
    override fun watchPhones(tvId: String, onChange: (List<PairedDevice>) -> Unit, onError: (String) -> Unit): AutoCloseable {
        phonesCallback = onChange
        return AutoCloseable { phonesCallback = null }
    }
    override fun watchInbox(tvId: String, onMessage: (String, Map<String, Any?>) -> Unit, onError: (String) -> Unit): AutoCloseable {
        inboxCallback = onMessage
        return AutoCloseable { inboxCallback = null }
    }
    override suspend fun deleteInbox(tvId: String, key: String) {
        deleted += key
    }
    override suspend fun removePhone(tvId: String, uid: String) {
        removed += uid
    }
    override suspend fun pushOutbox(tvId: String, fromUser: Boolean, text: String) {
        outbox += fromUser to text
    }
    override fun serverNow() = now
}

private fun phone(id: String, at: Long = 1) = PairedDevice(id, "Утас $id", at, "")

// The manager runs in backgroundScope (its inbox loop never ends), and advanceUntilIdle() skips
// background work, so the tests step it with runCurrent(); nothing here uses delays.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RelayManagerTest {
    private val config = RelayConfig("tv-helper-123", "https://tv-helper-123-default-rtdb.firebaseio.com")
    private val backend = FakeBackend()
    private val store = RelayStore()
    private val commands = mutableListOf<Pair<String, CompanionCommand>>()
    private var result = CommandResult(true, "Болсон")
    private var ids = 0

    private fun TestScope.manager(cfg: RelayConfig? = config) = RelayManager(
        cfg, backend, store, backgroundScope,
        onCommand = { device, command ->
            commands += device.id to command
            result
        },
        newId = { "id" + (ids++).toString().padStart(21, '0') }
    )

    @Test
    fun withoutFirebaseItSaysSoAndDoesNothing() = runTest {
        val m = manager(cfg = null)
        m.start()
        runCurrent()
        assertEquals(RelayStatus.UNAVAILABLE, m.ui.value.status)
        assertEquals(null, backend.online)
    }

    @Test
    fun startClaimsAnIdGoesOnlineAndShowsACode() = runTest {
        val m = manager()
        m.start()
        runCurrent()
        val tv = store.map["relay.tv"]!!
        assertEquals("tv-uid", backend.owners[tv])
        assertEquals(true, backend.online)
        assertEquals(RelayStatus.READY, m.ui.value.status)
        val (code, expiresAt) = backend.pairing!!
        assertEquals(backend.now + RelayProtocol.CODE_TTL_MS, expiresAt)
        assertTrue(m.ui.value.pairingUrl!!.startsWith("https://tv-helper-123.web.app/#tv=$tv&c=$code&db="))
        m.stop()
        runCurrent()
        assertEquals(false, backend.online)
        assertEquals(RelayStatus.OFF, m.ui.value.status)
        assertEquals(null, m.ui.value.pairingUrl)
    }

    @Test
    fun keepsItsIdAcrossRestartsButNotAcrossSignIns() = runTest {
        manager().apply { start(); runCurrent(); stop() }
        val first = store.map["relay.tv"]
        manager().apply { start(); runCurrent(); stop() }
        assertEquals(first, store.map["relay.tv"])
        backend.uid = "new-uid"
        manager().apply { start(); runCurrent(); stop() }
        assertNotEquals(first, store.map["relay.tv"])
    }

    @Test
    fun takesANewIdWhenSomeoneElseOwnsTheSavedOne() = runTest {
        store.put("relay.uid", "tv-uid")
        store.put("relay.tv", "taken-id-0000000000000000")
        backend.owners["taken-id-0000000000000000"] = "someone-else"
        manager().apply { start(); runCurrent() }
        assertNotEquals("taken-id-0000000000000000", store.map["relay.tv"])
    }

    @Test
    fun aNewPhoneUsesUpTheCode() = runTest {
        val m = manager()
        m.start()
        runCurrent()
        val firstCode = backend.pairing!!.first
        backend.phonesCallback!!(listOf(phone("a")))
        runCurrent()
        assertEquals(firstCode, backend.pairing!!.first) // the first snapshot is what was there before
        backend.phonesCallback!!(listOf(phone("a"), phone("b", 2)))
        runCurrent()
        assertNotEquals(firstCode, backend.pairing!!.first)
        assertEquals(listOf("a", "b"), m.ui.value.phones.map { it.id })
    }

    @Test
    fun tooManyPhonesRemovesTheNewest() = runTest {
        val m = manager()
        m.start()
        runCurrent()
        backend.phonesCallback!!((1..10).map { phone("p$it", it.toLong()) })
        runCurrent()
        assertEquals(listOf("p9", "p10"), backend.removed)
    }

    @Test
    fun runsAPairedPhonesCommandAndAnswers() = runTest {
        val m = manager()
        m.start()
        runCurrent()
        backend.phonesCallback!!(listOf(phone("a")))
        backend.inboxCallback!!("k1", mapOf("from" to "a", "type" to "key", "value" to "VOLUME_UP", "createdAt" to backend.now))
        runCurrent()
        assertEquals(listOf("k1"), backend.deleted)
        assertEquals("a", commands.single().first)
        assertEquals(listOf(false to "Болсон"), backend.outbox)

        result = CommandResult(true, "хариулт", alreadyPublished = true)
        backend.inboxCallback!!("k2", mapOf("from" to "a", "type" to "text", "value" to "сайн уу", "createdAt" to backend.now))
        runCurrent()
        assertEquals(1, backend.outbox.size) // the answer was already in the conversation
    }

    @Test
    fun ignoresStrangersBadMessagesAndSaysWhenACommandIsOld() = runTest {
        val m = manager()
        m.start()
        runCurrent()
        backend.phonesCallback!!(listOf(phone("a")))
        backend.inboxCallback!!("k1", mapOf("from" to "stranger", "type" to "text", "value" to "x", "createdAt" to backend.now))
        backend.inboxCallback!!("k2", mapOf("from" to "a", "type" to "shell", "value" to "x", "createdAt" to backend.now))
        backend.inboxCallback!!("k3", mapOf("from" to "a", "type" to "text", "value" to "x", "createdAt" to backend.now - RelayProtocol.STALE_MS - 1))
        runCurrent()
        assertEquals(listOf("k1", "k2", "k3"), backend.deleted)
        assertTrue(commands.isEmpty())
        assertEquals(listOf(false to RelayManager.STALE_MESSAGE), backend.outbox)
    }

    @Test
    fun publishesOnlyWhileConnected() = runTest {
        val m = manager()
        m.publish(false, "before")
        m.start()
        runCurrent()
        m.publish(true, "асуулт")
        runCurrent()
        m.stop()
        m.publish(false, "after")
        runCurrent()
        assertEquals(listOf(true to "асуулт"), backend.outbox)
        assertFalse(backend.outbox.any { it.second == "after" })
    }
}
