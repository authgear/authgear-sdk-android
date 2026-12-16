package com.oursky.authgear

import com.oursky.authgear.oauth.OidcAuthenticationRequest
import com.oursky.authgear.oauth.toURL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

// The authorization URL the SDK opens for each set of options, as the server reads it.
class AuthorizationURLTest {
    private val authorizationEndpoint = "https://auth.example.com/oauth2/authorize"
    private val fullAccessScopes = "openid offline_access https://authgear.com/scopes/full-access"

    // RFC 7636 Appendix B.
    private val verifier = AuthgearCore.Verifier(
        "dBjftJeZ4CVP-mJ92K1QZy8yNx4Dk3VbJZQeK9ucMN8",
        "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
    )

    // The query decoded the way the server decodes it (Go's url.ParseQuery: + is a space).
    private fun serverQuery(url: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (pair in URI(url).rawQuery.split("&")) {
            val (key, value) = pair.split("=", limit = 2).map { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }
            assertFalse("$key is sent twice", result.containsKey(key))
            result[key] = value
        }
        return result
    }

    private fun authenticateURL(
        options: AuthenticateOptions,
        isSsoEnabled: Boolean = false,
        preAuthenticatedURLEnabled: Boolean = false,
        dpopJKT: String? = null,
        defaultResource: String? = null,
        defaultScopes: List<String>? = null
    ): String {
        return options.toRequest(isSsoEnabled, preAuthenticatedURLEnabled, dpopJKT, defaultResource, defaultScopes)
            .toURL(authorizationEndpoint, "client-id", verifier)
    }

    @Test
    fun authenticateWithDefaults() {
        val url = authenticateURL(AuthenticateOptions(redirectUri = "com.example.app://host/path"))

        val uri = URI(url)
        assertEquals("https", uri.scheme)
        assertEquals("auth.example.com", uri.host)
        assertEquals("/oauth2/authorize", uri.path)
        assertEquals(
            mapOf(
                "response_type" to "code",
                "client_id" to "client-id",
                "redirect_uri" to "com.example.app://host/path",
                "x_platform" to "android",
                "scope" to fullAccessScopes,
                "code_challenge_method" to "S256",
                "code_challenge" to "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                "x_sso_enabled" to "false",
                "x_suppress_idp_session_cookie" to "true"
            ),
            serverQuery(url)
        )
    }

    @Test
    fun authenticateWithEveryOption() {
        val url = authenticateURL(
            AuthenticateOptions(
                redirectUri = "com.example.app://host/path",
                xState = "x-state",
                prompt = listOf(PromptOption.LOGIN, PromptOption.SELECT_ACCOUNT),
                uiLocales = listOf("en", "zh-HK"),
                colorScheme = ColorScheme.DARK,
                wechatRedirectURI = "com.example.app://wechat",
                page = "signup",
                authenticationFlowGroup = "flow-group",
                oauthProviderAlias = "google",
                resource = "https://api.example.com",
                scopes = listOf("api:read", "api:write")
            ),
            isSsoEnabled = true,
            dpopJKT = "jkt"
        )

        assertEquals(
            mapOf(
                "response_type" to "code",
                "client_id" to "client-id",
                "redirect_uri" to "com.example.app://host/path",
                "x_platform" to "android",
                "scope" to "$fullAccessScopes api:read api:write",
                "code_challenge_method" to "S256",
                "code_challenge" to "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                "x_state" to "x-state",
                "prompt" to "login select_account",
                "ui_locales" to "en zh-HK",
                "x_color_scheme" to "dark",
                "x_wechat_redirect_uri" to "com.example.app://wechat",
                "x_page" to "signup",
                // SSO enabled: x_suppress_idp_session_cookie is not sent.
                "x_sso_enabled" to "true",
                "x_authentication_flow_group" to "flow-group",
                "dpop_jkt" to "jkt",
                "x_oauth_provider_alias" to "google",
                "resource" to "https://api.example.com"
            ),
            serverQuery(url)
        )
    }

    @Test
    fun authenticateWithPreAuthenticatedURLEnabled() {
        val url = authenticateURL(
            AuthenticateOptions(redirectUri = "com.example.app://host/path"),
            preAuthenticatedURLEnabled = true
        )

        assertEquals(
            "$fullAccessScopes device_sso https://authgear.com/scopes/pre-authenticated-url",
            serverQuery(url)["scope"]
        )
    }

    @Test
    fun authenticateWithConfiguredDefaults() {
        // configure(resource, scopes) gives the defaults; the call's own values replace them.
        val withDefaults = serverQuery(
            authenticateURL(
                AuthenticateOptions(redirectUri = "com.example.app://host/path"),
                defaultResource = "https://default.example.com",
                defaultScopes = listOf("default:read")
            )
        )
        assertEquals("https://default.example.com", withDefaults["resource"])
        assertEquals("$fullAccessScopes default:read", withDefaults["scope"])

        val overridden = serverQuery(
            authenticateURL(
                AuthenticateOptions(
                    redirectUri = "com.example.app://host/path",
                    resource = "https://call.example.com",
                    scopes = listOf("call:read")
                ),
                defaultResource = "https://default.example.com",
                defaultScopes = listOf("default:read")
            )
        )
        assertEquals("https://call.example.com", overridden["resource"])
        assertEquals("$fullAccessScopes call:read", overridden["scope"])
    }

