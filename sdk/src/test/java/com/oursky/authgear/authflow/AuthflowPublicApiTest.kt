package com.oursky.authgear.authflow

import com.oursky.authgear.Authgear
import com.oursky.authgear.ContainerStorage
import com.oursky.authgear.InterAppSharedStorage
import com.oursky.authgear.OAuthException
import com.oursky.authgear.TransientTokenStorage
import com.oursky.authgear.CustomTabsUIImplementation
import com.oursky.authgear.app2app.App2AppOptions
import com.oursky.authgear.configure
import com.oursky.authgear.data.key.KeyRepo
import com.oursky.authgear.net.HTTPClient
import com.oursky.authgear.net.HTTPRequest
import com.oursky.authgear.net.HTTPResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.Base64

/** Runs the public Authflow API against a scripted server and checks what the server receives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthflowPublicApiTest {
    private val clientId = "client id+&=%#é"
    private val endpoint = "https://auth.example.com"
    private val requestUri = "urn:ietf:params:oauth:request_uri:abc"

    private class Recorded(val method: String, val url: String, val headers: Map<String, List<String>>, val body: String?)

    /** Answers each request by its path, and records what it was sent. */
    private class FakeHTTPClient(private val replies: Map<String, Pair<Int, String>>) : HTTPClient {
        val requests = mutableListOf<Recorded>()

        override fun send(request: HTTPRequest): HTTPResponse {
            val body = request.body?.use { String(it.readBytes(), Charsets.UTF_8) }
            requests.add(Recorded(request.method, request.uri.toString(), request.headers, body))
            val (status, text) = replies[request.uri.path] ?: throw AssertionError("unexpected request to ${request.uri}")
            return HTTPResponse(status, mapOf(), ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
        }
    }

    // The Android Keystore does not exist on the JVM, so the keys and the encrypted storage are kept in memory.
    private class MemoryKeyRepo : KeyRepo {
        private val keys = mutableMapOf<String, KeyPair>()
        private fun generate(kid: String): KeyPair {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            return kpg.generateKeyPair().also { keys[kid] = it }
        }
        val dpopKeys: Collection<KeyPair> get() = keys.values

        override fun generateAnonymousKey(kid: String) = generate(kid)
        override fun getAnonymousKey(kid: String) = keys[kid]
        override fun generateApp2AppDeviceKey(kid: String) = generate(kid)
        override fun getApp2AppDeviceKey(kid: String) = keys[kid]
        override fun generateDPoPKey(kid: String) = generate(kid)
        override fun getDPoPKey(kid: String) = keys[kid]
    }

    private class MemorySharedStorage : InterAppSharedStorage {
        private val items = mutableMapOf<String, String>()
        override fun setIDToken(namespace: String, idToken: String) { items["$namespace.idToken"] = idToken }
        override fun getIDToken(namespace: String) = items["$namespace.idToken"]
        override fun deleteIDToken(namespace: String) { items.remove("$namespace.idToken") }
        override fun setDeviceSecret(namespace: String, deviceSecret: String) { items["$namespace.deviceSecret"] = deviceSecret }
        override fun getDeviceSecret(namespace: String) = items["$namespace.deviceSecret"]
        override fun deleteDeviceSecret(namespace: String) { items.remove("$namespace.deviceSecret") }
        override fun setDPoPKeyId(namespace: String, keyId: String) { items["$namespace.dpopKeyId"] = keyId }
        override fun getDPoPKeyId(namespace: String) = items["$namespace.dpopKeyId"]
        override fun deleteDPoPKeyId(namespace: String) { items.remove("$namespace.dpopKeyId") }
        override fun onLogout(namespace: String) {
            deleteIDToken(namespace)
            deleteDeviceSecret(namespace)
        }
    }

    private class MemoryContainerStorage : ContainerStorage {
        private val items = mutableMapOf<String, String>()
        override fun setOidcCodeVerifier(namespace: String, verifier: String) { items["$namespace.verifier"] = verifier }
        override fun getOidcCodeVerifier(namespace: String) = items["$namespace.verifier"]
        override fun getAnonymousKeyId(namespace: String) = items["$namespace.anonymous"]
        override fun setAnonymousKeyId(namespace: String, keyId: String) { items["$namespace.anonymous"] = keyId }
        override fun deleteAnonymousKeyId(namespace: String) { items.remove("$namespace.anonymous") }
        override fun getBiometricKeyId(namespace: String) = items["$namespace.biometric"]
        override fun setBiometricKeyId(namespace: String, keyId: String) { items["$namespace.biometric"] = keyId }
        override fun deleteBiometricKeyId(namespace: String) { items.remove("$namespace.biometric") }
        override fun getApp2AppDeviceKeyId(namespace: String) = items["$namespace.app2app"]
        override fun setApp2AppDeviceKeyId(namespace: String, keyId: String) { items["$namespace.app2app"] = keyId }
        override fun deleteApp2AppDeviceKeyId(namespace: String) { items.remove("$namespace.app2app") }
    }

    private lateinit var keyRepo: MemoryKeyRepo

    @Before
    fun setUp() {
        keyRepo = MemoryKeyRepo()
    }

    private fun discovery(): Pair<Int, String> = 200 to """{
        "authorization_endpoint":"$endpoint/oauth2/authorize",
        "token_endpoint":"$endpoint/oauth2/token",
        "userinfo_endpoint":"$endpoint/oauth2/userinfo",
        "revocation_endpoint":"$endpoint/oauth2/revoke",
        "end_session_endpoint":"$endpoint/oauth2/end_session"
    }"""

    private fun identifyResult(type: String) = 200 to """{"result":{"state_token":"token1","type":"$type","name":"default",
        "action":{"type":"identify","data":{"type":"identification_data","options":[{"identification":"email"}]}}}}"""

    private fun authgear(http: HTTPClient): Authgear {
        return Authgear(
            RuntimeEnvironment.getApplication(),
            clientId,
            endpoint,
            TransientTokenStorage(),
            CustomTabsUIImplementation(),
            http,
            false,
            false,
            null,
            App2AppOptions(isEnabled = false),
            keyRepo,
            MemorySharedStorage(),
            MemoryContainerStorage()
        )
    }

    private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun unsigned(n: BigInteger): ByteArray {
        val bytes = n.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }

    /** The JWK thumbprint of RFC 7638, which the server compares with the DPoP proofs. */
    private fun thumbprint(key: RSAPublicKey): String {
        val json = """{"e":"${base64Url(unsigned(key.publicExponent))}","kty":"RSA","n":"${base64Url(unsigned(key.modulus))}"}"""
        return base64Url(MessageDigest.getInstance("SHA-256").digest(json.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun loginPushesTheAuthorizationRequestAndCreatesTheFlowWithItsRequestUri() = runBlocking {
        val http = FakeHTTPClient(
            mapOf(
                "/.well-known/openid-configuration" to discovery(),
                "/oauth2/par" to (201 to """{"request_uri":"$requestUri","expires_in":60}"""),
                "/api/v1/authentication_flows" to identifyResult("login")
            )
        )
        val authgear = authgear(http)
        authgear.configure()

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
        val dpopKey = keyRepo.dpopKeys.single().public as RSAPublicKey
        assertEquals(
            mapOf(
                "client_id" to clientId,
                "response_type" to "code",
                "scope" to "openid offline_access https://authgear.com/scopes/full-access",
                "code_challenge" to base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))),
                "code_challenge_method" to "S256",
                "x_platform" to "android",
                "ui_locales" to "zh-HK en",
                "dpop_jkt" to thumbprint(dpopKey)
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
        val http = FakeHTTPClient(
            mapOf(
                "/.well-known/openid-configuration" to discovery(),
                "/oauth2/par" to (201 to """{"request_uri":"$requestUri","expires_in":60}"""),
                "/api/v1/authentication_flows" to identifyResult("signup")
            )
        )
        val authgear = authgear(http)
        authgear.configure()

        val state = authgear.authflow.signup(name = "my flow")

        assertEquals(
            parseObject("""{"type":"signup","name":"my flow","oauth":{"request_uri":"$requestUri","client_id":"client id+&=%#é"}}"""),
            parseObject(http.requests.last().body!!)
        )
        assertEquals(AuthflowType.SIGNUP, state.type)
    }

    @Test
    fun aRejectedAuthorizationRequestFailsWithTheOAuthErrorAndCreatesNoFlow() = runBlocking {
        val http = FakeHTTPClient(
            mapOf(
                "/.well-known/openid-configuration" to discovery(),
                "/oauth2/par" to (429 to """{"error":"x_rate_limited"}""")
            )
        )
        val authgear = authgear(http)
        authgear.configure()

        try {
            authgear.authflow.login()
            fail("no exception")
        } catch (e: OAuthException) {
            assertEquals("x_rate_limited", e.error)
        }
        assertEquals("POST $endpoint/oauth2/par", http.requests.last().let { "${it.method} ${it.url}" })
    }
}
