package com.oursky.authgear.authflow

import com.oursky.authgear.net.toFormData
import com.oursky.authgear.serverParseQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// The expected bodies are copied from the server spec (oidc.md § Pushed Authorization Request, and
// authentication-flow-api-reference.md § Create with an authorization request), not from the SDK's constants.
class AuthflowRequestsTest {
    private val challenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

    private fun body(
        scope: List<String> = listOf("openid"),
        uiLocales: List<String>? = null,
        resource: String? = null,
        dpopJkt: String? = null,
        idTokenHint: String? = null,
        loginHint: String? = null
    ) = authflowAuthorizationBody("client-1", scope, challenge, uiLocales, resource, dpopJkt, idTokenHint, loginHint)

    @Test
    fun theAuthorizationBodyOfALoginWithEveryOptionNull() {
        assertEquals(
            mapOf(
                "client_id" to "client-1",
                "response_type" to "code",
                "scope" to "openid offline_access https://authgear.com/scopes/full-access",
                "code_challenge" to challenge,
                "code_challenge_method" to "S256",
                "x_platform" to "android"
            ),
            body(scope = authflowAuthorizationScopes(AuthflowType.LOGIN, false, null))
        )
    }

    @Test
    fun theAuthorizationBodyWithEveryOption() {
        assertEquals(
            mapOf(
                "client_id" to "client-1",
                "response_type" to "code",
                "scope" to "openid offline_access https://authgear.com/scopes/full-access https://api.example.com/read",
                "code_challenge" to challenge,
                "code_challenge_method" to "S256",
                "x_platform" to "android",
                "ui_locales" to "zh-HK en",
                "resource" to "https://api.example.com",
                "dpop_jkt" to "jkt-1",
                "id_token_hint" to "a.b.c",
                "login_hint" to "https://authgear.com/login_hint?type=anonymous&jwt=x"
            ),
            body(
                scope = authflowAuthorizationScopes(AuthflowType.LOGIN, false, listOf("https://api.example.com/read")),
                uiLocales = listOf("zh-HK", "en"),
                resource = "https://api.example.com",
                dpopJkt = "jkt-1",
                idTokenHint = "a.b.c",
                loginHint = "https://authgear.com/login_hint?type=anonymous&jwt=x"
            )
        )
    }

    @Test
    fun theBodyHasNoParameterTheServerRejectsOrTheFlowDoesNotNeed() {
        val keys = body(uiLocales = listOf("en"), resource = "r", dpopJkt = "j", idTokenHint = "i", loginHint = "l").keys
        for (key in listOf(
            "redirect_uri", "response_mode", "prompt", "x_sso_enabled", "x_suppress_idp_session_cookie", "x_page",
            "x_color_scheme", "x_wechat_redirect_uri", "x_authentication_flow_group", "x_oauth_provider_alias",
            "state", "x_state", "max_age"
        )) {
            assertFalse("unexpected $key", keys.contains(key))
        }
    }

    @Test
    fun scopesOfEveryFlowType() {
        assertEquals(
            listOf("openid", "offline_access", "https://authgear.com/scopes/full-access"),
            authflowAuthorizationScopes(AuthflowType.SIGNUP, false, null)
        )
        assertEquals(
            listOf("openid", "offline_access", "https://authgear.com/scopes/full-access"),
            authflowAuthorizationScopes(AuthflowType.SIGNUP_LOGIN, false, null)
        )
        // Pre-authenticated URL scopes are asked by login, signup and signup_login, not by promote and reauth.
        val withPreAuthenticatedURL = listOf(
            "openid", "offline_access", "https://authgear.com/scopes/full-access",
            "device_sso", "https://authgear.com/scopes/pre-authenticated-url"
        )
        assertEquals(withPreAuthenticatedURL, authflowAuthorizationScopes(AuthflowType.LOGIN, true, null))
        assertEquals(withPreAuthenticatedURL, authflowAuthorizationScopes(AuthflowType.SIGNUP, true, null))
        assertEquals(withPreAuthenticatedURL, authflowAuthorizationScopes(AuthflowType.SIGNUP_LOGIN, true, null))
        assertEquals(
            listOf("openid", "offline_access", "https://authgear.com/scopes/full-access"),
            authflowAuthorizationScopes(AuthflowType.PROMOTE, true, null)
        )
        // A reauthentication asks for no offline_access, so its exchange creates no refresh token.
        assertEquals(
            listOf("openid", "https://authgear.com/scopes/full-access"),
            authflowAuthorizationScopes(AuthflowType.REAUTH, true, null)
        )
        assertEquals(
            listOf("openid", "https://authgear.com/scopes/full-access", "https://api.example.com/read"),
            authflowAuthorizationScopes(AuthflowType.REAUTH, false, listOf("https://api.example.com/read", "openid"))
        )
    }

