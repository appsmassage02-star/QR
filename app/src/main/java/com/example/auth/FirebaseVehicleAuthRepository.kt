package com.example.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCustomException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.AuthCredential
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

internal object GoogleSignInErrorClassifier {

    private val STATUS_CODE_REGEX = Regex("^\\s*(\\d{1,6})\\s*:")

    private val USER_CANCEL_PHRASES = listOf(
        "activity is cancelled by the user",
        "activity is canceled by the user",
        "cancelled by user",
        "canceled by user",
        "user cancelled",
        "user canceled"
    )

    private val FAILURE_INDICATORS = listOf(
        "reauth",
        "matching credential",
        "developer",
        "blocked",
        "network",
        "internal",
        "failed",
        "mismatch",
        "sha",
        "timeout",
        "invalid"
    )

    fun extractNumericStatusCode(rawMessage: CharSequence?): String? {
        val text = rawMessage?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return null
        return STATUS_CODE_REGEX.find(text)?.groupValues?.getOrNull(1)
    }

    fun isGenuineUserCancellation(exception: GetCredentialCancellationException): Boolean {
        val reason = exception.errorMessage?.toString()?.trim().orEmpty()
        if (reason.isEmpty()) return true

        val statusCode = extractNumericStatusCode(reason)
        if (statusCode != null) {
            return false
        }

        val lower = reason.lowercase()
        if (FAILURE_INDICATORS.any { lower.contains(it) }) {
            return false
        }

        return USER_CANCEL_PHRASES.any { lower.contains(it) } ||
            lower == "cancelled" ||
            lower == "canceled"
    }

    fun classifyCredentialException(
        context: Context,
        exception: GetCredentialException
    ): VehicleAuthResult {
        val statusCode = extractNumericStatusCode(exception.errorMessage)
        val diagnosticCode = statusCode ?: exception.type

        return when (exception) {
            is GetCredentialCancellationException -> {
                if (isGenuineUserCancellation(exception)) {
                    VehicleAuthResult.Cancelled
                } else {
                    VehicleAuthResult.Error(
                        message = context.getString(R.string.vehicle_auth_google_failed),
                        stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                        errorCode = diagnosticCode
                    )
                }
            }
            is NoCredentialException -> {
                VehicleAuthResult.Error(
                    message = context.getString(R.string.vehicle_auth_no_credential),
                    stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                    errorCode = diagnosticCode
                )
            }
            is GetCredentialInterruptedException -> {
                VehicleAuthResult.Error(
                    message = context.getString(R.string.vehicle_auth_interrupted),
                    stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                    errorCode = diagnosticCode
                )
            }
            is GetCredentialProviderConfigurationException -> {
                VehicleAuthResult.Error(
                    message = context.getString(R.string.vehicle_auth_provider_config),
                    stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                    errorCode = diagnosticCode
                )
            }
            is GetCredentialUnsupportedException -> {
                VehicleAuthResult.Error(
                    message = context.getString(R.string.vehicle_auth_unsupported),
                    stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                    errorCode = diagnosticCode
                )
            }
            is GetCredentialCustomException -> {
                VehicleAuthResult.Error(
                    message = context.getString(R.string.vehicle_auth_google_failed),
                    stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                    errorCode = diagnosticCode
                )
            }
            else -> {
                VehicleAuthResult.Error(
                    message = context.getString(R.string.vehicle_auth_google_failed),
                    stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                    errorCode = diagnosticCode
                )
            }
        }
    }

