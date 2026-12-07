package com.oursky.authgear.authflow

import com.oursky.authgear.ServerException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.URI

class AuthflowLoginLinkTest {
    private val websocket = "wss://auth.example.com/_internals/websocket?x=1"

    private fun linkJson(canCheck: Boolean) = resultJson(
        "login",
        """{"type":"authenticate","authentication":"primary_oob_otp_email","data":{"type":"verify_oob_otp_data","channel":"email","otp_form":"link","websocket_url":"$websocket","can_resend_at":"0001-01-01T00:00:00Z","can_check":$canCheck}}"""
    )

    private fun linkState(canCheck: Boolean = false): AuthflowLoginLinkState {
        return decodeTestState(linkJson(canCheck)) as AuthflowLoginLinkState
    }

    private val finished = decodeTestState(resultJson("login", """{"type":"finished","data":{"code":"code-1"}}"""))

    /** What a fake connection does at each step. */
    private class FakeConnection(
        private val onOpen: suspend () -> Unit = {},
        private val script: MutableList<suspend () -> String>
    ) : AuthflowLoginLinkConnection {
        var closed = false
            private set
        var received = 0
            private set

        override suspend fun open() = onOpen()

        override suspend fun receive(): String {
            received++
            return script.removeAt(0)()
        }

        override fun close() {
            closed = true
        }
    }

    private fun message(text: String): suspend () -> String = { text }
    private fun lost(): suspend () -> String = { throw AuthflowLoginLinkConnectionLostException(IOException("lost")) }
    private fun forever(): suspend () -> String = { CompletableDeferred<String>().await() }

    private class Fixture(
        val connections: MutableList<FakeConnection>,
        val refreshes: MutableList<AuthflowState>,
        val checkResult: AuthflowState
    ) {
        val connected = mutableListOf<URI>()
        val delays = mutableListOf<Long>()
        var refreshCalls = 0
        var checkCalls = 0
        val checked = mutableListOf<AuthflowState>()
        var refreshHook: suspend () -> Unit = {}
        var checkHook: suspend () -> Unit = {}
        var refreshError: Throwable? = null
        var checkError: Throwable? = null
        var sleepHook: suspend () -> Unit = {}

        fun environment() = AuthflowLoginLinkEnvironment(
            connect = { uri ->
                connected.add(uri)
                connections.removeAt(0)
            },
            refresh = {
                refreshCalls++
                refreshHook()
                refreshError?.let { e -> throw e }
                refreshes.removeAt(0)
            },
            check = {
                checkCalls++
                checked.add(it)
                checkHook()
                checkError?.let { e -> throw e }
                checkResult
            },
            sleep = {
                delays.add(it)
                sleepHook()
            }
        )
    }

    private fun fixture(connections: List<FakeConnection>, refreshes: List<AuthflowState>) =
        Fixture(connections.toMutableList(), refreshes.toMutableList(), finished)

    private fun connection(vararg script: suspend () -> String, onOpen: suspend () -> Unit = {}) =
        FakeConnection(onOpen, script.toMutableList())

    @Test
    fun theWaitConnectsToExactlyTheWebsocketOfTheState() {
        val f = fixture(listOf(connection()), listOf(linkState(canCheck = true)))
        runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        assertEquals(listOf(URI(websocket)), f.connected)
        assertEquals("wss", f.connected[0].scheme)
    }

    @Test
    fun anApprovalMadeBeforeTheConnectionOpenedIsFoundByTheFirstRefresh() {
        val c = connection()
        val f = fixture(listOf(c), listOf(linkState(canCheck = true)))
        val next = runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        assertSame(finished, next)
        assertEquals(1, f.checkCalls)
        assertEquals(1, f.refreshCalls)
        assertEquals(0, c.received)
        assertTrue(c.closed)
    }

    @Test
    fun approvedLaterIsFoundByTheRefreshOfARefreshMessage() {
        val c = connection(message("""{"kind":"refresh"}"""))
        val f = fixture(listOf(c), listOf(linkState(false), linkState(true)))
        val next = runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        assertSame(finished, next)
        assertEquals(1, f.checkCalls)
        assertEquals(2, f.refreshCalls)
        assertTrue(c.closed)
    }

    @Test
    fun theCheckIsPassedToTheLatestRefreshedState() {
        val approved = linkState(true)
        val f = fixture(listOf(connection(message("""{"kind":"refresh"}"""))), listOf(linkState(false), approved))
        runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        assertSame(approved, f.checked.single())
    }

