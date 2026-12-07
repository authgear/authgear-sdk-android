package com.oursky.authgear.authflow

import android.net.Uri
import com.oursky.authgear.UserInfo

/** @see [Authflow.login] */
suspend fun Authflow.login(
    name: String? = null,
    uiLocales: List<String>? = null,
    resource: String? = null,
    scopes: List<String>? = null
): AuthflowState {
    return start(AuthflowType.LOGIN, name, uiLocales, resource, scopes)
}

/** @see [Authflow.signup] */
suspend fun Authflow.signup(
    name: String? = null,
    uiLocales: List<String>? = null,
    resource: String? = null,
    scopes: List<String>? = null
): AuthflowState {
    return start(AuthflowType.SIGNUP, name, uiLocales, resource, scopes)
}

/** @see [Authflow.signupLogin] */
suspend fun Authflow.signupLogin(
    name: String? = null,
    uiLocales: List<String>? = null,
    resource: String? = null,
    scopes: List<String>? = null
): AuthflowState {
    return start(AuthflowType.SIGNUP_LOGIN, name, uiLocales, resource, scopes)
}

/** @see [Authflow.reauth] */
suspend fun Authflow.reauth(
    name: String? = null,
    uiLocales: List<String>? = null,
    resource: String? = null,
    scopes: List<String>? = null
): AuthflowState {
    return start(AuthflowType.REAUTH, name, uiLocales, resource, scopes)
}

/** @see [Authflow.promote] */
suspend fun Authflow.promote(
    name: String? = null,
    uiLocales: List<String>? = null,
    resource: String? = null,
    scopes: List<String>? = null
): AuthflowState {
    return start(AuthflowType.PROMOTE, name, uiLocales, resource, scopes)
}

/** @see [Authflow.accountRecovery] */
suspend fun Authflow.accountRecovery(name: String? = null, uiLocales: List<String>? = null): AuthflowState {
    return startAccountRecovery(name, uiLocales)
}

/** @see [Authflow.accountRecoveryWithLink] */
suspend fun Authflow.accountRecoveryWithLink(link: Uri): AuthflowState {
    return continueAccountRecovery(link)
}

/** @see [Authflow.finishLogin] */
suspend fun Authflow.finishLogin(state: AuthflowFinishedState): UserInfo {
    return finish(state, AuthflowType.LOGIN, "finishLogin()")
}

/** @see [Authflow.finishSignup] */
suspend fun Authflow.finishSignup(state: AuthflowFinishedState): UserInfo {
    return finish(state, AuthflowType.SIGNUP, "finishSignup()")
}

/** @see [Authflow.finishSignupLogin] */
suspend fun Authflow.finishSignupLogin(state: AuthflowFinishedState): UserInfo {
    return finish(state, AuthflowType.SIGNUP_LOGIN, "finishSignupLogin()")
}

/** @see [Authflow.finishPromote] */
suspend fun Authflow.finishPromote(state: AuthflowFinishedState): UserInfo {
    return finish(state, AuthflowType.PROMOTE, "finishPromote()")
}

/** @see [Authflow.finishReauth] */
suspend fun Authflow.finishReauth(state: AuthflowFinishedState): UserInfo {
    return finish(state, AuthflowType.REAUTH, "finishReauth()")
}

/** @see [AuthflowState.input] */
suspend fun AuthflowState.input(input: AuthflowInput): AuthflowState {
    return runInput(input)
}

/** @see [AuthflowState.batchInput] */
suspend fun AuthflowState.batchInput(inputs: List<AuthflowInput>): AuthflowState {
    return runBatchInput(inputs)
}

/** @see [AuthflowState.refresh] */
suspend fun AuthflowState.refresh(): AuthflowState {
    return runRefresh()
}
