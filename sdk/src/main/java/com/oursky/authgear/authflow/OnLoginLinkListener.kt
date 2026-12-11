package com.oursky.authgear.authflow

interface OnLoginLinkListener {
    fun onSuccess()
    fun onFailed(throwable: Throwable)
}