    @Test
    fun accountRecoveryHasNoAuthorizationRequest() {
        try {
            authflowAuthorizationScopes(AuthflowType.ACCOUNT_RECOVERY, false, null)
            org.junit.Assert.fail()
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("ACCOUNT_RECOVERY"))
        }
    }

    @Test
    fun theBodyOfParSurvivesTheFormEncodingTheServerReads() {
        val values = listOf("a+b", "a&b", "a=b", "100%", "#x", "a b", "密碼", "x;y")
        for (value in values) {
            val form = body(uiLocales = listOf(value), resource = value, loginHint = value).toFormData()
            val read = serverParseQuery(form)
            assertEquals("ui_locales of $value", value, read["ui_locales"])
            assertEquals("resource of $value", value, read["resource"])
            assertEquals("login_hint of $value", value, read["login_hint"])
        }
    }

    @Test
    fun theCreateBodyOfAnOauthFlow() {
        assertEquals(
            """{"type":"login","name":"default","oauth":{"request_uri":"urn:ietf:params:oauth:request_uri:abc","client_id":"client-1"}}""",
            authflowCreateBody(
                AuthflowType.LOGIN, "default",
                AuthflowCreateOAuth("urn:ietf:params:oauth:request_uri:abc", "client-1"), null
            )
        )
        assertEquals(
            """{"type":"signup_login","name":"demo","oauth":{"request_uri":"urn:ietf:params:oauth:request_uri:abc","client_id":"a\"b"}}""",
            authflowCreateBody(
                AuthflowType.SIGNUP_LOGIN, "demo",
                AuthflowCreateOAuth("urn:ietf:params:oauth:request_uri:abc", "a\"b"), null
            )
        )
    }

    @Test
    fun theCreateBodyOfAnAccountRecoveryFlow() {
        assertEquals(
            """{"type":"account_recovery","name":"default","url_query":"client_id=client-1&ui_locales=zh-HK"}""",
            authflowCreateBody(
                AuthflowType.ACCOUNT_RECOVERY, "default", null,
                authflowAccountRecoveryUrlQuery("client-1", listOf("zh-HK"))
            )
        )
    }

    @Test
    fun theAccountRecoveryUrlQueryReadsBackWithTheServerRules() {
        assertEquals("client_id=client-1", authflowAccountRecoveryUrlQuery("client-1", null))
        assertEquals(
            mapOf("client_id" to "a&b=c d", "ui_locales" to "zh-HK en"),
            serverParseQuery(authflowAccountRecoveryUrlQuery("a&b=c d", listOf("zh-HK", "en")))
        )
    }

    @Test
    fun theInputBody() {
        val input = AuthflowInput(mapOf("identification" to "email", "login_id" to "a+b@example.com"))
        assertEquals(
            """{"state_token":"token1","input":{"identification":"email","login_id":"a+b@example.com"}}""",
            authflowInputBody("token1", input, null)
        )
    }

    @Test
    fun theBatchInputBody() {
        val first = AuthflowInput(mapOf("identification" to "email", "login_id" to "a@example.com"))
        val second = AuthflowInput(mapOf("authentication" to "primary_password", "password" to "secret"))
        assertEquals(
            """{"state_token":"token1","batch_input":[{"identification":"email","login_id":"a@example.com"},{"authentication":"primary_password","password":"secret"}]}""",
            authflowInputBody("token1", null, listOf(first, second))
        )
    }

    @Test
    fun theInputBodyOfALinkHasNoStateToken() {
        assertEquals(
            """{"input":{"account_recovery_code":"ABCDEF"}}""",
            authflowInputBody(null, AuthflowInput(mapOf("account_recovery_code" to "ABCDEF")), null)
        )
    }

    @Test
    fun theStateTokenBody() {
        assertEquals("""{"state_token":"token1"}""", authflowStateTokenBody("token1"))
    }
}
