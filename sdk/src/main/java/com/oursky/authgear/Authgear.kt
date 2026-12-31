package com.oursky.authgear

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import androidx.annotation.WorkerThread
import com.oursky.authgear.app2app.App2AppAuthenticateOptions
import com.oursky.authgear.app2app.App2AppAuthenticateRequest
import com.oursky.authgear.app2app.App2AppOptions
import com.oursky.authgear.authflow.Authflow
import com.oursky.authgear.data.assetlink.AssetLinkRepoHttp
import com.oursky.authgear.data.key.KeyRepo
import com.oursky.authgear.data.key.KeyRepoKeystore
import com.oursky.authgear.data.oauth.OAuthRepoHttp
import com.oursky.authgear.dpop.DefaultDPoPProvider
import com.oursky.authgear.net.DefaultHTTPClient
import com.oursky.authgear.net.HTTPClient
import kotlinx.coroutines.*
import java.util.*

class Authgear
// Tests pass keys and storage that do not need the Android Keystore, which the JVM does not have.
internal constructor(
    application: Application,
    clientId: String,
    authgearEndpoint: String,
    tokenStorage: TokenStorage,
    uiImplementation: UIImplementation,
    httpClient: HTTPClient,
    isSsoEnabled: Boolean,
    preAuthenticatedURLEnabled: Boolean,
    name: String?,
    app2AppOptions: App2AppOptions,
    keyRepo: KeyRepo,
    sharedStorage: InterAppSharedStorage,
    containerStorage: ContainerStorage
) {
    @JvmOverloads
    constructor(
        application: Application,
        clientId: String,
        authgearEndpoint: String,
        tokenStorage: TokenStorage = PersistentTokenStorage(application),
        uiImplementation: UIImplementation = CustomTabsUIImplementation(),
        httpClient: HTTPClient = DefaultHTTPClient(),
        isSsoEnabled: Boolean = false,
        preAuthenticatedURLEnabled: Boolean = false,
        name: String? = null,
        app2AppOptions: App2AppOptions = App2AppOptions(isEnabled = false)
    ) : this(
        application,
        clientId,
        authgearEndpoint,
        tokenStorage,
        uiImplementation,
        httpClient,
        isSsoEnabled,
        preAuthenticatedURLEnabled,
        name,
        app2AppOptions,
        KeyRepoKeystore(),
        PersistentInterAppSharedStorage(application),
        PersistentContainerStorage(application)
    )

    companion object {
        @Suppress("unused")
        private val TAG = Authgear::class.java.simpleName
    }

    internal val core: AuthgearCore

    init {
        val name = name ?: "default"
        val dpopProvider = DefaultDPoPProvider(
            namespace = name,
            keyRepo = keyRepo,
            sharedStorage = sharedStorage,
        )
        val oauthRepo = OAuthRepoHttp(httpClient = httpClient, dPoPProvider = dpopProvider)
        val assetLinkRepo = AssetLinkRepoHttp(httpClient)
        this.core = AuthgearCore(
            this,
            application,
            clientId,
            authgearEndpoint,
            isSsoEnabled,
            preAuthenticatedURLEnabled,
            app2AppOptions,
            dpopProvider,
            tokenStorage,
            uiImplementation,
            containerStorage,
            sharedStorage,
            oauthRepo,
            keyRepo,
            assetLinkRepo,
            name
        )
    }

    internal val scope = CoroutineScope(Dispatchers.IO)

    /**
     * Runs an Authentication Flow with your own UI instead of AuthUI. See [Authflow].
     */
    val authflow: Authflow = Authflow(this)

    /**
     * OAuth client ID.
     */
    val clientId: String
        @MainThread
        get() {
            return core.clientId
        }

    /**
     * Current session state. See [SessionState].
     */
    val sessionState: SessionState
        @MainThread
        get() {
            return core.sessionState
        }

    /**
     * Current access token.
     */
    val accessToken: String?
        @MainThread
        get() {
            return core.accessToken
        }

    val idTokenHint: String?
        @MainThread
        get() {
            return core.idToken
        }

    val canReauthenticate: Boolean
        @MainThread
        get() {
            return core.canReauthenticate
        }

    val authTime: Date?
        @MainThread
        get() {
            return core.authTime
        }

    var delegate: AuthgearDelegate?
        @MainThread
        get() {
            return core.delegate
        }
        @MainThread
        set(value) {
            core.delegate = value
        }

    /**
     * Authenticate anonymously by generating a dummy user. The dummy user persist until the app is uninstalled.
     * @param onAuthenticateAnonymouslyListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     * @param resource Resource indicator (RFC 8707). Defaults to the `resource` given to [configure].
     * @param scopes Scopes of the API Resource given in `resource`. Defaults to the `scopes` given to [configure].
     *   They are merged with the scopes required by the SDK.
     */
    @MainThread
    @JvmOverloads
    fun authenticateAnonymously(
        onAuthenticateAnonymouslyListener: OnAuthenticateAnonymouslyListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        resource: String? = null,
        scopes: List<String>? = null
    ) {
        scope.launch {
            try {
                val userInfo = core.authenticateAnonymously(resource, scopes)
                handler.post {
                    onAuthenticateAnonymouslyListener.onAuthenticated(userInfo)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    onAuthenticateAnonymouslyListener.onAuthenticationFailed(e)
                }
            }
        }
    }

    /**
     * Authenticate a user by directing the user to an external browser to authenticate.
     * @param options Authenticate options.
     * @param onAuthenticateListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun authenticate(
        options: AuthenticateOptions,
        onAuthenticateListener: OnAuthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val userInfo = core.authenticate(options)
                handler.post {
                    onAuthenticateListener.onAuthenticated(userInfo)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    onAuthenticateListener.onAuthenticationFailed(e)
                }
            }
        }
    }

    @MainThread
    @JvmOverloads
    @ExperimentalAuthgearApi
    fun createAuthenticateRequest(
        options: AuthenticateOptions,
        listener: OnCreateAuthenticationRequestListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val request = core.createAuthenticateRequest(options)
                handler.post {
                    listener.onCreated(request)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener.onFailed(e)
                }
            }
        }
    }

    @MainThread
    @JvmOverloads
    @ExperimentalAuthgearApi
    fun finishAuthentication(
        finishUri: String,
        request: AuthenticationRequest,
        listener: OnAuthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val userInfo = core.finishAuthorization(finishUri, request.verifier)
                handler.post {
                    listener.onAuthenticated(userInfo)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener.onAuthenticationFailed(e)
                }
            }
        }
    }

    /**
     * Reauthenticate the user either by biometric or web.
     */
    @MainThread
    @JvmOverloads
    fun reauthenticate(
        options: ReauthenticateOptions,
        biometricOptions: BiometricOptions?,
        listener: OnReauthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val userInfo = core.reauthenticate(options, biometricOptions)
                handler.post {
                    listener.onFinished(userInfo)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener.onFailed(e)
                }
            }
        }
    }

    /**
     * Configure authgear. This must be ran before any other methods.
     * If configuration is successful and there was a valid user session, authgear's [accessToken]
     * is non-null and the token is ready to be used.
     *
     * It does local IO to retrieve the refresh token.
     *
     * Therefore, it is possible that configure() could fail for some reasons.
     *
     * configure() can be called more than once if it failed.
     * Otherwise, it is NOT recommended to call it more than once.
     *
     * @param onConfigureListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     * @param resource Default resource indicator (RFC 8707) for every method that takes a `resource`.
     *   It is used only when the call does not specify its own, which replaces it.
     * @param scopes Default scopes of the API Resource given in `resource`, for the methods that create a new grant.
     *   They are used only when the call does not specify its own, which replaces them.
     *   The scopes required by the SDK are always merged in.
     */
    @MainThread
    @JvmOverloads
    fun configure(
        onConfigureListener: OnConfigureListener,
        handler: Handler = Handler(Looper.getMainLooper()),
        resource: String? = null,
        scopes: List<String>? = null
    ) {
        scope.launch {
            try {
                core.configure(resource, scopes)
                handler.post {
                    onConfigureListener.onConfigured()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    onConfigureListener.onConfigurationFailed(e)
                }
            }
        }
    }

    /**
     * Logout the current session by revoking the refresh token and access token. It works for both
     * normal user and anonymous user. For both cases, you can obtain the session again via
     * [authenticate] or [authenticateAnonymously].
     *
     * Note that for anonymous user, calling [authenticateAnonymously] after [logout] would login
     * to the same anonymous user.
     *
     * If you need multiple anonymous users, create another authgear instance instead.
     * @param force `true` to ignore any errors and always clear sessions, `false` otherwise.
     * @param onLogoutListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun logout(
        force: Boolean? = null,
        onLogoutListener: OnLogoutListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.logout(force)
                handler.post {
                    onLogoutListener.onLogout()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    onLogoutListener.onLogoutFailed(e)
                }
            }
        }
    }

    /**
     * Refresh access token when necessary synchronously if needed. Do *NOT* call this on the main
     * thread.
     */
    @WorkerThread
    fun refreshAccessTokenIfNeededSync(): String? {
        return runBlocking {
            withContext(scope.coroutineContext) {
                core.refreshAccessTokenIfNeeded()
            }
        }
    }

    /**
     * Refresh access token when necessary.
     * @param onRefreshAccessTokenIfNeededListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun refreshAccessTokenIfNeeded(
        onRefreshAccessTokenIfNeededListener: OnRefreshAccessTokenIfNeededListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.refreshAccessTokenIfNeeded()
                handler.post {
                    onRefreshAccessTokenIfNeededListener.onFinished()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    onRefreshAccessTokenIfNeededListener.onFailed(e)
                }
            }
        }
    }

    /**
     * Clear SDK session state. Clear refresh token and reset session state to [SessionState.NO_SESSION].
     */
    @MainThread
    fun clearSessionState() {
        core.clearSessionState()
    }

    /**
     * Generate URL for opening webpage with current session.
     *
     * @param redirectURI URI to be opened in web view
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    @ExperimentalAuthgearApi
    fun generateUrl(redirectURI: String, listener: OnGenerateURLListener, handler: Handler = Handler(Looper.getMainLooper())) {
        scope.launch {
            try {
                val url = core.generateUrl(redirectURI)
                handler.post {
                    listener?.onGenerated(url)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener?.onFailed(e)
                }
            }
        }
    }

    /**
     * Open the specific path on the authgear server.
     *
     * @param path Path to be opened in web view
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun openUrl(path: String, listener: OnOpenURLListener? = null, handler: Handler = Handler(Looper.getMainLooper())) {
        scope.launch {
            try {
                core.openUrl(path)
                handler.post {
                    listener?.onClosed()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener?.onFailed(e)
                }
            }
        }
    }

    /**
     * Open the specific [Page] in web view.
     *
     * @param page Page in Authgear Web UI.
     * @param options Setting options.
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun open(
        page: Page,
        options: SettingOptions? = null,
        listener: OnOpenURLListener? = null,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.open(page, options)
                handler.post {
                    listener?.onClosed()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener?.onFailed(e)
                }
            }
        }
    }

    /**
     * Open change password page in webview
     *
     * @param options Setting options.
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    public fun changePassword(
        options: SettingsActionOptions,
        listener: OnOpenSettingsActionListener? = null,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.settingsAction(
                    SettingsAction.CHANGE_PASSWORD,
                    options
                )
                handler.post {
                    listener?.onFinished()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener?.onFailed(e)
                }
            }
        }
    }

    /**
     * Open delete account page in webview
     *
     * @param options Setting options.
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    public fun deleteAccount(
        options: SettingsActionOptions,
        listener: OnOpenSettingsActionListener? = null,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.settingsAction(
                    SettingsAction.DELETE_ACCOUNT,
                    options
                )
                core.clearSession(SessionStateChangeReason.INVALID)
                handler.post {
                    listener?.onFinished()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    listener?.onFailed(e)
                }
            }
        }
    }

    /**
     * Promote the current anonymous user. Note that this must not be called before there is an
     * anonymous user.
     *
     * This can be called either when the anonymous user is logged in or logged out.
     *
     * If the promotions succeeds, the anonymous user would be reset and a new anonymous can be
     * created by [authenticateAnonymously].
     * @param options Promotion options.
     * @param onPromoteAnonymousUserListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun promoteAnonymousUser(
        options: PromoteOptions,
        onPromoteAnonymousUserListener: OnPromoteAnonymousUserListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val userInfo = core.promoteAnonymousUser(options)
                handler.post {
                    onPromoteAnonymousUserListener.onPromoted(userInfo)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                handler.post {
                    onPromoteAnonymousUserListener.onPromotionFailed(e)
                }
            }
        }
    }

    /**
     * Fetch user info. Note that this method does not refresh access token so user should call
     * [configure] or [refreshAccessTokenIfNeeded] when necessary.
     * @param onFetchUserInfoListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun fetchUserInfo(
        onFetchUserInfoListener: OnFetchUserInfoListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val userInfo = core.fetchUserInfo()
                handler.post {
                    onFetchUserInfoListener.onFetchedUserInfo(userInfo)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                handler.post {
                    onFetchUserInfoListener.onFetchingUserInfoFailed(e)
                }
            }
        }
    }

    /**
     * Refresh ID token.
     */
    @MainThread
    @JvmOverloads
    fun refreshIDToken(
        listener: OnRefreshIDTokenListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.refreshIDToken()
                handler.post {
                    listener.onFinished()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                handler.post {
                    listener.onFailed(e)
                }
            }
        }
    }

    /**
     * WeChat auth callback function. In WeChat login flow, after returning from the WeChat SDK,
     * this function should be called to complete the authorization.
     * @param code WeChat Authorization code.
     * @param state WeChat Authorization state.
     */
    @MainThread
    @JvmOverloads
    fun wechatAuthCallback(
        code: String,
        state: String,
        onWechatAuthCallbackListener: OnWechatAuthCallbackListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.wechatAuthCallback(code, state)
                handler.post {
                    onWechatAuthCallbackListener.onWechatAuthCallback()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                handler.post {
                    onWechatAuthCallbackListener.onWechatAuthCallbackFailed(e)
                }
            }
        }
    }

    /**
     * Check if biometric is supported. If not supported, an exception will be thrown.
     */
    @MainThread
    @RequiresApi(api = Build.VERSION_CODES.M)
    fun checkBiometricSupported(context: Context, allowedAuthenticatorsOnEnable: List<BiometricAuthenticator>) {
        core.checkBiometricSupported(context, allowedAuthenticatorsOnEnable)
    }

    /**
     * Check if biometric is enabled.
     */
    @MainThread
    fun isBiometricEnabled(): Boolean {
        return core.isBiometricEnabled()
    }

    /**
     * Disable biometric if it was enabled.
     */
    @MainThread
    fun disableBiometric() {
        core.disableBiometric()
    }

    /**
     * Enable biometric for the current user.
     */
    @MainThread
    @JvmOverloads
    @RequiresApi(api = Build.VERSION_CODES.M)
    fun enableBiometric(
        options: BiometricOptions,
        onEnableBiometricListener: OnEnableBiometricListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.enableBiometric(options)
                handler.post {
                    onEnableBiometricListener.onEnabled()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                handler.post {
                    onEnableBiometricListener.onFailed(e)
                }
            }
        }
    }

    /**
     * Authenticate with previously enabled biometric.
     */
    @MainThread
    @JvmOverloads
    @RequiresApi(api = Build.VERSION_CODES.M)
    fun authenticateBiometric(
        options: BiometricOptions,
        onAuthenticateBiometricListener: OnAuthenticateBiometricListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val userInfo = core.authenticateBiometric(options)
                handler.post {
                    onAuthenticateBiometricListener.onAuthenticated(userInfo)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                handler.post {
                    onAuthenticateBiometricListener.onAuthenticationFailed(e)
                }
            }
        }
    }

    /**
     * Start app2app authentication.
     * @param options App2App authenticate options.
     * @param onAuthenticateListener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    @RequiresApi(api = Build.VERSION_CODES.M)
    fun startApp2AppAuthentication(
        options: App2AppAuthenticateOptions,
        onAuthenticateListener: OnAuthenticateListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val userInfo = core.startApp2AppAuthentication(options)
                handler.post {
                    onAuthenticateListener.onAuthenticated(userInfo)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                handler.post {
                    onAuthenticateListener.onAuthenticationFailed(e)
                }
            }
        }
    }

    /**
     * Parse an uri into app2app authentication request.
     * @param uri The received uri.
     */
    @MainThread
    @JvmOverloads
    @RequiresApi(api = Build.VERSION_CODES.M)
    fun parseApp2AppAuthenticationRequest(uri: Uri): App2AppAuthenticateRequest? {
        return core.parseApp2AppAuthenticationRequest(uri)
    }

    /**
     * Approve a app2app authentication request.
     * @param request The received request.
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    @RequiresApi(api = Build.VERSION_CODES.M)
    fun approveApp2AppAuthenticationRequest(
        request: App2AppAuthenticateRequest,
        listener: OnHandleApp2AppAuthenticationRequestListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.approveApp2AppAuthenticationRequest(request)
                handler.post {
                    listener.onFinished()
                }
            } catch (e: Throwable) {
                handler.post {
                    listener.onFailed(e)
                }
            }
        }
    }

    /**
     * Reject a app2app authentication request.
     * @param request The received request.
     * @param reason The reason to reject. The error message will be returned using the redirect uri.
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    @RequiresApi(api = Build.VERSION_CODES.M)
    fun rejectApp2AppAuthenticationRequest(
        request: App2AppAuthenticateRequest,
        reason: Throwable,
        listener: OnHandleApp2AppAuthenticationRequestListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                core.rejectApp2AppAuthenticationRequest(request, reason)
                handler.post {
                    listener.onFinished()
                }
            } catch (e: Throwable) {
                handler.post {
                    listener.onFailed(e)
                }
            }
        }
    }

    /**
     * Share the current authenticated session to a web browser.
     * `preAuthenticatedURLEnabled` must be set to true to use this method.
     * @param options The options.
     * @param listener The listener.
     * @param handler The handler of the thread on which the listener is called.
     */
    @MainThread
    @JvmOverloads
    fun makePreAuthenticatedURL(
        options: PreAuthenticatedURLOptions,
        listener: OnMakePreAuthenticatedURLListener,
        handler: Handler = Handler(Looper.getMainLooper())
    ) {
        scope.launch {
            try {
                val url = core.makePreAuthenticatedURL(options)
                handler.post {
                    listener.onSuccess(url)
                }
            } catch (e: Throwable) {
                handler.post {
                    listener.onFailed(e)
                }
            }
        }
    }
}


