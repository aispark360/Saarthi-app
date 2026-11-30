package com.bairwamatrimony.app.data

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.bairwamatrimony.app.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.exceptions.RestException
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

sealed interface SignInResult {
    data object Success : SignInResult
    data object Cancelled : SignInResult
    data class Failure(val kind: Kind) : SignInResult {
        enum class Kind { NO_ACCOUNT, NETWORK, CONFIG, UNKNOWN }
    }
}

/**
 * Native "Continue with Google" using Android Credential Manager, then exchanges the
 * Google ID token for a Supabase session.
 *
 * NOTE: serverClientId must be the WEB OAuth client ID (not the Android one).
 */
class GoogleAuthManager {

    suspend fun signIn(activityContext: Context): SignInResult {
        // Fresh nonce per attempt: Google gets the SHA-256, Supabase gets the raw value.
        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256")
            .digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)   // show all accounts -> works for sign-up too
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setNonce(hashedNonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val response = CredentialManager.create(activityContext)
                .getCredential(activityContext, request)
            val credential = response.credential

            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                Supa.client.auth.signInWith(IDToken) {
                    idToken = google.idToken
                    provider = Google
                    nonce = rawNonce
                }
                SignInResult.Success
            } else {
                Log.e(TAG, "Unexpected credential type: ${credential.type}")
                SignInResult.Failure(SignInResult.Failure.Kind.UNKNOWN)
            }
        } catch (e: CancellationException) {
            throw e   // never swallow coroutine cancellation
        } catch (e: GetCredentialCancellationException) {
            SignInResult.Cancelled
        } catch (e: NoCredentialException) {
            Log.e(TAG, "No credential available", e)
            SignInResult.Failure(SignInResult.Failure.Kind.NO_ACCOUNT)
        } catch (e: GetCredentialException) {
            // Most common cause: SHA-1 / package name not registered for the Android OAuth client,
            // or serverClientId is not the Web client ID.
            Log.e(TAG, "Credential Manager error: ${e.type} / ${e.message}", e)
            SignInResult.Failure(SignInResult.Failure.Kind.CONFIG)
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(TAG, "Bad Google ID token", e)
            SignInResult.Failure(SignInResult.Failure.Kind.UNKNOWN)
        } catch (e: RestException) {
            // Supabase rejected the token (provider disabled, wrong client ID, nonce mismatch...)
            Log.e(TAG, "Supabase rejected sign-in: ${e.message}", e)
            SignInResult.Failure(SignInResult.Failure.Kind.CONFIG)
        } catch (e: IOException) {
            Log.e(TAG, "Network error", e)
            SignInResult.Failure(SignInResult.Failure.Kind.NETWORK)
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected sign-in error", e)
            SignInResult.Failure(SignInResult.Failure.Kind.UNKNOWN)
        }
    }

    private companion object {
        const val TAG = "SignIn"
    }
}
