package com.oursky.authgear.authflow

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import com.oursky.authgear.Authgear
import com.oursky.authgear.AuthgearException
import com.oursky.authgear.OnAuthenticateListener
import com.oursky.authgear.OnReauthenticateListener
import com.oursky.authgear.UserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs an Authentication Flow with your own UI instead of AuthUI, reached as [Authgear.authflow].
 *
 * Start a flow with [login], [signup], [signupLogin], [reauth], [promote] or [accountRecovery]. Each returns an
 * [AuthflowState], which tells what step the flow is on. Pass the user's input to [AuthflowState.input] to get the
 * next state. When the state is an [AuthflowFinishedState], pass it to the finish method of the flow, such as
 * [finishLogin], to sign the user in.
 *
 * The flow needs a server that supports the Pushed Authorization Request endpoint (`/oauth2/par`), and an OAuth
 * client that is first-party. Like every other call, it sends its requests through the [com.oursky.authgear.net.HTTPClient]
 * of the container. The SDK stores no cookie of the flow; a process-wide `CookieHandler` that the app installs is
 * outside its control.
 *
 * Every method has two forms: one with a listener, called through a `Handler`, and a `suspend` extension.
 */
class Authflow internal constructor(private val authgear: Authgear) {
    private val core get() = authgear.core

    private val api: AuthflowApi by lazy { OAuthRepoAuthflowApi(core.oauthRepo) }

    /**
     * Starts a login flow, the counterpart of [Authgear.authenticate].
     *
     * @param listener Called with the first state of the flow.
     * @param handler The handler of the thread on which the listener is called.
     * @param name The name of the flow in `authentication_flow` of `authgear.yaml`. Defaults to `default`.
     * @param uiLocales UI locale tags.
     * @param resource Resource indicator (RFC 8707). Defaults to the `resource` given to [Authgear.configure].
     * @param scopes Scopes of the API Resource given in `resource`. Defaults to the `scopes` given to [Authgear.configure].
     *   They are merged with the scopes required by the SDK.
     * @see [Authflow.login] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun login(
        listener: OnAuthflowStateListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        name: String? = null,
        uiLocales: List<String>? = null,
        resource: String? = null,
        scopes: List<String>? = null
    ) {
        startInBackground(AuthflowType.LOGIN, listener, handler, name, uiLocales, resource, scopes)
    }

    /**
     * Starts a signup flow. See [login] for the parameters.
     */
    @MainThread
    @JvmOverloads
    fun signup(
        listener: OnAuthflowStateListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        name: String? = null,
        uiLocales: List<String>? = null,
        resource: String? = null,
        scopes: List<String>? = null
    ) {
        startInBackground(AuthflowType.SIGNUP, listener, handler, name, uiLocales, resource, scopes)
    }

    /**
     * Starts a flow that lets the user sign up or log in. The `type` of its states becomes `LOGIN` or `SIGNUP` as it
     * runs. See [login] for the parameters.
     */
    @MainThread
    @JvmOverloads
    fun signupLogin(
        listener: OnAuthflowStateListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        name: String? = null,
        uiLocales: List<String>? = null,
        resource: String? = null,
        scopes: List<String>? = null
    ) {
        startInBackground(AuthflowType.SIGNUP_LOGIN, listener, handler, name, uiLocales, resource, scopes)
    }

    /**
     * Starts a reauthentication flow, the counterpart of [Authgear.reauthenticate]. Call [Authgear.refreshIDToken]
     * first: the flow needs the ID token of the user, and fails without one. It does not check
     * [Authgear.canReauthenticate]. See [login] for the parameters.
     */
    @MainThread
    @JvmOverloads
    fun reauth(
        listener: OnAuthflowStateListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        name: String? = null,
        uiLocales: List<String>? = null,
        resource: String? = null,
        scopes: List<String>? = null
    ) {
        startInBackground(AuthflowType.REAUTH, listener, handler, name, uiLocales, resource, scopes)
    }

    /**
     * Starts a flow that promotes the anonymous user of this device, the counterpart of
     * [Authgear.promoteAnonymousUser]. It fails when this device has no anonymous user. See [login] for the parameters.
     */
    @MainThread
    @JvmOverloads
    fun promote(
        listener: OnAuthflowStateListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        name: String? = null,
        uiLocales: List<String>? = null,
        resource: String? = null,
        scopes: List<String>? = null
    ) {
        startInBackground(AuthflowType.PROMOTE, listener, handler, name, uiLocales, resource, scopes)
    }

