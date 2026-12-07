package com.oursky.authgeartest.nativeauth;

/** Called with the text of each field of the form, in order, when the user taps the button. */
interface NativeAuthSubmit {
    void onSubmit(String[] values);
}
