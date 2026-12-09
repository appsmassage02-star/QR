package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.VehiclePreferencesDataSource
import com.example.data.vehicleCardDataStore
import com.example.model.VehicleCard
import com.example.repository.DataStoreVehicleCardRepository
import com.example.repository.VehicleCardRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed class VehicleUiEvent {
    data class ShowMessage(val message: String) : VehicleUiEvent()
    data object NavigateToVehicleSetup : VehicleUiEvent()
    data object NavigateToVehicleQr : VehicleUiEvent()
    data object NavigateBackToVehicleHomeAfterDelete : VehicleUiEvent()
}

data class VehicleUiState(
    val savedVehicle: VehicleCard? = null,
    val draftVehicle: VehicleCard = VehicleCard(),
    val isLoaded: Boolean = false,
    val isBusy: Boolean = false
)

class VehicleViewModel(
    application: Application,
    private val repository: VehicleCardRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(VehicleUiState())
    val uiState: StateFlow<VehicleUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VehicleUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<VehicleUiEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.savedVehicleCard.collect { vehicle ->
                _uiState.update { current ->
                    current.copy(
                        savedVehicle = vehicle,
                        isLoaded = true
                    )
                }
            }
        }
    }

    fun startNewVehicleDraft() {
        _uiState.update { it.copy(draftVehicle = VehicleCard()) }
    }

    fun loadSavedVehicleIntoDraft() {
        val target = _uiState.value.savedVehicle ?: VehicleCard()
        _uiState.update { it.copy(draftVehicle = target) }
    }

    fun updateDraft(transform: (VehicleCard) -> VehicleCard) {
        _uiState.update { state ->
            state.copy(draftVehicle = transform(state.draftVehicle))
        }
    }

    fun saveVehicleCard(openPreviewAfterSave: Boolean = false) {
        val context = getApplication<Application>()
        val draft = _uiState.value.draftVehicle
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val clean = draft.sanitized()
                repository.saveVehicleCard(clean)
                _uiState.update { it.copy(draftVehicle = clean) }
                _events.emit(
                    UiEventCompat.toVehicleMessage(
                        context.getString(R.string.vehicle_saved_toast)
                    )
                )
                if (openPreviewAfterSave) {
                    _events.emit(VehicleUiEvent.NavigateToVehicleQr)
                }
            } catch (e: Exception) {
                _events.emit(
                    VehicleUiEvent.ShowMessage(
                        e.localizedMessage ?: context.getString(R.string.vehicle_save_error)
                    )
                )
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun deleteSavedVehicleCard() {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                repository.deleteVehicleCard()
                _uiState.update {
                    it.copy(
                        savedVehicle = null,
                        draftVehicle = VehicleCard()
                    )
                }
                _events.emit(
                    VehicleUiEvent.ShowMessage(context.getString(R.string.vehicle_deleted_toast))
                )
                _events.emit(VehicleUiEvent.NavigateBackToVehicleHomeAfterDelete)
            } catch (e: Exception) {
                _events.emit(
                    VehicleUiEvent.ShowMessage(
                        e.localizedMessage ?: context.getString(R.string.vehicle_delete_error)
                    )
                )
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    private object UiEventCompat {
        fun toVehicleMessage(msg: String) = VehicleUiEvent.ShowMessage(msg)
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val dataSource = VehiclePreferencesDataSource(application.vehicleCardDataStore)
            val repository = DataStoreVehicleCardRepository(dataSource)
            return VehicleViewModel(application, repository) as T
        }
    }
}
