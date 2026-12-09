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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.VehicleCard
import com.example.ui.components.CardTextField
import com.example.ui.components.PersonalQrTopBar
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.SectionCard

@Composable
fun VehicleSetupScreen(
    draftVehicle: VehicleCard,
    hasSavedVehicle: Boolean,
    isBusy: Boolean,
    snackbarHostState: SnackbarHostState,
    onDraftChange: ((VehicleCard) -> VehicleCard) -> Unit,
    onSaveLocalClick: () -> Unit,
    onSaveAndPreviewClick: () -> Unit,
    onDeleteVehicleClick: () -> Unit,
    onBackClick: () -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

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
                title = stringResource(R.string.vehicle_setup_title),
                onBackClick = onBackClick
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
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
                SectionCard(
                    title = stringResource(R.string.vehicle_setup_section_title),
                    icon = Icons.Outlined.DirectionsCar
                ) {
                    Text(
                        text = stringResource(R.string.vehicle_setup_privacy_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    CardTextField(
                        value = draftVehicle.carName,
                        onValueChange = { value -> onDraftChange { it.copy(carName = value) } },
                        label = stringResource(R.string.vehicle_car_name_label),
                        placeholder = stringResource(R.string.vehicle_car_name_hint),
                        leadingIcon = Icons.Outlined.DirectionsCar,
                        modifier = Modifier.testTag("input_vehicle_name")
                    )

                    CardTextField(
                        value = draftVehicle.carType,
                        onValueChange = { value -> onDraftChange { it.copy(carType = value) } },
                        label = stringResource(R.string.vehicle_car_type_label),
                        placeholder = stringResource(R.string.vehicle_car_type_hint),
                        leadingIcon = Icons.Outlined.Category,
                        modifier = Modifier.testTag("input_vehicle_type")
                    )

                    CardTextField(
                        value = draftVehicle.carColor,
                        onValueChange = { value -> onDraftChange { it.copy(carColor = value) } },
                        label = stringResource(R.string.vehicle_car_color_label),
                        placeholder = stringResource(R.string.vehicle_car_color_hint),
                        leadingIcon = Icons.Outlined.Palette,
                        imeAction = ImeAction.Done,
                        modifier = Modifier.testTag("input_vehicle_color")
                    )
                }

                // Local-only status toggle (explicitly NOT backend activation)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.vehicle_local_status_toggle_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.vehicle_local_status_toggle_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = draftVehicle.isLocalPrepared,
                            onCheckedChange = { checked ->
                                onDraftChange { it.copy(isLocalPrepared = checked) }
                            },
                            modifier = Modifier.testTag("vehicle_local_status_switch")
                        )
                    }
                }

                PrimaryActionButton(
                    text = stringResource(R.string.vehicle_setup_save_btn),
                    icon = Icons.Outlined.Save,
                    enabled = !isBusy,
                    onClick = onSaveLocalClick,
                    modifier = Modifier.testTag("vehicle_save_button")
                )

                SecondaryActionButton(
                    text = stringResource(R.string.vehicle_setup_preview_btn),
                    icon = Icons.Outlined.QrCode2,
                    enabled = !isBusy,
                    onClick = onSaveAndPreviewClick,
                    modifier = Modifier.testTag("vehicle_save_and_preview_button")
                )

                if (hasSavedVehicle) {
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("vehicle_setup_delete_button"),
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

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
