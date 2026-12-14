package dev.tedbin.vetra.feature.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 100% offline CameraX + ZXing QR code viewfinder with translucent scrim cutout,
 * precision corner guide brackets, animated scan laser line (respecting reduced motion),
 * and 48dp floating torch & optional gallery picker controls.
 */
@Composable
internal fun OfflineQrCameraPreview(
    modifier: Modifier = Modifier,
    isPaused: Boolean = false,
    onPickImage: (() -> Unit)? = null,
    onQrDecoded: (CharArray) -> Unit,
    onCameraError: (String) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = isVetraReducedMotionEnabled
    val latestIsPaused by rememberUpdatedState(isPaused)
    val latestOnQrDecoded by rememberUpdatedState(onQrDecoded)
    val latestOnCameraError by rememberUpdatedState(onCameraError)
    val disposed = remember { AtomicBoolean(false) }
    val boundProvider = remember { AtomicReference<ProcessCameraProvider?>(null) }
    val boundCamera = remember { AtomicReference<Camera?>(null) }
    val lastEmit = remember { AtomicReference<Pair<Int, Long>?>(null) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember { createQrReader() }
    var hasFlash by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            runCatching { boundCamera.getAndSet(null)?.cameraControl?.enableTorch(false) }
            runCatching { boundProvider.getAndSet(null)?.unbindAll() }
            analyzerExecutor.shutdown()
        }
    }

    val laserFraction = if (reducedMotion || isPaused) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "qr_scan_laser")
        val animated by transition.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "qr_laser_y",
        )
        animated
    }

    val frameColor = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener(
                    {
                        if (disposed.get()) return@addListener
                        runCatching {
                            val cameraProvider = providerFuture.get()
                            if (disposed.get()) return@addListener
                            boundProvider.set(cameraProvider)
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val resolutionSelector = ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(1280, 720),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                    ),
                                )
                                .build()
                            val analysis = ImageAnalysis.Builder()
                                .setResolutionSelector(resolutionSelector)
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { imageAnalysis ->
                                    imageAnalysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                                        try {
                                            if (disposed.get() || latestIsPaused) return@setAnalyzer
                                            val decoded = decodeYuvImage(imageProxy, reader) ?: return@setAnalyzer
                                            val now = SystemClock.elapsedRealtime()
                                            val hash = decoded.hashCode()
                                            val prev = lastEmit.get()
                                            if (prev != null && prev.first == hash && now - prev.second < 2_500L) {
                                                return@setAnalyzer
                                            }
                                            lastEmit.set(hash to now)
                                            val chars = decoded.toCharArray()
                                            ContextCompat.getMainExecutor(ctx).execute {
                                                if (!disposed.get()) {
                                                    latestOnQrDecoded(chars)
                                                } else {
                                                    chars.fill('\u0000')
                                                }
                                            }
                                        } finally {
                                            imageProxy.close()
                                        }
                                    }
                                }
                            cameraProvider.unbindAll()
                            val cam = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                            boundCamera.set(cam)
                            hasFlash = cam.cameraInfo.hasFlashUnit()
                        }.onFailure { err ->
                            if (!disposed.get()) {
                                latestOnCameraError(err.message ?: ctx.getString(R.string.qr_camera_unavailable))
                            }
                        }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )
                previewView
            },
        )

        // Translucent scrim with clear rounded viewfinder cutout, precision corner brackets & scan laser
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            val side = minOf(size.width, size.height) * 0.68f
            val left = (size.width - side) / 2f
            val top = (size.height - side) / 2f
            val right = left + side
            val bottom = top + side
            val cornerPx = 20.dp.toPx()
            val bracketLen = 26.dp.toPx()
            val bracketStroke = 3.5.dp.toPx()

            drawRect(color = Color.Black.copy(alpha = 0.58f))
            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = ComposeSize(side, side),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
                blendMode = BlendMode.Clear,
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f),
                topLeft = Offset(left, top),
                size = ComposeSize(side, side),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
                style = Stroke(width = 1.dp.toPx()),
            )
            // Four corner guide brackets
            drawLine(frameColor, Offset(left, top + bracketLen), Offset(left, top + cornerPx * 0.4f), bracketStroke, StrokeCap.Round)
            drawLine(frameColor, Offset(left + cornerPx * 0.4f, top), Offset(left + bracketLen, top), bracketStroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right - bracketLen, top), Offset(right - cornerPx * 0.4f, top), bracketStroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right, top + cornerPx * 0.4f), Offset(right, top + bracketLen), bracketStroke, StrokeCap.Round)
            drawLine(frameColor, Offset(left, bottom - bracketLen), Offset(left, bottom - cornerPx * 0.4f), bracketStroke, StrokeCap.Round)
            drawLine(frameColor, Offset(left + cornerPx * 0.4f, bottom), Offset(left + bracketLen, bottom), bracketStroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right - bracketLen, bottom), Offset(right - cornerPx * 0.4f, bottom), bracketStroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right, bottom - cornerPx * 0.4f), Offset(right, bottom - bracketLen), bracketStroke, StrokeCap.Round)

            // Animated horizontal scan laser line inside cutout
            val laserY = top + side * laserFraction
            val inset = 14.dp.toPx()
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, frameColor, Color.Transparent),
                    startX = left + inset,
                    endX = right - inset,
                ),
                start = Offset(left + inset, laserY),
                end = Offset(right - inset, laserY),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onPickImage != null) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.28f)),
                ) {
                    IconButton(
                        enabled = !isPaused,
                        onClick = onPickImage,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = VetraActionIcons.Upload,
                            contentDescription = stringResource(R.string.qr_pick_image),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            if (hasFlash) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.28f)),
                ) {
                    IconButton(
                        onClick = {
                            val next = !torchEnabled
                            torchEnabled = next
                            runCatching { boundCamera.get()?.cameraControl?.enableTorch(next) }
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) VetraExtraIcons.FlashOn else VetraExtraIcons.FlashOff,
                            contentDescription = stringResource(R.string.qr_torch_toggle),
                            tint = if (torchEnabled) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Decodes a QR code offline from a user-selected gallery image URI using bounded
 * downsampling (`<= 1600px` longest edge) to prevent OOM on high-resolution photos.
 */
internal fun decodeQrFromImageUri(context: Context, uri: Uri): CharArray? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    val rawW = bounds.outWidth
    val rawH = bounds.outHeight
    if (rawW <= 0 || rawH <= 0) {
        null
    } else {
        var sampleSize = 1
        while (maxOf(rawW / sampleSize, rawH / sampleSize) > 1600) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
        if (bitmap == null) {
            null
        } else {
            try {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                val source = RGBLuminanceSource(w, h, pixels)
                val binary = BinaryBitmap(HybridBinarizer(source))
                createQrReader().decodeWithState(binary).text?.toCharArray()
            } finally {
                bitmap.recycle()
            }
        }
    }
} catch (_: Throwable) {
    null
}

private fun createQrReader(): MultiFormatReader = MultiFormatReader().apply {
    setHints(
        mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.TRY_HARDER to true,
        ),
    )
}

private fun decodeYuvImage(image: ImageProxy, reader: MultiFormatReader): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null
    return try {
        val buffer = plane.buffer
        buffer.rewind()
        val rowStride = plane.rowStride
        val yBytes = ByteArray(width * height)
        if (rowStride == width) {
            if (buffer.remaining() < yBytes.size) return null
            buffer.get(yBytes, 0, yBytes.size)
        } else {
            val rowBuf = ByteArray(rowStride)
            for (row in 0 until height) {
                val toRead = minOf(rowStride, buffer.remaining())
                if (toRead < width) return null
                buffer.get(rowBuf, 0, toRead)
                System.arraycopy(rowBuf, 0, yBytes, row * width, width)
            }
        }
        val source = PlanarYUVLuminanceSource(yBytes, width, height, 0, 0, width, height, false)
        val binary = BinaryBitmap(HybridBinarizer(source))
        reader.decodeWithState(binary).text
    } catch (_: Exception) {
        null
    } finally {
        reader.reset()
    }
}
