package com.example.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Manages Firebase Authentication + Jetpack Credential Manager Google Sign-In
 * exclusively for the Vehicle Alert Owner feature.
 *
 * Gracefully detects whether Android Firebase configuration (google-services.json)
 * has been bundled at build time so the app never crashes when unconfigured.
 */
class FirebaseVehicleAuthRepository(
    context: Context
) : VehicleAuthRepository {

    private val appContext = context.applicationContext
    private val credentialManager: CredentialManager = CredentialManager.create(appContext)
    private val _currentUser = MutableStateFlow<VehicleAuthenticatedUser?>(null)
    override val currentUser: StateFlow<VehicleAuthenticatedUser?> = _currentUser.asStateFlow()

    @Volatile
    private var listenerRegistered = false

    override val isFirebaseConfigured: Boolean
        get() = resolveWebClientId() != null && ensureFirebaseInitialized() != null

    init {
        attachAuthListenerIfConfigured()
    }

    private fun attachAuthListenerIfConfigured() {
        val firebaseApp = ensureFirebaseInitialized() ?: return
        val auth = FirebaseAuth.getInstance(firebaseApp)
        _currentUser.value = auth.currentUser?.toAuthenticatedUser()
        if (!listenerRegistered) {
            listenerRegistered = true
            auth.addAuthStateListener { firebaseAuth ->
                _currentUser.value = firebaseAuth.currentUser?.toAuthenticatedUser()
            }
        }
    }

    private fun ensureFirebaseInitialized(): FirebaseApp? {
        return try {
            val existing = FirebaseApp.getApps(appContext).firstOrNull()
            if (existing != null) {
                return existing
            }
            val options = FirebaseOptions.fromResource(appContext) ?: return null
            FirebaseApp.initializeApp(appContext, options)
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveWebClientId(): String? {
        val resId = appContext.resources.getIdentifier(
            "default_web_client_id",
            "string",
            appContext.packageName
        )
        if (resId == 0) return null
        val clientId = appContext.getString(resId).trim()
        return clientId.takeIf { it.isNotEmpty() }
    }

    override suspend fun restoreSession(): VehicleAuthenticatedUser? {
        val firebaseApp = ensureFirebaseInitialized() ?: run {
            _currentUser.value = null
            return null
        }
        attachAuthListenerIfConfigured()
        val user = FirebaseAuth.getInstance(firebaseApp).currentUser?.toAuthenticatedUser()
        _currentUser.value = user
        return user
    }

    override suspend fun signInWithGoogle(activity: Activity): VehicleAuthResult {
        val firebaseApp = ensureFirebaseInitialized()
        val webClientId = resolveWebClientId()
        if (firebaseApp == null || webClientId == null) {
            return VehicleAuthResult.NotConfigured
        }
        attachAuthListenerIfConfigured()

        return try {
            val googleOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build()

            val credentialResponse = credentialManager.getCredential(
                context = activity,
                request = request
            )
            val credential = credentialResponse.credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCredential = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = FirebaseAuth.getInstance(firebaseApp)
                    .signInWithCredential(firebaseCredential)
                    .awaitResult()
                val signedInUser = authResult.user?.toAuthenticatedUser()
                    ?: return VehicleAuthResult.Error(
                        appContext.getString(R.string.vehicle_auth_token_missing)
                    )
                _currentUser.value = signedInUser
                VehicleAuthResult.Success(signedInUser)
            } else {
                VehicleAuthResult.Error(appContext.getString(R.string.vehicle_auth_no_credential))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled: ${e.javaClass.simpleName}")
            VehicleAuthResult.Cancelled
        } catch (_: NoCredentialException) {
            Log.w(TAG, "No Google credential available on device or missing SHA registration")
            VehicleAuthResult.Error(appContext.getString(R.string.vehicle_auth_no_credential))
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Credential Manager error: ${e.type}")
            VehicleAuthResult.Error(appContext.getString(R.string.vehicle_auth_no_credential))
        } catch (_: FirebaseNetworkException) {
            VehicleAuthResult.Error(appContext.getString(R.string.vehicle_worker_error_network))
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "Firebase Auth failure: ${e.errorCode}")
            VehicleAuthResult.Error(e.localizedMessage ?: appContext.getString(R.string.vehicle_auth_no_credential))
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected sign-in error: ${e.javaClass.simpleName}")
            VehicleAuthResult.Error(e.localizedMessage ?: appContext.getString(R.string.vehicle_auth_no_credential))
        }
    }

    override suspend fun getIdToken(forceRefresh: Boolean): VehicleIdTokenResult {
        val firebaseApp = ensureFirebaseInitialized() ?: return VehicleIdTokenResult.NotConfigured
        val currentFirebaseUser = FirebaseAuth.getInstance(firebaseApp).currentUser
            ?: return VehicleIdTokenResult.NotSignedIn

        return try {
            val tokenResult = currentFirebaseUser.getIdToken(forceRefresh).awaitResult()
            val token = tokenResult.token?.trim().orEmpty()
            if (token.isEmpty()) {
                VehicleIdTokenResult.Error(appContext.getString(R.string.vehicle_auth_token_missing))
            } else {
                VehicleIdTokenResult.Success(token)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: FirebaseNetworkException) {
            VehicleIdTokenResult.Error(appContext.getString(R.string.vehicle_worker_error_network))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to retrieve Firebase ID Token: ${e.javaClass.simpleName}")
            VehicleIdTokenResult.Error(appContext.getString(R.string.vehicle_auth_token_missing))
        }
    }

    override suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Could not clear credential state: ${e.javaClass.simpleName}")
            } finally {
                val firebaseApp = ensureFirebaseInitialized()
                if (firebaseApp != null) {
                    FirebaseAuth.getInstance(firebaseApp).signOut()
                } else {
                    try {
                        Firebase.auth.signOut()
                    } catch (_: Exception) {
                        // Ignore when FirebaseApp is unconfigured
                    }
                }
                _currentUser.value = null
            }
        }
    }

    private fun FirebaseUser.toAuthenticatedUser(): VehicleAuthenticatedUser {
        return VehicleAuthenticatedUser(
            uid = uid,
            email = email,
            displayName = displayName
        )
    }

    private suspend fun <T> Task<T>.awaitResult(): T =
        suspendCancellableCoroutine { continuation ->
            addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    continuation.resume(task.result)
                } else {
                    val exception = task.exception ?: IllegalStateException("Task failed without exception")
                    continuation.resumeWithException(exception)
                }
            }
        }

    private companion object {
        private const val TAG = "VehicleAuth"
    }
}
