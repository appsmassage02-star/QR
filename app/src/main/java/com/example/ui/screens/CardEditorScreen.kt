package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationCity
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.NotesPosition
import com.example.model.PersonalCard
import com.example.model.ValidationErrors
import com.example.ui.components.CardTextField
import com.example.ui.components.DeleteConfirmationDialog
import com.example.ui.components.PersonalQrTopBar
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.SectionCard

@Composable
fun CardEditorScreen(
    draftCard: PersonalCard,
    validationErrors: ValidationErrors,
    hasSavedCard: Boolean,
    isBusy: Boolean,
    snackbarHostState: SnackbarHostState,
    onDraftChange: ((PersonalCard) -> PersonalCard) -> Unit,
    onGenerateQrClick: () -> Unit,
    onSaveOnlyClick: () -> Unit,
    onDeleteCardClick: () -> Unit,
    onBackClick: () -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (showDeleteDialog) {
        DeleteConfirmationDialog(
            onConfirm = {
                showDeleteDialog = false
                onDeleteCardClick()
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
                title = if (hasSavedCard) {
                    stringResource(R.string.editor_title_edit)
                } else {
                    stringResource(R.string.editor_title_create)
                },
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
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Section 1: Basic Required & Address Data
                SectionCard(
                    title = stringResource(R.string.editor_section_basic),
                    icon = Icons.Outlined.Person
                ) {
                    CardTextField(
                        value = draftCard.fullName,
                        onValueChange = { value -> onDraftChange { it.copy(fullName = value) } },
                        label = stringResource(R.string.editor_full_name),
                        placeholder = stringResource(R.string.editor_full_name_hint),
                        leadingIcon = Icons.Outlined.Person,
                        errorText = validationErrors.fullNameError,
                        modifier = Modifier.testTag("input_full_name")
                    )

                    CardTextField(
                        value = draftCard.primaryPhone,
                        onValueChange = { value -> onDraftChange { it.copy(primaryPhone = value) } },
                        label = stringResource(R.string.editor_primary_phone),
                        placeholder = stringResource(R.string.editor_primary_phone_hint),
                        leadingIcon = Icons.Outlined.PhoneAndroid,
                        errorText = validationErrors.primaryPhoneError,
                        keyboardType = KeyboardType.Phone,
                        forceLtrContent = true,
                        modifier = Modifier.testTag("input_primary_phone")
                    )

                    CardTextField(
                        value = draftCard.city,
                        onValueChange = { value -> onDraftChange { it.copy(city = value) } },
                        label = stringResource(R.string.editor_city),
                        placeholder = stringResource(R.string.editor_city_hint),
                        leadingIcon = Icons.Outlined.LocationCity,
                        modifier = Modifier.testTag("input_city")
                    )

                    CardTextField(
                        value = draftCard.streetAddress,
                        onValueChange = { value -> onDraftChange { it.copy(streetAddress = value) } },
                        label = stringResource(R.string.editor_street_address),
                        placeholder = stringResource(R.string.editor_street_address_hint),
                        leadingIcon = Icons.Outlined.Home,
                        modifier = Modifier.testTag("input_street_address")
                    )
                }

                // Section 2: Additional Optional Fields
                SectionCard(
                    title = stringResource(R.string.editor_section_optional),
                    icon = Icons.Outlined.WorkOutline
                ) {
                    CardTextField(
                        value = draftCard.secondaryPhone,
                        onValueChange = { value -> onDraftChange { it.copy(secondaryPhone = value) } },
                        label = stringResource(R.string.editor_secondary_phone),
                        leadingIcon = Icons.Outlined.Phone,
                        errorText = validationErrors.secondaryPhoneError,
                        keyboardType = KeyboardType.Phone,
                        forceLtrContent = true,
                        modifier = Modifier.testTag("input_secondary_phone")
                    )

                    CardTextField(
                        value = draftCard.email,
                        onValueChange = { value -> onDraftChange { it.copy(email = value) } },
                        label = stringResource(R.string.editor_email),
                        leadingIcon = Icons.Outlined.Email,
                        errorText = validationErrors.emailError,
                        keyboardType = KeyboardType.Email,
                        forceLtrContent = true,
                        modifier = Modifier.testTag("input_email")
                    )

                    CardTextField(
                        value = draftCard.jobTitle,
                        onValueChange = { value -> onDraftChange { it.copy(jobTitle = value) } },
                        label = stringResource(R.string.editor_job_title),
                        leadingIcon = Icons.Outlined.WorkOutline,
                        modifier = Modifier.testTag("input_job_title")
                    )

                    CardTextField(
                        value = draftCard.company,
                        onValueChange = { value -> onDraftChange { it.copy(company = value) } },
                        label = stringResource(R.string.editor_company),
                        leadingIcon = Icons.Outlined.Business,
                        modifier = Modifier.testTag("input_company")
                    )

                    CardTextField(
                        value = draftCard.website,
                        onValueChange = { value -> onDraftChange { it.copy(website = value) } },
                        label = stringResource(R.string.editor_website),
                        leadingIcon = Icons.Outlined.Language,
                        errorText = validationErrors.websiteError,
                        keyboardType = KeyboardType.Uri,
                        forceLtrContent = true,
                        modifier = Modifier.testTag("input_website")
                    )

                    CardTextField(
                        value = draftCard.whatsappUrl,
                        onValueChange = { value -> onDraftChange { it.copy(whatsappUrl = value) } },
                        label = stringResource(R.string.editor_whatsapp),
                        placeholder = stringResource(R.string.editor_whatsapp_hint),
                        leadingIcon = Icons.AutoMirrored.Outlined.Chat,
                        errorText = validationErrors.whatsappUrlError,
                        keyboardType = KeyboardType.Uri,
                        forceLtrContent = true,
                        modifier = Modifier.testTag("input_whatsapp")
                    )

                    CardTextField(
                        value = draftCard.officialAppUrl,
                        onValueChange = { value -> onDraftChange { it.copy(officialAppUrl = value) } },
                        label = stringResource(R.string.editor_official_app_link),
                        leadingIcon = Icons.Outlined.Apps,
                        errorText = validationErrors.officialAppUrlError,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                        forceLtrContent = true,
                        modifier = Modifier.testTag("input_official_app")
                    )
                }

                // Section 3: Optional Display/Print Note (outside QR, never included in vCard)
                SectionCard(
                    title = stringResource(R.string.editor_section_notes),
                    icon = Icons.AutoMirrored.Outlined.Notes
                ) {
                    OutlinedTextField(
                        value = draftCard.notes,
                        onValueChange = { value -> onDraftChange { it.copy(notes = value) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_notes"),
                        label = {
                            Text(
                                text = stringResource(R.string.editor_notes_label),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.editor_notes_hint),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        supportingText = {
                            Text(
                                text = stringResource(R.string.editor_notes_helper),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Notes,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = if (draftCard.notes.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { onDraftChange { it.copy(notes = "") } },
                                    modifier = Modifier.testTag("clear_notes_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Clear,
                                        contentDescription = stringResource(R.string.editor_clear_notes)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = false,
                        minLines = 3,
                        maxLines = 5,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.background
                        )
                    )

                    Text(
                        text = stringResource(R.string.editor_notes_position_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilterChip(
                            selected = draftCard.notesPosition == NotesPosition.ABOVE_QR,
                            onClick = {
                                onDraftChange { it.copy(notesPosition = NotesPosition.ABOVE_QR) }
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.editor_notes_position_above),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.ArrowUpward,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("notes_position_above"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        FilterChip(
                            selected = draftCard.notesPosition == NotesPosition.BELOW_QR,
                            onClick = {
                                onDraftChange { it.copy(notesPosition = NotesPosition.BELOW_QR) }
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.editor_notes_position_below),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.ArrowDownward,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("notes_position_below"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                // Actions
                PrimaryActionButton(
                    text = stringResource(R.string.editor_generate_qr),
                    icon = Icons.Outlined.QrCode2,
                    enabled = !isBusy,
                    onClick = onGenerateQrClick,
                    modifier = Modifier.testTag("generate_qr_button")
                )

                SecondaryActionButton(
                    text = stringResource(R.string.editor_save_data),
                    icon = Icons.Outlined.Save,
                    enabled = !isBusy,
                    onClick = onSaveOnlyClick,
                    modifier = Modifier.testTag("save_card_button")
                )

                if (hasSavedCard) {
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("delete_card_button"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        Text(
                            text = stringResource(R.string.editor_delete_card),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
