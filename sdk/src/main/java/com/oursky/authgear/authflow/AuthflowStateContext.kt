package com.oursky.authgear.authflow

import kotlinx.coroutines.CoroutineScope

internal class AuthflowStateContext(
    val containerName: String,
    /** The flow type the SDK created the flow with. A signup_login flow's `type` changes as it runs; this does not. */
    val createdFlowType: AuthflowType,
    /** Null for ACCOUNT_RECOVERY, which issues no code. */
    val codeVerifier: String?,
    val api: AuthflowApi,
    val scope: CoroutineScope
)

/** How a state sends `input`, `batchInput` and `refresh`. A state holds it so that tests need no `Authgear`. */
internal interface AuthflowApi {
    /** POSTs `body` to `path` and returns the response body. */
    suspend fun post(path: String, body: String): String
}
