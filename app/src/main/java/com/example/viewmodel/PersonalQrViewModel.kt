package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.CardPreferencesDataSource
import com.example.data.personalCardDataStore
import com.example.model.PersonalCard
import com.example.model.ValidationErrors
import com.example.printing.QrPrintHelper
import com.example.qr.QrCodeGenerator
import com.example.qr.VCardGenerator
import com.example.repository.DataStorePersonalCardRepository
import com.example.repository.PersonalCardRepository
import com.example.utils.ExportQrResult
import com.example.utils.InputValidator
import com.example.utils.QrImageExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class UiEvent {
    data class ShowMessage(val message: String) : UiEvent()
    data class LaunchShareQrIntent(val imageUri: Uri, val ownerName: String) : UiEvent()
    data class LaunchSafSaveDocument(val suggestedFileName: String) : UiEvent()
    data object NavigateToQrDisplay : UiEvent()
    data object NavigateHomeAfterDelete : UiEvent()
}

data class PersonalQrUiState(
    val savedCard: PersonalCard? = null,
    val draftCard: PersonalCard = PersonalCard(),
    val activeQrCard: PersonalCard? = null,
    val activeVCardPayload: String = "",
    val qrBitmap: Bitmap? = null,
    val validationErrors: ValidationErrors = ValidationErrors(),
    val isLoaded: Boolean = false,
    val isBusy: Boolean = false
)

