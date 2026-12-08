package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

// The fixtures are JSON copied from the Authentication Flow API reference and the Go structs of
// pkg/lib/authenticationflow/declarative/data_*.go, not built from SDK constants.
class AuthflowDecodingTest {
    private fun state(actionType: String, data: String, flowType: String = "login", extraAction: String = ""): AuthflowState {
        return decodeTestState(resultJson(flowType, """{"type":"$actionType"$extraAction,"data":$data}"""))
    }

    private inline fun <reified T : AuthflowData> dataOf(data: String, actionType: String = "identify"): T {
        val d = state(actionType, data).action.data
        assertTrue("unexpected ${d::class.java.simpleName}", d is T)
        return d as T
    }

    @Test
    fun successfulResponseExampleOfTheApiReference() {
        val body = """{"result":{"state_token":"authflowstate_abc","type":"login","name":"default","action":{"type":"authenticate","authentication":"primary_password","data":{}}}}"""
        val s = decodeAuthflowState(decodeAuthflowResult(body), testContext())
        assertEquals("authflowstate_abc", s.stateToken)
        assertEquals(AuthflowType.LOGIN, s.type)
        assertEquals("login", s.rawType)
        assertEquals("authenticate", s.action.rawType)
        assertEquals("primary_password", s.action.rawAuthentication)
        assertNull(s.action.rawIdentification)
        assertEquals("default", s.name)
        assertEquals(AuthflowActionType.AUTHENTICATE, s.action.type)
        assertEquals(AuthflowAuthentication.PRIMARY_PASSWORD, s.action.authentication)
        assertNull(s.action.identification)
        assertSame(AuthflowEmptyData, s.action.data)
        assertFalse(s.isFinished)
    }

    @Test
    fun identificationData() {
        val d = dataOf<AuthflowIdentificationData>(
            """{"type":"identification_data","options":[
                {"identification":"oauth","bot_protection":{"enabled":true,"provider":{"type":"cloudflare"}},
                 "oauth_provider_type":"google","oauth_provider_alias":"google1","wechat_app_type":"web","provider_status":"using_demo_credentials"},
                {"identification":"passkey","request_options":{"publicKey":{"challenge":"abc","allowCredentials":[{"id":"x","type":"public-key"}],"userVerification":"preferred"}}},
                {"identification":"ldap","server_name":"ldap1","display_name":"Company"},
                {"identification":"select_account","user_id":"user-1","form":{"name":"f","fields":[{"key":"a","type":"string"}]}},
                {"identification":"email"}]}"""
        )
        assertEquals(5, d.options.size)
        val oauth = d.options[0]
        assertEquals(AuthflowIdentification.OAUTH, oauth.identification)
        assertTrue(oauth.botProtection!!.enabled)
        assertEquals(AuthflowBotProtectionProviderType.CLOUDFLARE, oauth.botProtection!!.providerType)
        assertEquals("google", oauth.oauthProviderType)
        assertEquals("google1", oauth.oauthProviderAlias)
        assertEquals("web", oauth.wechatAppType)
        assertEquals(AuthflowOAuthProviderStatus.USING_DEMO_CREDENTIALS, oauth.providerStatus)
        val passkey = d.options[1]
        assertEquals(AuthflowIdentification.PASSKEY, passkey.identification)
        // The WebAuthn JSON keeps its exact keys.
        val publicKey = passkey.requestOptions!!.getJSONObject("publicKey")
        assertEquals("abc", publicKey.getString("challenge"))
        assertEquals("preferred", publicKey.getString("userVerification"))
        assertEquals("x", publicKey.getJSONArray("allowCredentials").getJSONObject(0).getString("id"))
        assertEquals("public-key", publicKey.getJSONArray("allowCredentials").getJSONObject(0).getString("type"))
        val ldap = d.options[2]
        assertEquals("ldap1", ldap.serverName)
        assertEquals("Company", ldap.displayName)
        val select = d.options[3]
        assertEquals("user-1", select.userId)
        assertEquals("f", select.form!!.name)
        assertEquals("a", select.form!!.fields[0].key)
        val email = d.options[4]
        assertNull(email.botProtection)
        assertNull(email.oauthProviderType)
        assertNull(email.requestOptions)
        assertNull(email.form)
    }

