package net.cloudpilotemu.android.engine

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Client for the network-redirection proxy protocol.
 *
 * This is the same protocol CloudpilotEmu uses on the web: a local
 * "network backend" process (on the PC, listening on ports 8666/8667 by
 * default) exposes `POST /network-proxy/handshake`, which returns a
 * session token, and a WebSocket at `/network-proxy/connect?token=...`
 * over which binary buffers are exchanged with the emulated guest.
 *
 * Buffers are queued on [onMessage] in FIFO order; callers drain them
 * into the emulator's suspended network context (SuspendContextNetworkRpc
 * / proxy disconnect handling lives in the JNI layer).
 */
class ProxyClient(private val logger: (String) -> Unit = { Log.i(TAG, it) }) {

    private val httpClient: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

    private var webSocket: WebSocket? = null
    private var token: String? = null
    private var baseUrl: String? = null

    /** Incoming binary buffers from the proxy, in arrival order. */
    @Volatile var onMessage: ((ByteArray) -> Unit)? = null

    /** Called when the WebSocket closes or fails. */
    @Volatile var onDisconnected: (() -> Unit)? = null

    @Synchronized
    fun isConnected(): Boolean = webSocket != null && token != null

    /**
     * Normalizes a user-entered proxy address (mirrors the web
     * `normalizeProxyAddress` helper): a bare host gets the default
     * HTTP/HTTPS port, `host:port` keeps its port with the current page
     * protocol, and a full URL keeps its scheme.
     *
     * Note: on Android there is no "page protocol", so bare hosts use
     * plain HTTP unless the input already carries a scheme.
     */
    fun normalizeProxyAddress(input: String): String? {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null

        val hasScheme = trimmed.contains("://")
        val isSecureHint = trimmed.startsWith("https://", ignoreCase = true)

        return when {
            hasScheme -> trimmed.trimEnd('/')
            trimmed.contains(':') -> "http://$trimmed"
            isSecureHint -> "https://$trimmed:8667"
            else -> "http://$trimmed:8666"
        }
    }

    @Synchronized
    fun disconnect() {
        try {
            webSocket?.close(1000, "client disconnect")
        } catch (e: Exception) {
            logger("proxy disconnect failed: ${e.message}")
        }
        webSocket = null
        token = null
        baseUrl = null
    }

    /**
     * Performs the handshake and opens the WebSocket. Returns true on
     * success. Must be called from a background thread (blocking I/O).
     */
    @Synchronized
    fun connect(address: String): Boolean {
        if (isConnected()) return true

        val base = normalizeProxyAddress(address) ?: return false
        baseUrl = base

        return try {
            val body = "{}".toRequestBody("application/json".toMediaType())
            val request =
                Request.Builder()
                    .url("$base/network-proxy/handshake")
                    .post(body)
                    .build()

            httpClient.newCall(request).execute().use { response: Response ->
                if (!response.isSuccessful) {
                    logger("proxy handshake failed: HTTP ${response.code}")
                    return false
                }

                val text = response.body?.string() ?: ""
                val json = JSONObject(text)
                val version = json.optInt("version", -1)
                val compatVersion = json.optInt("compatVersion", -1)
                if (version < 0 || compatVersion < 0 || compatVersion != PROXY_VERSION) {
                    logger(
                        "proxy handshake incompatible: host version=$version compat=$compatVersion, expected $PROXY_VERSION")
                    return false
                }

                val sessionToken = json.optString("token", "")
                if (sessionToken.isEmpty()) {
                    logger("proxy handshake returned no token")
                    return false
                }
                token = sessionToken
            }

            val wsBase = base.replaceFirst(Regex("^https://"), "wss://").replaceFirst(Regex("^http://"), "ws://")
            val wsRequest = Request.Builder().url("$wsBase/network-proxy/connect?token=$token").build()

            webSocket =
                httpClient.newWebSocket(
                    wsRequest,
                    object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                            onMessage?.invoke(bytes.toByteArray())
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            // The protocol is binary; ignore text frames.
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            synchronized(this@ProxyClient) {
                                if (this@ProxyClient.webSocket === webSocket) {
                                    this@ProxyClient.webSocket = null
                                    this@ProxyClient.token = null
                                }
                            }
                            onDisconnected?.invoke()
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            logger("proxy websocket failure: ${t.message}")
                            synchronized(this@ProxyClient) {
                                if (this@ProxyClient.webSocket === webSocket) {
                                    this@ProxyClient.webSocket = null
                                    this@ProxyClient.token = null
                                }
                            }
                            onDisconnected?.invoke()
                        }
                    })

            true
        } catch (e: Exception) {
            logger("proxy connect failed: ${e.message}")
            token = null
            baseUrl = null
            false
        }
    }

    /** Sends one binary buffer to the proxy. Returns false when not connected. */
    @Synchronized
    fun send(data: ByteArray): Boolean {
        val socket = webSocket ?: return false
        return try {
            socket.send(data.toByteString())
        } catch (e: Exception) {
            logger("proxy send failed: ${e.message}")
            false
        }
    }

    private companion object {
        const val TAG = "ProxyClient"
        const val PROXY_VERSION = 3
    }
}
