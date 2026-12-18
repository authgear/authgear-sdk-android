package com.oursky.authgeartest.nativeauth;

/** The flows of the "Authenticate Natively" screen, in the order of its list. */
enum NativeAuthFlowKind {
    EMAIL_PASSWORD_LOGIN("Email + password + SMS 2FA", "Login", Condition.NOT_AUTHENTICATED),
    EMAIL_PASSWORD_SIGNUP("Email + password + SMS 2FA", "Signup", Condition.NOT_AUTHENTICATED),
    EMAIL_PASSWORD_SIGNUP_LOGIN("Email + password + SMS 2FA", "Signup or Login", Condition.NOT_AUTHENTICATED),
    PHONE_OTP_LOGIN("Phone OTP", "Login", Condition.NOT_AUTHENTICATED),
    PHONE_OTP_SIGNUP("Phone OTP", "Signup", Condition.NOT_AUTHENTICATED),
    EMAIL_LINK_LOGIN("Email link", "Login", Condition.NOT_AUTHENTICATED),
    RESET_PASSWORD_LINK("Forgot password", "Reset with an email link", Condition.CONFIGURED),
    RESET_PASSWORD_CODE("Forgot password", "Reset with an email code", Condition.CONFIGURED),
    PROMOTE("Signed-in user", "Promote anonymous user", Condition.ANONYMOUS),
    REAUTH("Signed-in user", "Reauthenticate with password", Condition.AUTHENTICATED_NOT_ANONYMOUS);

    enum Condition {
        CONFIGURED,
        NOT_AUTHENTICATED,
        ANONYMOUS,
        AUTHENTICATED_NOT_ANONYMOUS
    }

    final String group;
    final String title;
    final Condition condition;

    NativeAuthFlowKind(String group, String title, Condition condition) {
        this.group = group;
        this.title = title;
        this.condition = condition;
    }

    NativeAuthFlow create() {
        switch (this) {
            case EMAIL_PASSWORD_LOGIN:
                return new NativeAuthEmailPasswordFlow(NativeAuthEmailPasswordFlow.Mode.LOGIN);
            case EMAIL_PASSWORD_SIGNUP:
                return new NativeAuthEmailPasswordFlow(NativeAuthEmailPasswordFlow.Mode.SIGNUP);
            case EMAIL_PASSWORD_SIGNUP_LOGIN:
                return new NativeAuthEmailPasswordFlow(NativeAuthEmailPasswordFlow.Mode.SIGNUP_LOGIN);
            case PHONE_OTP_LOGIN:
                return new NativeAuthPhoneOtpFlow(NativeAuthPhoneOtpFlow.Mode.LOGIN);
            case PHONE_OTP_SIGNUP:
                return new NativeAuthPhoneOtpFlow(NativeAuthPhoneOtpFlow.Mode.SIGNUP);
            case EMAIL_LINK_LOGIN:
                return new NativeAuthEmailLinkFlow();
            case RESET_PASSWORD_LINK:
                return new NativeAuthResetPasswordFlow(NativeAuthResetPasswordFlow.Mode.LINK);
            case RESET_PASSWORD_CODE:
                return new NativeAuthResetPasswordFlow(NativeAuthResetPasswordFlow.Mode.CODE);
            case PROMOTE:
                return new NativeAuthPromoteFlow();
            case REAUTH:
                return new NativeAuthReauthFlow();
            default:
                throw new IllegalStateException("Unknown flow " + this);
        }
    }
}
