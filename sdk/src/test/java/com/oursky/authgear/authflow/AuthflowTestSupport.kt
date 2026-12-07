package com.oursky.authgear.authflow

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** An AuthflowApi that fails the test when a state sends a request, unless a test gives it a reply. */
internal class StubAuthflowApi(private val reply: ((String, String) -> String)? = null) : AuthflowApi {
    val requests = mutableListOf<Pair<String, String>>()

    override suspend fun post(path: String, body: String): String {
        requests.add(path to body)
        val reply = this.reply ?: throw AssertionError("unexpected request to $path")
        return reply(path, body)
    }
}

internal fun testContext(
    flowType: AuthflowType = AuthflowType.LOGIN,
    containerName: String = "default",
    codeVerifier: String? = "verifier",
    api: AuthflowApi = StubAuthflowApi()
): AuthflowStateContext {
    return AuthflowStateContext(containerName, flowType, codeVerifier, api, CoroutineScope(Job()))
}

internal fun parseObject(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

/** A `result` object with the given `action` JSON. */
internal fun resultJson(type: String, actionJson: String?, name: String = "default"): String {
    val action = if (actionJson == null) "" else ""","action":$actionJson"""
    return """{"state_token":"token1","type":"$type","name":"$name"$action}"""
}

internal fun decodeTestState(text: String, context: AuthflowStateContext = testContext()): AuthflowState {
    return decodeAuthflowState(parseObject(text), context)
}