/**
 * @see [Authgear.configure].
 */
suspend fun Authgear.configure(resource: String? = null, scopes: List<String>? = null) {
    return withContext(Dispatchers.IO) {
        core.configure(resource, scopes)
    }
}

/**
 * @see [Authgear.refreshAccessTokenIfNeededSync].
 */
suspend fun Authgear.refreshTokenIfNeeded(): String? {
    return core.refreshAccessTokenIfNeeded()
}

/**
 * @see [Authgear.authenticate].
 */
suspend fun Authgear.authenticate(options: AuthenticateOptions): UserInfo {
    return core.authenticate(options)
}

/**
 * @see [Authgear.createAuthenticateRequest].
 */
@ExperimentalAuthgearApi
suspend fun Authgear.createAuthenticateRequest(options: AuthenticateOptions): AuthenticationRequest {
    return withContext(Dispatchers.IO) {
        core.createAuthenticateRequest(options)
    }
}

/**
 * @see [Authgear.createReauthenticateRequest].
 */
@ExperimentalAuthgearApi
suspend fun Authgear.createReauthenticateRequest(options: ReauthenticateOptions): AuthenticationRequest {
    return withContext(Dispatchers.IO) {
        core.createReauthenticateRequest(options)
    }
}

/**
 * @see [Authgear.finishAuthentication].
 */
