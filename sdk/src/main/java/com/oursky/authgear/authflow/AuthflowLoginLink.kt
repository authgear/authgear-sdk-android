package com.oursky.authgear.authflow

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import kotlin.coroutines.coroutineContext

/** A connection to the `websocket_url` of a login link step. */
internal interface AuthflowLoginLinkConnection {
    /** Returns once the server accepted the connection. Throws when it cannot be opened. */
    suspend fun open()

    /** The next text message. Throws [AuthflowLoginLinkConnectionLostException] when an open connection is lost or closed. */
    suspend fun receive(): String

    fun close()
}

/** An open connection was lost. It is the one failure of the wait that is retried. */
internal class AuthflowLoginLinkConnectionLostException(cause: Throwable?) : Exception(cause)

/** What the wait does outside itself, so that tests drive it without the network. */
internal class AuthflowLoginLinkEnvironment(
    val connect: (URI) -> AuthflowLoginLinkConnection,
    val refresh: suspend (AuthflowState) -> AuthflowState,
    /** Passes `{"check": true}`. */
    val check: suspend (AuthflowState) -> AuthflowState,
    val sleep: suspend (seconds: Long) -> Unit
)

/** The delay before connecting again, so a server that closes connections at once is not called in a loop. */
internal const val AUTHFLOW_LOGIN_LINK_RECONNECT_DELAY_SECONDS = 1L

internal fun authflowLoginLinkEnvironment(): AuthflowLoginLinkEnvironment {
    return AuthflowLoginLinkEnvironment(
        connect = { OkHttpLoginLinkConnection(authflowWebSocketClient, it) },
        refresh = { it.runRefresh() },
        check = { it.runInput(AuthflowInput(mapOf("check" to true))) },
        sleep = { delay(it * 1000) }
    )
}

internal suspend fun AuthflowLoginLinkState.runWaitForLoginLinkApproval(): AuthflowState {
    // Building the client loads the platform trust store, so it is not done on the main thread of a caller.
    withContext(Dispatchers.IO) { authflowWebSocketClient }
    return awaitLoginLinkApproval(this, authflowLoginLinkEnvironment())
}

/**
 * Waits for the link of `state` to be approved, and passes `{"check": true}` to the latest state.
 *
 * The wait is a coroutine, so cancelling it ends a pending open, receive or sleep with a `CancellationException`,
 * and the connection is closed. A cancel that comes before the check is sent ends it too. Once the check is sent
 * the flow has moved on, so the next state is returned even if the wait is cancelled meanwhile.
 */
internal suspend fun awaitLoginLinkApproval(state: AuthflowLoginLinkState, environment: AuthflowLoginLinkEnvironment): AuthflowState {
    val approved = waitUntilCheckable(state, environment)
    coroutineContext.ensureActive()
    // Not retried: the check may have reached the server before a failure.
    return withContext(NonCancellable) { environment.check(approved) }
}

/** The latest state, which a lost connection does not reset: the wait refreshes it again after it reconnects. */
private class LoginLinkProgress(var current: AuthflowState)

private suspend fun waitUntilCheckable(state: AuthflowLoginLinkState, environment: AuthflowLoginLinkEnvironment): AuthflowState {
    val progress = LoginLinkProgress(state)
    while (true) {
        coroutineContext.ensureActive()
        val connection = environment.connect(state.websocketUri)
        val checkable = try {
            listen(connection, progress, environment)
        } finally {
            connection.close()
        }
        if (checkable != null) {
            return checkable
        }
        coroutineContext.ensureActive()
        environment.sleep(AUTHFLOW_LOGIN_LINK_RECONNECT_DELAY_SECONDS)
    }
}

/**
 * Returns the state once it can be checked, or null when the open connection is lost. The server closes an idle
 * connection after 30 seconds, and the system closes it while the app is in the background. Any other failure, such
 * as a connection that cannot be opened or a request that fails, fails the wait.
 */
private suspend fun listen(
    connection: AuthflowLoginLinkConnection,
    progress: LoginLinkProgress,
    environment: AuthflowLoginLinkEnvironment
): AuthflowState? {
    connection.open()
    // Retrieved once the connection is open, so an approval made before is not missed.
    progress.current = environment.refresh(progress.current)
    while (!authflowCanCheck(progress.current)) {
        val message = try {
            connection.receive()
        } catch (e: AuthflowLoginLinkConnectionLostException) {
            return null
        }
        if (isAuthflowRefreshEvent(message)) {
            progress.current = environment.refresh(progress.current)
        }
    }
    return progress.current
}

/** Whether the link of the state has been approved, so `{"check": true}` can be passed. */
internal fun authflowCanCheck(state: AuthflowState): Boolean {
    val data = state.action.data
    return data is AuthflowVerifyOobOtpData && data.canCheck
}

/** Whether a message of the websocket says to retrieve the state again: `{"kind": "refresh"}`. */
internal fun isAuthflowRefreshEvent(message: String): Boolean {
    val element = try {
        Json.parseToJsonElement(message)
    } catch (e: SerializationException) {
        return false
    }
    val kind = (element as? JsonObject)?.get("kind") as? JsonPrimitive ?: return false
    return kind.isString && kind.content == "refresh"
}
