package com.oursky.authgear.authflow

import kotlinx.serialization.json.JsonObject
import java.net.URI

/**
 * A step of an Authentication Flow. It is immutable: [input], [batchInput] and [refresh] return the next state.
 */
open class AuthflowState internal constructor(
    val stateToken: String,
    val type: AuthflowType,
    val name: String,
    val action: AuthflowAction,
    /** The server's `result`, kept for `serialize()`. */
    internal val rawResult: JsonObject,
    internal val context: AuthflowStateContext
) {
    val isFinished: Boolean
        get() = action.type == AuthflowActionType.FINISHED
}

/** A login link step. Wait for the user to open the link with `waitForApproval`. */
class AuthflowLoginLinkState internal constructor(
    stateToken: String,
    type: AuthflowType,
    name: String,
    action: AuthflowAction,
    rawResult: JsonObject,
    context: AuthflowStateContext,
    val data: AuthflowVerifyOobOtpData,
    internal val websocketUri: URI
) : AuthflowState(stateToken, type, name, action, rawResult, context)

/** A flow that finished with a code. Pass it to the finish method of the flow. */
class AuthflowFinishedState internal constructor(
    stateToken: String,
    type: AuthflowType,
    name: String,
    action: AuthflowAction,
    rawResult: JsonObject,
    context: AuthflowStateContext,
    internal val code: String
) : AuthflowState(stateToken, type, name, action, rawResult, context)
