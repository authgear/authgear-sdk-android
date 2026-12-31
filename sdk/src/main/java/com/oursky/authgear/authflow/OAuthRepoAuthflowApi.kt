package com.oursky.authgear.authflow

import com.oursky.authgear.data.oauth.OAuthRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class OAuthRepoAuthflowApi(private val oauthRepo: OAuthRepo) : AuthflowApi {
    override suspend fun post(path: String, body: String): String {
        return withContext(Dispatchers.IO) {
            oauthRepo.authflowRequest(path, body)
        }
    }
}
