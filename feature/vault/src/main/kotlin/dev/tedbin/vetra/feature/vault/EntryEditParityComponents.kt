package dev.tedbin.vetra.feature.vault

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableLongStateOf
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
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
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
        digits = uri.getQueryParameter("digits")?.toIntOrNull()?.coerceIn(6, 8) ?: 6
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

/**
 * Inline live TOTP preview card inside `EntryEditScreen`'s TOTP editor block.
 */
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.edit_totp_live_preview_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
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
            MonicaM3eProgressIndicator(
                progress = progress,
                isWarning = expiringSoon,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Monica `AttachmentsEditSection` inside `EntryEditScreen`.
 */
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = VetraExtraIcons.Attachment,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "${stringResource(R.string.edit_attachments_section_title)} (${attachments.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (onAddAttachment != null) {
                    TextButton(
                        enabled = enabled,
                        onClick = onAddAttachment,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(VetraIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(stringResource(R.string.edit_attachments_add), modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (attachments.isEmpty()) {
                    Text(
                        text = stringResource(R.string.edit_attachments_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    attachments.forEach { att ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = VetraExtraIcons.Attachment,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = att.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = formatByteSize(att.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            if (onRemoveAttachment != null) {
                                IconButton(
                                    enabled = enabled,
                                    onClick = { onRemoveAttachment(att.name) },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = VetraActionIcons.Delete,
                                        contentDescription = stringResource(R.string.detail_delete),
                                        tint = scheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Markdown formatting toolbar (`B`, `I`, `#`, `•`, `☐`, `</>`) for Note editing.
 */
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        actions.forEach { (glyph, descRes, snippet) ->
            val desc = stringResource(descRes)
            FilledTonalButton(
                enabled = enabled,
                onClick = {
                    val next = if (notes.isEmpty() && snippet.startsWith("\n")) {
                        snippet.removePrefix("\n")
                    } else {
                        notes + snippet
                    }
                    onNotesChange(next)
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .semantics {
                        contentDescription = desc
                        role = Role.Button
                    },
            ) {
                Text(
                    text = glyph,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
