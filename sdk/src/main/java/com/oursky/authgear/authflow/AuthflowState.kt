package com.oursky.authgear.authflow

import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import com.oursky.authgear.AuthgearException
import com.oursky.authgear.CancelException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import java.net.URI

/**
 * A step of an Authentication Flow. It is immutable: [input], [batchInput] and [refresh] return the next state.
 */
open class AuthflowState internal constructor(
    val stateToken: String,
    val type: AuthflowType,
    /** The `type` as the server sent it, so an app can read the value of an [AuthflowType.UNKNOWN]. */
    val rawType: String,
    val name: String,
    val action: AuthflowAction,
    /** The server's `result`, kept for `serialize()`. */
    internal val rawResult: JsonObject,
    internal val context: AuthflowStateContext
) {
    val isFinished: Boolean
        get() = action.type == AuthflowActionType.FINISHED

    /**
     * Passes the input of the user to the flow, and returns the next state. It fails with a [com.oursky.authgear.ServerException]
     * when the server rejects the input, such as a wrong password; the state is unchanged, so the user can try again.
     * It fails with an [AuthgearException] when the state is an [AuthflowFinishedState], whose flow the server has
     * deleted: pass it to the finish method instead. The finished state of an account recovery flow is an
     * [AuthflowFinishedState] too, but has no finish method: the flow is complete.
     *
     * @param input The input, such as `AuthflowInput(mapOf("identification" to "email", "login_id" to "user@example.com"))`.
     * @param listener Called with the next state.
     * @param handler The handler of the thread on which the listener is called.
     * @see [AuthflowState.input] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun input(input: AuthflowInput, listener: OnAuthflowStateListener, handler: Handler = Handler(Looper.getMainLooper())) {
        context.scope.launchAuthflow(handler, { runInput(input) }, listener::onSuccess, listener::onFailed)
    }

    /**
     * Passes several inputs, one after another, and returns the state after the last one. See [input].
     * @see [AuthflowState.batchInput] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun batchInput(inputs: List<AuthflowInput>, listener: OnAuthflowStateListener, handler: Handler = Handler(Looper.getMainLooper())) {
        context.scope.launchAuthflow(handler, { runBatchInput(inputs) }, listener::onSuccess, listener::onFailed)
    }

    /**
     * Retrieves the state again from the server, such as after another device approved a login link.
     * @see [AuthflowState.refresh] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun refresh(listener: OnAuthflowStateListener, handler: Handler = Handler(Looper.getMainLooper())) {
        context.scope.launchAuthflow(handler, { runRefresh() }, listener::onSuccess, listener::onFailed)
    }

    /**
     * The state as a string to keep, such as to continue the flow after the app was ended. Pass it to
     * [Authflow.restore] of the container that created the state. It holds the code verifier of the flow, and a
     * finished state also holds its code: do not log or send it, keep it only in encrypted storage, and do not keep
     * a finished state.
     */
    fun serialize(): String {
        return serializeAuthflowState(rawResult, context.containerName, context.createdFlowType, context.codeVerifier)
    }
}

/** The server deletes a finished flow, so asking it again is a mistake. */
private fun AuthflowState.requireNotFinished() {
    if (this is AuthflowFinishedState) {
        val finish = authflowFinishFunctionName(context.createdFlowType)
        throw AuthgearException(
            if (finish == null) "The flow has finished." else "The flow has finished. Pass the state to $finish."
        )
    }
}

private suspend fun AuthflowState.post(path: String, body: String): AuthflowState {
    val text = context.api.post(path, body)
    return decodeAuthflowState(decodeAuthflowResult(text), context)
}

internal suspend fun AuthflowState.runInput(input: AuthflowInput): AuthflowState {
    requireNotFinished()
    return post(AUTHFLOW_INPUT_PATH, authflowInputBody(stateToken, input, null))
}

internal suspend fun AuthflowState.runBatchInput(inputs: List<AuthflowInput>): AuthflowState {
    requireNotFinished()
    return post(AUTHFLOW_INPUT_PATH, authflowInputBody(stateToken, null, inputs))
}

internal suspend fun AuthflowState.runRefresh(): AuthflowState {
    requireNotFinished()
    return post(AUTHFLOW_STATE_PATH, authflowStateTokenBody(stateToken))
}

/** A login link step. Wait for the user to open the link with `waitForLoginLinkApproval`. */
class AuthflowLoginLinkState internal constructor(
    stateToken: String,
    type: AuthflowType,
    rawType: String,
    name: String,
    action: AuthflowAction,
    rawResult: JsonObject,
    context: AuthflowStateContext,
    val data: AuthflowVerifyOobOtpData,
    internal val websocketUri: URI
) : AuthflowState(stateToken, type, rawType, name, action, rawResult, context) {
    /**
     * Waits until the user opens the login link, on this or another device, and passes the next state to the listener.
     *
     * It listens to the server through a websocket, and reconnects after one second when an open connection is lost,
     * such as when the app was in the background. It fails when the connection cannot be opened, or a request fails,
     * such as when the device is offline or the flow has expired; call it again to keep waiting. The websocket does
     * not use the `HTTPClient` of the container, so a custom one does not apply to it.
     *
     * Cancel the returned handle to stop waiting: `onFailed` then gets a [com.oursky.authgear.CancelException], unless
     * the approval was already being checked, which passes the next state as usual.
     *
     * @param listener Called with the next state, or with the failure.
     * @param handler The handler of the thread on which the listener is called.
     * @see [AuthflowLoginLinkState.waitForLoginLinkApproval] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun waitForLoginLinkApproval(listener: OnAuthflowStateListener, handler: Handler = Handler(Looper.getMainLooper())): AuthflowCancellable {
        val job = context.scope.launchAuthflow(
            handler,
            { runWaitForLoginLinkApproval() },
            listener::onSuccess,
            { listener.onFailed(authflowListenerError(it)) }
        )
        return AuthflowCancellable(job)
    }
}

/** The error the listener of a cancellable call gets: a cancel is the SDK's [CancelException], as for every cancelled call. */
internal fun authflowListenerError(throwable: Throwable): Throwable {
    return if (throwable is CancellationException) CancelException(throwable) else throwable
}

/**
 * A flow that finished. It accepts no further input. Pass it to the finish method of the flow, if the flow has one:
 * an account recovery flow issues no code, so it has none.
 */
class AuthflowFinishedState internal constructor(
    stateToken: String,
    type: AuthflowType,
    rawType: String,
    name: String,
    action: AuthflowAction,
    rawResult: JsonObject,
    context: AuthflowStateContext,
    internal val code: String?
) : AuthflowState(stateToken, type, rawType, name, action, rawResult, context)
