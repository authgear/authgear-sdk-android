package com.oursky.authgear.authflow

import kotlinx.coroutines.Job

/** A call that can be stopped, such as waiting for a login link to be approved. */
class AuthflowCancellable internal constructor(private val job: Job) {
    /**
     * Stops the call, and the `onFailed` of its listener gets a [com.oursky.authgear.CancelException]. A call that has
     * already sent its request completes as usual: once a login link is checked, the flow has moved on, so the next
     * state is returned.
     */
    fun cancel() {
        job.cancel()
    }
}
