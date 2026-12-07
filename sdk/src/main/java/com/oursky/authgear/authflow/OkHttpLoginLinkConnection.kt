package com.oursky.authgear.authflow

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The client of the login link websocket. The platform has no websocket client, and the `HTTPClient` of the container
 * cannot open one, so a custom `HTTPClient` does not apply here. There is no read timeout, because the connection is
 * quiet until the link is approved, and the server closes it when idle.
 */
internal val authflowWebSocketClient: OkHttpClient by lazy {
    OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
}

/** The websocket of a login link, which reports a lost connection to [receive] after the messages it already has. */
internal class OkHttpLoginLinkConnection(client: OkHttpClient, uri: URI) : AuthflowLoginLinkConnection {
    private val opened = AtomicBoolean(false)
    private val openResult = CompletableDeferred<Unit>()
    private val messages = Channel<String>(Channel.UNLIMITED)
    private val webSocket: WebSocket

    init {
        // OkHttp reads `ws:` and `wss:` as `http:` and `https:`.
        val request = Request.Builder().url(uri.toString()).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.set(true)
                openResult.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                messages.trySend(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                messages.trySend(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                messages.close(AuthflowLoginLinkConnectionLostException(null))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                messages.close(AuthflowLoginLinkConnectionLostException(null))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!opened.get()) {
                    // Not opened yet: the failure is the one of the wait, not a lost connection.
                    openResult.completeExceptionally(t)
                }
                messages.close(AuthflowLoginLinkConnectionLostException(t))
            }
        })
    }

    override suspend fun open() {
        openResult.await()
    }

    override suspend fun receive(): String {
        return messages.receive()
    }

    override fun close() {
        // Cancelling makes OkHttp call onFailure, which closes a closed channel again: that is a no-op.
        webSocket.cancel()
        messages.close(AuthflowLoginLinkConnectionLostException(null))
    }
}
