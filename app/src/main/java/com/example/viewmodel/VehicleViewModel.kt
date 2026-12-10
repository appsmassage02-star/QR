package com.example.viewmodel

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.auth.FirebaseVehicleAuthRepository
import com.example.auth.NoOpVehicleAuthRepository
import com.example.auth.VehicleAuthRepository
import com.example.auth.VehicleAuthResult
import com.example.auth.VehicleAuthenticatedUser
import com.example.data.VehiclePreferencesDataSource
import com.example.data.vehicleCardDataStore
import com.example.model.OwnerRegistrationResult
import com.example.model.VehicleAlertOption
import com.example.model.VehicleCard
import com.example.model.VehicleOwnerAccount
import com.example.remote.OkHttpVehicleOwnerApiClient
import com.example.repository.DataStoreVehicleCardRepository
import com.example.repository.DefaultVehicleOwnerSyncRepository
import com.example.repository.DisabledVehicleOwnerSyncRepository
import com.example.repository.VehicleCardRepository
import com.example.repository.VehicleOwnerSyncRepository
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

sealed class OwnerRegistrationUiState {
    data object Idle : OwnerRegistrationUiState()
    data object Registering : OwnerRegistrationUiState()
    data class Ready(
        val ownerAccount: VehicleOwnerAccount?,
        val alertOptions: List<VehicleAlertOption>
    ) : OwnerRegistrationUiState()
    data class Disabled(val message: String) : OwnerRegistrationUiState()
    data class Error(val message: String, val requiresReauth: Boolean = false) : OwnerRegistrationUiState()
}

data class VehicleUiState(
    val savedVehicle: VehicleCard? = null,
    val draftVehicle: VehicleCard = VehicleCard(),
    val isLoaded: Boolean = false,
    val isBusy: Boolean = false,
    val isFirebaseConfigured: Boolean = false,
    val authUser: VehicleAuthenticatedUser? = null,
    val isAuthBusy: Boolean = false,
    val authErrorMessage: String? = null,
    val ownerRegistrationState: OwnerRegistrationUiState = OwnerRegistrationUiState.Idle
)

class VehicleViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: VehicleCardRepository,
    private val authRepository: VehicleAuthRepository = NoOpVehicleAuthRepository(),
    private val ownerSyncRepository: VehicleOwnerSyncRepository = DisabledVehicleOwnerSyncRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        VehicleUiState(
            isFirebaseConfigured = authRepository.isFirebaseConfigured,
            authUser = authRepository.currentUser.value
        )
    )
    val uiState: StateFlow<VehicleUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VehicleUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<VehicleUiEvent> = _events.asSharedFlow()

    private var syncedUidInSession: String? = null
    private var isRegistrationInFlight: Boolean = false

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
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                _uiState.update { current ->
                    val resetOwnerState = if (user == null) {
                        syncedUidInSession = null
                        OwnerRegistrationUiState.Idle
                    } else if (current.authUser?.uid != user.uid) {
                        syncedUidInSession = null
                        OwnerRegistrationUiState.Idle
                    } else {
                        current.ownerRegistrationState
                    }
                    current.copy(
                        isFirebaseConfigured = authRepository.isFirebaseConfigured,
                        authUser = user,
                        ownerRegistrationState = resetOwnerState
                    )
                }
            }
        }
    }

    fun restoreOwnerSession() {
        viewModelScope.launch {
            val configured = authRepository.isFirebaseConfigured
            val restoredUser = authRepository.restoreSession()
            _uiState.update {
                it.copy(
                    isFirebaseConfigured = configured,
                    authUser = restoredUser
                )
            }
            if (restoredUser != null && syncedUidInSession != restoredUser.uid) {
                syncOwnerWithWorker(user = restoredUser, forceRefreshToken = false)
            }
        }
    }

    fun signInWithGoogle(activity: Activity?) {
        val context = getApplication<Application>()
        if (_uiState.value.isAuthBusy || isRegistrationInFlight) return

        if (!authRepository.isFirebaseConfigured) {
            val msg = context.getString(R.string.vehicle_auth_missing_config)
            _uiState.update {
                it.copy(
                    isFirebaseConfigured = false,
                    authErrorMessage = msg
                )
            }
            viewModelScope.launch { _events.emit(VehicleUiEvent.ShowMessage(msg)) }
            return
        }

        if (activity == null) {
            val msg = context.getString(R.string.vehicle_auth_no_credential)
            _uiState.update { it.copy(authErrorMessage = msg) }
            viewModelScope.launch { _events.emit(VehicleUiEvent.ShowMessage(msg)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authErrorMessage = null) }
            try {
                when (val authResult = authRepository.signInWithGoogle(activity)) {
                    is VehicleAuthResult.Success -> {
                        syncedUidInSession = null
                        _uiState.update {
                            it.copy(
                                isFirebaseConfigured = authRepository.isFirebaseConfigured,
                                authUser = authResult.user,
                                authErrorMessage = null
                            )
                        }
                        syncOwnerWithWorker(user = authResult.user, forceRefreshToken = false)
                    }
                    VehicleAuthResult.Cancelled -> {
                        val msg = context.getString(R.string.vehicle_auth_cancelled)
                        _uiState.update { it.copy(authErrorMessage = msg) }
                        _events.emit(VehicleUiEvent.ShowMessage(msg))
                    }
                    VehicleAuthResult.NotConfigured -> {
                        val msg = context.getString(R.string.vehicle_auth_missing_config)
                        _uiState.update {
                            it.copy(isFirebaseConfigured = false, authErrorMessage = msg)
                        }
                        _events.emit(VehicleUiEvent.ShowMessage(msg))
                    }
                    is VehicleAuthResult.Error -> {
                        _uiState.update { it.copy(authErrorMessage = authResult.message) }
                        _events.emit(VehicleUiEvent.ShowMessage(authResult.message))
                    }
                }
            } finally {
                _uiState.update { it.copy(isAuthBusy = false) }
            }
        }
    }

    fun retryOwnerRegistration() {
        val currentUser = _uiState.value.authUser ?: return
        val shouldForceRefresh =
            (_uiState.value.ownerRegistrationState as? OwnerRegistrationUiState.Error)?.requiresReauth == true
        viewModelScope.launch {
            syncedUidInSession = null
            syncOwnerWithWorker(user = currentUser, forceRefreshToken = shouldForceRefresh)
        }
    }

    fun signOutOwner() {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true, authErrorMessage = null) }
            try {
                authRepository.signOut()
                syncedUidInSession = null
                _uiState.update {
                    it.copy(
                        authUser = null,
                        authErrorMessage = null,
                        ownerRegistrationState = OwnerRegistrationUiState.Idle
                    )
                }
            } finally {
                _uiState.update { it.copy(isAuthBusy = false) }
            }
        }
    }

    private suspend fun syncOwnerWithWorker(
        user: VehicleAuthenticatedUser,
        forceRefreshToken: Boolean
    ) {
        if (isRegistrationInFlight) return
        isRegistrationInFlight = true
        _uiState.update {
            it.copy(ownerRegistrationState = OwnerRegistrationUiState.Registering)
        }
        try {
            when (val result = ownerSyncRepository.registerCurrentOwner(forceRefreshToken)) {
                is OwnerRegistrationResult.Success -> {
                    syncedUidInSession = user.uid
                    _uiState.update {
                        it.copy(
                            ownerRegistrationState = OwnerRegistrationUiState.Ready(
                                ownerAccount = result.payload.owner,
                                alertOptions = result.payload.alertOptions
                            )
                        )
                    }
                }
                is OwnerRegistrationResult.AccountDisabled -> {
                    syncedUidInSession = null
                    _uiState.update {
                        it.copy(
                            ownerRegistrationState = OwnerRegistrationUiState.Disabled(result.message)
                        )
                    }
                }
                is OwnerRegistrationResult.Unauthorized -> {
                    syncedUidInSession = null
                    _uiState.update {
                        it.copy(
                            ownerRegistrationState = OwnerRegistrationUiState.Error(
                                message = result.message,
                                requiresReauth = true
                            )
                        )
                    }
                }
                is OwnerRegistrationResult.BadRequest -> {
                    syncedUidInSession = null
                    _uiState.update {
                        it.copy(
                            ownerRegistrationState = OwnerRegistrationUiState.Error(result.message)
                        )
                    }
                }
                is OwnerRegistrationResult.ServerError -> {
                    syncedUidInSession = null
                    _uiState.update {
                        it.copy(
                            ownerRegistrationState = OwnerRegistrationUiState.Error(result.message)
                        )
                    }
                }
                is OwnerRegistrationResult.NetworkError -> {
                    syncedUidInSession = null
                    _uiState.update {
                        it.copy(
                            ownerRegistrationState = OwnerRegistrationUiState.Error(result.message)
                        )
                    }
                }
                is OwnerRegistrationResult.UnconfirmedResponse -> {
                    syncedUidInSession = null
                    _uiState.update {
                        it.copy(
                            ownerRegistrationState = OwnerRegistrationUiState.Error(result.message)
                        )
                    }
                }
            }
        } finally {
            isRegistrationInFlight = false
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
                    VehicleUiEvent.ShowMessage(context.getString(R.string.vehicle_saved_toast))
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

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val dataSource = VehiclePreferencesDataSource(application.vehicleCardDataStore)
            val repository = DataStoreVehicleCardRepository(dataSource)
            val authRepository = FirebaseVehicleAuthRepository(application)
            val apiClient = OkHttpVehicleOwnerApiClient(application)
            val ownerSyncRepository = DefaultVehicleOwnerSyncRepository(authRepository, apiClient)
            return VehicleViewModel(
                application = application,
                repository = repository,
                authRepository = authRepository,
                ownerSyncRepository = ownerSyncRepository
            ) as T
        }
    }
}