@ExperimentalAuthgearApi
suspend fun Authgear.finishAuthentication(
    finishUri: String,
    request: AuthenticationRequest
): UserInfo {
    return withContext(Dispatchers.IO) {
        core.finishAuthorization(finishUri, request.verifier)
    }
}

/**
 * @see [Authgear.finishReauthentication].
 */
@ExperimentalAuthgearApi
suspend fun Authgear.finishReauthentication(
    finishUri: String,
    request: AuthenticationRequest
): UserInfo {
    return withContext(Dispatchers.IO) {
        core.finishReauthentication(finishUri, request.verifier)
    }
}

/**
 * @see [Authgear.authenticateAnonymously]
 */
suspend fun Authgear.authenticateAnonymousLy(resource: String? = null, scopes: List<String>? = null): UserInfo {
    return core.authenticateAnonymously(resource, scopes)
}

/**
 * @see [Authgear.logout]
 */
suspend fun Authgear.logout(force: Boolean? = null) {
    return core.logout(force)
}

/**
 * @see [Authgear.promoteAnonymousUser].
 */
suspend fun Authgear.promoteAnonymousUser(options: PromoteOptions): UserInfo {
    return core.promoteAnonymousUser(options)
}

/**
 * @see [Authgear.fetchUserInfo].
 */