    @Test
    fun identificationDataWithNullOrAbsentOptions() {
        assertTrue(dataOf<AuthflowIdentificationData>("""{"type":"identification_data","options":null}""").options.isEmpty())
        assertTrue(dataOf<AuthflowIdentificationData>("""{"type":"identification_data"}""").options.isEmpty())
    }

    @Test
    fun legacyOAuthKeysOfAnIdentificationOption() {
        val legacy = dataOf<AuthflowIdentificationData>(
            """{"type":"identification_data","options":[{"identification":"oauth","provider_type":"google","alias":"old"}]}"""
        ).options[0]
        assertEquals("google", legacy.oauthProviderType)
        assertEquals("old", legacy.oauthProviderAlias)
        val both = dataOf<AuthflowIdentificationData>(
            """{"type":"identification_data","options":[{"identification":"oauth","provider_type":"old","oauth_provider_type":"new","alias":"old","oauth_provider_alias":"new"}]}"""
        ).options[0]
        assertEquals("new", both.oauthProviderType)
        assertEquals("new", both.oauthProviderAlias)
    }

    @Test
    fun authenticationData() {
        val d = dataOf<AuthflowAuthenticationData>(
            """{"type":"authentication_data","device_token_enabled":true,"options":[
                {"authentication":"primary_oob_otp_email","otp_form":"link","masked_display_name":"u***@example.com","channels":["email"],
                 "bot_protection":{"enabled":false}},
                {"authentication":"primary_passkey","request_options":{"publicKey":{"rpId":"example.com"}}},
                {"authentication":"primary_password"}]}""",
            "authenticate"
        )
        assertTrue(d.deviceTokenEnabled)
        assertEquals(3, d.options.size)
        val email = d.options[0]
        assertEquals(AuthflowAuthentication.PRIMARY_OOB_OTP_EMAIL, email.authentication)
        assertEquals(AuthflowOtpForm.LINK, email.otpForm)
        assertEquals("u***@example.com", email.maskedDisplayName)
        assertEquals(listOf(AuthflowOobChannel.EMAIL), email.channels)
        assertFalse(email.botProtection!!.enabled)
        assertNull(email.botProtection!!.providerType)
        assertEquals("example.com", d.options[1].requestOptions!!.getJSONObject("publicKey").getString("rpId"))
        val password = d.options[2]
        assertNull(password.otpForm)
        assertNull(password.maskedDisplayName)
        assertTrue(password.channels.isEmpty())
    }

    @Test
    fun authenticationDataWithNullOptionsAsAReauthFlowSendsIt() {
        val d = dataOf<AuthflowAuthenticationData>("""{"type":"authentication_data","options":null}""", "authenticate")
        assertTrue(d.options.isEmpty())
        assertFalse(d.deviceTokenEnabled)
    }

    @Test
    fun oauthData() {
        val d = dataOf<AuthflowOAuthData>(
            """{"type":"oauth_data","oauth_provider_alias":"g","oauth_provider_type":"google","oauth_authorization_url":"https://accounts.example.com/auth?a=1","wechat_app_type":"mobile","provider_status":"active"}""",
            "identify"
        )
        assertEquals("g", d.oauthProviderAlias)
        assertEquals("google", d.oauthProviderType)
        assertEquals("https://accounts.example.com/auth?a=1", d.oauthAuthorizationUrl)
        assertEquals("mobile", d.wechatAppType)
        assertEquals(AuthflowOAuthProviderStatus.ACTIVE, d.providerStatus)
        val legacy = dataOf<AuthflowOAuthData>("""{"type":"oauth_data","alias":"legacy"}""")
        assertEquals("legacy", legacy.oauthProviderAlias)
        assertNull(legacy.oauthAuthorizationUrl)
    }

    @Test
    fun accountLinkingIdentificationData() {
        val d = dataOf<AuthflowAccountLinkingIdentificationData>(
            """{"type":"account_linking_identification_data","options":[
                {"identification":"oauth","masked_display_name":"u***","action":"login_and_link","provider_type":"google","alias":"g","provider_status":"active","bot_protection":{"enabled":true,"provider":{"type":"recaptchav2"}}},
                {"identification":"email","action":"login_and_link"}]}"""
        )
        val oauth = d.options[0]
        assertEquals(AuthflowAccountLinkingAction.LOGIN_AND_LINK, oauth.action)
        assertEquals("u***", oauth.maskedDisplayName)
        assertEquals("google", oauth.oauthProviderType)
        assertEquals("g", oauth.oauthProviderAlias)
        assertEquals(AuthflowOAuthProviderStatus.ACTIVE, oauth.providerStatus)
        assertEquals(AuthflowBotProtectionProviderType.RECAPTCHAV2, oauth.botProtection!!.providerType)
        assertNull(d.options[1].maskedDisplayName)
        assertNull(d.options[1].oauthProviderType)
    }

