package dev.tedbin.vetra.feature.vault

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.MonicaM3eProgressIndicator
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.model.AttachmentMeta
import kotlinx.coroutines.delay
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

internal data class InlineTotpPreviewData(
    val code: String,
    val remainingSec: Int,
    val periodSec: Int,
)

internal enum class OtpUriType(val host: String) { TOTP("totp"), STEAM("steam") }

internal data class OtpUriParams(
    val type: OtpUriType = OtpUriType.TOTP,
    val secret: String = "",
    val issuer: String = "",
    val label: String = "",
    val period: Int = 30,
    val digits: Int = 6,
    val algorithm: String = "SHA1",
)

internal fun parseOtpAuthParams(rawInput: String): OtpUriParams {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return OtpUriParams()
    if (!trimmed.startsWith("otpauth://", ignoreCase = true)) {
        return OtpUriParams(secret = trimmed.replace(" ", "").replace("-", "").uppercase())
    }
    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return OtpUriParams()
    val type = if (uri.host.equals("steam", ignoreCase = true)) OtpUriType.STEAM else OtpUriType.TOTP
    val secret = uri.getQueryParameter("secret")?.trim().orEmpty().uppercase()
    val issuer = uri.getQueryParameter("issuer")?.trim().orEmpty()
    val label = uri.path?.removePrefix("/")?.trim().orEmpty()
    val period = uri.getQueryParameter("period")?.toIntOrNull()?.takeIf { it in listOf(30, 60) } ?: 30
    val defaultDigits = if (type == OtpUriType.STEAM) 5 else 6
    val digits = uri.getQueryParameter("digits")?.toIntOrNull()?.takeIf { it in listOf(5, 6, 8) } ?: defaultDigits
    val algorithm = uri.getQueryParameter("algorithm")?.uppercase()?.takeIf { it in listOf("SHA1", "SHA256", "SHA512") } ?: "SHA1"
    return OtpUriParams(type = type, secret = secret, issuer = issuer, label = label, period = period, digits = digits, algorithm = algorithm)
}

internal fun buildOtpAuthUri(params: OtpUriParams, fallbackLabel: String = "Vetra"): String {
    val cleanSecret = params.secret.trim().replace(" ", "").replace("-", "").uppercase()
    val resolvedLabel = params.label.ifBlank { fallbackLabel.ifBlank { "Vetra" } }
    val builder = Uri.Builder()
        .scheme("otpauth")
        .authority(params.type.host)
        .appendPath(resolvedLabel)
        .appendQueryParameter("secret", cleanSecret)
        .appendQueryParameter("algorithm", params.algorithm)
        .appendQueryParameter("digits", params.digits.toString())
        .appendQueryParameter("period", params.period.toString())
    if (params.issuer.isNotBlank()) {
        builder.appendQueryParameter("issuer", params.issuer.trim())
    }
    return builder.build().toString()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryEditOtpParamsDialog(
    initialRawInput: String,
    fallbackLabel: String,
    onApplyUri: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val parsed = remember(initialRawInput) { parseOtpAuthParams(initialRawInput) }
    var type by remember(parsed) { mutableStateOf(parsed.type) }
    var period by remember(parsed) { mutableIntStateOf(parsed.period) }
    var digits by remember(parsed) { mutableIntStateOf(parsed.digits) }
    var algorithm by remember(parsed) { mutableStateOf(parsed.algorithm) }
    val hasSecret = parsed.secret.length >= 8

    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.edit_otp_params_title),
        icon = VetraActionIcons.Tune,
        confirmButton = {
            Button(
                enabled = hasSecret,
                onClick = {
                    val uri = buildOtpAuthUri(
                        params = parsed.copy(type = type, period = period, digits = digits, algorithm = algorithm),
                        fallbackLabel = fallbackLabel,
                    )
                    onApplyUri(uri)
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.edit_otp_params_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.edit_cancel))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!hasSecret) {
                Text(
                    text = stringResource(R.string.edit_otp_params_need_secret),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(stringResource(R.string.edit_otp_type_label), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VetraFilterPill(
                    label = stringResource(R.string.edit_otp_type_totp),
                    selected = type == OtpUriType.TOTP,
                    onClick = { type = OtpUriType.TOTP; if (digits == 5) digits = 6 },
                )
                VetraFilterPill(
                    label = stringResource(R.string.edit_otp_type_steam),
                    selected = type == OtpUriType.STEAM,
                    onClick = { type = OtpUriType.STEAM; digits = 5; period = 30; algorithm = "SHA1" },
                )
            }
            Text(stringResource(R.string.edit_otp_period_label), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30, 60).forEach { sec ->
                    VetraFilterPill(
                        label = stringResource(R.string.edit_otp_period_seconds, sec),
                        selected = period == sec,
                        onClick = { period = sec },
                    )
                }
            }
            Text(stringResource(R.string.edit_otp_digits_label), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 6, 8).forEach { count ->
                    VetraFilterPill(
                        label = count.toString(),
                        selected = digits == count,
                        onClick = { digits = count },
                    )
                }
            }
            Text(stringResource(R.string.edit_otp_algorithm_label), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("SHA1", "SHA256", "SHA512").forEach { algo ->
                    VetraFilterPill(
                        label = algo,
                        selected = algorithm == algo,
                        onClick = { algorithm = algo },
                    )
                }
            }
        }
    }
}

