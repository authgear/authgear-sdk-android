package com.oursky.authgear.authflow

import org.json.JSONObject

// The option and helper classes of the data of a step. They are built only by the decoder.

/** Bot protection of an option. */
class AuthflowBotProtection internal constructor(
    val enabled: Boolean,
    val providerType: AuthflowBotProtectionProviderType?
)

class AuthflowPasswordHistory internal constructor(
    val enabled: Boolean,
    val size: Int?,
    val days: Int?
)

class AuthflowPasswordPolicy internal constructor(
    val minimumLength: Int?,
    val uppercaseRequired: Boolean,
    val lowercaseRequired: Boolean,
    val alphabetRequired: Boolean,
    val digitRequired: Boolean,
    val symbolRequired: Boolean,
    val minimumZxcvbnScore: Int?,
    val history: AuthflowPasswordHistory?,
    val excludedKeywords: List<String>
)

class AuthflowFormFieldConstraints internal constructor(
    val minLength: Int?,
    val maxLength: Int?,
    val allowedCharacters: List<String>?,
    val pattern: String?,
    val minimum: Double?,
    val maximum: Double?
)

class AuthflowFormField internal constructor(
    val key: String,
    val type: AuthflowFormFieldType,
    val required: Boolean,
    /**
     * The current value, as JSON, whose type depends on [type]: a `Boolean`, a `String`, a `Long`, a `Double`,
     * a `JSONObject`, a `JSONArray` or `null`. The value of a `NUMBER` field is a `Double`.
     */
    val value: Any?,
    /** The values allowed for an `ENUM` field. */
    val options: List<String>,
    val suggestions: List<String>,
    val constraints: AuthflowFormFieldConstraints?
)

class AuthflowForm internal constructor(
    val name: String?,
    val fields: List<AuthflowFormField>
)

class AuthflowIdentificationOption internal constructor(
    val identification: AuthflowIdentification,
    val botProtection: AuthflowBotProtection?,
    val oauthProviderType: String?,
    val oauthProviderAlias: String?,
    val wechatAppType: String?,
    val providerStatus: AuthflowOAuthProviderStatus?,
    /** The WebAuthn request options, as JSON, for the platform passkey API. */
    val requestOptions: JSONObject?,
    val serverName: String?,
    val displayName: String?,
    val userId: String?,
    val form: AuthflowForm?
)

class AuthflowAuthenticationOption internal constructor(
    val authentication: AuthflowAuthentication,
    val botProtection: AuthflowBotProtection?,
    val otpForm: AuthflowOtpForm?,
    val maskedDisplayName: String?,
    val channels: List<AuthflowOobChannel>,
    /** The WebAuthn request options, as JSON, for the platform passkey API. */
    val requestOptions: JSONObject?
)

class AuthflowCreateAuthenticatorTarget internal constructor(
    val maskedDisplayName: String,
    val verificationRequired: Boolean
)

class AuthflowCreateAuthenticatorOption internal constructor(
    val authentication: AuthflowAuthentication,
    val botProtection: AuthflowBotProtection?,
    val otpForm: AuthflowOtpForm?,
    val channels: List<AuthflowOobChannel>,
    val passwordPolicy: AuthflowPasswordPolicy?,
    val target: AuthflowCreateAuthenticatorTarget?
)

class AuthflowAccountLinkingOption internal constructor(
    val identification: AuthflowIdentification,
    val maskedDisplayName: String?,
    val action: AuthflowAccountLinkingAction,
    val botProtection: AuthflowBotProtection?,
    val oauthProviderType: String?,
    val oauthProviderAlias: String?,
    val providerStatus: AuthflowOAuthProviderStatus?
)

class AuthflowAccountRecoveryIdentificationOption internal constructor(
    val identification: AuthflowIdentification,
    val botProtection: AuthflowBotProtection?
)

class AuthflowAccountRecoveryDestinationOption internal constructor(
    val maskedDisplayName: String,
    val channel: AuthflowOobChannel,
    val otpForm: AuthflowOtpForm
)
