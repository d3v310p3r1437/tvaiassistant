package com.example.companion

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

/** What the TV answered to a phone's command. */
data class CommandResult(
    val ok: Boolean,
    val message: String,
    /** True when the answer already went to the phones' conversation, so it is not sent twice. */
    val alreadyPublished: Boolean = false
)

/** One line of the conversation, shown on the phone. */
data class CompanionEvent(val id: Long, val fromUser: Boolean, val text: String)

/**
 * A small web server on the TV for phones on the same Wi-Fi. It serves the phone page (a web app,
 * nothing to install) and a JSON API that needs the secret each phone got when it paired.
 *
 * It runs only while the assistant's screen is open, and it is announced on the local network as
 * `_tvassistant._tcp` (NSD) so a future phone app can find the TV without the QR.
 */
class CompanionServer(
    private val context: Context,
    private val pairing: PairingStore,
    port: Int,
    private val onCommand: suspend (PairedDevice, CompanionCommand) -> CommandResult,
    private val onDevicesChanged: () -> Unit
) : NanoHTTPD(port) {
    private val TAG = "CompanionServer"
    private val pairLimiter = AttemptLimiter()
    private val events = ArrayDeque<CompanionEvent>()
    private var nextEventId = 1L
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null

    /** Adds a line to the conversation the phones show. */
    @Synchronized
    fun publish(fromUser: Boolean, text: String) {
        if (text.isBlank()) return
        events.addLast(CompanionEvent(nextEventId++, fromUser, text.take(1000)))
        while (events.size > MAX_EVENTS) events.removeFirst()
    }

    @Synchronized
    private fun eventsSince(since: Long): List<CompanionEvent> = events.filter { it.id > since }

    override fun serve(session: IHTTPSession): Response = try {
        // Read the whole body up front, even when the request is then refused: NanoHTTPD keeps the
        // connection open, and unread body bytes would be taken as the start of the next request.
        val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
        if (length > MAX_BODY) {
            json(Response.Status.BAD_REQUEST, JSONObject().put("error", "too_large"))
        } else {
            val body = if (length > 0) {
                val files = HashMap<String, String>()
                session.parseBody(files)
                files["postData"]
            } else {
                null
            }
            currentBody.set(body)
            route(session)
        }
    } catch (e: Exception) {
        Log.w(TAG, "Request failed: ${session.uri}", e)
        json(Response.Status.INTERNAL_ERROR, JSONObject().put("error", "server"))
    }

    private fun route(session: IHTTPSession): Response {
        val uri = session.uri
        val method = session.method
        return when {
            method == Method.GET && (uri == "/" || uri == "/index.html") -> asset("index.html", "text/html; charset=utf-8")
            method == Method.GET && uri == "/app.js" -> asset("app.js", "application/javascript; charset=utf-8")
            method == Method.GET && uri == "/style.css" -> asset("style.css", "text/css; charset=utf-8")
            method == Method.GET && uri == "/manifest.webmanifest" -> asset("manifest.webmanifest", "application/manifest+json")
            method == Method.GET && uri in IMAGES -> image(uri.removePrefix("/"))
            method == Method.POST && uri == "/api/pair" -> pair(session)
            uri.startsWith("/api/") -> authed(session) { device -> api(session, device) }
            else -> json(Response.Status.NOT_FOUND, JSONObject().put("error", "not_found"))
        }
    }

    private fun pair(session: IHTTPSession): Response {
        if (!pairLimiter.tryAcquire()) {
            return json(Response.Status.TOO_MANY_REQUESTS, JSONObject().put("error", "too_many_attempts"))
        }
        val body = readJson(session) ?: return badRequest()
        val result = pairing.redeem(body.optString("token"), body.optString("name"))
            ?: return json(Response.Status.FORBIDDEN, JSONObject().put("error", "invalid_or_expired_code"))
        onDevicesChanged()
        val (device, secret) = result
        return json(
            Response.Status.OK,
            JSONObject().put("deviceId", device.id).put("name", device.name).put("secret", secret)
        )
    }

    private fun authed(session: IHTTPSession, block: (PairedDevice) -> Response): Response {
        val secret = session.headers["authorization"]?.removePrefix("Bearer ")?.trim()
        val device = pairing.authenticate(secret)
            ?: return json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "not_paired"))
        return block(device)
    }

    private fun api(session: IHTTPSession, device: PairedDevice): Response {
        val uri = session.uri
        val method = session.method
        return when {
            method == Method.GET && uri == "/api/me" ->
                json(Response.Status.OK, JSONObject().put("deviceId", device.id).put("name", device.name))
            method == Method.GET && uri == "/api/events" -> {
                val since = session.parameters["since"]?.firstOrNull()?.toLongOrNull() ?: 0L
                val arr = JSONArray()
                eventsSince(since).forEach {
                    arr.put(JSONObject().put("id", it.id).put("fromUser", it.fromUser).put("text", it.text))
                }
                json(Response.Status.OK, JSONObject().put("events", arr))
            }
            method == Method.POST && uri == "/api/command" -> {
                val body = readJson(session) ?: return badRequest()
                val command = when (body.optString("type")) {
                    "text" -> CompanionProtocol.cleanText(body.optString("text"))?.let { CompanionCommand.Text(it) }
                    "key" -> CompanionProtocol.parseKey(body.optString("key"))?.let { CompanionCommand.Key(it) }
                    "link" -> CompanionProtocol.parseYouTube(body.optString("url"))?.let { CompanionCommand.OpenYouTube(it) }
                        ?: return json(
                            Response.Status.OK,
                            JSONObject().put("ok", false).put("message", "Зөвхөн YouTube-ийн холбоос нээж чадна.")
                        )
                    else -> null
                } ?: return badRequest()
                val result = runBlocking { onCommand(device, command) }
                json(Response.Status.OK, JSONObject().put("ok", result.ok).put("message", result.message))
            }
            method == Method.DELETE && uri == "/api/device" -> {
                pairing.remove(device.id)
                onDevicesChanged()
                json(Response.Status.OK, JSONObject().put("ok", true))
            }
            else -> json(Response.Status.NOT_FOUND, JSONObject().put("error", "not_found"))
        }
    }

    /** Body of the request being served on this thread, read in [serve]. */
    private val currentBody = ThreadLocal<String?>()

    @Suppress("UNUSED_PARAMETER")
    private fun readJson(session: IHTTPSession): JSONObject? {
        val raw = currentBody.get() ?: return null
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            null
        }
    }

    private fun badRequest() = json(Response.Status.BAD_REQUEST, JSONObject().put("error", "bad_request"))

    private fun json(status: Response.Status, body: JSONObject): Response =
        NanoHTTPD.newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString()).also(::secure)

    private fun asset(name: String, mime: String): Response {
        val bytes = context.assets.open("companion/$name").use { it.readBytes() }
        return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, mime, String(bytes, Charsets.UTF_8)).also(::secure)
    }

    /** The Цуурай mark and icons for the phone page (binary files, so not read as text). */
    private fun image(name: String): Response {
        val bytes = context.assets.open("companion/$name").use { it.readBytes() }
        val mime = if (name.endsWith(".svg")) "image/svg+xml" else "image/png"
        return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, mime, bytes.inputStream(), bytes.size.toLong()).also(::secure)
    }

    private fun secure(response: Response) {
        response.addHeader("Cache-Control", "no-store")
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("X-Frame-Options", "DENY")
        response.addHeader("Referrer-Policy", "no-referrer")
        response.addHeader(
            "Content-Security-Policy",
            "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'"
        )
    }

    fun startServing() {
        start(SOCKET_READ_TIMEOUT, true)
        registerNsd()
    }

    fun stopServing() {
        unregisterNsd()
        stop()
    }

    private fun registerNsd() {
        val manager = context.getSystemService(NsdManager::class.java) ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "Tsuurai TV"
            serviceType = SERVICE_TYPE
            port = listeningPort
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                Log.i(TAG, "NSD registered: ${info.serviceName}")
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD failed: $errorCode")
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsdManager = manager
            nsdListener = listener
        } catch (e: Exception) {
            Log.w(TAG, "NSD registration failed", e)
        }
    }

    private fun unregisterNsd() {
        val listener = nsdListener ?: return
        try {
            nsdManager?.unregisterService(listener)
        } catch (_: Exception) {
        }
        nsdListener = null
    }

    companion object {
        /** Image files the phone page may load; nothing else under assets is served. */
        val IMAGES = setOf(
            "/favicon.svg", "/tsuurai-mark.svg", "/icon-192.png", "/icon-512.png",
            "/icon-maskable-512.png", "/apple-touch-icon-180.png"
        )
        const val DEFAULT_PORT = 8765
        const val SERVICE_TYPE = "_tvassistant._tcp"
        private const val MAX_EVENTS = 50
        private const val MAX_BODY = 8 * 1024

        /** The TV's IPv4 address on the local network, or null when it has none. */
        fun lanAddress(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }

        fun pairingUrl(host: String, port: Int, token: String) = "http://$host:$port/#pair=$token"
    }
}
