package dev.tedbin.vetra.feature.vault

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 100% offline QR / OTP URI import sheet supporting live CameraX scanning,
 * gallery QR image decoding, and secure manual URI paste.
 */
@Composable
fun QrScannerSheet(
    isScreenRecordingActive: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onSubmitUri: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uriState = remember { TextFieldState() }
    var useCameraMode by remember { mutableStateOf(true) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var localError by remember { mutableStateOf<String?>(null) }
    val emptyErrorText = stringResource(R.string.qr_error_empty)
    val imageDecodeErrorText = stringResource(R.string.qr_image_not_found)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) { decodeQrFromImageUri(context, uri) }
            if (decoded.isNullOrBlank()) {
                localError = imageDecodeErrorText
            } else {
                localError = null
                onSubmitUri(decoded.toCharArray())
            }
        }
    }

    LaunchedEffect(useCameraMode) {
        if (useCameraMode && !hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    VetraSheet(onDismissRequest = {
        uriState.clearText()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(VetraIcons.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.qr_sheet_title), style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = stringResource(R.string.qr_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = useCameraMode,
                    onClick = { useCameraMode = true; localError = null },
                    label = { Text(stringResource(R.string.qr_mode_camera)) },
                )
                FilterChip(
                    selected = !useCameraMode,
                    onClick = { useCameraMode = false; localError = null },
                    label = { Text(stringResource(R.string.qr_mode_manual)) },
                )
            }

            if (useCameraMode) {
                if (hasCameraPermission) {
                    OfflineQrCameraPreview(
                        onQrDecoded = { text ->
                            localError = null
                            onSubmitUri(text.toCharArray())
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
                            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                Text(stringResource(R.string.qr_camera_grant))
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { imagePickerLauncher.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.qr_pick_image))
                }
            } else {
                VetraSecurePasswordField(
                    state = uriState,
                    label = stringResource(R.string.qr_uri_label),
                    isScreenRecordingActive = isScreenRecordingActive,
                    revealLabel = stringResource(R.string.detail_reveal),
                    hideLabel = stringResource(R.string.detail_hide),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            uriState.clearText()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.edit_cancel))
                    }
                    Button(
                        onClick = {
                            val seq = uriState.text
                            if (seq.isBlank()) {
                                localError = emptyErrorText
                                return@Button
                            }
                            localError = null
                            val chars = seq.toZeroizableCharArray()
                            uriState.clearText()
                            onSubmitUri(chars)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.qr_import_action))
                    }
                }
            }

            (localError ?: errorMessage)?.let { err ->
                Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            statusMessage?.let { msg ->
                Text(text = msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