internal fun computeInlineTotpPreview(rawInput: String, nowEpochSec: Long): InlineTotpPreviewData? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null
    var secretBase32 = trimmed
    var digits = 6
    var period = 30
    var algorithm = "HmacSHA1"

    if (trimmed.startsWith("otpauth://", ignoreCase = true)) {
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        secretBase32 = uri.getQueryParameter("secret")?.trim().orEmpty()
        digits = uri.getQueryParameter("digits")?.toIntOrNull()?.coerceIn(5, 8)
            ?: if (uri.host.equals("steam", ignoreCase = true)) 5 else 6
        period = uri.getQueryParameter("period")?.toIntOrNull()?.coerceIn(10, 120) ?: 30
        algorithm = when (uri.getQueryParameter("algorithm")?.uppercase()) {
            "SHA256" -> "HmacSHA256"
            "SHA512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }
    }
    val keyBytes = decodeBase32Secret(secretBase32) ?: return null
    if (keyBytes.isEmpty()) return null

    val counter = nowEpochSec / period.toLong()
    val remaining = (period.toLong() - (nowEpochSec % period.toLong())).toInt().coerceIn(1, period)
    val code = runCatching {
        val data = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance(algorithm)
        mac.init(SecretKeySpec(keyBytes, algorithm))
        val hash = mac.doFinal(data)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val mod = 10.0.pow(digits.toDouble()).toInt()
        (binary % mod).toString().padStart(digits, '0')
    }.getOrNull() ?: return null

    return InlineTotpPreviewData(code = code, remainingSec = remaining, periodSec = period)
}

private fun decodeBase32Secret(input: String): ByteArray? {
    val cleaned = input.uppercase().replace(" ", "").replace("-", "").trimEnd('=')
    if (cleaned.length < 8) return null
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    var buffer = 0
    var bitsLeft = 0
    val out = ArrayList<Byte>((cleaned.length * 5) / 8)
    for (ch in cleaned) {
        val idx = alphabet.indexOf(ch)
        if (idx < 0) return null
        buffer = (buffer shl 5) or idx
        bitsLeft += 5
        if (bitsLeft >= 8) {
            out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
            bitsLeft -= 8
        }
    }
    return out.toByteArray()
}

@Composable
internal fun EntryEditTotpLivePreview(
    rawInput: String,
    isScreenRecordingActive: Boolean,
    modifier: Modifier = Modifier,
) {
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    val preview = remember(rawInput, nowSec) { computeInlineTotpPreview(rawInput, nowSec) }
    if (preview == null) return

    LaunchedEffect(rawInput) {
        while (true) {
            delay(1000L)
            nowSec = System.currentTimeMillis() / 1000L
        }
    }

    val expiringSoon = preview.remainingSec <= 5
    val progress = (1f - (preview.remainingSec.toFloat() / preview.periodSec.toFloat())).coerceIn(0f, 1f)
    val scheme = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.edit_totp_live_preview_label), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text(
                    text = stringResource(R.string.edit_totp_live_countdown, preview.remainingSec),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (expiringSoon) scheme.error else scheme.primary,
                )
            }
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(maskText = "••••••")
            } else {
                VetraForceLtr {
                    Text(
                        text = formatOtpCode(preview.code),
                        style = VetraSecretTypography.otpHero,
                        color = if (expiringSoon) scheme.error else scheme.primary,
                    )
                }
            }
            MonicaM3eProgressIndicator(progress = progress, isWarning = expiringSoon, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun AttachmentsEditSection(
    attachments: List<AttachmentMeta>,
    enabled: Boolean,
    onAddAttachment: (() -> Unit)?,
    onRemoveAttachment: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (attachments.isEmpty() && onAddAttachment == null) return
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(VetraExtraIcons.Attachment, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "${stringResource(R.string.edit_attachments_section_title)} (${attachments.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (onAddAttachment != null) {
                    TextButton(enabled = enabled, onClick = onAddAttachment, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(VetraIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(stringResource(R.string.edit_attachments_add), modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            if (attachments.isEmpty()) {
                Text(stringResource(R.string.edit_attachments_empty), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            } else {
                attachments.forEach { att ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Icon(VetraExtraIcons.Attachment, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(att.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatByteSize(att.sizeBytes), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                        if (onRemoveAttachment != null) {
                            IconButton(
                                enabled = enabled,
                                onClick = { onRemoveAttachment(att.name) },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(VetraActionIcons.Delete, contentDescription = stringResource(R.string.detail_delete), tint = scheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NoteMarkdownFormattingToolbar(
    notes: String,
    onNotesChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val actions = listOf(
        Triple("B", R.string.note_toolbar_bold, "**text**"),
        Triple("I", R.string.note_toolbar_italic, "*text*"),
        Triple("#", R.string.note_toolbar_heading, "\n## "),
        Triple("•", R.string.note_toolbar_bullet, "\n- "),
        Triple("☐", R.string.note_toolbar_checklist, "\n- [ ] "),
        Triple("</>", R.string.note_toolbar_code, "`code`"),
    )
    Row(modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        actions.forEach { (glyph, descRes, snippet) ->
            val desc = stringResource(descRes)
            FilledTonalButton(
                enabled = enabled,
                onClick = {
                    val next = if (notes.isEmpty() && snippet.startsWith("\n")) snippet.removePrefix("\n") else notes + snippet
                    onNotesChange(next)
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics { contentDescription = desc; role = Role.Button },
            ) {
                Text(text = glyph, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}
