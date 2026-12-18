package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Date

// The helpers read a JsonObject the way the Authentication Flow API writes it. An absent key and a null are the same.

internal fun authflowInvalidResponse(detail: String): Nothing {
    throw AuthgearException("unexpected response from the server: $detail. Contact Authgear support.")
}

internal fun JsonObject.authflowString(key: String): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    return if (primitive.isString) primitive.content else null
}

internal fun JsonObject.authflowRequiredString(key: String): String {
    return authflowString(key) ?: authflowInvalidResponse("missing $key")
}

internal fun JsonObject.authflowBoolean(key: String, default: Boolean): Boolean {
    return (this[key] as? JsonPrimitive)?.booleanOrNull ?: default
}

internal fun JsonObject.authflowInt(key: String): Int? {
    return (this[key] as? JsonPrimitive)?.intOrNull
}

internal fun JsonObject.authflowDouble(key: String): Double? {
    return (this[key] as? JsonPrimitive)?.doubleOrNull
}

internal fun JsonObject.authflowObject(key: String): JsonObject? {
    return this[key] as? JsonObject
}

/** An array, or an empty list when the key is absent or null (the server sends null for an empty list). */
internal fun JsonObject.authflowArray(key: String): List<JsonElement> {
    return (this[key] as? JsonArray) ?: emptyList()
}

internal fun JsonObject.authflowStringList(key: String): List<String> {
    return authflowArray(key).mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
}

internal fun <T> JsonObject.authflowObjectList(key: String, decode: (JsonObject) -> T): List<T> {
    return authflowArray(key).map { element ->
        val obj = element as? JsonObject ?: authflowInvalidResponse("$key has an item that is not an object")
        decode(obj)
    }
}

/** A raw JSON object for the app, such as WebAuthn options. */
internal fun JsonObject.authflowJSONObject(key: String): JSONObject? {
    return authflowObject(key)?.let { JSONObject(it.toString()) }
}

/**
 * A raw JSON value for the app: a Boolean, a String, a Long for a number with no fraction or exponent,
 * a Double for any other number, a JSONObject, a JSONArray, or null.
 */
internal fun authflowJsonToAny(element: JsonElement?): Any? {
    return when (element) {
        null, JsonNull -> null
        is JsonObject -> JSONObject(element.toString())
        is JsonArray -> JSONArray(element.toString())
        is JsonPrimitive -> {
            if (element.isString) {
                element.content
            } else {
                element.booleanOrNull
                    ?: element.content.toLongOrNull().takeIf { element.content.none { c -> c == '.' || c == 'e' || c == 'E' } }
                    ?: element.doubleOrNull
            }
        }
    }
}

/**
 * Go sends fractional seconds only when they are not zero, and a zero time as `0001-01-01T00:00:00Z`.
 * OffsetDateTime reads `Z`, an offset, and any fraction up to nanoseconds.
 */
internal fun authflowDecodeDate(text: String): Date {
    try {
        return Date(OffsetDateTime.parse(text).toInstant().toEpochMilli())
    } catch (e: DateTimeParseException) {
        authflowInvalidResponse("invalid time")
    }
}
