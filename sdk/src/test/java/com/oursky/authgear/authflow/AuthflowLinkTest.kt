package com.oursky.authgear.authflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthflowLinkTest {
    @Test
    fun aLinkWithACode() {
        assertEquals("M6CGA4WV6M9XTXNWFYFHRQDWF6VFR7K4", authflowLinkCode("https://auth.example.com/login_link?code=M6CGA4WV6M9XTXNWFYFHRQDWF6VFR7K4"))
    }

    @Test
    fun aLinkWithOtherParameters() {
        assertEquals("abc", authflowLinkCode("https://auth.example.com/login_link?client_id=x&code=abc&state=y"))
        assertEquals("abc", authflowLinkCode("https://auth.example.com/login_link?code=abc&code=def"))
    }

    @Test
    fun theCodeIsReadWithTheServerRules() {
        assertEquals("a b+c", authflowLinkCode("https://auth.example.com/p?code=a+b%2Bc"))
        assertEquals("é", authflowLinkCode("https://auth.example.com/p?code=%C3%A9"))
    }

    @Test
    fun aLinkWithoutACode() {
        assertNull(authflowLinkCode("https://auth.example.com/login_link"))
        assertNull(authflowLinkCode("https://auth.example.com/login_link?state=x"))
        assertNull(authflowLinkCode("https://auth.example.com/login_link?codex=abc"))
    }

    @Test
    fun anEmptyCode() {
        assertNull(authflowLinkCode("https://auth.example.com/p?code="))
        assertNull(authflowLinkCode("https://auth.example.com/p?code"))
        assertEquals("abc", authflowLinkCode("https://auth.example.com/p?code=&code=abc"))
    }

    @Test
    fun theFragmentIsNotRead() {
        assertNull(authflowLinkCode("https://auth.example.com/p#code=abc"))
        assertEquals("q", authflowLinkCode("https://auth.example.com/p?code=q#code=abc"))
    }

    @Test
    fun aMalformedEscape() {
        assertNull(authflowLinkCode("https://auth.example.com/p?code=%"))
        assertNull(authflowLinkCode("https://auth.example.com/p?code=%zz"))
    }

    @Test
    fun aStringThatIsNotAUri() {
        assertNull(authflowLinkCode("a b"))
        assertNull(authflowLinkCode(""))
        assertNull(authflowLinkCode("https://auth.example.com/p?code=a b"))
    }

    @Test
    fun anAppLinkOfAnotherScheme() {
        assertEquals("abc", authflowLinkCode("myapp://host/login_link?code=abc"))
    }
}
