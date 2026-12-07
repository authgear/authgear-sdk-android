package com.oursky.authgear.authflow

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.URI

// A real local server is the only way to test the callbacks of OkHttp's WebSocketListener.
class OkHttpLoginLinkConnectionTest {
    private lateinit var server: MockWebServer

    @Before
    fun startServer() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stopServer() {
        server.shutdown()
    }

    // OkHttp reads ws: as http:, so the URL of the server is written as ws:.
    private fun connect(): OkHttpLoginLinkConnection {
        return OkHttpLoginLinkConnection(authflowWebSocketClient, URI("ws://localhost:${server.port}/_internals/websocket?x=1"))
    }

    private fun serverSide(onOpen: (WebSocket) -> Unit): CompletableDeferred<WebSocket> {
        val opened = CompletableDeferred<WebSocket>()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onOpen(webSocket)
                opened.complete(webSocket)
            }
        }))
        return opened
    }

    private fun <T> within(block: suspend CoroutineScope.() -> T): T = runBlocking { withTimeout(10_000) { block() } }

    @Test
    fun opensAfterTheHandshakeAtThePathOfTheUrl() = within {
        serverSide { }
        val c = connect()
        try {
            c.open()
            val request = server.takeRequest()
            assertEquals("/_internals/websocket?x=1", request.path)
            assertEquals("websocket", request.getHeader("Upgrade"))
        } finally {
            c.close()
        }
    }

    @Test
    fun receivesTheTextsInOrder() = within {
        serverSide { it.send("first"); it.send("second") }
        val c = connect()
        try {
            c.open()
            assertEquals("first", c.receive())
            assertEquals("second", c.receive())
        } finally {
            c.close()
        }
    }

    @Test
    fun aBinaryFrameIsReadAsUtf8Text() = within {
        serverSide { it.send("""{"kind":"refresh"}""".encodeUtf8()) }
        val c = connect()
        try {
            c.open()
            assertEquals("""{"kind":"refresh"}""", c.receive())
        } finally {
            c.close()
        }
    }

    @Test
    fun whenTheServerClosesTheBufferedMessagesComeFirstThenTheConnectionIsLost() = within {
        serverSide { it.send("last"); it.close(1000, "idle") }
        val c = connect()
        try {
            c.open()
            assertEquals("last", c.receive())
            try {
                c.receive()
                fail()
            } catch (e: AuthflowLoginLinkConnectionLostException) {
                // Lost.
            }
        } finally {
            c.close()
        }
    }

    @Test
    fun aHandshakeTheServerRefusesFailsOpenWithTheCause() = within {
        server.enqueue(MockResponse().setResponseCode(404))
        val c = connect()
        try {
            c.open()
            fail()
        } catch (e: IOException) {
            assertTrue(e is java.net.ProtocolException)
        } finally {
            c.close()
        }
    }

    @Test
    fun aServerThatIsNotThereFailsOpen() = within {
        server.shutdown()
        val c = connect()
        try {
            c.open()
            fail()
        } catch (e: IOException) {
            // Refused.
        } finally {
            c.close()
        }
    }

    @Test
    fun theClientPingsEveryTenSecondsAndBoundsTheHandshake() {
        val client = authflowWebSocketClient
        assertEquals(10_000, client.pingIntervalMillis)
        assertEquals(10_000, client.callTimeoutMillis)
        // No read timeout: the connection is quiet until the link is approved.
        assertEquals(0, client.readTimeoutMillis)
    }

    @Test
    fun aQuietConnectionStaysOpenAndAnswersPingsLongerThanTheHandshakeTimeout() = within {
        // Ping every second and a call timeout of 1 s: the connection must outlive both, because the server answers
        // each ping and the call timeout only bounds the handshake.
        val client = newAuthflowWebSocketClient(pingIntervalSeconds = 1, handshakeTimeoutSeconds = 1)
        val sender = serverSide { }
        val c = OkHttpLoginLinkConnection(client, URI("ws://localhost:${server.port}/"))
        try {
            c.open()
            kotlinx.coroutines.delay(3_000)
            sender.await().send("after the quiet time")
            assertEquals("after the quiet time", c.receive())
        } finally {
            c.close()
        }
    }

    @Test
    fun aServerThatNeverAnswersTheHandshakeFailsOpenAfterTheHandshakeTimeout() = within {
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
        val client = newAuthflowWebSocketClient(pingIntervalSeconds = 1, handshakeTimeoutSeconds = 1)
        val c = OkHttpLoginLinkConnection(client, URI("ws://localhost:${server.port}/"))
        val started = System.nanoTime()
        try {
            c.open()
            fail()
        } catch (e: IOException) {
            val seconds = (System.nanoTime() - started) / 1_000_000_000.0
            assertTrue("failed after $seconds s", seconds < 5)
        } finally {
            c.close()
        }
    }

    @Test
    fun closeEndsAPendingReceiveAndASecondCloseIsHarmless() = within {
        serverSide { }
        val c = connect()
        c.open()
        val pending = async {
            try {
                c.receive()
                "received"
            } catch (e: AuthflowLoginLinkConnectionLostException) {
                "lost"
            }
        }
        c.close()
        assertEquals("lost", pending.await())
        c.close()
    }
}
