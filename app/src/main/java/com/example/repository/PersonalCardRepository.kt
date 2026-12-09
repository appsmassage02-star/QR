package com.example.repository

import com.example.data.CardPreferencesDataSource
import com.example.model.PersonalCard
import com.example.utils.InputValidator
import kotlinx.coroutines.flow.Flow

interface PersonalCardRepository {
    val savedCard: Flow<PersonalCard?>
    suspend fun saveCard(card: PersonalCard)
    suspend fun deleteCard()
}

class DataStorePersonalCardRepository(
    private val dataSource: CardPreferencesDataSource
) : PersonalCardRepository {

    override val savedCard: Flow<PersonalCard?> = dataSource.savedCard

    override suspend fun saveCard(card: PersonalCard) {
        val cleanCard = InputValidator.sanitizeCardForStorage(card)
        dataSource.saveCard(cleanCard)
    }

    override suspend fun deleteCard() {
        dataSource.clearCard()
    }
}
