package com.oursky.authgear.authflow

import com.oursky.authgear.AuthgearException

/** The link cannot be parsed, or has no `code`. Tell the user the link is invalid. */
class AuthflowInvalidLinkException : AuthgearException("The link cannot be used.")
