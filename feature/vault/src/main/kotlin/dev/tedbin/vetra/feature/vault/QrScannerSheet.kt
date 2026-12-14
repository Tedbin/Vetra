package dev.tedbin.vetra.feature.vault

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.WindowInsets

/**
 * 100% offline QR / OTP URI import sheet supporting immersive CameraX scanning,
 * gallery QR image decoding, batch migration preview, and secure manual URI paste.
 */
@Composable
fun QrScannerSheet(
    isScreenRecordingActive: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    isBusy: Boolean = false,
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    onSubmitUri: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    VetraSheet(onDismissRequest = onDismiss) {
        OfflineQrScannerContent(
            isScreenRecordingActive = isScreenRecordingActive,
            statusMessage = statusMessage,
            errorMessage = errorMessage,
            isBusy = isBusy,
            viewfinderHeightDp = 340,
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onSubmitUri = onSubmitUri,
            onDismiss = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
}

/**
 * Full-screen standalone 100% offline QR scanner route for `ScannerKey`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineQrScannerScreen(
    isScreenRecordingActive: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    isBusy: Boolean = false,
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    onSubmitUri: (CharArray) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(VetraIcons.Back, contentDescription = stringResource(R.string.detail_back))
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.qr_sheet_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        },
    ) { innerPadding ->
        OfflineQrScannerContent(
            isScreenRecordingActive = isScreenRecordingActive,
            statusMessage = statusMessage,
            errorMessage = errorMessage,
            isBusy = isBusy,
            viewfinderHeightDp = 420,
            showHeaderRow = false,
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onSubmitUri = onSubmitUri,
            onDismiss = onBackClick,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun OfflineQrScannerContent(
    isScreenRecordingActive: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    isBusy: Boolean,
    viewfinderHeightDp: Int,
    onBeforeLaunchExternalPicker: () -> Unit,
    onExternalPickerLaunchFailed: () -> Unit,
    onSubmitUri: (CharArray) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    showHeaderRow: Boolean = true,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberVetraHaptics()
    val scope = rememberCoroutineScope()
    val uriState = remember { TextFieldState() }
    var useCameraMode by remember { mutableStateOf(true) }
    var pendingMigrationChars by remember { mutableStateOf<CharArray?>(null) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var localError by remember { mutableStateOf<String?>(null) }
    val emptyErrorText = stringResource(R.string.qr_error_empty)
    val imageDecodeErrorText = stringResource(R.string.qr_image_not_found)

    fun clearPendingMigration() {
        pendingMigrationChars?.fill('\u0000')
        pendingMigrationChars = null
    }

    fun handleDecodedUri(chars: CharArray) {
        val prefix = String(chars, 0, minOf(chars.size, 24)).trimStart()
        if (prefix.startsWith("otpauth-migration://", ignoreCase = true)) {
            clearPendingMigration()
            pendingMigrationChars = chars
            haptics.confirm()
        } else {
            haptics.confirm()
            onSubmitUri(chars)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            uriState.clearText()
            clearPendingMigration()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null || isBusy) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) { decodeQrFromImageUri(context, uri) }
            if (decoded == null || decoded.all { it.isWhitespace() }) {
                decoded?.fill('\u0000')
                localError = imageDecodeErrorText
            } else {
                localError = null
                handleDecodedUri(decoded)
            }
        }
    }

    val launchGalleryPicker = {
        onBeforeLaunchExternalPicker()
        runCatching { imagePickerLauncher.launch("image/*") }
            .onFailure { onExternalPickerLaunchFailed() }
        Unit
    }

    LaunchedEffect(useCameraMode) {
        if (useCameraMode && !hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showHeaderRow) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(VetraIcons.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.qr_sheet_title), style = MaterialTheme.typography.titleLarge)
            }
        }
        Text(
            text = stringResource(R.string.qr_sheet_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val pending = pendingMigrationChars
        if (pending != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.qr_batch_preview_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.qr_batch_preview_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { clearPendingMigration() },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.edit_cancel)) }
                        Button(
                            enabled = !isBusy,
                            onClick = {
                                val copy = pending.copyOf()
                                clearPendingMigration()
                                onSubmitUri(copy)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.qr_import_action)) }
                    }
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = useCameraMode,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { useCameraMode = true; localError = null },
                    label = { Text(stringResource(R.string.qr_mode_camera)) },
                )
                FilterChip(
                    selected = !useCameraMode,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = { useCameraMode = false; localError = null },
                    label = { Text(stringResource(R.string.qr_mode_manual)) },
                )
            }

            if (useCameraMode) {
                if (hasCameraPermission) {
                    OfflineQrCameraPreview(
                        modifier = Modifier.fillMaxWidth().height(viewfinderHeightDp.dp),
                        isPaused = isBusy,
                        onPickImage = launchGalleryPicker,
                        onQrDecoded = { chars ->
                            if (isBusy) {
                                chars.fill('\u0000')
                            } else {
                                localError = null
                                handleDecodedUri(chars)
                            }
                        },
                        onCameraError = { err -> localError = err },
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.qr_camera_permission_rationale),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                modifier = Modifier.heightIn(min = 48.dp),
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            ) {
                                Text(stringResource(R.string.qr_camera_grant))
                            }
                        }
                    }
                }
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = launchGalleryPicker,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.qr_pick_image))
                }
            } else {
                VetraSecurePasswordField(
                    state = uriState,
                    label = stringResource(R.string.qr_uri_label),
                    enabled = !isBusy,
                    isScreenRecordingActive = isScreenRecordingActive,
                    revealLabel = stringResource(R.string.detail_reveal),
                    hideLabel = stringResource(R.string.detail_hide),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            uriState.clearText()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.edit_cancel))
                    }
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            val seq = uriState.text
                            if (seq.isBlank()) {
                                localError = emptyErrorText
                                return@Button
                            }
                            localError = null
                            val chars = seq.toZeroizableCharArray()
                            uriState.clearText()
                            handleDecodedUri(chars)
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.qr_import_action))
                    }
                }
            }
        }

        (localError ?: errorMessage)?.let { err ->
            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        statusMessage?.let { msg ->
            Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}