    @Test
    fun anUnknownKindAndTextThatIsNotJsonAreIgnored() {
        val c = connection(
            message("""{"kind":"other"}"""), message("not json"), message("""{"kind":1}"""), message("[]"), message(""),
            message("""{"kind":"refresh"}""")
        )
        val f = fixture(listOf(c), listOf(linkState(false), linkState(true)))
        runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        // One refresh after the connection opened, and one for the refresh message only.
        assertEquals(2, f.refreshCalls)
        assertEquals(6, c.received)
        assertEquals(1, f.checkCalls)
    }

    @Test
    fun aRefreshMessageWhileTheLinkIsNotApprovedKeepsWaiting() {
        val c = connection(message("""{"kind":"refresh"}"""), message("""{"kind":"refresh"}"""), message("""{"kind":"refresh"}"""))
        val f = fixture(listOf(c), listOf(linkState(false), linkState(false), linkState(false), linkState(true)))
        runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        assertEquals(4, f.refreshCalls)
        assertEquals(3, c.received)
        assertEquals(1, f.checkCalls)
    }

    @Test
    fun aLostOpenConnectionReconnectsAfterOneSecondAndRefreshesAgain() {
        val first = connection(lost())
        val second = connection(message("""{"kind":"refresh"}"""))
        val f = fixture(listOf(first, second), listOf(linkState(false), linkState(false), linkState(true)))
        runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        assertEquals(listOf(URI(websocket), URI(websocket)), f.connected)
        assertEquals(listOf(1L), f.delays)
        assertTrue(first.closed)
        assertTrue(second.closed)
        // After connecting, after connecting again, and for the refresh message.
        assertEquals(3, f.refreshCalls)
        assertEquals(1, f.checkCalls)
    }

    @Test
    fun theReconnectDelayDoesNotGrow() {
        val f = fixture(
            listOf(connection(lost()), connection(lost()), connection(lost()), connection()),
            listOf(linkState(false), linkState(false), linkState(false), linkState(true))
        )
        runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
        assertEquals(listOf(1L, 1L, 1L), f.delays)
        assertEquals(4, f.connected.size)
    }

    @Test
    fun aConnectionThatCannotBeOpenedFailsTheWaitAtOnce() {
        val c = connection(onOpen = { throw IOException("refused") })
        val f = fixture(listOf(c), emptyList())
        try {
            runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
            fail()
        } catch (e: IOException) {
            assertEquals("refused", e.message)
        }
        assertEquals(1, f.connected.size)
        assertTrue(f.delays.isEmpty())
        assertTrue(c.closed)
        assertEquals(0, f.checkCalls)
    }

    @Test
    fun aServerErrorOfARefreshFailsTheWaitWithoutRetrying() {
        val c = connection()
        val f = fixture(listOf(c), emptyList())
        f.refreshError = ServerException("NotFound", "FlowNotFound", "flow not found")
        try {
            runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
            fail()
        } catch (e: ServerException) {
            assertEquals("FlowNotFound", e.reason)
        }
        assertEquals(1, f.connected.size)
        assertEquals(1, f.refreshCalls)
        assertTrue(f.delays.isEmpty())
        assertTrue(c.closed)
    }

    @Test
    fun aNetworkErrorOfARefreshAlsoFailsTheWaitWithoutRetrying() {
        val f = fixture(listOf(connection()), emptyList())
        f.refreshError = java.net.UnknownHostException("offline")
        try {
            runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
            fail()
        } catch (e: java.net.UnknownHostException) {
            assertEquals("offline", e.message)
        }
        assertEquals(1, f.refreshCalls)
        assertTrue(f.delays.isEmpty())
    }

    @Test
    fun aRefreshThatFailsAfterAMessageFailsTheWait() {
        val f = fixture(listOf(connection(message("""{"kind":"refresh"}"""))), listOf(linkState(false)))
        f.refreshHook = { if (f.refreshCalls == 2) throw IOException("lost during refresh") }
        try {
            runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
            fail()
        } catch (e: IOException) {
            assertEquals("lost during refresh", e.message)
        }
        assertEquals(2, f.refreshCalls)
        assertTrue(f.delays.isEmpty())
    }

    @Test
    fun aFailedCheckFailsTheWaitAndIsNotRetried() {
        val f = fixture(listOf(connection()), listOf(linkState(true)))
        f.checkError = IOException("check failed")
        try {
            runBlocking { waitForLoginLinkApproval(linkState(), f.environment()) }
            fail()
        } catch (e: IOException) {
            assertEquals("check failed", e.message)
        }
        assertEquals(1, f.checkCalls)
        assertTrue(f.delays.isEmpty())
    }

    // The cancel tests start the wait with launch, wait until it reaches the fake, cancel it, and join it.