suspend fun Authgear.fetchUserInfo(): UserInfo {
    return withContext(Dispatchers.IO) {
        core.fetchUserInfo()
    }
}

/**
 * @see [Authgear.enableBiometric]
 */
@RequiresApi(Build.VERSION_CODES.M)
suspend fun Authgear.enableBiometric(options: BiometricOptions) {
    core.enableBiometric(options)
}

/**
 * @see [Authgear.authenticateBiometric]
 */
@RequiresApi(Build.VERSION_CODES.M)
suspend fun Authgear.authenticateBiometric(options: BiometricOptions): UserInfo {
    return core.authenticateBiometric(options)
}

/**
 * @see [Authgear.startApp2AppAuthentication]
 */
@RequiresApi(Build.VERSION_CODES.M)
suspend fun Authgear.startApp2AppAuthentication(options: App2AppAuthenticateOptions): UserInfo {
    return core.startApp2AppAuthentication(options)
}

/**
 * @see [Authgear.approveApp2AppAuthenticationRequest]
 */
@RequiresApi(Build.VERSION_CODES.M)
suspend fun Authgear.approveApp2AppAuthenticationRequest(request: App2AppAuthenticateRequest) {
    return core.approveApp2AppAuthenticationRequest(request)
}

/**
 * @see [Authgear.rejectApp2AppAuthenticationRequest]
 */
@RequiresApi(Build.VERSION_CODES.M)
suspend fun Authgear.rejectApp2AppAuthenticationRequest(request: App2AppAuthenticateRequest, reason: Throwable) {
    return core.rejectApp2AppAuthenticationRequest(request, reason)
}

/**
 * @see [Authgear.makePreAuthenticatedURL]
 */
suspend fun Authgear.makePreAuthenticatedURL(options: PreAuthenticatedURLOptions): Uri {
    return core.makePreAuthenticatedURL(options)
}

/**
 * @see [Authgear.generateUrl].
 */
@ExperimentalAuthgearApi
suspend fun Authgear.generateUrl(redirectURI: String): Uri {
    return withContext(Dispatchers.IO) {
        core.generateUrl(redirectURI)
    }
}
