package com.example.model

enum class OwnerAccountStatus {
    ACTIVE,
    DISABLED;

    companion object {
        fun fromRaw(raw: String?): OwnerAccountStatus {
            return if (raw.equals("disabled", ignoreCase = true)) {
                DISABLED
            } else {
                ACTIVE
            }
        }
    }
}

data class VehicleOwnerAccount(
    val uid: String = "",
    val accountStatus: OwnerAccountStatus = OwnerAccountStatus.ACTIVE,
    val createdAt: String = "",
    val updatedAt: String = ""
)

data class VehicleAlertOption(
    val id: String,
    val ownerUid: String = "",
    val title: String,
    val isEnabled: Boolean = true,
    val isCustom: Boolean = false,
    val sortOrder: Int = 0
)

data class VehicleOwnerRegistrationPayload(
    val owner: VehicleOwnerAccount? = null,
    val alertOptions: List<VehicleAlertOption> = emptyList(),
    val serverMessage: String? = null
)

sealed class OwnerRegistrationResult {
    data class Success(val payload: VehicleOwnerRegistrationPayload) : OwnerRegistrationResult()
    data class AccountDisabled(val message: String) : OwnerRegistrationResult()
    data class Unauthorized(val message: String) : OwnerRegistrationResult()
    data class BadRequest(val message: String) : OwnerRegistrationResult()
    data class ServerError(val httpCode: Int, val message: String) : OwnerRegistrationResult()
    data class NetworkError(val message: String) : OwnerRegistrationResult()
    data class UnconfirmedResponse(val message: String) : OwnerRegistrationResult()
}