    @Test
    fun cancelWhileWaitingForAMessageEndsTheWaitAndClosesTheConnection() = runBlocking {
        val reached = CompletableDeferred<Unit>()
        val c = connection({ reached.complete(Unit); CompletableDeferred<String>().await() })
        val f = fixture(listOf(c), listOf(linkState(false)))
        val result = async { runCatching { waitForLoginLinkApproval(linkState(), f.environment()) } }
        reached.await()
        result.cancel()
        try {
            result.await()
            fail()
        } catch (e: CancellationException) {
            // Cancelled.
        }
        assertEquals(0, f.checkCalls)
        assertTrue(c.closed)
    }

    @Test
    fun cancelDuringTheSleepEndsTheWaitWithoutReconnecting() = runBlocking {
        val reached = CompletableDeferred<Unit>()
        val f = fixture(listOf(connection(lost()), connection()), listOf(linkState(false), linkState(true)))
        f.sleepHook = { reached.complete(Unit); CompletableDeferred<Unit>().await() }
        val job = launch { waitForLoginLinkApproval(linkState(), f.environment()) }
        reached.await()
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, f.connected.size)
        assertEquals(0, f.checkCalls)
    }

    @Test
    fun cancelBeforeTheFirstConnectConnectsNothing() = runBlocking {
        val f = fixture(listOf(connection()), listOf(linkState(true)))
        val job = launch(start = CoroutineStart.LAZY) { waitForLoginLinkApproval(linkState(), f.environment()) }
        job.cancel()
        job.join()
        assertTrue(f.connected.isEmpty())
        assertEquals(0, f.checkCalls)
    }

    @Test
    fun cancelWhileTheCheckIsInFlightStillReturnsTheNextState() = runBlocking {
        val reached = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val f = fixture(listOf(connection()), listOf(linkState(true)))
        f.checkHook = { reached.complete(Unit); release.await() }
        var returned: AuthflowState? = null
        val job = launch { returned = waitForLoginLinkApproval(linkState(), f.environment()) }
        reached.await()
        job.cancel()
        release.complete(Unit)
        job.join()
        // The check ran to its end, and its state was returned although the wait was cancelled meanwhile.
        assertEquals(1, f.checkCalls)
        assertSame(finished, returned)
        Unit
    }

    @Test
    fun cancelWhileTheCheckIsInFlightOnAnotherDispatcherStillReturnsTheNextState() = runBlocking {
        val reached = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val f = fixture(listOf(connection()), listOf(linkState(true)))
        f.checkHook = { reached.complete(Unit); release.await() }
        var returned: AuthflowState? = null
        val job = launch(kotlinx.coroutines.Dispatchers.Default) {
            returned = waitForLoginLinkApproval(linkState(), f.environment())
        }
        reached.await()
        job.cancel()
        release.complete(Unit)
        job.join()
        assertSame(finished, returned)
        Unit
    }

    @Test
    fun cancelledInsideTheRefreshThatReportsTheApprovalNeverSendsTheCheck() = runBlocking {
        lateinit var job: Job
        val f = fixture(listOf(connection()), listOf(linkState(true)))
        f.refreshHook = { job.cancel() }
        job = launch { waitForLoginLinkApproval(linkState(), f.environment()) }
        job.join()
        assertEquals(0, f.checkCalls)
        assertTrue(job.isCancelled)
    }

    @Test
    fun theListenerGetsTheSdkCancelErrorForACancel() {
        val cancelled = authflowListenerError(CancellationException("cancelled"))
        assertTrue(cancelled is com.oursky.authgear.CancelException)
        assertTrue(cancelled.cause is CancellationException)
        val io = IOException("x")
        assertSame(io, authflowListenerError(io))
        val server = ServerException("a", "b", "c")
        assertSame(server, authflowListenerError(server))
    }

    @Test
    fun canCheckIsOnlyForVerifyDataThatIsApproved() {
        assertTrue(authflowCanCheck(linkState(true)))
        assertFalse(authflowCanCheck(linkState(false)))
        assertFalse(authflowCanCheck(decodeTestState(resultJson("login", """{"type":"identify","data":{}}"""))))
        assertFalse(authflowCanCheck(finished))
    }

    @Test
    fun aRefreshEventIsAnObjectWhoseKindIsTheStringRefresh() {
        assertTrue(isAuthflowRefreshEvent("""{"kind":"refresh"}"""))
        assertTrue(isAuthflowRefreshEvent("""{"kind":"refresh","other":1}"""))
        assertFalse(isAuthflowRefreshEvent("""{"kind":"Refresh"}"""))
        assertFalse(isAuthflowRefreshEvent("""{"kind":true}"""))
        assertFalse(isAuthflowRefreshEvent("""{"kind":null}"""))
        assertFalse(isAuthflowRefreshEvent("""{}"""))
        assertFalse(isAuthflowRefreshEvent("""["refresh"]"""))
        assertFalse(isAuthflowRefreshEvent("refresh"))
        assertFalse(isAuthflowRefreshEvent(""))
    }
}
