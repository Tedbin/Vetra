package dev.tedbin.vetra.feature.vault

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import java.security.MessageDigest
import java.util.Base64

enum class FacetAppVerificationState {
    VERIFIED,
    SIGNATURE_MISMATCH,
    NOT_INSTALLED,
    UNSIGNED_PACKAGE_ONLY,
    INVALID_URI,
}

@Immutable
data class EntryFacetAppInfo(
    val rawUri: String,
    val packageName: String?,
    val installedAppLabel: String?,
    val state: FacetAppVerificationState,
)

/**
 * Resolves `android://<sha512>@<pkg>/` and `androidapp://<pkg>` URIs against installed
 * packages and verifies the target APK signing certificate SHA-512 digest.
 */
object EntryFacetAppResolver {
    private val pkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun isFacetUri(uri: String): Boolean {
        val trimmed = uri.trim()
        return trimmed.startsWith("android://", ignoreCase = true) ||
            trimmed.startsWith("androidapp://", ignoreCase = true)
    }

    fun resolve(context: Context, rawUri: String): EntryFacetAppInfo {
        val trimmed = rawUri.trim()
        val parsed = parse(trimmed) ?: return EntryFacetAppInfo(
            rawUri = trimmed,
            packageName = null,
            installedAppLabel = null,
            state = FacetAppVerificationState.INVALID_URI,
        )
        val pm = context.packageManager
        val pkgInfo = runCatching {
            pm.getPackageInfo(
                parsed.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        }.getOrNull() ?: return EntryFacetAppInfo(
            rawUri = trimmed,
            packageName = parsed.packageName,
            installedAppLabel = null,
            state = FacetAppVerificationState.NOT_INSTALLED,
        )
        val appLabel = runCatching {
            pkgInfo.applicationInfo?.let { pm.getApplicationLabel(it).toString() }
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val expectedSha512 = parsed.expectedSha512Hex
        if (expectedSha512 == null) {
            return EntryFacetAppInfo(
                rawUri = trimmed,
                packageName = parsed.packageName,
                installedAppLabel = appLabel,
                state = FacetAppVerificationState.UNSIGNED_PACKAGE_ONLY,
            )
        }
        val signingInfo = pkgInfo.signingInfo
        val signers = signingInfo?.apkContentsSigners?.toList().orEmpty() +
            signingInfo?.signingCertificateHistory?.toList().orEmpty()
        val actualHashes = signers.map { sig ->
            MessageDigest.getInstance("SHA-512").digest(sig.toByteArray())
                .joinToString("") { "%02X".format(it) }
        }
        val matched = actualHashes.any { it == expectedSha512 }
        return EntryFacetAppInfo(
            rawUri = trimmed,
            packageName = parsed.packageName,
            installedAppLabel = appLabel,
            state = if (matched) {
                FacetAppVerificationState.VERIFIED
            } else {
                FacetAppVerificationState.SIGNATURE_MISMATCH
            },
        )
    }

    private data class ParsedFacet(val packageName: String, val expectedSha512Hex: String?)

    private fun parse(trimmed: String): ParsedFacet? {
        if (trimmed.startsWith("androidapp://", ignoreCase = true)) {
            val pkg = trimmed.substring("androidapp://".length).substringBefore('/').trim()
            return if (pkgRegex.matches(pkg)) ParsedFacet(pkg, null) else null
        }
        if (trimmed.startsWith("android://", ignoreCase = true)) {
            val body = trimmed.substring("android://".length).trimEnd('/')
            val at = body.lastIndexOf('@')
            if (at <= 0 || at >= body.lastIndex) return null
            val rawDigest = body.substring(0, at)
            val pkg = body.substring(at + 1).substringBefore('/').trim()
            if (!pkgRegex.matches(pkg)) return null
            val hex = normalizeSha512(rawDigest) ?: return null
            return ParsedFacet(pkg, hex)
        }
        return null
    }

    private fun normalizeSha512(raw: String): String? {
        val hexCandidate = raw.replace(":", "").replace(" ", "").trim().uppercase()
        if (hexCandidate.length == 128 && hexCandidate.all { it in '0'..'9' || it in 'A'..'F' }) {
            return hexCandidate
        }
        val b64 = raw.trim().replace('+', '-').replace('/', '_').trimEnd('=')
        val bytes = runCatching { Base64.getUrlDecoder().decode(b64) }.getOrNull() ?: return null
        if (bytes.size != 64) return null
        return bytes.joinToString("") { "%02X".format(it) }
    }
}

/**
 * M3E card displaying an Android facet URI (`android://<sha512>@<pkg>/` or `androidapp://<pkg>`)
 * as installed app name + package name + SHA-512 signature verification badge, with collapsible
 * raw URI preview and one-tap copy.
 */
@Composable
fun EntryFacetAppCard(
    rawUri: String,
    onCopyUri: (String) -> Unit,
    position: ConnectedCardPosition = ConnectedCardPosition.Single,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val info = remember(rawUri) { EntryFacetAppResolver.resolve(context, rawUri) }
    var expanded by remember(rawUri) { mutableStateOf(false) }

    val (badgeText, badgeBg, badgeFg) = when (info.state) {
        FacetAppVerificationState.VERIFIED -> Triple(
            stringResource(R.string.detail_facet_state_verified),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        FacetAppVerificationState.SIGNATURE_MISMATCH -> Triple(
            stringResource(R.string.detail_facet_state_mismatch),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        FacetAppVerificationState.NOT_INSTALLED -> Triple(
            stringResource(R.string.detail_facet_state_not_installed),
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FacetAppVerificationState.UNSIGNED_PACKAGE_ONLY -> Triple(
            stringResource(R.string.detail_facet_state_unsigned),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        FacetAppVerificationState.INVALID_URI -> Triple(
            stringResource(R.string.detail_facet_state_invalid),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }

    VetraConnectedCard(
        position = position,
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VetraIconBadge(
                    icon = when (info.state) {
                        FacetAppVerificationState.VERIFIED -> VetraActionIcons.Check
                        FacetAppVerificationState.SIGNATURE_MISMATCH -> VetraActionIcons.Warning
                        else -> VetraIcons.Security
                    },
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = info.installedAppLabel ?: info.packageName ?: rawUri,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!info.packageName.isNullOrBlank()) {
                        VetraForceLtr {
                            Text(
                                text = info.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                VetraStatusPill(text = badgeText, containerColor = badgeBg, contentColor = badgeFg)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        stringResource(
                            if (expanded) R.string.detail_facet_hide_raw_uri else R.string.detail_facet_show_raw_uri,
                        ),
                    )
                }
                IconButton(onClick = { onCopyUri(rawUri) }) {
                    Icon(
                        VetraIcons.Copy,
                        contentDescription = stringResource(R.string.detail_facet_copy_uri),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    VetraForceLtr {
                        Text(
                            text = rawUri,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}
