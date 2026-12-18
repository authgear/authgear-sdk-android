package com.oursky.authgear.authflow

import kotlinx.serialization.json.JsonObject
import org.json.JSONObject

/** The current step of a flow. */
class AuthflowAction internal constructor(
    val type: AuthflowActionType,
    val identification: AuthflowIdentification?,
    val authentication: AuthflowAuthentication?,
    val data: AuthflowData,
    /** The `type` as the server sent it, so an app can read the value of an [AuthflowActionType.UNKNOWN]. */
    val rawType: String,
    /** The `identification` as the server sent it, or null when there is none. */
    val rawIdentification: String?,
    /** The `authentication` as the server sent it, or null when there is none. */
    val rawAuthentication: String?,
    internal val rawDataJson: JsonObject
) {
    /**
     * `action.data` as the server sent it, with every field. It is a new object on each call, so editing it
     * changes nothing in the state.
     */
    val rawData: JSONObject
        get() = JSONObject(rawDataJson.toString())
}
