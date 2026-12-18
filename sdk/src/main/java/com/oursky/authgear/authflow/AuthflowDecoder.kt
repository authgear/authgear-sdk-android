package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException
import com.oursky.authgear.ServerException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.net.URI
import java.net.URISyntaxException

// Decodes the `result` of a response of the Authentication Flow API.
//
// It is written over JsonObject rather than with @Serializable classes, because the class of `action.data` is
// chosen by `action.type` and `data.type` together, and some keys have a legacy twin. It never uses a snake case
// strategy: the raw WebAuthn JSON must keep its keys.

/** The `result` object of a response body. */
internal fun decodeAuthflowResult(body: String): JsonObject {
    val element: JsonElement = try {
        Json.parseToJsonElement(body)
    } catch (e: SerializationException) {
        throw AuthgearException("invalid authentication flow response")
    }
    return (element as? JsonObject)?.get("result") as? JsonObject
        ?: throw AuthgearException("invalid authentication flow response")
}

internal fun decodeAuthflowState(result: JsonObject, context: AuthflowStateContext): AuthflowState {
    val stateToken = result.authflowRequiredString("state_token")
    val rawType = result.authflowString("type") ?: ""
    val type = AuthflowType.fromRaw(rawType)
    val name = result.authflowString("name") ?: ""
    val action = decodeAuthflowAction(result.authflowObject("action"))

    val data = action.data
    if (data is AuthflowFinishedData) {
        // Account recovery issues no code; every other flow does.
        val code = data.code
        if (code == null && context.createdFlowType != AuthflowType.ACCOUNT_RECOVERY) {
            authflowInvalidResponse("a finished flow has no code")
        }
        return AuthflowFinishedState(stateToken, type, rawType, name, action, result, context, code)
    }
    if (data is AuthflowVerifyOobOtpData && data.otpForm == AuthflowOtpForm.LINK && data.websocketUrl != null) {
        val uri = try {
            URI(data.websocketUrl)
        } catch (e: URISyntaxException) {
            authflowInvalidResponse("invalid websocket_url")
        }
        return AuthflowLoginLinkState(stateToken, type, rawType, name, action, result, context, data, uri)
    }
    return AuthflowState(stateToken, type, rawType, name, action, result, context)
}

/** `action` is absent when the server's input pointer is the flow root. */
private fun decodeAuthflowAction(action: JsonObject?): AuthflowAction {
    if (action == null) {
        return AuthflowAction(AuthflowActionType.UNKNOWN, null, null, AuthflowEmptyData, "", null, null, JsonObject(emptyMap()))
    }
    val rawType = action.authflowString("type") ?: ""
    val type = AuthflowActionType.fromRaw(rawType)
    val rawIdentification = action.authflowString("identification")
    val rawAuthentication = action.authflowString("authentication")
    val rawData = action.authflowObject("data") ?: JsonObject(emptyMap())
    return AuthflowAction(
        type = type,
        identification = rawIdentification?.let { AuthflowIdentification.fromRaw(it) },
        authentication = rawAuthentication?.let { AuthflowAuthentication.fromRaw(it) },
        data = decodeAuthflowData(type, rawData),
        rawType = rawType,
        rawIdentification = rawIdentification,
        rawAuthentication = rawAuthentication,
        rawDataJson = rawData
    )
}

/**
 * The class is chosen in this order, because `data.type` alone cannot choose it:
 * a finished action first (its data has no `type`), then an absent `data.type`, then the known types.
 */