    /**
     * Starts an account recovery flow, for a user who forgot the password. It has no finish method: the flow is
     * complete when [AuthflowState.isFinished] is true.
     *
     * @param name The name of the flow in `authentication_flow` of `authgear.yaml`. Defaults to `default`.
     * @param uiLocales UI locale tags.
     */
    @MainThread
    @JvmOverloads
    fun accountRecovery(
        listener: OnAuthflowStateListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        name: String? = null,
        uiLocales: List<String>? = null
    ) {
        authgear.scope.launchAuthflow(handler, { startAccountRecovery(name, uiLocales) }, listener::onSuccess, listener::onFailed)
    }

    /**
     * Continues the account recovery flow that sent a link, and returns the state after the code of the link is
     * verified. `link` is the URL the email or SMS links to, such as the data of the intent that opened the app. It
     * fails with [AuthflowInvalidLinkException] when the link has no `code`.
     */
    @MainThread
    @JvmOverloads
    fun accountRecoveryWithLink(
        link: Uri,
        listener: OnAuthflowStateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        authgear.scope.launchAuthflow(handler, { continueAccountRecovery(link) }, listener::onSuccess, listener::onFailed)
    }

    /**
     * Signs the user in with the code of a finished login flow. It saves the new session, replacing any current one,
     * and the session state becomes authenticated. Biometric login is disabled.
     *
     * It fails with an [AuthgearException] when the state was not started, or restored, by [login], or by another
     * container. The code can be used once.
     * @see [Authflow.finishLogin] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun finishLogin(
        state: AuthflowFinishedState,
        listener: OnAuthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        finishInBackground(state, AuthflowType.LOGIN, "finishLogin()", listener, handler)
    }

    /** As [finishLogin], for a flow started by [signup]. */
    @MainThread
    @JvmOverloads
    fun finishSignup(
        state: AuthflowFinishedState,
        listener: OnAuthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        finishInBackground(state, AuthflowType.SIGNUP, "finishSignup()", listener, handler)
    }

    /** As [finishLogin], for a flow started by [signupLogin]. */
    @MainThread
    @JvmOverloads
    fun finishSignupLogin(
        state: AuthflowFinishedState,
        listener: OnAuthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        finishInBackground(state, AuthflowType.SIGNUP_LOGIN, "finishSignupLogin()", listener, handler)
    }

    /**
     * As [finishLogin], for a flow started by [promote]. The anonymous user's key is removed from the device.
     */
    @MainThread
    @JvmOverloads
    fun finishPromote(
        state: AuthflowFinishedState,
        listener: OnAuthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        finishInBackground(state, AuthflowType.PROMOTE, "finishPromote()", listener, handler)
    }

    /**
     * Finishes a flow started by [reauth]. It replaces the ID token, which then has a new `auth_time`. Nothing else
     * changes, and the delegate is not notified, as [Authgear.reauthenticate] does.
     */
    @MainThread
    @JvmOverloads
    fun finishReauth(
        state: AuthflowFinishedState,
        listener: OnReauthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        authgear.scope.launchAuthflow(
            handler,
            { finish(state, AuthflowType.REAUTH, "finishReauth()") },
            listener::onFinished,
            listener::onFailed
        )
    }

    /**
     * Checks that a login link can be approved, without approving it. It is what an approval page does first, so an
     * invalid link fails before anything is approved. It needs no flow on this device. It fails with
     * [AuthflowInvalidLinkException] when the link has no `code`, and with a [com.oursky.authgear.ServerException]
     * when the server rejects it, such as for an invalid or a rate limited code.
     *
     * @param link The URL the email or SMS links to, such as the data of the intent that opened the app.
     * @see [Authflow.inspectLoginLink] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun inspectLoginLink(link: Uri, listener: OnLoginLinkListener, handler: Handler = Handler(Looper.getMainLooper())) {
        authgear.scope.launchAuthflow(
            handler,
            { inspectOrApprove(AUTHFLOW_LOGIN_LINK_INSPECT_PATH, link) },
            { listener.onSuccess() },
            listener::onFailed
        )
    }

    /**
     * Approves a login link, which lets the wait for it, on this or another device, go on. It needs no flow on this
     * device. It fails like [inspectLoginLink].
     *
     * @param link The URL the email or SMS links to, such as the data of the intent that opened the app.
     * @see [Authflow.approveLoginLink] as a suspend function.
     */
    @MainThread
    @JvmOverloads
    fun approveLoginLink(link: Uri, listener: OnLoginLinkListener, handler: Handler = Handler(Looper.getMainLooper())) {
        authgear.scope.launchAuthflow(
            handler,
            { inspectOrApprove(AUTHFLOW_LOGIN_LINK_APPROVE_PATH, link) },
            { listener.onSuccess() },
            listener::onFailed
        )
    }

