package com.oursky.authgeartest.nativeauth;

import android.text.InputType;

/** One input of a form. */
final class NativeAuthField {
    final String hint;
    final int inputType;

    private NativeAuthField(String hint, int inputType) {
        this.hint = hint;
        this.inputType = inputType;
    }

    static NativeAuthField email() {
        return new NativeAuthField("Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
    }

    static NativeAuthField password() {
        return new NativeAuthField("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }

    static NativeAuthField newPassword() {
        return new NativeAuthField("New password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }

    static NativeAuthField phone() {
        return new NativeAuthField("Phone number, such as +85298765432", InputType.TYPE_CLASS_PHONE);
    }

    static NativeAuthField code() {
        return new NativeAuthField("Code", InputType.TYPE_CLASS_NUMBER);
    }

    static NativeAuthField link() {
        return new NativeAuthField("Paste the link from the email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
    }
}
