package com.example.sophia.gmail

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import com.example.sophia.model.GmailConnectionState
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed class GmailAuthLaunchResult {
    data class AlreadyAuthorized(val accessToken: String, val email: String) : GmailAuthLaunchResult()
    data class NeedsConsentResolution(val intentSenderRequest: IntentSenderRequest) : GmailAuthLaunchResult()
    data class Failed(val message: String) : GmailAuthLaunchResult()
}

/**
 * Manages optional read-only Gmail OAuth via official Android AuthorizationClient.
 * Tokens are kept strictly in volatile RAM and never saved to Room, DataStore, Firestore, or logs.
 */
class GmailOAuthManager(
    private val appContext: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    @Volatile
    private var inMemoryAccessToken: String? = null

    private val _state = MutableStateFlow(GmailConnectionState())
    val state: StateFlow<GmailConnectionState> = _state.asStateFlow()

    fun currentAccessToken(): String? = inMemoryAccessToken

    fun setChecking(checking: Boolean) {
        _state.update { it.copy(isChecking = checking) }
    }

    fun updateStatusMessage(message: String) {
        _state.update { it.copy(statusMessage = message) }
    }

    fun startAuthorization(activity: Activity, onResult: (GmailAuthLaunchResult) -> Unit) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE_GMAIL_READONLY)))
            .build()

        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { authResult ->
                val pendingIntent = authResult.pendingIntent
                if (authResult.hasResolution() && pendingIntent != null) {
                    val intentSenderReq = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                    onResult(GmailAuthLaunchResult.NeedsConsentResolution(intentSenderReq))
                } else {
                    val token = authResult.accessToken
                    val email = authResult.toGoogleSignInAccount()?.email.orEmpty()
                    if (!token.isNullOrBlank()) {
                        applyAuthorizedSession(token, email)
                        onResult(GmailAuthLaunchResult.AlreadyAuthorized(token, email))
                    } else {
                        val msg = "Gmail OAuth returned empty access token."
                        _state.update { it.copy(connected = false, hasAccessToken = false, statusMessage = msg) }
                        onResult(GmailAuthLaunchResult.Failed(msg))
                    }
                }
            }
            .addOnFailureListener { err ->
                val msg = err.localizedMessage ?: "Gmail OAuth consent unavailable on this device."
                _state.update { it.copy(connected = false, hasAccessToken = false, statusMessage = msg) }
                onResult(GmailAuthLaunchResult.Failed(msg))
            }
    }

    fun handleAuthorizationResultIntent(activity: Activity, data: Intent?): Boolean {
        return try {
            val authResult = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            val email = authResult.toGoogleSignInAccount()?.email.orEmpty()
            if (!token.isNullOrBlank()) {
                applyAuthorizedSession(token, email)
                true
            } else {
                _state.update {
                    it.copy(
                        connected = false,
                        hasAccessToken = false,
                        statusMessage = "Gmail authorization cancelled."
                    )
                }
                false
            }
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    connected = false,
                    hasAccessToken = false,
                    statusMessage = err.localizedMessage ?: "Gmail authorization failed."
                )
            }
            false
        }
    }

    private fun applyAuthorizedSession(token: String, email: String) {
        inMemoryAccessToken = token
        _state.value = GmailConnectionState(
            connected = true,
            accountEmail = email,
            hasAccessToken = true,
            statusMessage = if (email.isNotBlank()) "Connected (read-only): $email" else "Gmail read-only connected"
        )
    }

    suspend fun disconnectAndRevoke() {
        val tokenToRevoke = inMemoryAccessToken
        inMemoryAccessToken = null
        _state.value = GmailConnectionState(
            connected = false,
            accountEmail = "",
            hasAccessToken = false,
            statusMessage = "Gmail disconnected & session token cleared."
        )
        if (!tokenToRevoke.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val body = FormBody.Builder().add("token", tokenToRevoke).build()
                    val req = Request.Builder()
                        .url("https://oauth2.googleapis.com/revoke")
                        .post(body)
                        .build()
                    httpClient.newCall(req).execute().close()
                }
            }
        }
    }

    companion object {
        const val SCOPE_GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
    }
}
