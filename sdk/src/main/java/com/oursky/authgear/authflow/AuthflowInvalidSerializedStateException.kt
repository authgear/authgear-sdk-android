package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException

/** `restore` cannot read the string, for example one saved by an older SDK. Start a new flow. */
class AuthflowInvalidSerializedStateException : AuthgearException("The saved state cannot be read.")