    @Test
    fun createAuthenticatorDataUnderAnAuthenticateAction() {
        val d = dataOf<AuthflowCreateAuthenticatorData>(
            """{"type":"create_authenticator_data","options":[
                {"authentication":"primary_password","password_policy":{"minimum_length":8,"uppercase_required":true,"lowercase_required":true,"alphabet_required":true,"digit_required":true,"symbol_required":true,"minimum_zxcvbn_score":3,"history":{"enabled":true,"size":3,"days":30},"excluded_keywords":["admin","root"]}},
                {"authentication":"secondary_oob_otp_sms","otp_form":"code","channels":["sms","whatsapp"],"target":{"masked_display_name":"+8521***","verification_required":true}},
                {"authentication":"secondary_totp"}]}""",
            "authenticate"
        )
        val password = d.options[0]
        val policy = password.passwordPolicy!!
        assertEquals(8, policy.minimumLength)
        assertTrue(policy.uppercaseRequired && policy.lowercaseRequired && policy.alphabetRequired && policy.digitRequired && policy.symbolRequired)
        assertEquals(3, policy.minimumZxcvbnScore)
        assertTrue(policy.history!!.enabled)
        assertEquals(3, policy.history!!.size)
        assertEquals(30, policy.history!!.days)
        assertEquals(listOf("admin", "root"), policy.excludedKeywords)
        val sms = d.options[1]
        assertEquals(AuthflowOtpForm.CODE, sms.otpForm)
        assertEquals(listOf(AuthflowOobChannel.SMS, AuthflowOobChannel.WHATSAPP), sms.channels)
        assertEquals("+8521***", sms.target!!.maskedDisplayName)
        assertTrue(sms.target!!.verificationRequired)
        val totp = d.options[2]
        assertNull(totp.passwordPolicy)
        assertNull(totp.target)
        assertTrue(totp.channels.isEmpty())
    }

    @Test
    fun passwordPolicyWithOnlyTheKeysTheServerAlwaysSends() {
        val d = dataOf<AuthflowCreateAuthenticatorData>(
            """{"type":"create_authenticator_data","options":[{"authentication":"primary_password","password_policy":{}}]}"""
        )
        val policy = d.options[0].passwordPolicy!!
        assertNull(policy.minimumLength)
        assertFalse(policy.uppercaseRequired)
        assertNull(policy.history)
        assertTrue(policy.excludedKeywords.isEmpty())
    }

    @Test
    fun viewRecoveryCodeData() {
        val d = dataOf<AuthflowViewRecoveryCodeData>("""{"type":"view_recovery_code_data","recovery_codes":["AAAA-BBBB","CCCC-DDDD"]}""")
        assertEquals(listOf("AAAA-BBBB", "CCCC-DDDD"), d.recoveryCodes)
        assertTrue(dataOf<AuthflowViewRecoveryCodeData>("""{"type":"view_recovery_code_data"}""").recoveryCodes.isEmpty())
    }

