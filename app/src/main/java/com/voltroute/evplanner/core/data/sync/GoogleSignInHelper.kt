package com.voltroute.evplanner.core.data.sync

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.voltroute.evplanner.BuildConfig

/**
 * Launches Android Credential Manager Google Sign-In strictly from an Activity Context
 * and returns a Google ID token for FirebaseAuth credential exchange.
 */
object GoogleSignInHelper {

    suspend fun requestGoogleIdToken(
        activity: Activity,
        webClientId: String = BuildConfig.DEFAULT_GOOGLE_WEB_CLIENT_ID
    ): Result<String> {
        if (webClientId.isBlank()) {
            return Result.failure(
                IllegalStateException(
                    "Google Sign-In requires google-services.json and DEFAULT_GOOGLE_WEB_CLIENT_ID (see README.md)."
                )
            )
        }
        return runCatching {
            val credentialManager = CredentialManager.create(activity)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = credentialManager.getCredential(activity, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } else {
                error("Unexpected credential type returned from Credential Manager")
            }
        }
    }
}