private fun decodeAuthflowData(actionType: AuthflowActionType, data: JsonObject): AuthflowData {
    if (actionType == AuthflowActionType.FINISHED) {
        return AuthflowFinishedData(
            code = data.authflowString("code"),
            finishRedirectUri = data.authflowString("finish_redirect_uri")
        )
    }
    val dataType = data.authflowString("type") ?: return AuthflowEmptyData
    return when (dataType) {
        "identification_data" -> AuthflowIdentificationData(
            data.authflowObjectList("options", ::decodeIdentificationOption)
        )
        "authentication_data" -> AuthflowAuthenticationData(
            options = data.authflowObjectList("options", ::decodeAuthenticationOption),
            deviceTokenEnabled = data.authflowBoolean("device_token_enabled", false)
        )
        "oauth_data" -> AuthflowOAuthData(
            oauthProviderAlias = data.authflowString("oauth_provider_alias") ?: data.authflowString("alias"),
            oauthProviderType = data.authflowString("oauth_provider_type"),
            oauthAuthorizationUrl = data.authflowString("oauth_authorization_url"),
            wechatAppType = data.authflowString("wechat_app_type"),
            providerStatus = data.authflowString("provider_status")?.let { AuthflowOAuthProviderStatus.fromRaw(it) }
        )
        "account_linking_identification_data" -> AuthflowAccountLinkingIdentificationData(
            data.authflowObjectList("options", ::decodeAccountLinkingOption)
        )
        "create_authenticator_data" -> AuthflowCreateAuthenticatorData(
            data.authflowObjectList("options", ::decodeCreateAuthenticatorOption)
        )
        "view_recovery_code_data" -> AuthflowViewRecoveryCodeData(data.authflowStringList("recovery_codes"))
        "fill_form_data" -> AuthflowFillFormData(
            decodeForm(data.authflowObject("form") ?: authflowInvalidResponse("missing form"))
        )
        "select_oob_otp_channels_data" -> AuthflowSelectOobOtpChannelsData(
            channels = data.authflowStringList("channels").map { AuthflowOobChannel.fromRaw(it) },
            maskedClaimValue = data.authflowString("masked_claim_value")
        )
        "verify_oob_otp_data" -> decodeVerifyOobOtpData(data)
        "create_passkey_data" -> AuthflowCreatePasskeyData(
            creationOptions = data.authflowJSONObject("creation_options"),
            allowDoNotAskAgain = data.authflowBoolean("allow_do_not_ask_again", false)
        )
        "create_totp_data" -> AuthflowCreateTotpData(
            secret = data.authflowRequiredString("secret"),
            otpauthUri = data.authflowRequiredString("otpauth_uri")
        )
        "new_password_data" -> AuthflowNewPasswordData(
            passwordPolicy = data.authflowObject("password_policy")?.let(::decodePasswordPolicy),
            maskedTarget = data.authflowString("masked_target"),
            forceChangeReason = data.authflowString("force_change_reason")?.let { AuthflowForceChangePasswordReason.fromRaw(it) }
        )
        "account_recovery_identification_data" -> AuthflowAccountRecoveryIdentificationData(
            data.authflowObjectList("options") {
                AuthflowAccountRecoveryIdentificationOption(
                    identification = AuthflowIdentification.fromRaw(it.authflowRequiredString("identification")),
                    botProtection = it.authflowObject("bot_protection")?.let(::decodeBotProtection)
                )
            }
        )
        "account_recovery_select_destination_data" -> AuthflowAccountRecoverySelectDestinationData(
            data.authflowObjectList("options") {
                AuthflowAccountRecoveryDestinationOption(
                    maskedDisplayName = it.authflowRequiredString("masked_display_name"),
                    channel = AuthflowOobChannel.fromRaw(it.authflowRequiredString("channel")),
                    otpForm = AuthflowOtpForm.fromRaw(it.authflowRequiredString("otp_form"))
                )
            }
        )
        "account_recovery_verify_code_data" -> AuthflowAccountRecoveryVerifyCodeData(
            maskedDisplayName = data.authflowRequiredString("masked_display_name"),
            channel = AuthflowOobChannel.fromRaw(data.authflowRequiredString("channel")),
            otpForm = AuthflowOtpForm.fromRaw(data.authflowRequiredString("otp_form")),
            codeLength = data.authflowInt("code_length"),
            canResendAt = authflowDecodeDate(data.authflowRequiredString("can_resend_at")),
            failedAttemptRateLimitExceeded = data.authflowBoolean("failed_attempt_rate_limit_exceeded", false)
        )
        else -> AuthflowUnknownData(dataType)
    }
}