    @Test
    fun fillFormData() {
        val d = dataOf<AuthflowFillFormData>(
            """{"type":"fill_form_data","form":{"name":"profile","fields":[
                {"key":"/name","type":"string","required":true,"value":"Ann","suggestions":["Ann","Anne"],"constraints":{"min_length":1,"max_length":20,"allowed_characters":["a","b"],"pattern":"^[A-Z]"}},
                {"key":"/age","type":"integer","value":30,"constraints":{"minimum":0,"maximum":150}},
                {"key":"/score","type":"number","value":3},
                {"key":"/ratio","type":"number","value":0.5},
                {"key":"/news","type":"boolean","value":true},
                {"key":"/country","type":"enum","options":[{"value":"HK"},{"value":"US"}]},
                {"key":"/address","type":"address","value":{"street":"1 Road","zip":"123"}},
                {"key":"/tags","type":"string","value":["a","b"]},
                {"key":"/x","type":"string","value":null},
                {"key":"/big","type":"integer","value":1e2},
                {"key":"/exp","type":"integer","value":12345678901}]}}""",
            "fill_form"
        )
        val f = d.form.fields
        assertEquals("profile", d.form.name)
        assertEquals("/name", f[0].key)
        assertEquals(AuthflowFormFieldType.STRING, f[0].type)
        assertTrue(f[0].required)
        assertEquals("Ann", f[0].value)
        assertEquals(listOf("Ann", "Anne"), f[0].suggestions)
        val c = f[0].constraints!!
        assertEquals(1, c.minLength)
        assertEquals(20, c.maxLength)
        assertEquals(listOf("a", "b"), c.allowedCharacters)
        assertEquals("^[A-Z]", c.pattern)
        assertNull(c.minimum)
        assertEquals(30L, f[1].value)
        assertEquals(0.0, f[1].constraints!!.minimum!!, 0.0)
        assertEquals(150.0, f[1].constraints!!.maximum!!, 0.0)
        assertNull(f[1].constraints!!.allowedCharacters)
        assertFalse(f[1].required)
        // A whole number in a number field is a Double.
        assertEquals(3.0, f[2].value)
        assertEquals(0.5, f[3].value)
        assertEquals(true, f[4].value)
        assertEquals(listOf("HK", "US"), f[5].options)
        val address = f[6].value as JSONObject
        assertEquals("1 Road", address.getString("street"))
        assertEquals(2, (f[7].value as org.json.JSONArray).length())
        assertNull(f[8].value)
        // 1e2 has an exponent, so it is a Double, and a whole number with no fraction is a Long.
        assertEquals(100.0, f[9].value)
        assertEquals(12345678901L, f[10].value)
    }

    @Test
    fun selectOobOtpChannelsData() {
        val d = dataOf<AuthflowSelectOobOtpChannelsData>(
            """{"type":"select_oob_otp_channels_data","channels":["sms","whatsapp"],"masked_claim_value":"+8521***"}"""
        )
        assertEquals(listOf(AuthflowOobChannel.SMS, AuthflowOobChannel.WHATSAPP), d.channels)
        assertEquals("+8521***", d.maskedClaimValue)
        val bare = dataOf<AuthflowSelectOobOtpChannelsData>("""{"type":"select_oob_otp_channels_data"}""")
        assertTrue(bare.channels.isEmpty())
        assertNull(bare.maskedClaimValue)
    }

    @Test
    fun verifyOobOtpData() {
        val d = dataOf<AuthflowVerifyOobOtpData>(
            """{"type":"verify_oob_otp_data","channel":"sms","otp_form":"code","masked_claim_value":"+8521***","code_length":6,
                "can_resend_at":"2023-09-21T00:00:00+08:00","can_check":true,"failed_attempt_rate_limit_exceeded":true,
                "delivery_status":"failed","delivery_error":{"name":"Invalid","reason":"SMSGatewayError","message":"failed","code":400,"info":{"a":1}}}""",
            "verify"
        )
        assertEquals(AuthflowOobChannel.SMS, d.channel)
        assertEquals(AuthflowOtpForm.CODE, d.otpForm)
        assertNull(d.websocketUrl)
        assertEquals("+8521***", d.maskedClaimValue)
        assertEquals(6, d.codeLength)
        assertEquals(1695225600000L, d.canResendAt.time)
        assertTrue(d.canCheck)
        assertTrue(d.failedAttemptRateLimitExceeded)
        assertEquals(AuthflowDeliveryStatus.FAILED, d.deliveryStatus)
        assertEquals("SMSGatewayError", d.deliveryError!!.reason)
        assertEquals("Invalid", d.deliveryError!!.name)
        assertEquals("failed", d.deliveryError!!.message)
        assertEquals(1, d.deliveryError!!.info!!.getInt("a"))
    }

