package dev.tedbin.vetra.feature.vault

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox

@Composable
internal fun WalletDualPhotoPickerSection(
    sectionTitle: String,
    frontPhotoBytes: ByteArray?,
    backPhotoBytes: ByteArray?,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
    onPickFrontPhoto: (() -> Unit)?,
    onPickBackPhoto: (() -> Unit)?,
    onRemoveFrontPhoto: (() -> Unit)? = null,
    onRemoveBackPhoto: (() -> Unit)? = null,
) {
    if (onPickFrontPhoto == null && onPickBackPhoto == null &&
        frontPhotoBytes == null && backPhotoBytes == null
    ) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = sectionTitle,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WalletDualPhotoPickerColumn(
                label = stringResource(R.string.wallet_photo_front),
                addLabel = stringResource(R.string.wallet_photo_add_front),
                photoBytes = frontPhotoBytes,
                enabled = enabled,
                isScreenRecordingActive = isScreenRecordingActive,
                onPick = onPickFrontPhoto,
                onRemove = onRemoveFrontPhoto,
                modifier = Modifier.weight(1f),
            )
            WalletDualPhotoPickerColumn(
                label = stringResource(R.string.wallet_photo_back),
                addLabel = stringResource(R.string.wallet_photo_add_back),
                photoBytes = backPhotoBytes,
                enabled = enabled,
                isScreenRecordingActive = isScreenRecordingActive,
                onPick = onPickBackPhoto,
                onRemove = onRemoveBackPhoto,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WalletDualPhotoPickerColumn(
    label: String,
    addLabel: String,
    photoBytes: ByteArray?,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
    onPick: (() -> Unit)?,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val hasPhoto = photoBytes != null && photoBytes.isNotEmpty()
    val decoded = remember(photoBytes) {
        if (!hasPhoto) null
        else runCatching { BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)?.asImageBitmap() }.getOrNull()
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = WALLET_PHOTO_THUMB_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().aspectRatio(WALLET_PHOTO_THUMB_ASPECT),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    isScreenRecordingActive && hasPhoto -> {
                        VetraMaskedSecretBox(
                            accessibilityDescription = stringResource(R.string.wallet_photo_viewer_protected),
                            modifier = Modifier.padding(6.dp),
                        )
                    }
                    decoded != null -> {
                        Image(
                            bitmap = decoded,
                            contentDescription = label,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        if (onPick != null) {
            OutlinedButton(
                enabled = enabled,
                onClick = onPick,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = if (hasPhoto) VetraActionIcons.Edit else VetraIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (hasPhoto) stringResource(R.string.wallet_photo_replace) else addLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        if (hasPhoto && onRemove != null) {
            TextButton(
                enabled = enabled,
                onClick = onRemove,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = VetraActionIcons.Delete,
                    contentDescription = stringResource(R.string.wallet_photo_remove),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.wallet_photo_remove),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}
