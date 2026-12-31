package com.oursky.authgear.authflow

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The saved form of a state. `result` is the exact `result` the server returned, so restoring decodes it like a
// response. The string holds the code verifier: it must not be logged or sent.

private const val SERIALIZED_STATE_VERSION = 1

internal class SerializedAuthflowState(
    val containerName: String,
    val createdFlowType: AuthflowType,
    val codeVerifier: String?,
    val result: JsonObject
)

internal fun serializeAuthflowState(
    rawResult: JsonObject,
    containerName: String,
    createdFlowType: AuthflowType,
    codeVerifier: String?
): String {
    return buildJsonObject {
        put("version", SERIALIZED_STATE_VERSION)
        put("container", containerName)
        put("created_flow_type", createdFlowType.raw)
        if (codeVerifier != null) {
            put("code_verifier", codeVerifier)
        }
        put("result", rawResult)
    }.toString()
}

/** Throws [AuthflowInvalidSerializedStateException] for text that is not a state saved by this version of the SDK. */
internal fun parseSerializedAuthflowState(text: String): SerializedAuthflowState {
    val root = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (e: SerializationException) {
        null
    } ?: throw AuthflowInvalidSerializedStateException()
    val version = (root["version"] as? JsonPrimitive)?.takeIf { !it.isString }?.content
    if (version != SERIALIZED_STATE_VERSION.toString()) {
        throw AuthflowInvalidSerializedStateException()
    }
    val containerName = root.authflowString("container") ?: throw AuthflowInvalidSerializedStateException()
    val createdFlowType = AuthflowType.fromRaw(root.authflowString("created_flow_type"))
    if (createdFlowType == AuthflowType.UNKNOWN) {
        throw AuthflowInvalidSerializedStateException()
    }
    val codeVerifier = root.authflowString("code_verifier")
    if (createdFlowType != AuthflowType.ACCOUNT_RECOVERY && codeVerifier == null) {
        throw AuthflowInvalidSerializedStateException()
    }
    val result = root.authflowObject("result") ?: throw AuthflowInvalidSerializedStateException()
    return SerializedAuthflowState(containerName, createdFlowType, codeVerifier, result)
}
