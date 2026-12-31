package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONArray
import org.json.JSONObject

/**
 * A JSON object passed as the input of a step, such as `{"identification": "email", "login_id": "a@b.c"}`.
 *
 * A value is a `String`, a `Boolean`, a `Number`, `null`, a `Map` with `String` keys, an `Iterable` or an `Array`
 * of values, another [AuthflowInput], or an `org.json.JSONObject` or `JSONArray`, such as the WebAuthn JSON of a
 * state. Any other value is a mistake, and the constructor throws an `AuthgearException`.
 *
 * The SDK adds `state_token` from the state that the input is passed to, so do not add it.
 */
class AuthflowInput(fields: Map<String, Any?>) {
    internal val json: JsonObject = authflowInputObject(fields)
}

private fun authflowInputObject(fields: Map<*, *>): JsonObject {
    val content = LinkedHashMap<String, JsonElement>()
    for ((key, value) in fields) {
        if (key !is String) {
            throw AuthgearException("AuthflowInput does not accept a Map whose keys are not Strings. Use a String key.")
        }
        content[key] = authflowInputValue(value)
    }
    return JsonObject(content)
}

private fun authflowInputValue(value: Any?): JsonElement {
    return when (value) {
        null -> JsonNull
        JSONObject.NULL -> JsonNull
        is String -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Number -> {
            if ((value is Double && !value.isFinite()) || (value is Float && !value.isFinite())) {
                throw AuthgearException("AuthflowInput does not accept NaN or an infinite number, which are not JSON.")
            }
            JsonPrimitive(value)
        }
        is AuthflowInput -> value.json
        is JSONObject -> Json.parseToJsonElement(value.toString())
        is JSONArray -> Json.parseToJsonElement(value.toString())
        is Map<*, *> -> authflowInputObject(value)
        is Iterable<*> -> JsonArray(value.map { authflowInputValue(it) })
        is Array<*> -> JsonArray(value.map { authflowInputValue(it) })
        else -> throw AuthgearException(
            "AuthflowInput does not accept a value of type ${value.javaClass.name}. " +
                "Use String, Number, Boolean, null, List, Map, JSONObject, JSONArray or AuthflowInput."
        )
    }
}
