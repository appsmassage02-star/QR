package com.example.repository

import com.example.auth.VehicleAuthRepository
import com.example.auth.VehicleIdTokenResult
import com.example.model.OwnerRegistrationResult
import com.example.remote.VehicleOwnerApiClient

interface VehicleOwnerSyncRepository {
    suspend fun registerCurrentOwner(forceRefreshToken: Boolean = false): OwnerRegistrationResult
}

class DefaultVehicleOwnerSyncRepository(
    private val authRepository: VehicleAuthRepository,
    private val apiClient: VehicleOwnerApiClient
) : VehicleOwnerSyncRepository {

    override suspend fun registerCurrentOwner(forceRefreshToken: Boolean): OwnerRegistrationResult {
        val tokenResult = authRepository.getIdToken(forceRefresh = forceRefreshToken)
        return when (tokenResult) {
            is VehicleIdTokenResult.NotConfigured -> {
                OwnerRegistrationResult.UnconfirmedResponse(
                    "ملف إعدادات Firebase للتطبيق (google-services.json) غير مهيأ بعد."
                )
            }
            is VehicleIdTokenResult.NotSignedIn -> {
                OwnerRegistrationResult.Unauthorized(
                    "يرجى تسجيل الدخول بحساب Google أولًا."
                )
            }
            is VehicleIdTokenResult.Error -> {
                OwnerRegistrationResult.Unauthorized(tokenResult.message)
            }
            is VehicleIdTokenResult.Success -> {
                val firstAttempt = apiClient.registerOwner(tokenResult.idToken)
                if (firstAttempt is OwnerRegistrationResult.Unauthorized && !forceRefreshToken) {
                    // Retry once with a force-refreshed ID token in case the cached token just expired
                    when (val refreshed = authRepository.getIdToken(forceRefresh = true)) {
                        is VehicleIdTokenResult.Success -> apiClient.registerOwner(refreshed.idToken)
                        else -> firstAttempt
                    }
                } else {
                    firstAttempt
                }
            }
        }
    }
}

class DisabledVehicleOwnerSyncRepository : VehicleOwnerSyncRepository {
    override suspend fun registerCurrentOwner(forceRefreshToken: Boolean): OwnerRegistrationResult {
        return OwnerRegistrationResult.UnconfirmedResponse(
            "خدمة مزامنة المالك غير متصلة في هذه الجلسة."
        )
    }
}