    @Test
    fun verifyOobOtpDataWithOnlyWhatTheServerAlwaysSends() {
        // The server always sends can_resend_at and delivery_status, as "" when there is none.
        val d = dataOf<AuthflowVerifyOobOtpData>(
            """{"type":"verify_oob_otp_data","can_resend_at":"0001-01-01T00:00:00Z","delivery_status":""}""",
            "verify"
        )
        assertNull(d.channel)
        assertNull(d.otpForm)
        assertNull(d.codeLength)
        assertFalse(d.canCheck)
        assertFalse(d.failedAttemptRateLimitExceeded)
        assertNull(d.deliveryStatus)
        assertNull(d.deliveryError)
    }

    @Test
    fun canResendAtInEveryTimeFormatGoSends() {
        fun at(text: String): Long {
            return dataOf<AuthflowVerifyOobOtpData>(
                """{"type":"verify_oob_otp_data","can_resend_at":"$text"}""",
                "verify"
            ).canResendAt.time
        }
        // 2023-09-20T16:00:00Z
        assertEquals(1695225600000L, at("2023-09-21T00:00:00+08:00"))
        assertEquals(1695225600000L, at("2023-09-20T16:00:00Z"))
        // Fractional seconds, up to nanoseconds, are read as well.
        assertEquals(1695225600123L, at("2023-09-20T16:00:00.123456789Z"))
        assertEquals(1695225600500L, at("2023-09-20T16:00:00.5Z"))
        // A zero time is in the past, so now >= canResendAt.
        assertEquals(-62135596800000L, at("0001-01-01T00:00:00Z"))
    }

    @Test
    fun canResendAtThatIsNotATimeFailsDecoding() {
        try {
            dataOf<AuthflowVerifyOobOtpData>("""{"type":"verify_oob_otp_data","can_resend_at":"tomorrow"}""", "verify")
            fail()
        } catch (e: AuthgearException) {
            assertEquals("unexpected response from the server: invalid time. Contact Authgear support.", e.message)
        }
    }

    @Test
    fun createPasskeyData() {
        val d = dataOf<AuthflowCreatePasskeyData>(
            """{"type":"create_passkey_data","creation_options":{"publicKey":{"rp":{"id":"example.com"},"user":{"id":"u"},"pubKeyCredParams":[{"type":"public-key","alg":-7}]}},"allow_do_not_ask_again":true}""",
            "prompt_create_passkey"
        )
        assertTrue(d.allowDoNotAskAgain)
        val publicKey = d.creationOptions!!.getJSONObject("publicKey")
        assertEquals("example.com", publicKey.getJSONObject("rp").getString("id"))
        assertEquals(-7, publicKey.getJSONArray("pubKeyCredParams").getJSONObject(0).getInt("alg"))
        val bare = dataOf<AuthflowCreatePasskeyData>("""{"type":"create_passkey_data"}""")
        assertNull(bare.creationOptions)
        assertFalse(bare.allowDoNotAskAgain)
    }

    @Test
    fun createTotpData() {
        val d = dataOf<AuthflowCreateTotpData>(
            """{"type":"create_totp_data","secret":"JBSWY3DPEHPK3PXP","otpauth_uri":"otpauth://totp/Example:a@b.c?secret=JBSWY3DPEHPK3PXP&issuer=Example"}""",
            "create_authenticator"
        )
        assertEquals("JBSWY3DPEHPK3PXP", d.secret)
        assertEquals("otpauth://totp/Example:a@b.c?secret=JBSWY3DPEHPK3PXP&issuer=Example", d.otpauthUri)
    }

    @Test
    fun newPasswordDataInTheResetShape() {
        val d = dataOf<AuthflowNewPasswordData>(
            """{"type":"new_password_data","password_policy":{"minimum_length":8},"masked_target":"u***@example.com"}""",
            "reset_password"
        )
        assertEquals(8, d.passwordPolicy!!.minimumLength)
        assertEquals("u***@example.com", d.maskedTarget)
        assertNull(d.forceChangeReason)
    }

    @Test
    fun newPasswordDataInTheForcedChangeShape() {
        val d = dataOf<AuthflowNewPasswordData>(
            """{"type":"new_password_data","password_policy":{"minimum_length":8},"force_change_reason":"expiry"}""",
            "change_password"
        )
        assertEquals(AuthflowForceChangePasswordReason.EXPIRY, d.forceChangeReason)
        assertNull(d.maskedTarget)
    }

