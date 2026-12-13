package dev.tedbin.vetra.feature.vault

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val CARD_FRONT_PHOTO_ATTACHMENT = "vetra_card_front.jpg"
internal const val ID1_CARD_ASPECT_RATIO = 1.586f
internal const val CARD_PHOTO_MAX_LONG_EDGE_PX = 1200

internal data class CardCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

internal data class CardOutputSize(
    val width: Int,
    val height: Int,
)

internal fun computeId1CropRect(
    srcWidth: Int,
    srcHeight: Int,
    zoom: Float = 1f,
    panXFraction: Float = 0f,
    panYFraction: Float = 0f,
    targetAspect: Float = ID1_CARD_ASPECT_RATIO,
): CardCropRect {
    require(srcWidth > 0 && srcHeight > 0) { "Source dimensions must be positive" }
    val clampedZoom = zoom.coerceIn(1f, 4f)
    val srcAspect = srcWidth.toFloat() / srcHeight.toFloat()
    val baseW: Float
    val baseH: Float
    if (srcAspect >= targetAspect) {
        baseH = srcHeight.toFloat()
        baseW = baseH * targetAspect
    } else {
        baseW = srcWidth.toFloat()
        baseH = baseW / targetAspect
    }
    val cropW = (baseW / clampedZoom).roundToInt().coerceIn(1, srcWidth)
    val cropH = (baseH / clampedZoom).roundToInt().coerceIn(1, srcHeight)
    val maxLeft = (srcWidth - cropW).coerceAtLeast(0)
    val maxTop = (srcHeight - cropH).coerceAtLeast(0)
    val centerLeft = maxLeft / 2f
    val centerTop = maxTop / 2f
    val left = (centerLeft - panXFraction.coerceIn(-1f, 1f) * centerLeft)
        .roundToInt()
        .coerceIn(0, maxLeft)
    val top = (centerTop - panYFraction.coerceIn(-1f, 1f) * centerTop)
        .roundToInt()
        .coerceIn(0, maxTop)
    return CardCropRect(left = left, top = top, width = cropW, height = cropH)
}

internal fun computeDownsampledSize(
    width: Int,
    height: Int,
    maxLongEdge: Int = CARD_PHOTO_MAX_LONG_EDGE_PX,
): CardOutputSize {
    require(width > 0 && height > 0) { "Dimensions must be positive" }
    val longEdge = max(width, height)
    if (longEdge <= maxLongEdge) return CardOutputSize(width = width, height = height)
    val scale = maxLongEdge.toFloat() / longEdge.toFloat()
    val outW = (width * scale).roundToInt().coerceAtLeast(1)
    val outH = (height * scale).roundToInt().coerceAtLeast(1)
    return CardOutputSize(width = outW, height = outH)
}

internal fun decodeDownsampledBitmapFromUri(
    contentResolver: ContentResolver,
    uri: Uri,
    maxEdgePx: Int = CARD_PHOTO_MAX_LONG_EDGE_PX * 2,
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    } ?: return null
    val rawW = bounds.outWidth
    val rawH = bounds.outHeight
    if (rawW <= 0 || rawH <= 0) return null

    var sampleSize = 1
    while (max(rawW / sampleSize, rawH / sampleSize) > maxEdgePx) {
        sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
    }
}

internal fun cropAndCompressCardPhotoJpeg(
    source: Bitmap,
    zoom: Float,
    panXFraction: Float,
    panYFraction: Float,
    quality: Int = 86,
): ByteArray {
    val rect = computeId1CropRect(
        srcWidth = source.width,
        srcHeight = source.height,
        zoom = zoom,
        panXFraction = panXFraction,
        panYFraction = panYFraction,
    )
    val cropped = Bitmap.createBitmap(source, rect.left, rect.top, rect.width, rect.height)
    val targetSize = computeDownsampledSize(cropped.width, cropped.height)
    val scaled = if (targetSize.width != cropped.width || targetSize.height != cropped.height) {
        Bitmap.createScaledBitmap(cropped, targetSize.width, targetSize.height, true)
    } else {
        cropped
    }
    val out = ByteArrayOutputStream()
    return try {
        scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 95), out)
        out.toByteArray()
    } finally {
        if (scaled !== cropped) scaled.recycle()
        if (cropped !== source) cropped.recycle()
    }
}

internal fun writeAttachmentBytesViaPipe(
    handle: VaultHandle,
    entryUuid: String,
    attachmentName: String,
    bytes: ByteArray,
) {
    val pipe = ParcelFileDescriptor.createPipe()
    val readEnd = pipe[0]
    val writeEnd = pipe[1]
    var writerError: Throwable? = null
    val writer = Thread {
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { os ->
                os.write(bytes)
                os.flush()
            }
        } catch (t: Throwable) {
            writerError = t
        }
    }
    writer.start()
    try {
        handle.putAttachmentFromFd(entryUuid, attachmentName, readEnd.fd)
    } finally {
        runCatching { readEnd.close() }
        writer.join(5_000L)
    }
    writerError?.let { throw it }
}

