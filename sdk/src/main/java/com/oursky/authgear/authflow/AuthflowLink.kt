package com.oursky.authgear.authflow

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/**
 * The `code` of a link of an email or an SMS, which is its first non-empty `code` query parameter, read as Go's
 * `url.ParseQuery` reads it: a `+` is a space, then `%XX` is decoded. It is null when the link cannot be parsed,
 * has a malformed escape, or has no code. The fragment is not read.
 */
internal fun authflowLinkCode(link: String): String? {
    val rawQuery = try {
        URI(link).rawQuery
    } catch (e: URISyntaxException) {
        return null
    } ?: return null
    try {
        for (pair in rawQuery.split("&")) {
            val index = pair.indexOf('=')
            val key = URLDecoder.decode(if (index < 0) pair else pair.substring(0, index), "UTF-8")
            if (key != "code") {
                continue
            }
            val value = if (index < 0) "" else URLDecoder.decode(pair.substring(index + 1), "UTF-8")
            if (value.isNotEmpty()) {
                return value
            }
        }
    } catch (e: IllegalArgumentException) {
        // A malformed escape, such as a lone %.
        return null
    }
    return null
}