    @Test
    fun accountRecoveryDataTypes() {
        val identification = dataOf<AuthflowAccountRecoveryIdentificationData>(
            """{"type":"account_recovery_identification_data","options":[{"identification":"email","bot_protection":{"enabled":true,"provider":{"type":"cloudflare"}}},{"identification":"phone"}]}""",
            "identify"
        )
        assertEquals(AuthflowIdentification.EMAIL, identification.options[0].identification)
        assertTrue(identification.options[0].botProtection!!.enabled)
        assertNull(identification.options[1].botProtection)
        assertTrue(dataOf<AuthflowAccountRecoveryIdentificationData>("""{"type":"account_recovery_identification_data","options":null}""").options.isEmpty())

        val destination = dataOf<AuthflowAccountRecoverySelectDestinationData>(
            """{"type":"account_recovery_select_destination_data","options":[{"masked_display_name":"u***@example.com","channel":"email","otp_form":"link"}]}""",
            "select_destination"
        )
        assertEquals("u***@example.com", destination.options[0].maskedDisplayName)
        assertEquals(AuthflowOobChannel.EMAIL, destination.options[0].channel)
        assertEquals(AuthflowOtpForm.LINK, destination.options[0].otpForm)

        val verify = dataOf<AuthflowAccountRecoveryVerifyCodeData>(
            """{"type":"account_recovery_verify_code_data","masked_display_name":"u***@example.com","channel":"email","otp_form":"code","code_length":6,"can_resend_at":"2023-09-20T16:00:00Z","failed_attempt_rate_limit_exceeded":true}""",
            "verify_account_recovery_code"
        )
        assertEquals("u***@example.com", verify.maskedDisplayName)
        assertEquals(AuthflowOobChannel.EMAIL, verify.channel)
        assertEquals(AuthflowOtpForm.CODE, verify.otpForm)
        assertEquals(6, verify.codeLength)
        assertEquals(1695225600000L, verify.canResendAt.time)
        assertTrue(verify.failedAttemptRateLimitExceeded)
        val bare = dataOf<AuthflowAccountRecoveryVerifyCodeData>(
            """{"type":"account_recovery_verify_code_data","masked_display_name":"x","channel":"sms","otp_form":"code","can_resend_at":"0001-01-01T00:00:00Z"}"""
        )
        assertNull(bare.codeLength)
        assertFalse(bare.failedAttemptRateLimitExceeded)
    }

    @Test
    fun aKnownDataTypeMissingAFieldTheServerAlwaysSendsFails() {
        try {
            dataOf<AuthflowCreateTotpData>("""{"type":"create_totp_data","secret":"x"}""")
            fail()
        } catch (e: AuthgearException) {
            assertEquals("unexpected response from the server: missing otpauth_uri. Contact Authgear support.", e.message)
        }
        try {
            dataOf<AuthflowAuthenticationData>("""{"type":"authentication_data","options":[{"otp_form":"code"}]}""")
            fail()
        } catch (e: AuthgearException) {
            assertEquals("unexpected response from the server: missing authentication. Contact Authgear support.", e.message)
        }
    }

    @Test
    fun finishedLoginFlowWithACodeIsAFinishedState() {
        val s = decodeTestState(resultJson("login", """{"type":"finished","data":{"code":"abc","finish_redirect_uri":"https://example.com/done"}}"""))
        assertTrue(s is AuthflowFinishedState)
        assertEquals("abc", (s as AuthflowFinishedState).code)
        assertTrue(s.isFinished)
        val data = s.action.data as AuthflowFinishedData
        assertEquals("https://example.com/done", data.finishRedirectUri)
    }

    @Test
    fun finishedAccountRecoveryFlowIsAFinishedStateWithNoCode() {
        val s = decodeTestState(
            resultJson("account_recovery", """{"type":"finished","data":{"finish_redirect_uri":"https://example.com/done"}}"""),
            testContext(flowType = AuthflowType.ACCOUNT_RECOVERY, codeVerifier = null)
        )
        assertEquals(AuthflowFinishedState::class.java, s::class.java)
        assertTrue(s.isFinished)
        assertEquals(null, (s as AuthflowFinishedState).code)
        assertEquals("https://example.com/done", (s.action.data as AuthflowFinishedData).finishRedirectUri)
    }