internal fun readAttachmentBytesViaPipe(
    handle: VaultHandle,
    entryUuid: String,
    attachmentName: String,
    maxBytes: Int = 4 * 1024 * 1024,
): ByteArray? {
    val pipe = ParcelFileDescriptor.createPipe()
    val readEnd = pipe[0]
    val writeEnd = pipe[1]
    val buffer = ByteArrayOutputStream()
    var readerError: Throwable? = null
    val reader = Thread {
        try {
            ParcelFileDescriptor.AutoCloseInputStream(readEnd).use { ins ->
                val chunk = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = ins.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IllegalStateException("Card photo exceeds maximum size")
                    }
                    buffer.write(chunk, 0, read)
                }
            }
        } catch (t: Throwable) {
            readerError = t
        }
    }
    reader.start()
    return try {
        handle.readAttachmentToFd(entryUuid, attachmentName, writeEnd.fd)
        runCatching { writeEnd.close() }
        reader.join(5_000L)
        if (readerError != null) null else buffer.toByteArray().takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        runCatching { writeEnd.close() }
        reader.join(2_000L)
        null
    }
}

@Composable
internal fun CardPhotoBackgroundLayer(
    photoBytes: ByteArray?,
    isScreenRecordingActive: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isScreenRecordingActive || photoBytes == null || photoBytes.isEmpty()) return
    val imageBitmap = remember(photoBytes) {
        runCatching {
            BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)?.asImageBitmap()
        }.getOrNull()
    } ?: return

    Box(modifier = modifier.fillMaxSize()) {
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.42f),
                            Color.Black.copy(alpha = 0.25f),
                            Color.Black.copy(alpha = 0.62f),
                        ),
                    ),
                ),
        )
    }
}

@Composable
internal fun CardPhotoCropDialog(
    imageUri: Uri,
    onDismiss: () -> Unit,
    onCroppedJpegReady: (ByteArray) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var decodedBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(imageUri) { mutableStateOf(true) }
    var loadFailed by remember(imageUri) { mutableStateOf(false) }
    var isSaving by remember(imageUri) { mutableStateOf(false) }
    var zoom by remember(imageUri) { mutableFloatStateOf(1f) }
    var panX by remember(imageUri) { mutableFloatStateOf(0f) }
    var panY by remember(imageUri) { mutableFloatStateOf(0f) }

    LaunchedEffect(imageUri) {
        isLoading = true
        loadFailed = false
        val bmp = withContext(Dispatchers.IO) {
            runCatching { decodeDownsampledBitmapFromUri(context.contentResolver, imageUri) }.getOrNull()
        }
        decodedBitmap = bmp
        loadFailed = bmp == null
        isLoading = false
    }

    VetraDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = stringResource(R.string.card_crop_title),
        icon = VetraActionIcons.CreditCard,
        confirmButton = {
            Button(
                enabled = decodedBitmap != null && !isSaving,
                onClick = {
                    val bmp = decodedBitmap ?: return@Button
                    isSaving = true
                    scope.launch {
                        val bytes = withContext(Dispatchers.Default) {
                            cropAndCompressCardPhotoJpeg(bmp, zoom = zoom, panXFraction = panX, panYFraction = panY)
                        }
                        isSaving = false
                        onCroppedJpegReady(bytes)
                    }
                },
            ) { Text(stringResource(R.string.card_crop_save)) }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) {
                Text(stringResource(R.string.group_cancel))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.card_crop_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ID1_CARD_ASPECT_RATIO)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isLoading -> CircularProgressIndicator()
                    loadFailed || decodedBitmap == null -> Text(
                        text = stringResource(R.string.card_crop_load_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                    else -> {
                        val bmp = decodedBitmap!!
                        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTransformGestures { _, pan, gestureZoom, _ ->
                                        zoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                        val divisor = max(1f, min(size.width, size.height).toFloat())
                                        panX = (panX + pan.x / divisor).coerceIn(-1f, 1f)
                                        panY = (panY + pan.y / divisor).coerceIn(-1f, 1f)
                                    }
                                }
                                .graphicsLayer(
                                    scaleX = zoom,
                                    scaleY = zoom,
                                    translationX = panX * 120f,
                                    translationY = panY * 80f,
                                ),
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 1.5.dp.toPx()
                            drawRect(
                                color = Color.White.copy(alpha = 0.85f),
                                topLeft = Offset(stroke, stroke),
                                size = Size(size.width - stroke * 2f, size.height - stroke * 2f),
                                style = Stroke(width = stroke),
                            )
                        }
                    }
                }
            }

            if (decodedBitmap != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.card_crop_zoom),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    OutlinedButton(
                        enabled = !isSaving,
                        onClick = {
                            zoom = 1f
                            panX = 0f
                            panY = 0f
                        },
                    ) { Text(stringResource(R.string.card_crop_reset)) }
                }
                Slider(
                    value = zoom,
                    onValueChange = { zoom = it },
                    valueRange = 1f..4f,
                    enabled = !isSaving,
                )
            }
        }
    }
}
