package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.VehicleCard
import com.example.model.VehicleLocalStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Completely separate DataStore instance for Vehicle Alert data.
 * Never shares keys or files with personal_qr_card_prefs (CardPreferencesDataSource).
 */
val Context.vehicleCardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vehicle_alert_card_prefs"
)

class VehiclePreferencesDataSource(
    private val dataStore: DataStore<Preferences>
) {

    private object Keys {
        val HAS_SAVED_VEHICLE = booleanPreferencesKey("has_saved_vehicle")
        val LOCAL_ID = stringPreferencesKey("vehicle_local_id")
        val CAR_NAME = stringPreferencesKey("vehicle_car_name")
        val CAR_TYPE = stringPreferencesKey("vehicle_car_type")
        val CAR_COLOR = stringPreferencesKey("vehicle_car_color")
        val IS_LOCAL_PREPARED = booleanPreferencesKey("vehicle_is_local_prepared")
        val LOCAL_STATUS = stringPreferencesKey("vehicle_local_status")
    }

    val savedVehicleCard: Flow<VehicleCard?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val hasVehicle = prefs[Keys.HAS_SAVED_VEHICLE] == true
            val localId = prefs[Keys.LOCAL_ID].orEmpty()
            if (!hasVehicle || localId.isBlank()) {
                null
            } else {
                val isPrepared = prefs[Keys.IS_LOCAL_PREPARED] == true
                VehicleCard(
                    localId = localId,
                    carName = prefs[Keys.CAR_NAME].orEmpty(),
                    carType = prefs[Keys.CAR_TYPE].orEmpty(),
                    carColor = prefs[Keys.CAR_COLOR].orEmpty(),
                    isLocalPrepared = isPrepared,
                    localStatus = VehicleLocalStatus.fromStorage(prefs[Keys.LOCAL_STATUS])
                )
            }
        }

    suspend fun saveVehicleCard(card: VehicleCard) {
        val clean = card.sanitized()
        dataStore.edit { prefs ->
            prefs[Keys.HAS_SAVED_VEHICLE] = true
            prefs[Keys.LOCAL_ID] = clean.localId
            prefs[Keys.CAR_NAME] = clean.carName
            prefs[Keys.CAR_TYPE] = clean.carType
            prefs[Keys.CAR_COLOR] = clean.carColor
            prefs[Keys.IS_LOCAL_PREPARED] = clean.isLocalPrepared
            prefs[Keys.LOCAL_STATUS] = clean.localStatus.name
        }
    }

    suspend fun clearVehicleCard() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