    @Test
    fun finishedLoginFlowWithoutACodeFails() {
        try {
            decodeTestState(resultJson("login", """{"type":"finished","data":{"finish_redirect_uri":"https://example.com/done"}}"""))
            fail()
        } catch (e: AuthgearException) {
            assertEquals("unexpected response from the server: a finished flow has no code. Contact Authgear support.", e.message)
        }
    }

    @Test
    fun finishedFlowWithNoDataFailsAsHavingNoCode() {
        try {
            decodeTestState(resultJson("login", """{"type":"finished"}"""))
            fail()
        } catch (e: AuthgearException) {
            assertTrue(e.message!!.contains("a finished flow has no code"))
        }
    }

    @Test
    fun theFinishedStateOfASignupLoginFlowIsDecidedByTheCreatedTypeNotTheCurrentOne() {
        // The type of a signup_login flow changes to login or signup as it runs.
        val s = decodeTestState(
            resultJson("login", """{"type":"finished","data":{"code":"abc"}}"""),
            testContext(flowType = AuthflowType.SIGNUP_LOGIN)
        )
        assertTrue(s is AuthflowFinishedState)
        assertEquals(AuthflowType.LOGIN, s.type)
    }

    @Test
    fun verifyDataOfALinkWithAWebsocketIsALoginLinkState() {
        val s = state(
            "authenticate",
            """{"type":"verify_oob_otp_data","channel":"email","otp_form":"link","websocket_url":"wss://auth.example.com/_internals/websocket?x=1","can_resend_at":"0001-01-01T00:00:00Z","delivery_status":"sent"}"""
        )
        assertTrue(s is AuthflowLoginLinkState)
        s as AuthflowLoginLinkState
        assertEquals("wss://auth.example.com/_internals/websocket?x=1", s.websocketUri.toString())
        assertEquals("wss", s.websocketUri.scheme)
        assertEquals(AuthflowDeliveryStatus.SENT, s.data.deliveryStatus)
        assertSame(s.action.data, s.data)
    }

    @Test
    fun verifyDataOfACodeIsAPlainState() {
        val s = state(
            "authenticate",
            """{"type":"verify_oob_otp_data","otp_form":"code","websocket_url":"wss://auth.example.com/ws","can_resend_at":"0001-01-01T00:00:00Z"}"""
        )
        assertEquals(AuthflowState::class.java, s::class.java)
    }

    @Test
    fun verifyDataOfALinkWithoutAWebsocketIsAPlainState() {
        val s = state("authenticate", """{"type":"verify_oob_otp_data","otp_form":"link","can_resend_at":"0001-01-01T00:00:00Z"}""")
        assertEquals(AuthflowState::class.java, s::class.java)
    }

    @Test
    fun aWebsocketUrlThatIsNotAUriFailsDecoding() {
        try {
            state("authenticate", """{"type":"verify_oob_otp_data","otp_form":"link","websocket_url":"a b","can_resend_at":"0001-01-01T00:00:00Z"}""")
            fail()
        } catch (e: AuthgearException) {
            assertEquals("unexpected response from the server: invalid websocket_url. Contact Authgear support.", e.message)
        }
    }

    @Test
    fun unknownValuesDecodeToUnknownAndKeepEveryFieldInRawData() {
        val s = decodeTestState(
            """{"state_token":"t","type":"new_flow","name":"n","action":{"type":"new_step","identification":"new_id","authentication":"new_authn","data":{"type":"new_data","a":1,"b":{"c":"d"}}}}"""
        )
        assertEquals(AuthflowType.UNKNOWN, s.type)
        assertEquals(AuthflowActionType.UNKNOWN, s.action.type)
        assertEquals(AuthflowIdentification.UNKNOWN, s.action.identification)
        assertEquals(AuthflowAuthentication.UNKNOWN, s.action.authentication)
        val data = s.action.data as AuthflowUnknownData
        assertEquals("new_data", data.type)
        assertEquals("new_data", s.action.rawData.getString("type"))
        // The raw values of an unknown type, action, identification and authentication are kept.
        assertEquals("new_flow", s.rawType)
        assertEquals("new_step", s.action.rawType)
        assertEquals("new_id", s.action.rawIdentification)
        assertEquals("new_authn", s.action.rawAuthentication)
        assertEquals(1, s.action.rawData.getInt("a"))
        assertEquals("d", s.action.rawData.getJSONObject("b").getString("c"))
    }

