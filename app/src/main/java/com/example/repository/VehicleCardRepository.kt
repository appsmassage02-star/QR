package com.example.repository

import com.example.data.VehiclePreferencesDataSource
import com.example.model.VehicleCard
import kotlinx.coroutines.flow.Flow

interface VehicleCardRepository {
    val savedVehicleCard: Flow<VehicleCard?>
    suspend fun saveVehicleCard(card: VehicleCard)
    suspend fun deleteVehicleCard()
}

class DataStoreVehicleCardRepository(
    private val dataSource: VehiclePreferencesDataSource
) : VehicleCardRepository {

    override val savedVehicleCard: Flow<VehicleCard?> = dataSource.savedVehicleCard

    override suspend fun saveVehicleCard(card: VehicleCard) {
        dataSource.saveVehicleCard(card)
    }

    override suspend fun deleteVehicleCard() {
        dataSource.clearVehicleCard()
    }
}
