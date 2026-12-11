package com.example.auth

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

data class VehicleAuthenticatedUser(
    val uid: String,
    val email: String? = null,
    val displayName: String? = null
)

enum class GoogleSignInStage {
    CONFIGURATION_CHECK,
    CREDENTIAL_MANAGER,
    GOOGLE_ID_TOKEN,
    FIREBASE_CREDENTIAL,
    FIREBASE_SIGN_IN,
    FIREBASE_USER
}

sealed class VehicleAuthResult {
    data class Success(val user: VehicleAuthenticatedUser) : VehicleAuthResult()
    data object Cancelled : VehicleAuthResult()
    data object NotConfigured : VehicleAuthResult()
    data class Error(
        val message: String,
        val stage: GoogleSignInStage? = null,
        val errorCode: String? = null
    ) : VehicleAuthResult()
}

sealed class VehicleIdTokenResult {
    data class Success(val idToken: String) : VehicleIdTokenResult()
    data object NotSignedIn : VehicleIdTokenResult()
    data object NotConfigured : VehicleIdTokenResult()
    data class Error(val message: String) : VehicleIdTokenResult()
}

interface VehicleAuthRepository {
    val currentUser: StateFlow<VehicleAuthenticatedUser?>
    val isFirebaseConfigured: Boolean
    suspend fun restoreSession(): VehicleAuthenticatedUser?
    suspend fun signInWithGoogle(activity: Activity): VehicleAuthResult
    suspend fun getIdToken(forceRefresh: Boolean = false): VehicleIdTokenResult
    suspend fun signOut()
}

class NoOpVehicleAuthRepository : VehicleAuthRepository {
    private val _currentUser = kotlinx.coroutines.flow.MutableStateFlow<VehicleAuthenticatedUser?>(null)
    override val currentUser: StateFlow<VehicleAuthenticatedUser?> = _currentUser
    override val isFirebaseConfigured: Boolean = false
    override suspend fun restoreSession(): VehicleAuthenticatedUser? = null
    override suspend fun signInWithGoogle(activity: Activity): VehicleAuthResult = VehicleAuthResult.NotConfigured
    override suspend fun getIdToken(forceRefresh: Boolean): VehicleIdTokenResult = VehicleIdTokenResult.NotConfigured
    override suspend fun signOut() {
        _currentUser.value = null
    }
}
