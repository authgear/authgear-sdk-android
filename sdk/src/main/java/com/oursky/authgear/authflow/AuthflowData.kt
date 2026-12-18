package com.oursky.authgear.authflow

import com.oursky.authgear.ServerException
import org.json.JSONObject
import java.util.Date

/**
 * The data of the current step, `action.data`, typed by its `type`.
 *
 * Open: a later SDK may add subclasses in a minor release. Keep an `else` branch when you switch over it.
 * A data type this SDK does not know is [AuthflowUnknownData]; its fields are in [AuthflowAction.rawData].
 */
abstract class AuthflowData internal constructor()

/** The step has no data. [AuthflowAction.identification] or [AuthflowAction.authentication] names the branch. */
object AuthflowEmptyData : AuthflowData()

/** A `data.type` this SDK does not know. */
class AuthflowUnknownData internal constructor(val type: String) : AuthflowData()

class AuthflowIdentificationData internal constructor(
    val options: List<AuthflowIdentificationOption>
) : AuthflowData()

class AuthflowAuthenticationData internal constructor(
    val options: List<AuthflowAuthenticationOption>,
    val deviceTokenEnabled: Boolean
) : AuthflowData()

class AuthflowOAuthData internal constructor(
    val oauthProviderAlias: String?,
    val oauthProviderType: String?,
    val oauthAuthorizationUrl: String?,
    val wechatAppType: String?,
    val providerStatus: AuthflowOAuthProviderStatus?
) : AuthflowData()

class AuthflowAccountLinkingIdentificationData internal constructor(
    val options: List<AuthflowAccountLinkingOption>
) : AuthflowData()

class AuthflowCreateAuthenticatorData internal constructor(
    val options: List<AuthflowCreateAuthenticatorOption>
) : AuthflowData()

class AuthflowViewRecoveryCodeData internal constructor(
    val recoveryCodes: List<String>
) : AuthflowData()

class AuthflowFillFormData internal constructor(
    val form: AuthflowForm
) : AuthflowData()

class AuthflowSelectOobOtpChannelsData internal constructor(
    val channels: List<AuthflowOobChannel>,
    val maskedClaimValue: String?
) : AuthflowData()

class AuthflowVerifyOobOtpData internal constructor(
    val channel: AuthflowOobChannel?,
    val otpForm: AuthflowOtpForm?,
    /** The websocket of a login link, as the server sent it. */
    val websocketUrl: String?,
    val maskedClaimValue: String?,
    val codeLength: Int?,
    val canResendAt: Date,
    val canCheck: Boolean,
    val failedAttemptRateLimitExceeded: Boolean,
    val deliveryStatus: AuthflowDeliveryStatus?,
    val deliveryError: ServerException?
) : AuthflowData()

class AuthflowCreatePasskeyData internal constructor(
    /** The WebAuthn creation options, as JSON, for the platform passkey API. */
    val creationOptions: JSONObject?,
    val allowDoNotAskAgain: Boolean
) : AuthflowData()

class AuthflowCreateTotpData internal constructor(
    val secret: String,
    val otpauthUri: String
) : AuthflowData()

/** The data of a step that sets a new password: a password reset, or a forced change at login. */
class AuthflowNewPasswordData internal constructor(
    val passwordPolicy: AuthflowPasswordPolicy?,
    /** Set when resetting a password. */
    val maskedTarget: String?,
    /** Set when the user must change their password to log in. */
    val forceChangeReason: AuthflowForceChangePasswordReason?
) : AuthflowData()

class AuthflowAccountRecoveryIdentificationData internal constructor(
    val options: List<AuthflowAccountRecoveryIdentificationOption>
) : AuthflowData()

class AuthflowAccountRecoverySelectDestinationData internal constructor(
    val options: List<AuthflowAccountRecoveryDestinationOption>
) : AuthflowData()

class AuthflowAccountRecoveryVerifyCodeData internal constructor(
    val maskedDisplayName: String,
    val channel: AuthflowOobChannel,
    val otpForm: AuthflowOtpForm,
    val codeLength: Int?,
    val canResendAt: Date,
    val failedAttemptRateLimitExceeded: Boolean
) : AuthflowData()

/** The data of a finished flow. */
class AuthflowFinishedData internal constructor(
    internal val code: String?,
    val finishRedirectUri: String?
) : AuthflowData()
