package com.oursky.authgear.authflow

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AuthflowSerializationTest {
    private val identify = resultJson("login", """{"type":"identify","data":{"type":"identification_data","options":[{"identification":"email"}]}}""")
    private val finished = resultJson("login", """{"type":"finished","data":{"code":"code-1"}}""")
    private val link = resultJson(
        "login",
        """{"type":"authenticate","authentication":"primary_oob_otp_email","data":{"type":"verify_oob_otp_data","otp_form":"link","websocket_url":"wss://auth.example.com/ws","can_resend_at":"0001-01-01T00:00:00Z"}}"""
    )

    private fun roundTrip(result: String, type: AuthflowType, verifier: String?): AuthflowState {
        val text = serializeAuthflowState(parseObject(result), "default", type, verifier)
        val saved = parseSerializedAuthflowState(text)
        assertEquals("default", saved.containerName)
        assertEquals(type, saved.createdFlowType)
        assertEquals(verifier, saved.codeVerifier)
        return decodeAuthflowState(saved.result, testContext(flowType = saved.createdFlowType, codeVerifier = saved.codeVerifier))
    }

    @Test
    fun theStringOfEveryFlowType() {
        for (type in listOf(AuthflowType.LOGIN, AuthflowType.SIGNUP, AuthflowType.SIGNUP_LOGIN, AuthflowType.REAUTH, AuthflowType.PROMOTE)) {
            assertEquals(
                """{"version":1,"container":"default","created_flow_type":"${type.raw}","code_verifier":"verifier-1","result":${identify}}""",
                serializeAuthflowState(parseObject(identify), "default", type, "verifier-1")
            )
        }
    }

    @Test
    fun anAccountRecoveryStateHasNoCodeVerifier() {
        val text = serializeAuthflowState(parseObject(identify), "default", AuthflowType.ACCOUNT_RECOVERY, null)
        assertFalse(text.contains("code_verifier"))
        assertEquals(
            """{"version":1,"container":"default","created_flow_type":"account_recovery","result":$identify}""",
            text
        )
        assertNull(parseSerializedAuthflowState(text).codeVerifier)
    }

    @Test
    fun aPlainStateRoundTrips() {
        val state = roundTrip(identify, AuthflowType.LOGIN, "verifier-1")
        assertEquals(AuthflowState::class.java, state::class.java)
        assertEquals("token1", state.stateToken)
        assertEquals(AuthflowType.LOGIN, state.type)
        assertEquals("default", state.name)
        assertEquals(AuthflowActionType.IDENTIFY, state.action.type)
        assertTrue(state.action.data is AuthflowIdentificationData)
        assertEquals("identification_data", state.action.rawData.getString("type"))
        assertEquals("verifier-1", state.context.codeVerifier)
        assertEquals(AuthflowType.LOGIN, state.context.createdFlowType)
        assertEquals("default", state.context.containerName)
    }

    @Test
    fun aLoginLinkStateRoundTripsAsTheSameClass() {
        val state = roundTrip(link, AuthflowType.LOGIN, "verifier-1")
        assertTrue(state is AuthflowLoginLinkState)
        assertEquals("wss://auth.example.com/ws", (state as AuthflowLoginLinkState).websocketUri.toString())
    }

    @Test
    fun aFinishedStateRoundTripsAsTheSameClassWithItsCode() {
        val state = roundTrip(finished, AuthflowType.LOGIN, "verifier-1")
        assertTrue(state is AuthflowFinishedState)
        assertEquals("code-1", (state as AuthflowFinishedState).code)
        assertEquals("verifier-1", state.context.codeVerifier)
    }

    @Test
    fun aSignupLoginStateKeepsItsCreatedFlowTypeWhileItsTypeIsLogin() {
        val state = roundTrip(finished, AuthflowType.SIGNUP_LOGIN, "verifier-1")
        assertEquals(AuthflowType.LOGIN, state.type)
        assertEquals(AuthflowType.SIGNUP_LOGIN, state.context.createdFlowType)
    }

    @Test
    fun aFinishedAccountRecoveryStateRoundTripsAsAFinishedState() {
        val result = resultJson("account_recovery", """{"type":"finished","data":{"finish_redirect_uri":"https://example.com"}}""")
        val state = roundTrip(result, AuthflowType.ACCOUNT_RECOVERY, null)
        assertEquals(AuthflowFinishedState::class.java, state::class.java)
        assertTrue(state.isFinished)
    }

    @Test
    fun theResultIsKeptExactly() {
        val result = parseObject(
            """{"state_token":"t","type":"login","name":"n","action":{"type":"new_step","data":{"type":"new_data","nested":{"a":[1,2,{"b":null}]}}},"extra":"kept"}"""
        )
        val saved = parseSerializedAuthflowState(serializeAuthflowState(result, "c", AuthflowType.LOGIN, "v"))
        assertEquals(result, saved.result)
    }

    private fun assertInvalid(text: String) {
        try {
            parseSerializedAuthflowState(text)
            fail("no exception for: $text")
        } catch (e: AuthflowInvalidSerializedStateException) {
            assertEquals("The saved state cannot be read.", e.message)
        }
    }

    @Test
    fun aStringThatIsNotASavedStateIsInvalid() {
        assertInvalid("")
        assertInvalid("{}")
        assertInvalid("[]")
        assertInvalid("not json")
        assertInvalid("""{"version":2,"container":"default","created_flow_type":"login","code_verifier":"v","result":$identify}""")
        assertInvalid("""{"version":"1","container":"default","created_flow_type":"login","code_verifier":"v","result":$identify}""")
        assertInvalid("""{"container":"default","created_flow_type":"login","code_verifier":"v","result":$identify}""")
        assertInvalid("""{"version":1,"created_flow_type":"login","code_verifier":"v","result":$identify}""")
        assertInvalid("""{"version":1,"container":"default","code_verifier":"v","result":$identify}""")
        assertInvalid("""{"version":1,"container":"default","created_flow_type":"new_flow","code_verifier":"v","result":$identify}""")
        assertInvalid("""{"version":1,"container":"default","created_flow_type":"login","code_verifier":"v"}""")
        assertInvalid("""{"version":1,"container":"default","created_flow_type":"login","code_verifier":"v","result":"x"}""")
    }

    @Test
    fun aTokenFlowWithoutACodeVerifierIsInvalid() {
        for (type in listOf("login", "signup", "signup_login", "reauth", "promote")) {
            assertInvalid("""{"version":1,"container":"default","created_flow_type":"$type","result":$identify}""")
        }
    }

    @Test
    fun theKeysOfTheResultAreNotRenamed() {
        // The key order is what the SDK writes: version, container, created_flow_type, code_verifier, result.
        val keys = (kotlinx.serialization.json.Json.parseToJsonElement(
            serializeAuthflowState(parseObject(identify), "c", AuthflowType.LOGIN, "v")
        ) as JsonObject).keys.toList()
        assertEquals(listOf("version", "container", "created_flow_type", "code_verifier", "result"), keys)
    }
}
