package com.oursky.authgeartest.nativeauth;

/**
 * The server returned a step the flow does not expect, usually because authgear.yaml does not have the flow's
 * config. It is the example's own exception: the SDK has no such error.
 */
final class NativeAuthUnexpectedStepException extends Exception {
    NativeAuthUnexpectedStepException(String message) {
        super(message);
    }
}
