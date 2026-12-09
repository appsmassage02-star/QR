package com.example.model

import java.util.UUID

/**
 * Local-only activation status for Phase 1 Vehicle Alert setup.
 * This does NOT represent live backend or cloud activation.
 */
enum class VehicleLocalStatus {
    DRAFT_LOCAL,
    READY_LOCAL_ONLY;

    companion object {
        fun fromStorage(raw: String?): VehicleLocalStatus {
            return entries.firstOrNull { it.name == raw } ?: DRAFT_LOCAL
        }
    }
}

/**
 * Independent local model for the Vehicle Alert feature (Phase 1).
 * Completely separate from PersonalCard; excludes license plates and personal contact details.
 */
data class VehicleCard(
    val localId: String = UUID.randomUUID().toString(),
    val carName: String = "",
    val carType: String = "",
    val carColor: String = "",
    val isLocalPrepared: Boolean = false,
    val localStatus: VehicleLocalStatus = VehicleLocalStatus.DRAFT_LOCAL
) {
    fun sanitized(): VehicleCard {
        val cleanName = carName.trim().replace(Regex("\\s+"), " ")
        val cleanType = carType.trim().replace(Regex("\\s+"), " ")
        val cleanColor = carColor.trim().replace(Regex("\\s+"), " ")
        val resolvedId = localId.trim().ifEmpty { UUID.randomUUID().toString() }
        val resolvedStatus = if (isLocalPrepared) {
            VehicleLocalStatus.READY_LOCAL_ONLY
        } else {
            VehicleLocalStatus.DRAFT_LOCAL
        }
        return copy(
            localId = resolvedId,
            carName = cleanName,
            carType = cleanType,
            carColor = cleanColor,
            isLocalPrepared = isLocalPrepared,
            localStatus = resolvedStatus
        )
    }

    fun displayTitle(fallbackTitle: String): String {
        return carName.ifBlank { carType.ifBlank { fallbackTitle } }
    }
}
