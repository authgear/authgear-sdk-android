package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AuthflowRunTest {
    private val finishedLogin = resultJson("login", """{"type":"finished","data":{"code":"code-1"}}""")
    private val identify = resultJson("login", """{"type":"identify","data":{}}""")
    private val authenticate = resultJson("login", """{"type":"authenticate","authentication":"primary_password","data":{}}""")

    private fun finished(flowType: AuthflowType, container: String = "default", verifier: String? = "verifier-1"): AuthflowFinishedState {
        val state = decodeTestState(finishedLogin, testContext(flowType = flowType, containerName = container, codeVerifier = verifier))
        return state as AuthflowFinishedState
    }

    private fun mistake(block: () -> Unit): String {
        try {
            block()
        } catch (e: AuthgearException) {
            return e.message!!
        }
        fail("no exception")
        throw AssertionError()
    }

    @Test
    fun aMatchingStateReturnsItsCodeAndVerifier() {
        val request = validateAuthflowFinish(finished(AuthflowType.LOGIN), AuthflowType.LOGIN, "finishLogin()", "default")
        assertEquals("code-1", request.code)
        assertEquals("verifier-1", request.codeVerifier)
    }

    @Test
    fun everyFinishMethodAcceptsItsOwnFlowType() {
        for (type in listOf(AuthflowType.LOGIN, AuthflowType.SIGNUP, AuthflowType.SIGNUP_LOGIN, AuthflowType.REAUTH, AuthflowType.PROMOTE)) {
            assertEquals("code-1", validateAuthflowFinish(finished(type), type, "finish()", "default").code)
        }
    }

    @Test
    fun aSignupLoginStateFinishedByFinishLoginNamesTheRightMethod() {
        assertEquals(
            "finishLogin() was called with a state from signupLogin(). Use finishSignupLogin() for this state.",
            mistake { validateAuthflowFinish(finished(AuthflowType.SIGNUP_LOGIN), AuthflowType.LOGIN, "finishLogin()", "default") }
        )
    }

    @Test
    fun theMessageNamesTheStartAndFinishMethodOfEveryFlowType() {
        val expected = mapOf(
            AuthflowType.LOGIN to ("login()" to "finishLogin()"),
            AuthflowType.SIGNUP to ("signup()" to "finishSignup()"),
            AuthflowType.SIGNUP_LOGIN to ("signupLogin()" to "finishSignupLogin()"),
            AuthflowType.REAUTH to ("reauth()" to "finishReauth()"),
            AuthflowType.PROMOTE to ("promote()" to "finishPromote()")
        )
        for ((type, names) in expected) {
            val other = if (type == AuthflowType.LOGIN) AuthflowType.SIGNUP else AuthflowType.LOGIN
            assertEquals(
                "finishX() was called with a state from ${names.first}. Use ${names.second} for this state.",
                mistake { validateAuthflowFinish(finished(type), other, "finishX()", "default") }
            )
        }
    }

    @Test
    fun anAccountRecoveryStateHasNoFinishMethod() {
        val recovery = decodeTestState(
            resultJson("account_recovery", """{"type":"finished","data":{}}"""),
            testContext(flowType = AuthflowType.ACCOUNT_RECOVERY, codeVerifier = null)
        ) as AuthflowFinishedState
        assertEquals(
            "finishLogin() was called with a state from accountRecovery(), which has no finish method. The flow is complete when isFinished is true.",
            mistake { validateAuthflowFinish(recovery, AuthflowType.LOGIN, "finishLogin()", "default") }
        )
    }

    @Test
    fun aStateOfAnotherContainerNamesBoth() {
        assertEquals(
            "This state belongs to the Authgear container named \"a\", but finishLogin() was called on \"b\". " +
                "Finish it with the container that created or restored it.",
            mistake { validateAuthflowFinish(finished(AuthflowType.LOGIN, container = "a"), AuthflowType.LOGIN, "finishLogin()", "b") }
        )
    }

    @Test
    fun theMessagesHaveNoCodeOrVerifier() {
        val messages = listOf(
            mistake { validateAuthflowFinish(finished(AuthflowType.SIGNUP_LOGIN), AuthflowType.LOGIN, "finishLogin()", "default") },
            mistake { validateAuthflowFinish(finished(AuthflowType.LOGIN, container = "a"), AuthflowType.LOGIN, "finishLogin()", "b") }
        )
        for (message in messages) {
            assertTrue(!message.contains("code-1") && !message.contains("verifier-1"))
        }
    }

    @Test
    fun aTokenFlowWithoutAVerifierIsABug() {
        try {
            validateAuthflowFinish(finished(AuthflowType.LOGIN, verifier = null), AuthflowType.LOGIN, "finishLogin()", "default")
            fail()
        } catch (e: IllegalStateException) {
            assertEquals("The state has no code verifier.", e.message)
        }
    }

    @Test
    fun inputBatchInputAndRefreshOnAFinishedStateFailWithoutARequest() {
        val api = StubAuthflowApi()
        val state = decodeTestState(finishedLogin, testContext(api = api))
        val expected = "The flow has finished. Pass the state to finishLogin()."
        runBlocking {
            assertEquals(expected, mistake { runBlocking { state.runInput(AuthflowInput(mapOf("a" to 1))) } })
            assertEquals(expected, mistake { runBlocking { state.runBatchInput(listOf(AuthflowInput(mapOf("a" to 1)))) } })
            assertEquals(expected, mistake { runBlocking { state.runRefresh() } })
            assertEquals(
                "The flow has finished. Pass the state to finishSignup().",
                mistake { runBlocking { finished(AuthflowType.SIGNUP).runRefresh() } }
            )
        }
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun aFinishedAccountRecoveryStateAcceptsNoInputEither() {
        val api = StubAuthflowApi()
        val state = decodeTestState(
            resultJson("account_recovery", """{"type":"finished","data":{}}"""),
            testContext(flowType = AuthflowType.ACCOUNT_RECOVERY, codeVerifier = null, api = api)
        )
        assertTrue(state is AuthflowFinishedState)
        assertEquals(
            "The flow has finished.",
            mistake { runBlocking { state.runInput(AuthflowInput(mapOf("a" to 1))) } }
        )
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun inputSendsTheStateTokenAndTheInputToTheInputPath() {
        val api = StubAuthflowApi { _, _ -> """{"result":$authenticate}""" }
        val state = decodeTestState(identify, testContext(api = api))
        val next = runBlocking { state.runInput(AuthflowInput(mapOf("identification" to "email", "login_id" to "a@example.com"))) }
        assertEquals(
            listOf("/api/v1/authentication_flows/states/input" to """{"state_token":"token1","input":{"identification":"email","login_id":"a@example.com"}}"""),
            api.requests
        )
        assertEquals(AuthflowActionType.AUTHENTICATE, next.action.type)
        assertEquals(AuthflowAuthentication.PRIMARY_PASSWORD, next.action.authentication)
    }

    @Test
    fun batchInputSendsTheInputsInOrder() {
        val api = StubAuthflowApi { _, _ -> """{"result":$authenticate}""" }
        val state = decodeTestState(identify, testContext(api = api))
        runBlocking {
            state.runBatchInput(
                listOf(AuthflowInput(mapOf("a" to 1)), AuthflowInput(mapOf("b" to 2)))
            )
        }
        assertEquals(
            listOf("/api/v1/authentication_flows/states/input" to """{"state_token":"token1","batch_input":[{"a":1},{"b":2}]}"""),
            api.requests
        )
    }

    @Test
    fun refreshSendsTheStateTokenToTheStatesPath() {
        val api = StubAuthflowApi { _, _ -> """{"result":$authenticate}""" }
        val state = decodeTestState(identify, testContext(api = api))
        runBlocking { state.runRefresh() }
        assertEquals(listOf("/api/v1/authentication_flows/states" to """{"state_token":"token1"}"""), api.requests)
    }

    @Test
    fun theNextStateKeepsTheContextOfTheStateItCameFrom() {
        val api = StubAuthflowApi { _, _ -> """{"result":$authenticate}""" }
        val context = testContext(flowType = AuthflowType.SIGNUP_LOGIN, containerName = "c", codeVerifier = "v", api = api)
        val next = runBlocking { decodeTestState(identify, context).runInput(AuthflowInput(emptyMap())) }
        assertTrue(next.context === context)
    }

    @Test
    fun theNextStateIsAFinishedStateWhenTheServerFinishesTheFlow() {
        val api = StubAuthflowApi { _, _ -> """{"result":$finishedLogin}""" }
        val next = runBlocking { decodeTestState(authenticate, testContext(api = api)).runInput(AuthflowInput(mapOf("password" to "x"))) }
        assertTrue(next is AuthflowFinishedState)
    }

    @Test
    fun aFailureOfTheRequestIsPassedOnAndTheStateIsUnchanged() {
        val api = StubAuthflowApi { _, _ -> throw java.io.IOException("offline") }
        val state = decodeTestState(identify, testContext(api = api))
        try {
            runBlocking { state.runInput(AuthflowInput(mapOf("a" to 1))) }
            fail()
        } catch (e: java.io.IOException) {
            assertEquals("offline", e.message)
        }
        assertEquals("token1", state.stateToken)
    }
}
