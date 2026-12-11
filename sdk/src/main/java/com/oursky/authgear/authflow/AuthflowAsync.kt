package com.oursky.authgear.authflow

import android.os.Handler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs `operation` off the main thread and posts its result, or its failure, through `handler`. Exactly one of
 * `onSuccess` and `onFailure` is called, once. The failure is passed as thrown, as every method of `Authgear` does.
 *
 * It starts atomically, so a job that is cancelled before it runs still reaches `operation`, which then fails at
 * its first suspension point, and the handler is still called.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> CoroutineScope.launchAuthflow(
    handler: Handler,
    operation: suspend () -> T,
    onSuccess: (T) -> Unit,
    onFailure: (Throwable) -> Unit
): Job {
    return launch(start = CoroutineStart.ATOMIC) {
        try {
            val value = operation()
            handler.post { onSuccess(value) }
        } catch (e: Throwable) {
            handler.post { onFailure(e) }
        }
    }
}