    @Test
    fun unknownEnumValuesInsideKnownData() {
        val d = dataOf<AuthflowVerifyOobOtpData>(
            """{"type":"verify_oob_otp_data","channel":"new_channel","otp_form":"new_form","can_resend_at":"0001-01-01T00:00:00Z","delivery_status":"new_status"}"""
        )
        assertEquals(AuthflowOobChannel.UNKNOWN, d.channel)
        assertEquals(AuthflowOtpForm.UNKNOWN, d.otpForm)
        assertEquals(AuthflowDeliveryStatus.UNKNOWN, d.deliveryStatus)
        val o = dataOf<AuthflowIdentificationData>(
            """{"type":"identification_data","options":[{"identification":"new_id","provider_status":"new_status"}]}"""
        ).options[0]
        assertEquals(AuthflowIdentification.UNKNOWN, o.identification)
        assertEquals(AuthflowOAuthProviderStatus.UNKNOWN, o.providerStatus)
    }

    @Test
    fun anExtraFieldInsideAKnownDataTypeIsIgnoredByTheClassAndKeptInRawData() {
        val s = state("authenticate", """{"type":"create_totp_data","secret":"s","otpauth_uri":"u","extra":{"k":"v"}}""")
        assertTrue(s.action.data is AuthflowCreateTotpData)
        assertEquals("v", s.action.rawData.getJSONObject("extra").getString("k"))
    }

    @Test
    fun rawDataIsANewObjectOnEachCall() {
        val s = state("authenticate", """{"type":"create_totp_data","secret":"s","otpauth_uri":"u"}""")
        val first = s.action.rawData
        first.put("secret", "changed")
        assertEquals("s", s.action.rawData.getString("secret"))
        assertNotEquals(first.getString("secret"), s.action.rawData.getString("secret"))
    }

    @Test
    fun actionAbsent() {
        val s = decodeTestState("""{"state_token":"t","type":"login","name":"default"}""")
        assertEquals(AuthflowActionType.UNKNOWN, s.action.type)
        assertEquals("", s.action.rawType)
        assertNull(s.action.rawIdentification)
        assertNull(s.action.rawAuthentication)
        assertNull(s.action.identification)
        assertNull(s.action.authentication)
        assertSame(AuthflowEmptyData, s.action.data)
        assertEquals(0, s.action.rawData.length())
    }

    @Test
    fun typeAndNameAbsent() {
        val s = decodeTestState("""{"state_token":"t","action":{"type":"identify","data":{}}}""")
        assertEquals(AuthflowType.UNKNOWN, s.type)
        assertEquals("", s.rawType)
        assertEquals("", s.name)
        assertSame(AuthflowEmptyData, s.action.data)
    }

    @Test
    fun dataWithNoTypeIsEmptyEvenWithFields() {
        val s = state("identify", """{"a":1}""", extraAction = ""","identification":"email"""")
        assertSame(AuthflowEmptyData, s.action.data)
        assertEquals(AuthflowIdentification.EMAIL, s.action.identification)
        assertEquals(1, s.action.rawData.getInt("a"))
    }

    @Test
    fun dataThatIsNullIsEmpty() {
        val s = decodeTestState(resultJson("login", """{"type":"identify","data":null}"""))
        assertSame(AuthflowEmptyData, s.action.data)
    }

    @Test
    fun theStateTokenIsRequired() {
        try {
            decodeTestState("""{"type":"login","action":{"type":"identify"}}""")
            fail()
        } catch (e: AuthgearException) {
            assertEquals("unexpected response from the server: missing state_token. Contact Authgear support.", e.message)
        }
    }

    @Test
    fun decodeResultOfABodyWithoutAResultThrows() {
        for (body in listOf("""{}""", """{"error":{"name":"Invalid"}}""", """{"result":1}""", """[]""", "not json", "")) {
            try {
                decodeAuthflowResult(body)
                fail("no exception for: $body")
            } catch (e: AuthgearException) {
                assertEquals("invalid authentication flow response", e.message)
            }
        }
    }

    @Test
    fun theStateKeepsTheResultItWasDecodedFrom() {
        val text = resultJson("login", """{"type":"identify","data":{}}""")
        val result = parseObject(text)
        val s = decodeAuthflowState(result, testContext())
        assertSame(result, s.rawResult)
    }
}
