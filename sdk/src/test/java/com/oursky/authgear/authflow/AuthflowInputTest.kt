package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException
import kotlinx.serialization.json.JsonObject
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

// The expected JSON is what the Authentication Flow API reference and the spec's use cases send as `input`.
class AuthflowInputTest {
    private fun json(vararg pairs: Pair<String, Any?>): JsonObject = AuthflowInput(mapOf(*pairs)).json

    private fun assertMistake(vararg pairs: Pair<String, Any?>): AuthgearException {
        try {
            AuthflowInput(mapOf(*pairs))
        } catch (e: AuthgearException) {
            return e
        }
        fail("no exception")
        throw AssertionError()
    }

    @Test
    fun theInputsOfTheUseCases() {
        assertEquals(
            parseObject("""{"identification":"email","login_id":"user@example.com"}"""),
            json("identification" to "email", "login_id" to "user@example.com")
        )
        assertEquals(
            parseObject("""{"authentication":"primary_password","password":"secret"}"""),
            json("authentication" to "primary_password", "password" to "secret")
        )
        assertEquals(
            parseObject("""{"authentication":"primary_oob_otp_email","index":0}"""),
            json("authentication" to "primary_oob_otp_email", "index" to 0)
        )
        assertEquals(parseObject("""{"code":"123456"}"""), json("code" to "123456"))
        assertEquals(parseObject("""{"resend":true}"""), json("resend" to true))
        assertEquals(parseObject("""{"check":true}"""), json("check" to true))
    }

    @Test
    fun theWholeJsonIsWhatIsSent() {
        assertEquals(
            """{"identification":"email","login_id":"a@b.c","index":1}""",
            json("identification" to "email", "login_id" to "a@b.c", "index" to 1).toString()
        )
    }

    @Test
    fun numbersOfEveryKind() {
        assertEquals(
            parseObject("""{"a":1,"b":2,"c":3,"d":4,"e":1.5,"f":2.5}"""),
            json("a" to 1, "b" to 2L, "c" to 3.toShort(), "d" to 4.toByte(), "e" to 1.5, "f" to 2.5f)
        )
    }

    @Test
    fun nestedMapsListsArraysAndInputs() {
        val nested = json(
            "map" to mapOf("x" to 1, "y" to "z"),
            "list" to listOf(mapOf("a" to true), "s", 2, null),
            "array" to arrayOf("p", "q"),
            "input" to AuthflowInput(mapOf("k" to "v"))
        )
        assertEquals(
            parseObject("""{"map":{"x":1,"y":"z"},"list":[{"a":true},"s",2,null],"array":["p","q"],"input":{"k":"v"}}"""),
            nested
        )
    }

    @Test
    fun rawJsonOfAStateCanBePassedOn() {
        val assertion = JSONObject("""{"id":"abc","response":{"clientDataJSON":"e30","signature":"sig"},"type":"public-key"}""")
        val input = json("assertion_response" to assertion, "list" to JSONArray("""[1,"a"]"""))
        assertEquals(
            parseObject("""{"assertion_response":{"id":"abc","response":{"clientDataJSON":"e30","signature":"sig"},"type":"public-key"},"list":[1,"a"]}"""),
            input
        )
    }

    @Test
    fun nullIsKeptAsJsonNull() {
        assertEquals(parseObject("""{"a":null,"b":null}"""), json("a" to null, "b" to JSONObject.NULL))
    }

    @Test
    fun valuesSurviveAsTheyAre() {
        // The values the server must read back unchanged, as a password or a login ID can hold any of them.
        val values = listOf(
            "a+b", "a&b", "a=b", "100%", "%2B", "a b", "  lead and trail  ", "say \"hi\"", "back\\slash",
            "#hash", "line\nbreak", "tab\t", "ünïcödé", "密碼", "emoji 😀"
        )
        for (value in values) {
            val written = json("password" to value).toString()
            assertEquals("for $value", parseObject(written)["password"], json("password" to value)["password"])
            assertEquals(
                "for $value",
                value,
                (parseObject(written)["password"] as kotlinx.serialization.json.JsonPrimitive).content
            )
        }
    }

    @Test
    fun anEmptyInput() {
        assertEquals(parseObject("{}"), AuthflowInput(emptyMap()).json)
    }

    @Test
    fun anUnsupportedValueThrowsAndTheMessageHasTheClassAndNoValue() {
        val e = assertMistake("password" to StringBuilder("secret-value"))
        assertEquals(
            "AuthflowInput does not accept a value of type java.lang.StringBuilder. " +
                "Use String, Number, Boolean, null, List, Map, JSONObject, JSONArray or AuthflowInput.",
            e.message
        )
        assertFalse(e.message!!.contains("secret-value"))
    }

    @Test
    fun anUnsupportedValueInsideANestedListThrows() {
        val e = assertMistake("list" to listOf("ok", Any()))
        assertTrue(e.message!!.startsWith("AuthflowInput does not accept a value of type java.lang.Object."))
    }

    @Test
    fun aNanAndInfinitiesThrow() {
        for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val e = assertMistake("n" to value)
            assertEquals("AuthflowInput does not accept NaN or an infinite number, which are not JSON.", e.message)
        }
    }

    @Test
    fun aMapWithAKeyThatIsNotAStringThrows() {
        val e = assertMistake("map" to mapOf(1 to "a"))
        assertEquals("AuthflowInput does not accept a Map whose keys are not Strings. Use a String key.", e.message)
    }
}