    @Test
    fun authenticateSendsTheChallengeButNotTheVerifier() {
        val url = authenticateURL(AuthenticateOptions(redirectUri = "com.example.app://host/path"))

        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", serverQuery(url)["code_challenge"])
        assertEquals("S256", serverQuery(url)["code_challenge_method"])
        assertFalse(url.contains(verifier.verifier))
    }

    @Test
    fun valuesReachTheServerUnchanged() {
        val url = authenticateURL(
            AuthenticateOptions(
                redirectUri = "https://example.com/callback?from=app&lang=en#top",
                xState = "a b&c=d%e#f+g",
                wechatRedirectURI = "com.example.app://wechat?q=1+1",
                authenticationFlowGroup = "群組 ü"
            )
        )

        val query = serverQuery(url)
        assertEquals("https://example.com/callback?from=app&lang=en#top", query["redirect_uri"])
        assertEquals("a b&c=d%e#f+g", query["x_state"])
        assertEquals("com.example.app://wechat?q=1+1", query["x_wechat_redirect_uri"])
        assertEquals("群組 ü", query["x_authentication_flow_group"])
    }

    @Test
    fun endpointQueryIsReplacedAndFragmentKept() {
        val url = OidcAuthenticationRequest(redirectUri = "com.example.app://host/path", responseType = "code")
            .toURL("https://auth.example.com/oauth2/authorize?old=1#fragment", "client-id", null)

        val uri = URI(url)
        assertEquals("/oauth2/authorize", uri.path)
        assertEquals("fragment", uri.fragment)
        assertEquals(null, serverQuery(url)["old"])
    }

    @Test
    fun reauthenticate() {
        val url = ReauthenticateOptions(
            redirectUri = "com.example.app://host/path",
            xState = "x-state",
            uiLocales = listOf("ja"),
            colorScheme = ColorScheme.LIGHT,
            oauthProviderAlias = "apple"
        ).toRequest(idTokenHint = "id-token", isSsoEnabled = false)
            .toURL(authorizationEndpoint, "client-id", verifier)

        assertEquals(
            mapOf(
                "response_type" to "code",
                "client_id" to "client-id",
                "redirect_uri" to "com.example.app://host/path",
                "x_platform" to "android",
                // No offline_access: reauthentication must not create a new refresh token.
                "scope" to "openid https://authgear.com/scopes/full-access",
                "code_challenge_method" to "S256",
                "code_challenge" to "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                "x_state" to "x-state",
                "id_token_hint" to "id-token",
                "ui_locales" to "ja",
                "x_color_scheme" to "light",
                // Without maxAge, 0 forces the user to authenticate again.
                "max_age" to "0",
                "x_sso_enabled" to "false",
                "x_suppress_idp_session_cookie" to "true",
                "x_oauth_provider_alias" to "apple"
            ),
            serverQuery(url)
        )
    }

    @Test
    fun reauthenticateWithEveryOption() {
        val url = ReauthenticateOptions(
            redirectUri = "com.example.app://host/path",
            maxAge = 300,
            wechatRedirectURI = "com.example.app://wechat",
            authenticationFlowGroup = "flow-group"
        ).toRequest(idTokenHint = "id-token", isSsoEnabled = true)
            .toURL(authorizationEndpoint, "client-id", verifier)

        assertEquals(
            mapOf(
                "response_type" to "code",
                "client_id" to "client-id",
                "redirect_uri" to "com.example.app://host/path",
                "x_platform" to "android",
                "scope" to "openid https://authgear.com/scopes/full-access",
                "code_challenge_method" to "S256",
                "code_challenge" to "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                "id_token_hint" to "id-token",
                "max_age" to "300",
                "x_wechat_redirect_uri" to "com.example.app://wechat",
                "x_sso_enabled" to "true",
                "x_authentication_flow_group" to "flow-group"
            ),
            serverQuery(url)
        )
    }

    @Test
    fun settingsAction() {
        // The login hint is itself a URL whose token is form-encoded, so it carries %2B.
        val loginHint = "https://authgear.com/login_hint?type=app_session_token&app_session_token=a%2Bb"
        val url = SettingsActionOptions(
            redirectURI = "com.example.app://settings",
            colorScheme = ColorScheme.DARK,
            uiLocales = listOf("fr")
        ).toRequest(action = SettingsAction.CHANGE_PASSWORD, idTokenHint = "id-token", loginHint = loginHint)
            .toURL(authorizationEndpoint, "client-id", verifier)

        assertEquals(
            mapOf(
                "response_type" to "urn:authgear:params:oauth:response-type:settings-action",
                "client_id" to "client-id",
                "redirect_uri" to "com.example.app://settings",
                "x_platform" to "android",
                "scope" to "openid https://authgear.com/scopes/full-access",
                "code_challenge_method" to "S256",
                "code_challenge" to "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                "prompt" to "none",
                "login_hint" to loginHint,
                "id_token_hint" to "id-token",
                "ui_locales" to "fr",
                "x_color_scheme" to "dark",
                "x_settings_action" to "change_password",
                "x_sso_enabled" to "false",
                "x_suppress_idp_session_cookie" to "true"
            ),
            serverQuery(url)
        )
    }

    @Test
    fun testPagePath() {
        assertEquals("/settings", Page.SETTINGS.path)
        assertEquals("/settings/passkey", Page.PASSKEY.path)
        @Suppress("DEPRECATION")
        assertEquals("/settings/identities", Page.IDENTITY.path)
    }
}
