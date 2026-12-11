package com.oursky.authgeartest.nativeauth;

import com.oursky.authgear.authflow.AuthflowState;

/** Handles the state a call returned. What it throws is shown as the error of the step. */
interface NativeAuthStateHandler {
    void handle(AuthflowState state) throws Exception;
}
