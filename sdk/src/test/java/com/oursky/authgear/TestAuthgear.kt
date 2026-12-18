package com.oursky.authgear

import com.oursky.authgear.app2app.App2AppOptions
import com.oursky.authgear.data.key.KeyRepo
import com.oursky.authgear.net.HTTPClient
import com.oursky.authgear.net.HTTPRequest
import com.oursky.authgear.net.HTTPResponse
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.net.URLDecoder
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.Base64

/** A request the [FakeHTTPClient] received. */
internal class RecordedRequest(val method: String, val url: String, val headers: Map<String, List<String>>, val body: String?)

/**
 * Answers each request with the reply scripted for "METHOD /path", or else for "/path",
 * fails the test on any other request, and records every request it was sent.
 */
internal class FakeHTTPClient(replies: Map<String, Pair<Int, String>> = mapOf()) : HTTPClient {
    val replies = replies.toMutableMap()
    val requests = mutableListOf<RecordedRequest>()

    override fun send(request: HTTPRequest): HTTPResponse {
        val body = request.body?.use { String(it.readBytes(), Charsets.UTF_8) }
        requests.add(RecordedRequest(request.method, request.uri.toString(), request.headers, body))
        val path = request.uri.path
        val (status, text) = replies["${request.method} $path"] ?: replies[path]
            ?: throw AssertionError("unexpected request to ${request.method} ${request.uri}")
        return HTTPResponse(status, mapOf(), ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
    }
}

// The Android Keystore does not exist on the JVM, so the keys and the encrypted storage are kept in memory.
internal class MemoryKeyRepo : KeyRepo {
    val anonymousKeys = mutableMapOf<String, KeyPair>()
    val app2AppDeviceKeys = mutableMapOf<String, KeyPair>()
    val dpopKeys = mutableMapOf<String, KeyPair>()

    private fun generate(keys: MutableMap<String, KeyPair>, kid: String): KeyPair {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        return kpg.generateKeyPair().also { keys[kid] = it }
    }

    override fun generateAnonymousKey(kid: String) = generate(anonymousKeys, kid)
    override fun getAnonymousKey(kid: String) = anonymousKeys[kid]
    override fun generateApp2AppDeviceKey(kid: String) = generate(app2AppDeviceKeys, kid)
    override fun getApp2AppDeviceKey(kid: String) = app2AppDeviceKeys[kid]
    override fun generateDPoPKey(kid: String) = generate(dpopKeys, kid)
    override fun getDPoPKey(kid: String) = dpopKeys[kid]
}

internal class MemorySharedStorage : InterAppSharedStorage {
    val items = mutableMapOf<String, String>()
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

internal class MemoryContainerStorage : ContainerStorage {
    val items = mutableMapOf<String, String>()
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

/** A real [Authgear] and the fakes it was built with, for tests to script and inspect. */
internal class TestAuthgear(
    val authgear: Authgear,
    val http: FakeHTTPClient,
    val tokenStorage: TokenStorage,
    val keyRepo: MemoryKeyRepo,
    val sharedStorage: MemorySharedStorage,
    val containerStorage: MemoryContainerStorage
)

/**
 * Builds a real [Authgear] whose transport is a [FakeHTTPClient] answering with [replies]
 * (see [FakeHTTPClient] for the keys). Only the transport and what the JVM lacks are fake.
 * Needs a Robolectric test runner for the Application.
 */
internal fun testAuthgear(
    replies: Map<String, Pair<Int, String>> = mapOf(),
    clientId: String = "client-id",
    endpoint: String = "https://auth.example.com",
    name: String? = null,
    isSsoEnabled: Boolean = false,
    preAuthenticatedURLEnabled: Boolean = false,
    app2AppOptions: App2AppOptions = App2AppOptions(isEnabled = false),
    tokenStorage: TokenStorage = TransientTokenStorage(),
    uiImplementation: UIImplementation = CustomTabsUIImplementation()
): TestAuthgear {
    val http = FakeHTTPClient(replies)
    val keyRepo = MemoryKeyRepo()
    val sharedStorage = MemorySharedStorage()
    val containerStorage = MemoryContainerStorage()
    val authgear = Authgear(
        RuntimeEnvironment.getApplication(),
        clientId,
        endpoint,
        tokenStorage,
        uiImplementation,
        http,
        isSsoEnabled,
        preAuthenticatedURLEnabled,
        name,
        app2AppOptions,
        keyRepo,
        sharedStorage,
        containerStorage
    )
    return TestAuthgear(authgear, http, tokenStorage, keyRepo, sharedStorage, containerStorage)
}

/** The reply to `GET /.well-known/openid-configuration`, which `configure()` fetches. */
internal fun openIDConfigurationReply(endpoint: String = "https://auth.example.com"): Pair<Int, String> = 200 to """{
    "authorization_endpoint":"$endpoint/oauth2/authorize",
    "token_endpoint":"$endpoint/oauth2/token",
    "userinfo_endpoint":"$endpoint/oauth2/userinfo",
    "revocation_endpoint":"$endpoint/oauth2/revoke",
    "end_session_endpoint":"$endpoint/oauth2/end_session"
}"""

/** Reads a query or a form body as Go's url.ParseQuery does: a + is a space, then %XX is decoded. */
internal fun serverParseQuery(query: String): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    for (pair in query.split("&")) {
        val i = pair.indexOf('=')
        val key = URLDecoder.decode(pair.substring(0, i), "UTF-8")
        val value = URLDecoder.decode(pair.substring(i + 1), "UTF-8")
        result.putIfAbsent(key, value)
    }
    return result
}

internal fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

private fun unsigned(n: BigInteger): ByteArray {
    val bytes = n.toByteArray()
    return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
}

/** The JWK thumbprint of RFC 7638, which the server compares with `dpop_jkt` and the DPoP proofs. */
internal fun jwkThumbprint(key: RSAPublicKey): String {
    val json = """{"e":"${base64Url(unsigned(key.publicExponent))}","kty":"RSA","n":"${base64Url(unsigned(key.modulus))}"}"""
    return base64Url(MessageDigest.getInstance("SHA-256").digest(json.toByteArray(Charsets.UTF_8)))
}
