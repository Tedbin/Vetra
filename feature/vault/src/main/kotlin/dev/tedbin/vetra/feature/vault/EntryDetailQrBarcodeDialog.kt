package dev.tedbin.vetra.feature.vault

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIcons

internal enum class DetailCodeFormat {
    QrCode,
    Code128,
}

@Immutable
internal data class DetailQrPayload(
    val label: String,
    val value: String,
    val preferredFormat: DetailCodeFormat = DetailCodeFormat.QrCode,
)

/**
 * Code 128 supports single-line printable ASCII characters up to a practical scan length of 120.
 */
internal fun canEncodeCode128(text: String): Boolean {
    if (text.isEmpty() || text.length > 120) return false
    return text.all { ch -> ch.code in 0x20..0x7E }
}

internal fun encodeBarcodeBitmap(
    content: String,
    format: DetailCodeFormat,
    widthPx: Int,
    heightPx: Int,
): Bitmap? {
    if (content.isEmpty() || widthPx <= 0 || heightPx <= 0) return null
    if (format == DetailCodeFormat.Code128 && !canEncodeCode128(content)) return null
    return runCatching {
        val zxingFormat = when (format) {
            DetailCodeFormat.QrCode -> BarcodeFormat.QR_CODE
            DetailCodeFormat.Code128 -> BarcodeFormat.CODE_128
        }
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 2,
        )
        val matrix = MultiFormatWriter().encode(content, zxingFormat, widthPx, heightPx, hints)
        val pixels = IntArray(widthPx * heightPx)
        for (y in 0 until heightPx) {
            val rowOffset = y * widthPx
            for (x in 0 until widthPx) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
            }
        }
        Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, widthPx, 0, 0, widthPx, heightPx)
        }
    }.getOrNull()
}

@Composable
internal fun EntryDetailQrBarcodeDialog(
    payload: DetailQrPayload,
    isScreenRecordingActive: Boolean,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(isScreenRecordingActive) {
        if (isScreenRecordingActive) onDismiss()
    }
    if (isScreenRecordingActive) return

    val supportsCode128 = remember(payload.value) { canEncodeCode128(payload.value) }
    var selectedFormat by remember(payload) {
        mutableStateOf(
            if (payload.preferredFormat == DetailCodeFormat.Code128 && supportsCode128) {
                DetailCodeFormat.Code128
            } else {
                DetailCodeFormat.QrCode
            },
        )
    }

    val bitmap = remember(payload.value, selectedFormat) {
        when (selectedFormat) {
            DetailCodeFormat.QrCode -> encodeBarcodeBitmap(
                content = payload.value,
                format = DetailCodeFormat.QrCode,
                widthPx = 640,
                heightPx = 640,
            )
            DetailCodeFormat.Code128 -> encodeBarcodeBitmap(
                content = payload.value,
                format = DetailCodeFormat.Code128,
                widthPx = 840,
                heightPx = 280,
            )
        }
    }

    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.detail_qr_dialog_title, payload.label),
        icon = VetraIcons.QrCode,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.detail_qr_close))
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = selectedFormat == DetailCodeFormat.QrCode,
                    onClick = { selectedFormat = DetailCodeFormat.QrCode },
                    label = { Text(stringResource(R.string.detail_qr_tab_qrcode)) },
                )
                FilterChip(
                    selected = selectedFormat == DetailCodeFormat.Code128,
                    onClick = { selectedFormat = DetailCodeFormat.Code128 },
                    label = { Text(stringResource(R.string.detail_qr_tab_code128)) },
                )
            }

            if (selectedFormat == DetailCodeFormat.Code128 && !supportsCode128) {
                Text(
                    text = stringResource(R.string.detail_qr_code128_unsupported),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                )
            } else if (bitmap != null) {
                // Pure white quiet zone guarantees scan reliability in dark & OLED pure-black themes.
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 0.dp,
                ) {
                    Box(
                        modifier = Modifier.padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val imageModifier = if (selectedFormat == DetailCodeFormat.QrCode) {
                            Modifier.size(220.dp)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        }
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = payload.label,
                            contentScale = ContentScale.Fit,
                            modifier = imageModifier,
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.detail_qr_render_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
