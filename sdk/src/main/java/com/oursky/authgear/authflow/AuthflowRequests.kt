package com.oursky.authgear.authflow

import com.oursky.authgear.AuthenticateOptions
import com.oursky.authgear.AuthgearCore
import com.oursky.authgear.ReauthenticateOptions
import com.oursky.authgear.UILocales
import com.oursky.authgear.net.toQueryParameter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val AUTHFLOW_CREATE_PATH = "/api/v1/authentication_flows"
internal const val AUTHFLOW_INPUT_PATH = "/api/v1/authentication_flows/states/input"
internal const val AUTHFLOW_STATE_PATH = "/api/v1/authentication_flows/states"
internal const val AUTHFLOW_LOGIN_LINK_INSPECT_PATH = "/api/v1/login_link/inspect"
internal const val AUTHFLOW_LOGIN_LINK_APPROVE_PATH = "/api/v1/login_link/approve"

// The bodies of the requests of the Authentication Flow API and the PAR endpoint. They are built here, in pure
// functions, so that tests pin the exact bodies the server receives.

/**
 * The form body of `POST /oauth2/par`.
 *
 * `redirect_uri`, `response_mode` and `prompt=none` are rejected by the server. The flow creates no IdP session,
 * its type is given explicitly and nothing is redirected, so `x_sso_enabled`, `x_suppress_idp_session_cookie`,
 * `x_page`, `x_color_scheme`, `x_wechat_redirect_uri`, `x_authentication_flow_group`, `x_oauth_provider_alias`,
 * `state`, `x_state` and `max_age` are not sent.
 */
internal fun authflowAuthorizationBody(
    clientId: String,
    scope: List<String>,
    codeChallenge: String,
    uiLocales: List<String>?,
    resource: String?,
    dpopJkt: String?,
    idTokenHint: String?,
    loginHint: String?
): Map<String, String> {
    val body = mutableMapOf(
        "client_id" to clientId,
        "response_type" to "code",
        "scope" to scope.joinToString(separator = " "),
        "code_challenge" to codeChallenge,
        "code_challenge_method" to AuthgearCore.CODE_CHALLENGE_METHOD,
        "x_platform" to AuthgearCore.X_PLATFORM
    )
    uiLocales?.let { body["ui_locales"] = UILocales.stringify(it) }
    resource?.let { body["resource"] = it }
    dpopJkt?.let { body["dpop_jkt"] = it }
    idTokenHint?.let { body["id_token_hint"] = it }
    loginHint?.let { body["login_hint"] = it }
    return body
}

/** The scopes of the authorization request, which are the ones the browser method of the same flow type asks for. */
internal fun authflowAuthorizationScopes(
    flowType: AuthflowType,
    preAuthenticatedURLEnabled: Boolean,
    scopes: List<String>?
): List<String> {
    return when (flowType) {
        AuthflowType.LOGIN, AuthflowType.SIGNUP, AuthflowType.SIGNUP_LOGIN ->
            AuthenticateOptions.getScopes(preAuthenticatedURLEnabled, scopes)
        // As promoteAnonymousUser, which never asks for the pre-authenticated URL scopes.
        AuthflowType.PROMOTE -> AuthenticateOptions.getScopes(false, scopes)
        // No offline_access: the exchange must not create a refresh token that the SDK would discard.
        AuthflowType.REAUTH -> ReauthenticateOptions.getScopes(scopes)
        else -> error("authflowAuthorizationScopes was called with $flowType, which has no authorization request")
    }
}

/** The `oauth` option of `POST /api/v1/authentication_flows`. */
internal data class AuthflowCreateOAuth(
    val requestUri: String,
    // The server rejects a client_id other than the one the request_uri was pushed with.
    val clientId: String
)

/**
 * The body of `POST /api/v1/authentication_flows`: the `oauth` option with the `request_uri` of the PAR response,
 * or, for account recovery, `url_query`. A null one is left out.
 */
internal fun authflowCreateBody(type: AuthflowType, name: String, oauth: AuthflowCreateOAuth?, urlQuery: String?): String {
    return buildJsonObject {
        put("type", type.raw)
        put("name", name)
        if (oauth != null) {
            put(
                "oauth",
                buildJsonObject {
                    put("request_uri", oauth.requestUri)
                    put("client_id", oauth.clientId)
                }
            )
        }
        if (urlQuery != null) {
            put("url_query", urlQuery)
        }
    }.toString()
}

/** The `url_query` of an account recovery flow, which has no authorization request. */
internal fun authflowAccountRecoveryUrlQuery(clientId: String, uiLocales: List<String>?): String {
    val query = mutableMapOf("client_id" to clientId)
    uiLocales?.let { query["ui_locales"] = UILocales.stringify(it) }
    return query.toQueryParameter()
}

/** The body of `POST /api/v1/authentication_flows/states/input`. `state_token` is left out for a link. */
internal fun authflowInputBody(stateToken: String?, input: AuthflowInput?, batchInput: List<AuthflowInput>?): String {
    return buildJsonObject {
        if (stateToken != null) {
            put("state_token", stateToken)
        }
        if (input != null) {
            put("input", input.json)
        }
        if (batchInput != null) {
            put("batch_input", JsonArray(batchInput.map { it.json }))
        }
    }.toString()
}

/** The body of the inspect and approve requests of a login link. */
internal fun authflowLoginLinkCodeBody(code: String): String {
    return buildJsonObject { put("code", code) }.toString()
}

/** The body of `POST /api/v1/authentication_flows/states`. */
internal fun authflowStateTokenBody(stateToken: String): String {
    return buildJsonObject { put("state_token", stateToken) }.toString()
}
