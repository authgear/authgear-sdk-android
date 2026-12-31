package com.oursky.authgear.oauth

import com.oursky.authgear.GrantType
import org.junit.Assert.assertEquals
import org.junit.Test

// The expected bodies are the ones the server reads (oidc.md, § Token Endpoint, and § Code from an
// Authentication Flow), written out as literals rather than built from the SDK's constants.
class OidcTokenRequestBodyTest {
    @Test
    fun authorizationCodeWithARedirectUriAsAuthenticateSendsIt() {
        val request = OidcTokenRequest(
            grantType = GrantType.AUTHORIZATION_CODE,
            clientId = "client-1",
            xDeviceInfo = "device-info",
            code = "code-1",
            redirectUri = "com.example://host/path",
            codeVerifier = "verifier-1"
        )
        assertEquals(
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to "client-1",
                "x_device_info" to "device-info",
                "redirect_uri" to "com.example://host/path",
                "code" to "code-1",
                "code_verifier" to "verifier-1"
            ),
            request.toFormBody()
        )
    }

    @Test
    fun theCodeOfAnAuthenticationFlowHasNoRedirectUri() {
        val request = OidcTokenRequest(
            grantType = GrantType.AUTHORIZATION_CODE,
            clientId = "client-1",
            xDeviceInfo = "device-info",
            code = "code-1",
            redirectUri = null,
            codeVerifier = "verifier-1"
        )
        assertEquals(
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to "client-1",
                "x_device_info" to "device-info",
                "code" to "code-1",
                "code_verifier" to "verifier-1"
            ),
            request.toFormBody()
        )
    }

    @Test
    fun authorizationCodeWithTheApp2AppDeviceKey() {
        val request = OidcTokenRequest(
            grantType = GrantType.AUTHORIZATION_CODE,
            clientId = "client-1",
            xDeviceInfo = "device-info",
            code = "code-1",
            codeVerifier = "verifier-1",
            xApp2AppDeviceKeyJwt = "a.b.c"
        )
        assertEquals(
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to "client-1",
                "x_device_info" to "device-info",
                "code" to "code-1",
                "code_verifier" to "verifier-1",
                "x_app2app_device_key_jwt" to "a.b.c"
            ),
            request.toFormBody()
        )
    }

    @Test
    fun refreshToken() {
        val request = OidcTokenRequest(
            grantType = GrantType.REFRESH_TOKEN,
            clientId = "client-1",
            xDeviceInfo = "device-info",
            refreshToken = "refresh-1",
            deviceSecret = "secret-1"
        )
        assertEquals(
            mapOf(
                "grant_type" to "refresh_token",
                "client_id" to "client-1",
                "x_device_info" to "device-info",
                "refresh_token" to "refresh-1",
                "device_secret" to "secret-1"
            ),
            request.toFormBody()
        )
    }

    @Test
    fun scopeAndResourceOfAnAnonymousUser() {
        val request = OidcTokenRequest(
            grantType = GrantType.ANONYMOUS,
            clientId = "client-1",
            xDeviceInfo = "device-info",
            jwt = "a.b.c",
            scope = listOf("openid", "offline_access", "https://api.example.com/read"),
            resource = "https://api.example.com"
        )
        assertEquals(
            mapOf(
                "grant_type" to "urn:authgear:params:oauth:grant-type:anonymous-request",
                "client_id" to "client-1",
                "x_device_info" to "device-info",
                "jwt" to "a.b.c",
                "scope" to "openid offline_access https://api.example.com/read",
                "resource" to "https://api.example.com"
            ),
            request.toFormBody()
        )
    }

    @Test
    fun everyField() {
        val request = OidcTokenRequest(
            grantType = GrantType.AUTHORIZATION_CODE,
            clientId = "c",
            xDeviceInfo = "d",
            redirectUri = "r",
            code = "co",
            codeVerifier = "v",
            refreshToken = "rt",
            jwt = "j",
            xApp2AppDeviceKeyJwt = "x",
            codeChallenge = "cc",
            codeChallengeMethod = "S256",
            deviceSecret = "ds",
            audience = "au",
            subjectToken = "st",
            actorToken = "at",
            scope = listOf("a", "b"),
            resource = "res"
        )
        assertEquals(
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to "c",
                "x_device_info" to "d",
                "redirect_uri" to "r",
                "code" to "co",
                "code_verifier" to "v",
                "refresh_token" to "rt",
                "jwt" to "j",
                "x_app2app_device_key_jwt" to "x",
                "code_challenge" to "cc",
                "code_challenge_method" to "S256",
                "device_secret" to "ds",
                "audience" to "au",
                "subject_token" to "st",
                "actor_token" to "at",
                "scope" to "a b",
                "resource" to "res"
            ),
            request.toFormBody()
        )
    }
}
