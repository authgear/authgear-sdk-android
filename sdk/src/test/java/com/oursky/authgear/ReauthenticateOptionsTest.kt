package com.oursky.authgear

import org.junit.Assert.assertEquals
import org.junit.Test

class ReauthenticateOptionsTest {
    @Test
    fun scopesAreOnlyWhatReauthenticationNeeds() {
        // No offline_access: a reauthentication must not create a new refresh token.
        assertEquals(listOf("openid", "https://authgear.com/scopes/full-access"), ReauthenticateOptions.getScopes())
    }

    @Test
    fun additionalScopesFollowAndAreNotRepeated() {
        assertEquals(
            listOf("openid", "https://authgear.com/scopes/full-access", "https://api.example.com/read"),
            ReauthenticateOptions.getScopes(listOf("openid", "https://api.example.com/read", "https://api.example.com/read"))
        )
    }
}