class PersonalQrViewModel(
    application: Application,
    private val repository: PersonalCardRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PersonalQrUiState())
    val uiState: StateFlow<PersonalQrUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>()
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.savedCard.collect { card ->
                _uiState.update { current ->
                    current.copy(
                        savedCard = card,
                        isLoaded = true
                    )
                }
            }
        }
    }

    fun startNewCardDraft() {
        _uiState.update {
            it.copy(
                draftCard = PersonalCard(),
                validationErrors = ValidationErrors()
            )
        }
    }

    fun loadSavedCardIntoDraft() {
        val saved = _uiState.value.savedCard ?: PersonalCard()
        _uiState.update {
            it.copy(
                draftCard = saved,
                validationErrors = ValidationErrors()
            )
        }
    }

    fun loadActiveCardIntoDraft() {
        val target = _uiState.value.activeQrCard ?: _uiState.value.savedCard ?: PersonalCard()
        _uiState.update {
            it.copy(
                draftCard = target,
                validationErrors = ValidationErrors()
            )
        }
    }

    fun openSavedCardQr() {
        val saved = _uiState.value.savedCard ?: return
        viewModelScope.launch {
            generateQrForCardSuspend(saved, navigate = true)
        }
    }

    fun updateDraft(transform: (PersonalCard) -> PersonalCard) {
        _uiState.update { state ->
            state.copy(
                draftCard = transform(state.draftCard),
                validationErrors = ValidationErrors()
            )
        }
    }

    fun saveDraftOnly() {
        val context = getApplication<Application>()
        val draft = _uiState.value.draftCard
        val errors = InputValidator.validate(draft, context)
        if (errors.hasErrors) {
            _uiState.update { it.copy(validationErrors = errors) }
            return
        }

        viewModelScope.launch {
            val clean = InputValidator.sanitizeCardForStorage(draft)
            repository.saveCard(clean)
            _uiState.update { it.copy(draftCard = clean, validationErrors = ValidationErrors()) }
            _events.emit(UiEvent.ShowMessage(context.getString(R.string.editor_saved_toast)))
        }
    }

    fun saveAndGenerateQr() {
        val context = getApplication<Application>()
        val draft = _uiState.value.draftCard
        val errors = InputValidator.validate(draft, context)
        if (errors.hasErrors) {
            _uiState.update { it.copy(validationErrors = errors) }
            return
        }

        viewModelScope.launch {
            val clean = InputValidator.sanitizeCardForStorage(draft)
            repository.saveCard(clean)
            generateQrForCardSuspend(clean, navigate = true)
        }
    }

    private suspend fun generateQrForCardSuspend(card: PersonalCard, navigate: Boolean) {
        _uiState.update { it.copy(isBusy = true) }
        val vCard = VCardGenerator.generate(card)
        val bitmap = withContext(Dispatchers.Default) {
            QrCodeGenerator.generateBitmap(content = vCard, sizePx = 900)
        }
        _uiState.update {
            it.copy(
                draftCard = card,
                activeQrCard = card,
                activeVCardPayload = vCard,
                qrBitmap = bitmap,
                validationErrors = ValidationErrors(),
                isBusy = false
            )
        }
        if (navigate) {
            _events.emit(UiEvent.NavigateToQrDisplay)
        }
    }

    fun deleteSavedCard() {
        val context = getApplication<Application>()
        viewModelScope.launch {
            repository.deleteCard()
            _uiState.update {
                it.copy(
                    savedCard = null,
                    draftCard = PersonalCard(),
                    activeQrCard = null,
                    activeVCardPayload = "",
                    qrBitmap = null,
                    validationErrors = ValidationErrors()
                )
            }
            _events.emit(UiEvent.ShowMessage(context.getString(R.string.editor_deleted_toast)))
            _events.emit(UiEvent.NavigateHomeAfterDelete)
        }
    }

    fun exportQrToGallery() {
        val context = getApplication<Application>()
        val card = _uiState.value.activeQrCard ?: return
        val vCard = _uiState.value.activeVCardPayload
        if (vCard.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            when (val result = QrImageExporter.saveQrPngToGallery(context, vCard, card.fullName)) {
                is ExportQrResult.Success -> {
                    _events.emit(UiEvent.ShowMessage(context.getString(R.string.qr_save_success)))
                }
                is ExportQrResult.RequiresSafDocument -> {
                    _events.emit(UiEvent.LaunchSafSaveDocument(result.suggestedFileName))
                }
                is ExportQrResult.Failure -> {
                    _events.emit(
                        UiEvent.ShowMessage(context.getString(R.string.qr_save_error, result.reason))
                    )
                }
            }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun exportQrToSafUri(targetUri: Uri) {
        val context = getApplication<Application>()
        val vCard = _uiState.value.activeVCardPayload
        if (vCard.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = QrImageExporter.writeQrPngToUri(context, targetUri, vCard)
            result.fold(
                onSuccess = {
                    _events.emit(UiEvent.ShowMessage(context.getString(R.string.qr_save_success)))
                },
                onFailure = { error ->
                    _events.emit(
                        UiEvent.ShowMessage(
                            context.getString(
                                R.string.qr_save_error,
                                error.localizedMessage ?: ""
                            )
                        )
                    )
                }
            )
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun shareQrImage() {
        val context = getApplication<Application>()
        val card = _uiState.value.activeQrCard ?: return
        val vCard = _uiState.value.activeVCardPayload
        if (vCard.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = QrImageExporter.createShareableQrUri(context, vCard, card.fullName)
            result.fold(
                onSuccess = { uri ->
                    _events.emit(UiEvent.LaunchShareQrIntent(uri, card.fullName))
                },
                onFailure = { error ->
                    _events.emit(
                        UiEvent.ShowMessage(
                            context.getString(
                                R.string.qr_share_error,
                                error.localizedMessage ?: ""
                            )
                        )
                    )
                }
            )
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun printQrCard(activityContext: android.content.Context) {
        val card = _uiState.value.activeQrCard ?: return
        val vCard = _uiState.value.activeVCardPayload
        if (vCard.isBlank()) return

        val result = QrPrintHelper.printQrCard(
            context = activityContext,
            vCardContent = vCard,
            ownerName = card.fullName,
            primaryPhone = card.primaryPhone
        )
        result.onFailure { error ->
            viewModelScope.launch {
                _events.emit(
                    UiEvent.ShowMessage(
                        activityContext.getString(
                            R.string.qr_print_error,
                            error.localizedMessage ?: ""
                        )
                    )
                )
            }
        }
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val dataSource = CardPreferencesDataSource(application.personalCardDataStore)
            val repository = DataStorePersonalCardRepository(dataSource)
            return PersonalQrViewModel(application, repository) as T
        }
    }
}
