package com.oursky.authgear.authflow

import com.oursky.authgear.OAuthException
import com.oursky.authgear.TestAuthgear
import com.oursky.authgear.base64Url
import com.oursky.authgear.configure
import com.oursky.authgear.jwkThumbprint
import com.oursky.authgear.openIDConfigurationReply
import com.oursky.authgear.serverParseQuery
import com.oursky.authgear.testAuthgear
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/** Runs the public Authflow API against a scripted server and checks what the server receives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthflowPublicApiTest {
    private val clientId = "client id+&=%#é"
    private val endpoint = "https://auth.example.com"
    private val requestUri = "urn:ietf:params:oauth:request_uri:abc"

    private fun identifyResult(type: String) = 200 to """{"result":{"state_token":"token1","type":"$type","name":"default",
        "action":{"type":"identify","data":{"type":"identification_data","options":[{"identification":"email"}]}}}}"""

    private fun configured(replies: Map<String, Pair<Int, String>>): TestAuthgear = runBlocking {
        testAuthgear(
            mapOf("/.well-known/openid-configuration" to openIDConfigurationReply(endpoint)) + replies,
            clientId = clientId,
            endpoint = endpoint
        ).also { it.authgear.configure() }
    }

    @Test
    fun loginPushesTheAuthorizationRequestAndCreatesTheFlowWithItsRequestUri() = runBlocking {
        val t = configured(
            mapOf(
                "/oauth2/par" to (201 to """{"request_uri":"$requestUri","expires_in":60}"""),
                "/api/v1/authentication_flows" to identifyResult("login")
            )
        )
        val authgear = t.authgear
        val http = t.http

        val state = authgear.authflow.login(uiLocales = listOf("zh-HK", "en"))

        assertEquals(
            listOf(
                "GET $endpoint/.well-known/openid-configuration",
                "POST $endpoint/oauth2/par",
                "POST $endpoint/api/v1/authentication_flows"
            ),
            http.requests.map { "${it.method} ${it.url}" }
        )
        val par = http.requests[1]
        val create = http.requests[2]
        assertEquals(listOf("application/x-www-form-urlencoded"), par.headers["content-type"])
        assertEquals(listOf("application/json"), create.headers["content-type"])
        assertTrue(par.headers.containsKey("DPoP"))
        assertTrue(create.headers.containsKey("DPoP"))

        val verifier = state.context.codeVerifier!!
        val dpopKey = t.keyRepo.dpopKeys.values.single().public as RSAPublicKey
        assertTrue(t.keyRepo.anonymousKeys.isEmpty() && t.keyRepo.app2AppDeviceKeys.isEmpty())
        assertEquals(
            mapOf(
                "client_id" to clientId,
                "response_type" to "code",
                "scope" to "openid offline_access https://authgear.com/scopes/full-access",
                "code_challenge" to base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))),
                "code_challenge_method" to "S256",
                "x_platform" to "android",
                "ui_locales" to "zh-HK en",
                "dpop_jkt" to jwkThumbprint(dpopKey)
            ),
            serverParseQuery(par.body!!)
        )
        assertEquals(
            parseObject("""{"type":"login","name":"default","oauth":{"request_uri":"$requestUri","client_id":"client id+&=%#é"}}"""),
            parseObject(create.body!!)
        )

        assertEquals(AuthflowType.LOGIN, state.type)
        assertEquals("token1", state.stateToken)
        assertEquals(AuthflowActionType.IDENTIFY, state.action.type)
        val data = state.action.data as AuthflowIdentificationData
        assertEquals(listOf(AuthflowIdentification.EMAIL), data.options.map { it.identification })
    }

    @Test
    fun signupCreatesASignupFlow() = runBlocking {
        val t = configured(
            mapOf(
                "/oauth2/par" to (201 to """{"request_uri":"$requestUri","expires_in":60}"""),
                "/api/v1/authentication_flows" to identifyResult("signup")
            )
        )
        val authgear = t.authgear
        val http = t.http

        val state = authgear.authflow.signup(name = "my flow")

        assertEquals(
            parseObject("""{"type":"signup","name":"my flow","oauth":{"request_uri":"$requestUri","client_id":"client id+&=%#é"}}"""),
            parseObject(http.requests.last().body!!)
        )
        assertEquals(AuthflowType.SIGNUP, state.type)
    }

    @Test
    fun aRejectedAuthorizationRequestFailsWithTheOAuthErrorAndCreatesNoFlow() = runBlocking {
        val t = configured(
            mapOf(
                "/oauth2/par" to (429 to """{"error":"x_rate_limited"}""")
            )
        )
        val authgear = t.authgear
        val http = t.http

        try {
            authgear.authflow.login()
            fail("no exception")
        } catch (e: OAuthException) {
            assertEquals("x_rate_limited", e.error)
        }
        assertEquals("POST $endpoint/oauth2/par", http.requests.last().let { "${it.method} ${it.url}" })
    }
}
