package com.example.sophia.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "SophiaAuthManager"

data class SophiaAuthUser(
    val uid: String,
    val displayName: String,
    val email: String
)

/**
 * Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption` & `GetGoogleIdOption`).
 * Never uses anonymous auth or email/password auth.
 */
class SophiaAuthManager(private val appContext: Context) {

    private val auth: FirebaseAuth = Firebase.auth
    private val credentialManager: CredentialManager = CredentialManager.create(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _currentUser = MutableStateFlow(auth.currentUser?.toAuthUser())
    val currentUser: StateFlow<SophiaAuthUser?> = _currentUser.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        _currentUser.value = firebaseAuth.currentUser?.toAuthUser()
    }

    init {
        auth.addAuthStateListener(authListener)
    }

    fun attemptSilentAutoSignIn(onCompleted: (Boolean) -> Unit = {}) {
        if (auth.currentUser != null) {
            _currentUser.value = auth.currentUser?.toAuthUser()
            onCompleted(true)
            return
        }
        val clientId = resolveWebClientId()
        if (clientId.isNullOrBlank()) {
            onCompleted(false)
            return
        }
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        scope.launch {
            try {
                val result = credentialManager.getCredential(appContext, request)
                val cred = result.credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    _currentUser.value = auth.currentUser?.toAuthUser()
                    onCompleted(auth.currentUser != null)
                } else {
                    onCompleted(false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Silent Google auto sign-in unavailable: ${e.message}")
                onCompleted(false)
            }
        }
    }

    suspend fun signInInteractive(activityContext: Context): Result<SophiaAuthUser> {
        val clientId = resolveWebClientId()
            ?: return Result.failure(
                IllegalStateException("Google Sign-In config missing (default_web_client_id). Check google-services.json.")
            )

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val hostContext = (activityContext as? Activity) ?: activityContext
            val cred = credentialManager.getCredential(hostContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                val user = auth.currentUser?.toAuthUser()
                    ?: return Result.failure(IllegalStateException("Firebase Auth completed without active user."))
                _currentUser.value = user
                Result.success(user)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned by Credential Manager."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    suspend fun getFreshFirebaseIdToken(): String? {
        val user = auth.currentUser ?: return null
        return try {
            user.getIdToken(false).await()?.token
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to retrieve Firebase ID token: ${e.message}")
            null
        }
    }

    suspend fun signOut(beforeFirebaseSignOut: suspend () -> Unit = {}) {
        withContext(NonCancellable) {
            try {
                beforeFirebaseSignOut()
            } catch (e: Exception) {
                Log.w(TAG, "Pre-signout cleanup warning: ${e.message}")
            }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                auth.signOut()
                _currentUser.value = null
            }
        }
    }

    private fun resolveWebClientId(): String? = try {
        appContext.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    private fun FirebaseUser.toAuthUser(): SophiaAuthUser = SophiaAuthUser(
        uid = uid,
        displayName = displayName?.takeIf { it.isNotBlank() } ?: "Sophia User",
        email = email.orEmpty()
    )
}
