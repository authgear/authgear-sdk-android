package com.oursky.authgeartest.nativeauth;

/**
 * A flow of the "Authenticate Natively" screen. It hard-codes the steps of one `authentication_flow` config: it
 * shows one form per step, and knows the next step from its config.
 */
interface NativeAuthFlow {
    void start(NativeAuthScreen screen);

    /** Called when the screen is left, so a flow that waits can stop. */
    default void stop() {
    }
}