    /**
     * Resumes a flow saved with [AuthflowState.serialize], such as after the app was ended. It makes no request.
     *
     * It throws [AuthflowInvalidSerializedStateException] when the string cannot be read, for example one saved by
     * an older SDK: start a new flow. It throws an [AuthgearException] when the string was saved by another
     * container.
     */
    fun restore(serialized: String): AuthflowState {
        val saved = parseSerializedAuthflowState(serialized)
        if (saved.containerName != core.containerName) {
            throw AuthgearException(
                "This state was saved by the Authgear container named \"${saved.containerName}\". " +
                    "Restore it with that container, not \"${core.containerName}\"."
            )
        }
        return decodeAuthflowState(saved.result, newContext(saved.createdFlowType, saved.codeVerifier))
    }

    private fun startInBackground(
        flowType: AuthflowType,
        listener: OnAuthflowStateListener,
        handler: Handler,
        name: String?,
        uiLocales: List<String>?,
        resource: String?,
        scopes: List<String>?
    ) {
        authgear.scope.launchAuthflow(
            handler,
            { start(flowType, name, uiLocales, resource, scopes) },
            listener::onSuccess,
            listener::onFailed
        )
    }

    private fun finishInBackground(
        state: AuthflowFinishedState,
        flowType: AuthflowType,
        methodName: String,
        listener: OnAuthenticateListener,
        handler: Handler
    ) {
        authgear.scope.launchAuthflow(
            handler,
            { finish(state, flowType, methodName) },
            listener::onAuthenticated,
            listener::onAuthenticationFailed
        )
    }

    private fun newContext(createdFlowType: AuthflowType, codeVerifier: String?): AuthflowStateContext {
        return AuthflowStateContext(core.containerName, createdFlowType, codeVerifier, api, authgear.scope)
    }

    internal suspend fun start(
        flowType: AuthflowType,
        name: String?,
        uiLocales: List<String>?,
        resource: String?,
        scopes: List<String>?
    ): AuthflowState {
        return withContext(Dispatchers.IO) {
            core.requireIsInitialized()
            // The app calls refreshIDToken() first (UC7), which it needs anyway to read canReauthenticate.
            val idTokenHint = if (flowType == AuthflowType.REAUTH) {
                core.idToken ?: throw AuthgearException("reauth() needs an ID token. Call refreshIDToken() first.")
            } else {
                null
            }
            val loginHint = if (flowType == AuthflowType.PROMOTE) core.makeAnonymousPromotionLoginHint() else null
            val verifier = core.generateCodeVerifier()
            val body = authflowAuthorizationBody(
                clientId = core.clientId,
                scope = authflowAuthorizationScopes(flowType, core.preAuthenticatedURLEnabled, scopes ?: core.defaultScopes),
                codeChallenge = verifier.challenge,
                uiLocales = uiLocales,
                resource = resource ?: core.defaultResource,
                dpopJkt = core.dPoPProvider.computeJKT(),
                idTokenHint = idTokenHint,
                loginHint = loginHint
            )
            // A failure after this leaves the request_uri unused, and it expires in 60 seconds.
            val par = core.oauthRepo.pushedAuthorizationRequest(body)
            val text = core.oauthRepo.authflowRequest(
                AUTHFLOW_CREATE_PATH,
                authflowCreateBody(
                    flowType, name ?: "default", AuthflowCreateOAuth(par.requestUri, core.clientId), null
                )
            )
            decodeAuthflowState(decodeAuthflowResult(text), newContext(flowType, verifier.verifier))
        }
    }

    internal suspend fun startAccountRecovery(name: String?, uiLocales: List<String>?): AuthflowState {
        return withContext(Dispatchers.IO) {
            core.requireIsInitialized()
            val text = core.oauthRepo.authflowRequest(
                AUTHFLOW_CREATE_PATH,
                authflowCreateBody(
                    AuthflowType.ACCOUNT_RECOVERY, name ?: "default", null,
                    authflowAccountRecoveryUrlQuery(core.clientId, uiLocales)
                )
            )
            decodeAuthflowState(decodeAuthflowResult(text), newContext(AuthflowType.ACCOUNT_RECOVERY, null))
        }
    }

