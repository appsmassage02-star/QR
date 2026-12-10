package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.auth.VehicleAuthenticatedUser
import com.example.model.VehicleCard
import com.example.ui.components.PersonalQrTopBar
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.SectionCard
import com.example.viewmodel.OwnerRegistrationUiState

@Composable
fun VehicleHomeScreen(
    savedVehicle: VehicleCard?,
    isFirebaseConfigured: Boolean,
    authUser: VehicleAuthenticatedUser?,
    isAuthBusy: Boolean,
    authErrorMessage: String?,
    ownerRegistrationState: OwnerRegistrationUiState,
    snackbarHostState: SnackbarHostState,
    onRestoreSession: () -> Unit,
    onGoogleSignInClick: () -> Unit,
    onRetryOwnerSyncClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onSetupVehicleClick: () -> Unit,
    onEditVehicleClick: () -> Unit,
    onPreviewVehicleQrClick: () -> Unit,
    onDeleteVehicleClick: () -> Unit,
    onBackClick: () -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRestoreSession()
    }

    if (showDeleteDialog) {
        VehicleDeleteConfirmationDialog(
            onConfirm = {
                showDeleteDialog = false
                onDeleteVehicleClick()
            },
            onDismiss = { showDeleteDialog = false }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            PersonalQrTopBar(
                title = stringResource(R.string.vehicle_feature_title),
                onBackClick = onBackClick
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Phase 2 Owner Account & Worker Registration Card
                SectionCard(
                    title = stringResource(R.string.vehicle_owner_section_title),
                    icon = Icons.Outlined.AccountCircle,
                    modifier = Modifier.testTag("owner_account_card")
                ) {
                    if (!isFirebaseConfigured) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("firebase_unconfigured_banner"),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.vehicle_owner_not_configured_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.vehicle_owner_not_configured_body,
                                            BuildConfig.APPLICATION_ID
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    if (authUser == null) {
                        Text(
                            text = stringResource(R.string.vehicle_owner_sign_in_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (!authErrorMessage.isNullOrBlank()) {
                            Text(
                                text = authErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("owner_auth_error_text")
                            )
                        }

                        PrimaryActionButton(
                            text = stringResource(R.string.vehicle_owner_sign_in_btn),
                            icon = Icons.AutoMirrored.Outlined.Login,
                            enabled = !isAuthBusy,
                            onClick = onGoogleSignInClick,
                            modifier = Modifier.testTag("google_sign_in_button")
                        )
                    } else {
                        val userLabel = authUser.email?.takeIf { it.isNotBlank() }
                            ?: authUser.displayName?.takeIf { it.isNotBlank() }
                            ?: authUser.uid.take(10)
                        Text(
                            text = stringResource(R.string.vehicle_owner_signed_in_as, userLabel),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("signed_in_owner_label")
                        )

                        when (ownerRegistrationState) {
                            OwnerRegistrationUiState.Idle,
                            OwnerRegistrationUiState.Registering -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                        .testTag("owner_registering_indicator"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                    Text(
                                        text = stringResource(R.string.vehicle_owner_registering),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            is OwnerRegistrationUiState.Ready -> {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("owner_ready_banner"),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = stringResource(R.string.vehicle_owner_ready_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.vehicle_owner_ready_subtitle),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )

                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                        )

                                        Text(
                                            text = stringResource(
                                                R.string.vehicle_owner_options_title,
                                                ownerRegistrationState.alertOptions.size
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )

                                        if (ownerRegistrationState.alertOptions.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.vehicle_owner_options_empty),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("alert_options_list"),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                ownerRegistrationState.alertOptions.forEachIndexed { index, option ->
                                                    Text(
                                                        text = "${index + 1}. ${option.title}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                SecondaryActionButton(
                                    text = stringResource(R.string.vehicle_owner_refresh_btn),
                                    icon = Icons.Outlined.Refresh,
                                    enabled = !isAuthBusy,
                                    onClick = onRetryOwnerSyncClick,
                                    modifier = Modifier.testTag("retry_owner_register_button")
                                )
                            }

                            is OwnerRegistrationUiState.Disabled -> {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("owner_disabled_banner"),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.vehicle_owner_disabled_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            text = ownerRegistrationState.message.ifBlank {
                                                stringResource(R.string.vehicle_owner_disabled_body)
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }

                            is OwnerRegistrationUiState.Error -> {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("owner_register_error_banner"),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = stringResource(R.string.vehicle_owner_register_error_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                            Text(
                                                text = ownerRegistrationState.message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                }

                                PrimaryActionButton(
                                    text = stringResource(R.string.vehicle_owner_retry_btn),
                                    icon = Icons.Outlined.Refresh,
                                    enabled = !isAuthBusy,
                                    onClick = onRetryOwnerSyncClick,
                                    modifier = Modifier.testTag("retry_owner_register_button")
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onSignOutClick,
                            enabled = !isAuthBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("vehicle_sign_out_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.vehicle_owner_sign_out_btn),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                // Clear notice that final QR & live alert sending belong to next phase
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vehicle_phase1_notice_banner"),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.vehicle_unavailable_banner_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = stringResource(R.string.vehicle_unavailable_banner_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }

                // Local Vehicle Card section (completely isolated from PersonalCard)
                if (savedVehicle == null) {
                    SectionCard(
                        title = stringResource(R.string.vehicle_home_empty_title),
                        icon = Icons.Outlined.DirectionsCar,
                        modifier = Modifier.testTag("vehicle_empty_card")
                    ) {
                        Text(
                            text = stringResource(R.string.vehicle_home_empty_body),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        PrimaryActionButton(
                            text = stringResource(R.string.vehicle_home_setup_cta),
                            icon = Icons.Rounded.Add,
                            onClick = onSetupVehicleClick,
                            modifier = Modifier.testTag("vehicle_setup_cta_button")
                        )
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("saved_vehicle_card"),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.size(44.dp),
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.secondary
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.DirectionsCar,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.vehicle_saved_badge),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = savedVehicle.displayTitle(
                                            stringResource(R.string.vehicle_default_name)
                                        ),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }

                            val notSpecified = stringResource(R.string.vehicle_field_not_specified)
                            Text(
                                text = "${stringResource(R.string.vehicle_car_type_label)}: ${savedVehicle.carType.ifBlank { notSpecified }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "${stringResource(R.string.vehicle_car_color_label)}: ${savedVehicle.carColor.ifBlank { notSpecified }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = stringResource(
                                    R.string.vehicle_local_id_label,
                                    savedVehicle.localId.take(8)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                            Text(
                                text = if (savedVehicle.isLocalPrepared) {
                                    stringResource(R.string.vehicle_status_prepared_local)
                                } else {
                                    stringResource(R.string.vehicle_status_draft_local)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary
                            )

                            PrimaryActionButton(
                                text = stringResource(R.string.vehicle_home_preview_qr_cta),
                                icon = Icons.Outlined.QrCode2,
                                onClick = onPreviewVehicleQrClick,
                                modifier = Modifier.testTag("vehicle_preview_qr_button")
                            )

                            SecondaryActionButton(
                                text = stringResource(R.string.vehicle_home_edit_cta),
                                icon = Icons.Outlined.Edit,
                                onClick = onEditVehicleClick,
                                modifier = Modifier.testTag("vehicle_edit_button")
                            )

                            OutlinedButton(
                                onClick = { showDeleteDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .testTag("vehicle_delete_button"),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.vehicle_home_delete_cta),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun VehicleDeleteConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.vehicle_delete_confirm_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.vehicle_delete_confirm_message),
                style = MaterialTheme.typography.bodyLarge
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_vehicle_delete_button")
            ) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_vehicle_delete_button")
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
