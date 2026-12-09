package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PersonalCard
import com.example.ui.components.PersonalQrTopBar
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton

@Composable
fun QrDisplayScreen(
    card: PersonalCard?,
    qrBitmap: Bitmap?,
    isBusy: Boolean,
    snackbarHostState: SnackbarHostState,
    onEditClick: () -> Unit,
    onSavePngClick: () -> Unit,
    onShareQrClick: () -> Unit,
    onPrintClick: () -> Unit,
    onBackHomeClick: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            PersonalQrTopBar(
                title = stringResource(R.string.qr_screen_title),
                onBackClick = onBackHomeClick
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (card == null || qrBitmap == null) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 500.dp)
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.qr_empty_state),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    PrimaryActionButton(
                        text = stringResource(R.string.qr_btn_home),
                        icon = Icons.Outlined.Home,
                        onClick = onBackHomeClick
                    )
                }
            } else {
                val imageBitmap = remember(qrBitmap) { qrBitmap.asImageBitmap() }
                val aspectRatio = remember(qrBitmap) {
                    qrBitmap.width.toFloat() / qrBitmap.height.toFloat().coerceAtLeast(1f)
                }

                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Unified QR card preview: displays ONLY the unified rendered QR (+ optional note if present).
                    // Strictly no personal contact fields (name, phone, email, address, job, links) outside QR.
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val cardWidth = minOf(maxWidth, 340.dp).coerceAtLeast(220.dp)
                            Surface(
                                color = Color.White,
                                modifier = Modifier.width(cardWidth)
                            ) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = stringResource(R.string.qr_code_content_desc),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(aspectRatio)
                                        .testTag("qr_code_image"),
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.None
                                )
                            }
                        }
                    }

                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }

                    PrimaryActionButton(
                        text = stringResource(R.string.qr_btn_save_png),
                        icon = Icons.Outlined.Download,
                        enabled = !isBusy,
                        onClick = onSavePngClick,
                        modifier = Modifier.testTag("export_png_button")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SecondaryActionButton(
                            text = stringResource(R.string.qr_btn_share),
                            icon = Icons.Outlined.Share,
                            enabled = !isBusy,
                            onClick = onShareQrClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_qr_button")
                        )

                        SecondaryActionButton(
                            text = stringResource(R.string.qr_btn_print),
                            icon = Icons.Outlined.Print,
                            enabled = !isBusy,
                            onClick = onPrintClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("print_qr_button")
                        )
                    }

                    SecondaryActionButton(
                        text = stringResource(R.string.qr_btn_edit),
                        icon = Icons.Outlined.Edit,
                        onClick = onEditClick,
                        modifier = Modifier.testTag("edit_data_button")
                    )

                    TextButton(
                        onClick = onBackHomeClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("back_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Home,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        Text(
                            text = stringResource(R.string.qr_btn_home),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}