    internal suspend fun continueAccountRecovery(link: Uri): AuthflowState {
        val code = authflowLinkCode(link.toString()) ?: throw AuthflowInvalidLinkException()
        return withContext(Dispatchers.IO) {
            core.requireIsInitialized()
            val input = AuthflowInput(mapOf("account_recovery_code" to code))
            val text = core.oauthRepo.authflowRequest(AUTHFLOW_INPUT_PATH, authflowInputBody(null, input, null))
            decodeAuthflowState(decodeAuthflowResult(text), newContext(AuthflowType.ACCOUNT_RECOVERY, null))
        }
    }

    internal suspend fun inspectOrApprove(path: String, link: Uri) {
        val code = authflowLinkCode(link.toString()) ?: throw AuthflowInvalidLinkException()
        withContext(Dispatchers.IO) {
            core.requireIsInitialized()
            // A success body, `{"result": {}}`, has nothing to read.
            core.oauthRepo.authflowRequest(path, authflowLoginLinkCodeBody(code))
        }
    }

    internal suspend fun finish(state: AuthflowFinishedState, flowType: AuthflowType, methodName: String): UserInfo {
        return withContext(Dispatchers.IO) {
            core.requireIsInitialized()
            val request = validateAuthflowFinish(state, flowType, methodName, core.containerName)
            // The code has no redirect URI, as oidc.md requires.
            val userInfo = if (flowType == AuthflowType.REAUTH) {
                core.exchangeCodeForReauthentication(request.code, null, request.codeVerifier)
            } else {
                core.exchangeCode(request.code, null, request.codeVerifier)
            }
            if (flowType == AuthflowType.PROMOTE) {
                core.deleteAnonymousKeyId()
            }
            userInfo
        }
    }
}

internal class AuthflowFinishRequest(val code: String, val codeVerifier: String)

/**
 * Checks that a state is finished by the method of the flow it was started by, on the container that holds it.
 * Both mistakes are the developer's, and the messages say how to fix them.
 */
internal fun validateAuthflowFinish(
    state: AuthflowFinishedState,
    flowType: AuthflowType,
    methodName: String,
    containerName: String
): AuthflowFinishRequest {
    val createdFlowType = state.context.createdFlowType
    if (createdFlowType != flowType) {
        val start = authflowStartFunctionName(createdFlowType)
        val finish = authflowFinishFunctionName(createdFlowType)
        if (finish == null) {
            throw AuthgearException(
                "$methodName was called with a state from $start, which has no finish method. " +
                    "The flow is complete when isFinished is true."
            )
        }
        throw AuthgearException("$methodName was called with a state from $start. Use $finish for this state.")
    }
    if (state.context.containerName != containerName) {
        throw AuthgearException(
            "This state belongs to the Authgear container named \"${state.context.containerName}\", " +
                "but $methodName was called on \"$containerName\". " +
                "Finish it with the container that created or restored it."
        )
    }
    val codeVerifier = checkNotNull(state.context.codeVerifier) { "The state has no code verifier." }
    val code = checkNotNull(state.code) { "The state has no code." }
    return AuthflowFinishRequest(code, codeVerifier)
}

private fun authflowStartFunctionName(type: AuthflowType): String = when (type) {
    AuthflowType.LOGIN -> "login()"
    AuthflowType.SIGNUP -> "signup()"
    AuthflowType.SIGNUP_LOGIN -> "signupLogin()"
    AuthflowType.REAUTH -> "reauth()"
    AuthflowType.PROMOTE -> "promote()"
    AuthflowType.ACCOUNT_RECOVERY -> "accountRecovery()"
    AuthflowType.UNKNOWN -> "an unknown flow"
}

internal fun authflowFinishFunctionName(type: AuthflowType): String? = when (type) {
    AuthflowType.LOGIN -> "finishLogin()"
    AuthflowType.SIGNUP -> "finishSignup()"
    AuthflowType.SIGNUP_LOGIN -> "finishSignupLogin()"
    AuthflowType.REAUTH -> "finishReauth()"
    AuthflowType.PROMOTE -> "finishPromote()"
    AuthflowType.ACCOUNT_RECOVERY, AuthflowType.UNKNOWN -> null
}