private fun decodeVerifyOobOtpData(data: JsonObject): AuthflowVerifyOobOtpData {
    // The server always sends delivery_status, as "" when there is none.
    val status = data.authflowString("delivery_status") ?: ""
    return AuthflowVerifyOobOtpData(
        channel = data.authflowString("channel")?.let { AuthflowOobChannel.fromRaw(it) },
        otpForm = data.authflowString("otp_form")?.let { AuthflowOtpForm.fromRaw(it) },
        websocketUrl = data.authflowString("websocket_url"),
        maskedClaimValue = data.authflowString("masked_claim_value"),
        codeLength = data.authflowInt("code_length"),
        canResendAt = authflowDecodeDate(data.authflowRequiredString("can_resend_at")),
        canCheck = data.authflowBoolean("can_check", false),
        failedAttemptRateLimitExceeded = data.authflowBoolean("failed_attempt_rate_limit_exceeded", false),
        deliveryStatus = if (status.isEmpty()) null else AuthflowDeliveryStatus.fromRaw(status),
        deliveryError = data.authflowObject("delivery_error")?.let {
            ServerException(
                name = it.authflowRequiredString("name"),
                reason = it.authflowRequiredString("reason"),
                message = it.authflowRequiredString("message"),
                info = it.authflowJSONObject("info")
            )
        }
    )
}

private fun decodeBotProtection(o: JsonObject): AuthflowBotProtection {
    return AuthflowBotProtection(
        enabled = o.authflowBoolean("enabled", false),
        providerType = o.authflowObject("provider")?.authflowString("type")
            ?.let { AuthflowBotProtectionProviderType.fromRaw(it) }
    )
}

private fun decodePasswordPolicy(o: JsonObject): AuthflowPasswordPolicy {
    return AuthflowPasswordPolicy(
        minimumLength = o.authflowInt("minimum_length"),
        uppercaseRequired = o.authflowBoolean("uppercase_required", false),
        lowercaseRequired = o.authflowBoolean("lowercase_required", false),
        alphabetRequired = o.authflowBoolean("alphabet_required", false),
        digitRequired = o.authflowBoolean("digit_required", false),
        symbolRequired = o.authflowBoolean("symbol_required", false),
        minimumZxcvbnScore = o.authflowInt("minimum_zxcvbn_score"),
        history = o.authflowObject("history")?.let {
            AuthflowPasswordHistory(
                enabled = it.authflowBoolean("enabled", false),
                size = it.authflowInt("size"),
                days = it.authflowInt("days")
            )
        },
        excludedKeywords = o.authflowStringList("excluded_keywords")
    )
}

private fun decodeForm(o: JsonObject): AuthflowForm {
    return AuthflowForm(
        name = o.authflowString("name"),
        fields = o.authflowObjectList("fields", ::decodeFormField)
    )
}

private fun decodeFormField(o: JsonObject): AuthflowFormField {
    val type = AuthflowFormFieldType.fromRaw(o.authflowRequiredString("type"))
    var value = authflowJsonToAny(o["value"])
    // Go sends a whole number without a fraction, but the value of a number field is a Double.
    if (type == AuthflowFormFieldType.NUMBER && value is Long) {
        value = value.toDouble()
    }
    return AuthflowFormField(
        key = o.authflowRequiredString("key"),
        type = type,
        required = o.authflowBoolean("required", false),
        value = value,
        // Each option is an object, `{ "value": ... }`.
        options = o.authflowObjectList("options") { it.authflowRequiredString("value") },
        suggestions = o.authflowStringList("suggestions"),
        constraints = o.authflowObject("constraints")?.let {
            AuthflowFormFieldConstraints(
                minLength = it.authflowInt("min_length"),
                maxLength = it.authflowInt("max_length"),
                allowedCharacters = if (it["allowed_characters"] == null) null else it.authflowStringList("allowed_characters"),
                pattern = it.authflowString("pattern"),
                minimum = it.authflowDouble("minimum"),
                maximum = it.authflowDouble("maximum")
            )
        }
    )
}

