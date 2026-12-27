package com.example.companion

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

private class MapStore : KeyValueStore {
    val map = mutableMapOf<String, String?>()
    override fun get(key: String) = map[key]
    override fun put(key: String, value: String?) {
        map[key] = value
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PairingAndServerTest {
    private var now = 1_000_000L
    private val store = MapStore()
    private val pairing = PairingStore(store, clock = { now })
    private var server: CompanionServer? = null

    @After
    fun tearDown() {
        server?.stop()
    }

    @Test
    fun tokenIsOneTimeAndExpires() {
        val t = pairing.newToken()
        val (device, secret) = pairing.redeem(t.value, "Pixel 9")!!
        assertEquals("Pixel 9", device.name)
        assertNull("second use", pairing.redeem(t.value, "Other"))

        val t2 = pairing.newToken()
        now += PairingStore.TOKEN_TTL_MS + 1
        assertNull("expired", pairing.redeem(t2.value, "Late"))

        assertEquals(device.id, pairing.authenticate(secret)!!.id)
        assertNull(pairing.authenticate("wrong"))
        assertNull(pairing.authenticate(null))
    }

    @Test
    fun onlyTheSecretHashIsStored() {
        val (_, secret) = pairing.redeem(pairing.newToken().value, "Phone")!!
        val saved = store.map.values.joinToString()
        assertFalse(saved.contains(secret))
        assertTrue(saved.contains(PairingStore.hash(secret)))
    }

    @Test
    fun wrongTokenFails_andNamesAreCleaned() {
        pairing.newToken()
        assertNull(pairing.redeem("0000", "x"))
        val (d, _) = pairing.redeem(pairing.newToken().value, "<script>\"Phone\"</script>")!!
        assertFalse(d.name.contains("<"))
        val (d2, _) = pairing.redeem(pairing.newToken().value, "   ")!!
        assertEquals("Утас", d2.name)
    }

    @Test
    fun removingADevice_revokesIt() {
        val (d, secret) = pairing.redeem(pairing.newToken().value, "Phone")!!
        assertTrue(pairing.remove(d.id))
        assertNull(pairing.authenticate(secret))
        assertFalse(pairing.remove(d.id))
    }

    private fun call(port: Int, method: String, path: String, body: String? = null, secret: String? = null): Pair<Int, String> {
        val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        secret?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        return code to text
    }

    @Test
    fun server_pairsThenRunsCommands_andRejectsStrangers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val received = mutableListOf<CompanionCommand>()
        val s = CompanionServer(context, pairing, 0, onCommand = { _, cmd ->
            received += cmd
            CommandResult(true, "Дууг 30 хувь болголоо.")
        }, onDevicesChanged = {})
        s.start()
        server = s
        val port = s.listeningPort

        assertEquals(200, call(port, "GET", "/").first)
        assertEquals(401, call(port, "POST", "/api/command", """{"type":"text","text":"сайн уу"}""").first)
        assertEquals(403, call(port, "POST", "/api/pair", """{"token":"bad","name":"x"}""").first)

        val token = pairing.newToken().value
        val (code, pairBody) = call(port, "POST", "/api/pair", """{"token":"$token","name":"Утас"}""")
        assertEquals(200, code)
        val secret = JSONObject(pairBody).getString("secret")

        val (c2, cmdBody) = call(port, "POST", "/api/command", """{"type":"text","text":"дууг 30 болго"}""", secret)
        assertEquals(200, c2)
        assertEquals("Дууг 30 хувь болголоо.", JSONObject(cmdBody).getString("message"))
        assertEquals(CompanionCommand.Text("дууг 30 болго"), received.single())

        val (_, linkBody) = call(port, "POST", "/api/command", """{"type":"link","url":"https://example.com"}""", secret)
        assertFalse(JSONObject(linkBody).getBoolean("ok"))
        assertEquals(1, received.size)

        s.publish(false, "Сайн байна уу")
        val (_, events) = call(port, "GET", "/api/events?since=0", secret = secret)
        assertEquals("Сайн байна уу", JSONObject(events).getJSONArray("events").getJSONObject(0).getString("text"))

        assertEquals(200, call(port, "DELETE", "/api/device", secret = secret).first)
        assertEquals(401, call(port, "GET", "/api/me", secret = secret).first)
        assertNotNull(server)
    }
}