    fun classifyFirebaseException(
        context: Context,
        throwable: Throwable
    ): VehicleAuthResult.Error {
        return when (throwable) {
            is FirebaseNetworkException -> VehicleAuthResult.Error(
                message = context.getString(R.string.vehicle_worker_error_network),
                stage = GoogleSignInStage.FIREBASE_SIGN_IN,
                errorCode = "NETWORK"
            )
            is FirebaseAuthException -> VehicleAuthResult.Error(
                message = context.getString(R.string.vehicle_auth_firebase_failed),
                stage = GoogleSignInStage.FIREBASE_SIGN_IN,
                errorCode = throwable.errorCode
            )
            is ApiException -> VehicleAuthResult.Error(
                message = context.getString(R.string.vehicle_auth_firebase_failed),
                stage = GoogleSignInStage.FIREBASE_SIGN_IN,
                errorCode = throwable.statusCode.toString()
            )
            else -> VehicleAuthResult.Error(
                message = context.getString(R.string.vehicle_auth_firebase_failed),
                stage = GoogleSignInStage.FIREBASE_SIGN_IN,
                errorCode = throwable.javaClass.simpleName
            )
        }
    }
}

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

    @Suppress("DiscouragedApi")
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
        // Stage 1: Configuration verification
        val firebaseApp = ensureFirebaseInitialized()
        val webClientId = resolveWebClientId()
        if (firebaseApp == null || webClientId == null) {
            Log.w(TAG, "Auth failure stage=${GoogleSignInStage.CONFIGURATION_CHECK} reason=missing_firebase_config")
            return VehicleAuthResult.NotConfigured
        }
        attachAuthListenerIfConfigured()

        // Stage 2: Credential Manager Google account picker & credential retrieval
        val credential: Credential = try {
            val googleOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build()

            credentialManager.getCredential(
                context = activity,
                request = request
            ).credential
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            val classified = GoogleSignInErrorClassifier.classifyCredentialException(appContext, e)
            val statusCode = GoogleSignInErrorClassifier.extractNumericStatusCode(e.errorMessage)
            when (classified) {
                VehicleAuthResult.Cancelled -> Log.i(
                    TAG,
                    "Google Sign-In cancelled by user at stage=${GoogleSignInStage.CREDENTIAL_MANAGER} " +
                        "exception=${e.javaClass.simpleName}"
                )
                is VehicleAuthResult.Error -> Log.e(
                    TAG,
                    "Auth failure stage=${classified.stage} exception=${e.javaClass.simpleName} " +
                        "credentialType=${e.type} statusCode=${statusCode ?: "none"}"
                )
                else -> Unit
            }
            return classified
        } catch (e: Exception) {
            val statusCode = (e as? ApiException)?.statusCode?.toString()
            Log.e(
                TAG,
                "Auth failure stage=${GoogleSignInStage.CREDENTIAL_MANAGER} " +
                    "exception=${e.javaClass.simpleName} statusCode=${statusCode ?: "none"}"
            )
            return VehicleAuthResult.Error(
                message = appContext.getString(R.string.vehicle_auth_google_failed),
                stage = GoogleSignInStage.CREDENTIAL_MANAGER,
                errorCode = statusCode ?: e.javaClass.simpleName
            )
        }

        // Stage 3: Extract Google ID Token from Credential Manager response
        val googleIdToken: String = try {
            val googleCred = when {
                credential is GoogleIdTokenCredential -> credential
                credential is CustomCredential &&
                    (credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
                        credential.type == TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL) -> {
                    GoogleIdTokenCredential.createFrom(credential.data)
                }
                else -> {
                    Log.e(
                        TAG,
                        "Auth failure stage=${GoogleSignInStage.GOOGLE_ID_TOKEN} " +
                            "unexpectedCredentialType=${credential.type}"
                    )
                    return VehicleAuthResult.Error(
                        message = appContext.getString(R.string.vehicle_auth_google_token_error),
                        stage = GoogleSignInStage.GOOGLE_ID_TOKEN,
                        errorCode = credential.type
                    )
                }
            }
            val token = googleCred.idToken.trim()
            if (token.isEmpty()) {
                Log.e(TAG, "Auth failure stage=${GoogleSignInStage.GOOGLE_ID_TOKEN} reason=empty_google_id_token")
                return VehicleAuthResult.Error(
                    message = appContext.getString(R.string.vehicle_auth_google_token_error),
                    stage = GoogleSignInStage.GOOGLE_ID_TOKEN,
                    errorCode = "EMPTY_GOOGLE_ID_TOKEN"
                )
            }
            token
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(
                TAG,
                "Auth failure stage=${GoogleSignInStage.GOOGLE_ID_TOKEN} " +
                    "exception=${e.javaClass.simpleName} credentialType=${credential.type}"
            )
            return VehicleAuthResult.Error(
                message = appContext.getString(R.string.vehicle_auth_google_token_error),
                stage = GoogleSignInStage.GOOGLE_ID_TOKEN,
                errorCode = e.javaClass.simpleName
            )
        }

        // Stage 4: Create Firebase Google AuthCredential
        val firebaseCredential: AuthCredential = try {
            GoogleAuthProvider.getCredential(googleIdToken, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Auth failure stage=${GoogleSignInStage.FIREBASE_CREDENTIAL} " +
                    "exception=${e.javaClass.simpleName}"
            )
            return VehicleAuthResult.Error(
                message = appContext.getString(R.string.vehicle_auth_firebase_failed),
                stage = GoogleSignInStage.FIREBASE_CREDENTIAL,
                errorCode = e.javaClass.simpleName
            )
        }

        // Stage 5: FirebaseAuth.signInWithCredential
        val firebaseUser: FirebaseUser? = try {
            FirebaseAuth.getInstance(firebaseApp)
                .signInWithCredential(firebaseCredential)
                .awaitResult()
                .user
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val classified = GoogleSignInErrorClassifier.classifyFirebaseException(appContext, e)
            Log.e(
                TAG,
                "Auth failure stage=${classified.stage} exception=${e.javaClass.simpleName} " +
                    "errorCode=${classified.errorCode ?: "none"}"
            )
            return classified
        }

        // Stage 6: Obtain authenticated FirebaseUser
        val signedInUser = firebaseUser?.toAuthenticatedUser()
        if (signedInUser == null) {
            Log.e(TAG, "Auth failure stage=${GoogleSignInStage.FIREBASE_USER} reason=null_firebase_user")
            return VehicleAuthResult.Error(
                message = appContext.getString(R.string.vehicle_auth_token_missing),
                stage = GoogleSignInStage.FIREBASE_USER,
                errorCode = "NULL_FIREBASE_USER"
            )
        }

        _currentUser.value = signedInUser
        return VehicleAuthResult.Success(signedInUser)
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
