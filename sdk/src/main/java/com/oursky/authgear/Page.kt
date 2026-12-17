package com.oursky.authgear

/**
 * The page to open in external browser.
 */
enum class Page {
    SETTINGS,

    /**
     * The page where the user lists, adds and removes their passkeys.
     */
    PASSKEY,

    @Deprecated("Use Page.SETTINGS to see a list of identities, and changeEmail / changePhone / etc. to change them.")
    IDENTITY
}

internal val Page.path: String
    @Suppress("DEPRECATION")
    get() = when (this) {
        Page.SETTINGS -> "/settings"
        Page.PASSKEY -> "/settings/passkey"
        Page.IDENTITY -> "/settings/identities"
    }
