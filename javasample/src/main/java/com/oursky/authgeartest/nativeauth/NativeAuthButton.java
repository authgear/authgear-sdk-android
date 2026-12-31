package com.oursky.authgeartest.nativeauth;

/** A button of a form besides the one that submits it, such as Resend. */
final class NativeAuthButton {
    final String title;
    final Runnable action;

    NativeAuthButton(String title, Runnable action) {
        this.title = title;
        this.action = action;
    }
}
