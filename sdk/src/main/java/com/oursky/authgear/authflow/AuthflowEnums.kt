package com.oursky.authgear.authflow

// Each enum below is open: it has an UNKNOWN entry for a value the SDK does not know, and a later SDK may add
// entries in a minor release. The raw string of an unknown value is in AuthflowState.rawType, AuthflowAction.rawType,
// rawIdentification and rawAuthentication, and for a value inside the data of a step, in AuthflowAction.rawData.

/**
 * The type of an Authentication Flow.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowType(internal val raw: String) {
    SIGNUP("signup"),
    PROMOTE("promote"),
    LOGIN("login"),
    SIGNUP_LOGIN("signup_login"),
    REAUTH("reauth"),
    ACCOUNT_RECOVERY("account_recovery"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowType = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * The type of the current step.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowActionType(internal val raw: String) {
    FINISHED("finished"),
    IDENTIFY("identify"),
    AUTHENTICATE("authenticate"),
    CREATE_AUTHENTICATOR("create_authenticator"),
    VERIFY("verify"),
    FILL_IN_USER_PROFILE("fill_in_user_profile"),
    FILL_FORM("fill_form"),
    VIEW_RECOVERY_CODE("view_recovery_code"),
    PROMPT_CREATE_PASSKEY("prompt_create_passkey"),
    TERMINATE_OTHER_SESSIONS("terminate_other_sessions"),
    CHECK_ACCOUNT_STATUS("check_account_status"),
    CHANGE_PASSWORD("change_password"),
    SELECT_DESTINATION("select_destination"),
    VERIFY_ACCOUNT_RECOVERY_CODE("verify_account_recovery_code"),
    RESET_PASSWORD("reset_password"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowActionType = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * How the user identifies themselves.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowIdentification(internal val raw: String) {
    EMAIL("email"),
    PHONE("phone"),
    USERNAME("username"),
    OAUTH("oauth"),
    PASSKEY("passkey"),
    ID_TOKEN("id_token"),
    LDAP("ldap"),
    SELECT_ACCOUNT("select_account"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowIdentification = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * How the user authenticates.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowAuthentication(internal val raw: String) {
    PRIMARY_PASSWORD("primary_password"),
    PRIMARY_PASSKEY("primary_passkey"),
    PRIMARY_OOB_OTP_EMAIL("primary_oob_otp_email"),
    PRIMARY_OOB_OTP_SMS("primary_oob_otp_sms"),
    SECONDARY_PASSWORD("secondary_password"),
    SECONDARY_TOTP("secondary_totp"),
    SECONDARY_OOB_OTP_EMAIL("secondary_oob_otp_email"),
    SECONDARY_OOB_OTP_SMS("secondary_oob_otp_sms"),
    RECOVERY_CODE("recovery_code"),
    DEVICE_TOKEN("device_token"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowAuthentication = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * Whether the user types a code or opens a link.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowOtpForm(internal val raw: String) {
    CODE("code"),
    LINK("link"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowOtpForm = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * The channel a code or link is sent through.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowOobChannel(internal val raw: String) {
    SMS("sms"),
    EMAIL("email"),
    WHATSAPP("whatsapp"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowOobChannel = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * The delivery status of a code or link.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowDeliveryStatus(internal val raw: String) {
    SENDING("sending"),
    FAILED("failed"),
    SENT("sent"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowDeliveryStatus = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * The status of an OAuth provider.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowOAuthProviderStatus(internal val raw: String) {
    ACTIVE("active"),
    MISSING_CREDENTIALS("missing_credentials"),
    USING_DEMO_CREDENTIALS("using_demo_credentials"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowOAuthProviderStatus = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * The bot protection provider.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowBotProtectionProviderType(internal val raw: String) {
    CLOUDFLARE("cloudflare"),
    RECAPTCHAV2("recaptchav2"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowBotProtectionProviderType = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * What to do with an account that can be linked.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowAccountLinkingAction(internal val raw: String) {
    LOGIN_AND_LINK("login_and_link"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowAccountLinkingAction = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * Why the user must change their password.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowForceChangePasswordReason(internal val raw: String) {
    POLICY("policy"),
    EXPIRY("expiry"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowForceChangePasswordReason = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}

/**
 * The type of a form field.
 *
 * Open: a later SDK may add entries in a minor release. Keep an `else` branch.
 */
enum class AuthflowFormFieldType(internal val raw: String) {
    STRING("string"),
    INTEGER("integer"),
    NUMBER("number"),
    BOOLEAN("boolean"),
    ENUM("enum"),
    DATE("date"),
    EMAIL("email"),
    PHONE_NUMBER("phone_number"),
    URL("url"),
    COUNTRY_CODE("country_code"),
    TIMEZONE("timezone"),
    ADDRESS("address"),
    UNKNOWN("");

    internal companion object {
        fun fromRaw(raw: String?): AuthflowFormFieldType = values().firstOrNull { it.raw == raw } ?: UNKNOWN
    }
}
