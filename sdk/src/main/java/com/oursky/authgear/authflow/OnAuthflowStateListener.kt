package com.oursky.authgear.authflow

interface OnAuthflowStateListener {
    fun onSuccess(state: AuthflowState)
    fun onFailed(throwable: Throwable)
}
