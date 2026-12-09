package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.NotesPosition
import com.example.model.PersonalCard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.personalCardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "personal_qr_card_prefs"
)

class CardPreferencesDataSource(
    private val dataStore: DataStore<Preferences>
) {

    private object Keys {
        val HAS_SAVED_CARD = booleanPreferencesKey("has_saved_card")
        val FULL_NAME = stringPreferencesKey("full_name")
        val PRIMARY_PHONE = stringPreferencesKey("primary_phone")
        val CITY = stringPreferencesKey("city")
        val STREET_ADDRESS = stringPreferencesKey("street_address")
        val SECONDARY_PHONE = stringPreferencesKey("secondary_phone")
        val EMAIL = stringPreferencesKey("email")
        val JOB_TITLE = stringPreferencesKey("job_title")
        val COMPANY = stringPreferencesKey("company")
        val WEBSITE = stringPreferencesKey("website")
        val WHATSAPP_URL = stringPreferencesKey("whatsapp_url")
        val OFFICIAL_APP_URL = stringPreferencesKey("official_app_url")
        val NOTES = stringPreferencesKey("notes")
        val NOTES_POSITION = stringPreferencesKey("notes_position")
    }

    val savedCard: Flow<PersonalCard?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val hasCard = prefs[Keys.HAS_SAVED_CARD] == true
            val fullName = prefs[Keys.FULL_NAME].orEmpty()
            val primaryPhone = prefs[Keys.PRIMARY_PHONE].orEmpty()
            if (!hasCard || fullName.isBlank() || primaryPhone.isBlank()) {
                null
            } else {
                // Backward compatible with previously saved cards that lack notes/notes_position keys
                PersonalCard(
                    fullName = fullName,
                    primaryPhone = primaryPhone,
                    city = prefs[Keys.CITY].orEmpty(),
                    streetAddress = prefs[Keys.STREET_ADDRESS].orEmpty(),
                    secondaryPhone = prefs[Keys.SECONDARY_PHONE].orEmpty(),
                    email = prefs[Keys.EMAIL].orEmpty(),
                    jobTitle = prefs[Keys.JOB_TITLE].orEmpty(),
                    company = prefs[Keys.COMPANY].orEmpty(),
                    website = prefs[Keys.WEBSITE].orEmpty(),
                    whatsappUrl = prefs[Keys.WHATSAPP_URL].orEmpty(),
                    officialAppUrl = prefs[Keys.OFFICIAL_APP_URL].orEmpty(),
                    notes = prefs[Keys.NOTES].orEmpty(),
                    notesPosition = NotesPosition.fromStorage(prefs[Keys.NOTES_POSITION])
                )
            }
        }

    suspend fun saveCard(card: PersonalCard) {
        dataStore.edit { prefs ->
            prefs[Keys.HAS_SAVED_CARD] = true
            prefs[Keys.FULL_NAME] = card.fullName
            prefs[Keys.PRIMARY_PHONE] = card.primaryPhone
            prefs[Keys.CITY] = card.city
            prefs[Keys.STREET_ADDRESS] = card.streetAddress
            prefs[Keys.SECONDARY_PHONE] = card.secondaryPhone
            prefs[Keys.EMAIL] = card.email
            prefs[Keys.JOB_TITLE] = card.jobTitle
            prefs[Keys.COMPANY] = card.company
            prefs[Keys.WEBSITE] = card.website
            prefs[Keys.WHATSAPP_URL] = card.whatsappUrl
            prefs[Keys.OFFICIAL_APP_URL] = card.officialAppUrl
            prefs[Keys.NOTES] = card.notes
            prefs[Keys.NOTES_POSITION] = card.notesPosition.name
        }
    }

    suspend fun clearCard() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
