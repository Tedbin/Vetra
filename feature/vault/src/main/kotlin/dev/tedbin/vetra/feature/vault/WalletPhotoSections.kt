package dev.tedbin.vetra.feature.vault

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.model.AttachmentMeta
import java.util.Locale

internal const val CARD_BACK_PHOTO_ATTACHMENT = "vetra_card_back.jpg"
internal const val DOC_FRONT_PHOTO_ATTACHMENT = "vetra_doc_front.jpg"
internal const val DOC_BACK_PHOTO_ATTACHMENT = "vetra_doc_back.jpg"
internal const val CARD_FACE_MODE_FIELD = "vetra_card_face_mode"

internal const val WALLET_PHOTO_THUMB_ASPECT = 1.6f
internal val WALLET_PHOTO_THUMB_SHAPE = RoundedCornerShape(8.dp)

internal enum class CardFaceDisplayMode(val rawValue: String) {
    ALL("all"),
    CARD_NUMBER_ONLY("card_number_only"),
    HIDDEN("hidden"),
    ;

    companion object {
        fun fromRaw(raw: String?): CardFaceDisplayMode = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "card_number_only", "number_only", "number" -> CARD_NUMBER_ONLY
            "hidden", "none", "hide" -> HIDDEN
            else -> ALL
        }
    }
}

private data class ZoomablePhotoState(
    val title: String,
    val bytes: ByteArray,
)

@Composable
internal fun WalletDualPhotoDetailSection(
    sectionTitle: String,
    frontAttachmentName: String,
    backAttachmentName: String,
    attachments: List<AttachmentMeta>,
    frontPhotoBytes: ByteArray?,
    backPhotoBytes: ByteArray?,
    isScreenRecordingActive: Boolean,
    onImportFrontPhoto: (() -> Unit)? = null,
    onImportBackPhoto: (() -> Unit)? = null,
    onPreviewAttachment: ((String) -> Unit)? = null,
) {
    val hasFrontMeta = remember(attachments, frontAttachmentName) {
        attachments.any { it.name == frontAttachmentName }
    }
    val hasBackMeta = remember(attachments, backAttachmentName) {
        attachments.any { it.name == backAttachmentName }
    }
    val hasFrontBytes = frontPhotoBytes != null && frontPhotoBytes.isNotEmpty()
    val hasBackBytes = backPhotoBytes != null && backPhotoBytes.isNotEmpty()
    val hasAnyContent = hasFrontBytes || hasBackBytes || hasFrontMeta || hasBackMeta ||
        onImportFrontPhoto != null || onImportBackPhoto != null
    if (!hasAnyContent) return

    var zoomState by remember { mutableStateOf<ZoomablePhotoState?>(null) }
    val frontTitle = stringResource(R.string.wallet_photo_front)
    val backTitle = stringResource(R.string.wallet_photo_back)

    WalletDetailSectionCard(
        icon = VetraExtraIcons.Attachment,
        title = sectionTitle,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WalletPhotoThumbnailSlot(
                slotLabel = frontTitle,
                openContentDescription = stringResource(R.string.wallet_photo_front_desc),
                photoBytes = frontPhotoBytes,
                hasAttachmentMeta = hasFrontMeta,
                isScreenRecordingActive = isScreenRecordingActive,
                onClick = {
                    when {
                        hasFrontBytes && !isScreenRecordingActive ->
                            zoomState = ZoomablePhotoState(frontTitle, frontPhotoBytes)
                        hasFrontMeta && onPreviewAttachment != null ->
                            onPreviewAttachment(frontAttachmentName)
                        onImportFrontPhoto != null -> onImportFrontPhoto()
                    }
                },
                modifier = Modifier.weight(1f),
            )
            WalletPhotoThumbnailSlot(
                slotLabel = backTitle,
                openContentDescription = stringResource(R.string.wallet_photo_back_desc),
                photoBytes = backPhotoBytes,
                hasAttachmentMeta = hasBackMeta,
                isScreenRecordingActive = isScreenRecordingActive,
                onClick = {
                    when {
                        hasBackBytes && !isScreenRecordingActive ->
                            zoomState = ZoomablePhotoState(backTitle, backPhotoBytes)
                        hasBackMeta && onPreviewAttachment != null ->
                            onPreviewAttachment(backAttachmentName)
                        onImportBackPhoto != null -> onImportBackPhoto()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    zoomState?.let { active ->
        WalletZoomablePhotoDialog(
            title = active.title,
            photoBytes = active.bytes,
            isScreenRecordingActive = isScreenRecordingActive,
            onDismiss = { zoomState = null },
        )
    }
}

@Composable
private fun WalletPhotoThumbnailSlot(
    slotLabel: String,
    openContentDescription: String,
    photoBytes: ByteArray?,
    hasAttachmentMeta: Boolean,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val decodedBitmap = remember(photoBytes) {
        if (photoBytes == null || photoBytes.isEmpty()) null
        else runCatching { BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)?.asImageBitmap() }.getOrNull()
    }
    val clickableEnabled = !isScreenRecordingActive && (decodedBitmap != null || hasAttachmentMeta)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = slotLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Surface(
            shape = WALLET_PHOTO_THUMB_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(WALLET_PHOTO_THUMB_ASPECT)
                .clip(WALLET_PHOTO_THUMB_SHAPE)
                .semantics { contentDescription = openContentDescription }
                .clickable(enabled = clickableEnabled, role = Role.Button, onClick = onClick),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    isScreenRecordingActive && (decodedBitmap != null || hasAttachmentMeta) -> {
                        VetraMaskedSecretBox(
                            accessibilityDescription = stringResource(R.string.wallet_photo_viewer_protected),
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                    decodedBitmap != null -> {
                        Image(
                            bitmap = decodedBitmap,
                            contentDescription = openContentDescription,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    hasAttachmentMeta -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(8.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.Vault,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.wallet_photo_encrypted_attached),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = stringResource(R.string.wallet_photo_empty_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WalletZoomablePhotoDialog(
    title: String,
    photoBytes: ByteArray,
    isScreenRecordingActive: Boolean,
    onDismiss: () -> Unit,
) {
    val imageBitmap = remember(photoBytes) {
        runCatching { BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)?.asImageBitmap() }.getOrNull()
    }
    var scale by remember(photoBytes) { mutableFloatStateOf(1f) }
    var offsetX by remember(photoBytes) { mutableFloatStateOf(0f) }
    var offsetY by remember(photoBytes) { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            if (isScreenRecordingActive) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.LockClosed,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.wallet_photo_viewer_protected),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                }
            } else if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(photoBytes) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val nextScale = (scale * gestureZoom).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale <= 1.01f) {
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    val maxX = size.width * (nextScale - 1f) / 2f
                                    val maxY = size.height * (nextScale - 1f) / 2f
                                    offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                    offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                                }
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY,
                        ),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.Close,
                        contentDescription = stringResource(R.string.wallet_photo_viewer_close),
                        tint = Color.White,
                    )
                }
            }
            if (!isScreenRecordingActive && imageBitmap != null) {
                Text(
                    text = stringResource(R.string.wallet_photo_zoom_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                )
            }
        }
    }
}
