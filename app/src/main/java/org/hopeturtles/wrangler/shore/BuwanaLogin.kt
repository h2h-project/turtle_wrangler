package org.hopeturtles.wrangler.shore

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.suspendCancellableCoroutine
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import kotlin.coroutines.resume

/**
 * The Buwana login (app plan Phase 8): AppAuth opens Buwana in a Custom Tab
 * with PKCE, state and nonce; Buwana sends the user back on
 * [Server.REDIRECT_URI]; AppAuth trades the code for tokens and checks the
 * ID token's issuer, audience, expiry and nonce. The caller then hands the
 * ID token to hopeturtles.org, which checks its signature.
 */
class BuwanaLogin(context: Context) {
    private val service = AuthorizationService(context.applicationContext)

    private val config = AuthorizationServiceConfiguration(
        Uri.parse(Server.BUWANA_AUTHORIZE), Uri.parse(Server.BUWANA_TOKEN),
    )

    /** Start this with an activity-result launcher. */
    fun intent(): Intent {
        val request = AuthorizationRequest.Builder(
            config, Server.BUWANA_CLIENT_ID, ResponseTypeValues.CODE, Uri.parse(Server.REDIRECT_URI),
        ).setScopes(Server.SCOPES).build()
        return service.getAuthorizationRequestIntent(request)
    }

    /** The Buwana ID token from the Custom Tab's result, or a [LoginFailed] saying why not. */
    suspend fun idToken(result: Intent?): String {
        if (result == null) throw LoginFailed("Login cancelled.")
        val response = AuthorizationResponse.fromIntent(result)
        val error = AuthorizationException.fromIntent(result)
        if (response == null) throw LoginFailed(when {
            error == null || error == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW -> "Login cancelled."
            else -> "Buwana login failed: ${error.errorDescription ?: error.error ?: "unknown error"}."
        })
        return suspendCancellableCoroutine { cont ->
            service.performTokenRequest(response.createTokenExchangeRequest()) { tokens, ex ->
                val id = tokens?.idToken
                if (id != null) cont.resume(id)
                else cont.resumeWith(Result.failure(LoginFailed(
                    "Buwana login failed: ${ex?.errorDescription ?: ex?.error ?: "no ID token"}."
                )))
            }
        }
    }

    fun dispose() = service.dispose()

    class LoginFailed(message: String) : Exception(message)
}
