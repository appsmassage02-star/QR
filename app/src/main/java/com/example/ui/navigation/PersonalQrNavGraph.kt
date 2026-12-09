package com.example.ui.navigation

import android.app.Application
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.screens.CardEditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.QrDisplayScreen
import com.example.ui.screens.SettingsInfoScreen
import com.example.utils.ShareHelper
import com.example.viewmodel.PersonalQrViewModel
import com.example.viewmodel.UiEvent
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val EDITOR = "editor"
    const val QR_DISPLAY = "qr_display"
    const val SETTINGS = "settings"
}

@Composable
fun PersonalQrApp(
    navController: NavHostController = rememberNavController(),
    viewModel: PersonalQrViewModel = viewModel(
        factory = PersonalQrViewModel.Factory(
            LocalContext.current.applicationContext as Application
        )
    )
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val safCreateDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) {
            viewModel.exportQrToSafUri(uri)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is UiEvent.LaunchShareQrIntent -> {
                    try {
                        val intent = ShareHelper.buildShareQrImageIntent(
                            context = context,
                            imageUri = event.imageUri
                        )
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.qr_share_error_no_app)
                        )
                    }
                }
                is UiEvent.LaunchSafSaveDocument -> {
                    try {
                        safCreateDocumentLauncher.launch(event.suggestedFileName)
                    } catch (_: ActivityNotFoundException) {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.qr_save_error, "تعذر فتح منتقي الملفات")
                        )
                    }
                }
                UiEvent.NavigateToQrDisplay -> {
                    if (navController.currentDestination?.route != Routes.QR_DISPLAY) {
                        navController.navigate(Routes.QR_DISPLAY) {
                            launchSingleTop = true
                        }
                    }
                }
                UiEvent.NavigateHomeAfterDelete -> {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                savedCard = uiState.savedCard,
                onCreateCardClick = {
                    viewModel.startNewCardDraft()
                    navController.navigate(Routes.EDITOR)
                },
                onViewSavedQrClick = {
                    viewModel.openSavedCardQr()
                },
                onEditSavedCardClick = {
                    viewModel.loadSavedCardIntoDraft()
                    navController.navigate(Routes.EDITOR)
                },
                onShareAppClick = {
                    try {
                        context.startActivity(ShareHelper.buildShareAppIntent(context))
                    } catch (_: ActivityNotFoundException) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.qr_share_error_no_app)
                            )
                        }
                    }
                },
                onSettingsClick = {
                    navController.navigate(Routes.SETTINGS)
                }
            )
        }

        composable(Routes.EDITOR) {
            CardEditorScreen(
                draftCard = uiState.draftCard,
                validationErrors = uiState.validationErrors,
                hasSavedCard = uiState.savedCard != null,
                isBusy = uiState.isBusy,
                snackbarHostState = snackbarHostState,
                onDraftChange = viewModel::updateDraft,
                onGenerateQrClick = viewModel::saveAndGenerateQr,
                onSaveOnlyClick = viewModel::saveDraftOnly,
                onDeleteCardClick = viewModel::deleteSavedCard,
                onBackClick = { navController.popBackStack() }
            )
        }

        composable(Routes.QR_DISPLAY) {
            QrDisplayScreen(
                card = uiState.activeQrCard,
                qrBitmap = uiState.qrBitmap,
                isBusy = uiState.isBusy,
                snackbarHostState = snackbarHostState,
                onEditClick = {
                    viewModel.loadActiveCardIntoDraft()
                    if (!navController.popBackStack(Routes.EDITOR, inclusive = false)) {
                        navController.navigate(Routes.EDITOR)
                    }
                },
                onSavePngClick = viewModel::exportQrToGallery,
                onShareQrClick = viewModel::shareQrImage,
                onPrintClick = { viewModel.printQrCard(context) },
                onBackHomeClick = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsInfoScreen(
                onShareAppClick = {
                    try {
                        context.startActivity(ShareHelper.buildShareAppIntent(context))
                    } catch (_: ActivityNotFoundException) {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.qr_share_error_no_app)
                            )
                        }
                    }
                },
                onBackClick = { navController.popBackStack() }
            )
        }
    }
}