private fun decodeIdentificationOption(o: JsonObject): AuthflowIdentificationOption {
    return AuthflowIdentificationOption(
        identification = AuthflowIdentification.fromRaw(o.authflowRequiredString("identification")),
        botProtection = o.authflowObject("bot_protection")?.let(::decodeBotProtection),
        // provider_type and alias are legacy twins of oauth_provider_type and oauth_provider_alias.
        oauthProviderType = o.authflowString("oauth_provider_type") ?: o.authflowString("provider_type"),
        oauthProviderAlias = o.authflowString("oauth_provider_alias") ?: o.authflowString("alias"),
        wechatAppType = o.authflowString("wechat_app_type"),
        providerStatus = o.authflowString("provider_status")?.let { AuthflowOAuthProviderStatus.fromRaw(it) },
        requestOptions = o.authflowJSONObject("request_options"),
        serverName = o.authflowString("server_name"),
        displayName = o.authflowString("display_name"),
        userId = o.authflowString("user_id"),
        form = o.authflowObject("form")?.let(::decodeForm)
    )
}

private fun decodeAuthenticationOption(o: JsonObject): AuthflowAuthenticationOption {
    return AuthflowAuthenticationOption(
        authentication = AuthflowAuthentication.fromRaw(o.authflowRequiredString("authentication")),
        botProtection = o.authflowObject("bot_protection")?.let(::decodeBotProtection),
        otpForm = o.authflowString("otp_form")?.let { AuthflowOtpForm.fromRaw(it) },
        maskedDisplayName = o.authflowString("masked_display_name"),
        channels = o.authflowStringList("channels").map { AuthflowOobChannel.fromRaw(it) },
        requestOptions = o.authflowJSONObject("request_options")
    )
}

private fun decodeCreateAuthenticatorOption(o: JsonObject): AuthflowCreateAuthenticatorOption {
    return AuthflowCreateAuthenticatorOption(
        authentication = AuthflowAuthentication.fromRaw(o.authflowRequiredString("authentication")),
        botProtection = o.authflowObject("bot_protection")?.let(::decodeBotProtection),
        otpForm = o.authflowString("otp_form")?.let { AuthflowOtpForm.fromRaw(it) },
        channels = o.authflowStringList("channels").map { AuthflowOobChannel.fromRaw(it) },
        passwordPolicy = o.authflowObject("password_policy")?.let(::decodePasswordPolicy),
        target = o.authflowObject("target")?.let {
            AuthflowCreateAuthenticatorTarget(
                maskedDisplayName = it.authflowRequiredString("masked_display_name"),
                verificationRequired = it.authflowBoolean("verification_required", false)
            )
        }
    )
}

private fun decodeAccountLinkingOption(o: JsonObject): AuthflowAccountLinkingOption {
    return AuthflowAccountLinkingOption(
        identification = AuthflowIdentification.fromRaw(o.authflowRequiredString("identification")),
        maskedDisplayName = o.authflowString("masked_display_name"),
        action = AuthflowAccountLinkingAction.fromRaw(o.authflowRequiredString("action")),
        botProtection = o.authflowObject("bot_protection")?.let(::decodeBotProtection),
        oauthProviderType = o.authflowString("oauth_provider_type") ?: o.authflowString("provider_type"),
        oauthProviderAlias = o.authflowString("oauth_provider_alias") ?: o.authflowString("alias"),
        providerStatus = o.authflowString("provider_status")?.let { AuthflowOAuthProviderStatus.fromRaw(it) }
    )
}
