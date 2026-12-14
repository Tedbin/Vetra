package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraDiffKind
import dev.tedbin.vetra.core.designsystem.VetraDiffRow
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.HistoryEntryDetail
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal const val MASKED_SECRET_BULLETS = "••••••••"
private const val KDBX4_EPOCH_OFFSET_SEC = 62_135_596_800L
private const val UNIX_MILLIS_THRESHOLD = 100_000_000_000L

internal fun normalizeHistoryTimelineEpochSec(rawTimestamp: Long): Long = when {
    rawTimestamp <= 0L -> 0L
    rawTimestamp >= UNIX_MILLIS_THRESHOLD -> rawTimestamp / 1_000L
    rawTimestamp >= KDBX4_EPOCH_OFFSET_SEC -> rawTimestamp - KDBX4_EPOCH_OFFSET_SEC
    else -> rawTimestamp
}

internal fun orderHistoryTimelineTimestamps(timestamps: List<Long>): List<Long> =
    timestamps.sortedByDescending { normalizeHistoryTimelineEpochSec(it) }

internal fun formatHistoryTimelineTimestamp(
    rawTimestamp: Long,
    locale: Locale = Locale.getDefault(),
    timeZone: TimeZone = TimeZone.getDefault(),
): String {
    val epochSec = normalizeHistoryTimelineEpochSec(rawTimestamp)
    if (epochSec <= 0L) return "-"
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", locale).apply {
        this.timeZone = timeZone
    }
    return formatter.format(Date(epochSec * 1_000L))
}

enum class HistoryDiffChangeType { ADDED, REMOVED, MODIFIED }

private fun HistoryDiffChangeType.toVetraDiffKind(): VetraDiffKind = when (this) {
    HistoryDiffChangeType.ADDED -> VetraDiffKind.ADDED
    HistoryDiffChangeType.REMOVED -> VetraDiffKind.DELETED
    HistoryDiffChangeType.MODIFIED -> VetraDiffKind.MODIFIED
}

@Immutable
data class HistoryFieldDiff(
    val fieldKey: String,
    val label: String,
    val oldValue: String?,
    val newValue: String?,
    val changeType: HistoryDiffChangeType,
    val isSensitive: Boolean = false,
)

fun computeHistoryFieldDiffs(
    oldEntry: HistoryEntryDetail,
    currentEntry: EntryDetail,
    oldPassword: String? = null,
    currentPassword: String? = null,
    passwordChangedHint: Boolean? = null,
): List<HistoryFieldDiff> {
    val diffs = mutableListOf<HistoryFieldDiff>()
    fun compareText(key: String, label: String, oldVal: String, newVal: String, sensitive: Boolean = false) {
        if (oldVal == newVal) return
        val type = when {
            oldVal.isEmpty() && newVal.isNotEmpty() -> HistoryDiffChangeType.ADDED
            oldVal.isNotEmpty() && newVal.isEmpty() -> HistoryDiffChangeType.REMOVED
            else -> HistoryDiffChangeType.MODIFIED
        }
        diffs += HistoryFieldDiff(key, label, oldVal.ifEmpty { null }, newVal.ifEmpty { null }, type, sensitive)
    }

    compareText("title", "Title", oldEntry.title, currentEntry.summary.title)
    compareText("username", "Username", oldEntry.username, currentEntry.username)

    if (oldPassword != null && currentPassword != null) {
        compareText("password", "Password", oldPassword, currentPassword, sensitive = true)
    } else if (passwordChangedHint == true) {
        val hadOld = oldEntry.hasPassword || !oldPassword.isNullOrEmpty()
        val hasNew = currentPassword?.isNotEmpty() ?: true
        val type = when {
            !hadOld && hasNew -> HistoryDiffChangeType.ADDED
            hadOld && !hasNew -> HistoryDiffChangeType.REMOVED
            else -> HistoryDiffChangeType.MODIFIED
        }
        diffs += HistoryFieldDiff(
            fieldKey = "password",
            label = "Password",
            oldValue = if (hadOld) (oldPassword ?: MASKED_SECRET_BULLETS) else null,
            newValue = if (hasNew) (currentPassword ?: MASKED_SECRET_BULLETS) else null,
            changeType = type,
            isSensitive = true,
        )
    }

    compareText("urls", "URLs", oldEntry.urls.joinToString("\n"), currentEntry.summary.urls.joinToString("\n"))
    compareText("tags", "Tags", oldEntry.tags.joinToString(", "), currentEntry.summary.tags.joinToString(", "))
    compareText("notes", "Notes", oldEntry.notes, currentEntry.notes)

    val oldMap = oldEntry.customFields.associateBy { it.key }
    val newMap = currentEntry.customFields.associateBy { it.key }
    val orderedKeys = LinkedHashSet<String>().apply {
        addAll(oldMap.keys); addAll(newMap.keys); remove(BLOCK_ORDER_FIELD_KEY)
    }
    for (key in orderedKeys) {
        val oldF = oldMap[key]
        val newF = newMap[key]
        val sensitive = (oldF?.isProtected == true) || (newF?.isProtected == true)
        val oldVal = oldF?.let { if (it.isProtected) MASKED_SECRET_BULLETS else it.plainValue.orEmpty() }
        val newVal = newF?.let { if (it.isProtected) MASKED_SECRET_BULLETS else it.plainValue.orEmpty() }
        when {
            oldF == null && newF != null ->
                diffs += HistoryFieldDiff("custom:$key", key, null, newVal, HistoryDiffChangeType.ADDED, sensitive)
            oldF != null && newF == null ->
                diffs += HistoryFieldDiff("custom:$key", key, oldVal, null, HistoryDiffChangeType.REMOVED, sensitive)
            oldF != null && newF != null && (oldF.isProtected != newF.isProtected || oldF.plainValue != newF.plainValue) ->
                diffs += HistoryFieldDiff("custom:$key", key, oldVal, newVal, HistoryDiffChangeType.MODIFIED, sensitive)
        }
    }
    return diffs
}

internal fun compareHistoryPasswordChanged(
    handle: VaultHandle,
    entryUuid: String,
    timestampEpochSec: Long,
): Boolean {
    val oldBytes = runCatching { handle.revealHistoryPasswordUtf8(entryUuid, timestampEpochSec) }.getOrNull()
    val curBytes = runCatching { handle.revealSecretUtf8(entryUuid, SecretFieldKey.Password) }.getOrNull()
    return try {
        !(oldBytes ?: ByteArray(0)).contentEquals(curBytes ?: ByteArray(0))
    } finally {
        oldBytes?.fill(0); curBytes?.fill(0)
    }
}

internal fun buildHistoryCopyDraft(
    current: EntryDetail,
    history: HistoryEntryDetail,
    historyPasswordUtf8: ByteArray?,
    titleSuffix: String = " (History Copy)",
): EntryDraft = EntryDraft(
    groupUuid = current.summary.groupUuid,
    kind = current.summary.kind,
    title = "${history.title.ifBlank { current.summary.title }}$titleSuffix",
    username = history.username,
    passwordUtf8 = historyPasswordUtf8?.takeIf { it.isNotEmpty() },
    urls = history.urls,
    tags = history.tags,
    notes = history.notes,
    isFavorite = false,
    iconKey = current.summary.iconKey,
    plainCustomFields = history.customFields.filter { !it.isProtected }.associate { it.key to it.plainValue.orEmpty() },
    preserveUnlistedProtectedFields = false,
    expires = current.summary.expires,
    expiryTimeEpochSec = current.summary.expiryTimeEpochSec,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryHistoryTimelineSection(
    detail: EntryDetail,
    previewingHistory: HistoryEntryDetail?,
    historyPasswordChanged: Boolean?,
    revealedHistoryPassword: String?,
    revealedCurrentPassword: String?,
    isScreenRecordingActive: Boolean,
    isBusy: Boolean,
    isReadOnly: Boolean,
    onPreviewHistory: (Long) -> Unit,
    onDismissPreview: () -> Unit,
    onToggleRevealHistoryPassword: (Long) -> Unit,
    onRestoreHistory: (Long) -> Unit,
    onSaveAsNewEntry: (Long) -> Unit,
) {
    if (detail.historyTimestampsEpochSec.isEmpty()) return
    var expanded by remember(detail.summary.uuid) { mutableStateOf(false) }
    var revealSensitiveDiff by remember(previewingHistory?.timestampEpochSec) { mutableStateOf(false) }
    val effectiveReveal = revealSensitiveDiff && !isScreenRecordingActive
    val orderedTimestamps = remember(detail.historyTimestampsEpochSec) {
        orderHistoryTimelineTimestamps(detail.historyTimestampsEpochSec)
    }
    val totalVersions = orderedTimestamps.size
    val cardCount = if (expanded) totalVersions + 1 else 1

    VetraConnectedCardGroup {
        VetraConnectedCard(
            position = if (expanded) ConnectedCardPosition.First else ConnectedCardPosition.Single,
            onClick = { expanded = !expanded },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = VetraExtraIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "${stringResource(R.string.history_timeline_title)} ($totalVersions)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                    contentDescription = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (!expanded) return@VetraConnectedCardGroup
        orderedTimestamps.forEachIndexed { index, ts ->
            val versionNumber = totalVersions - index
            val isSelected = previewingHistory?.timestampEpochSec == ts
            VetraConnectedCard(index = index + 1, count = cardCount) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(10.dp).clip(CircleShape).background(
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            ),
                        )
                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(
                                text = stringResource(R.string.history_version_badge, versionNumber),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontFeatureSettings = "tnum, zero",
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = formatHistoryTimelineTimestamp(ts),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum, zero",
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            enabled = !isBusy,
                            onClick = { if (isSelected) onDismissPreview() else onPreviewHistory(ts) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(if (isSelected) R.string.history_hide_diff_action else R.string.history_compare_action))
                        }
                    }

                    if (isSelected) {
                        val diffs = remember(previewingHistory, detail, revealedHistoryPassword, revealedCurrentPassword, historyPasswordChanged, effectiveReveal) {
                            computeHistoryFieldDiffs(
                                oldEntry = previewingHistory,
                                currentEntry = detail,
                                oldPassword = if (effectiveReveal) revealedHistoryPassword else null,
                                currentPassword = if (effectiveReveal) revealedCurrentPassword else null,
                                passwordChangedHint = historyPasswordChanged,
                            )
                        }
                        if (diffs.any { it.isSensitive }) {
                            if (isScreenRecordingActive) {
                                Text(
                                    text = stringResource(R.string.history_diff_recording_masked),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                TextButton(onClick = { revealSensitiveDiff = !revealSensitiveDiff; onToggleRevealHistoryPassword(ts) }) {
                                    Icon(
                                        imageVector = if (effectiveReveal) VetraActionIcons.VisibilityOff else VetraActionIcons.Visibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(if (effectiveReveal) R.string.history_diff_hide_secret else R.string.history_diff_reveal_secret),
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                            }
                        }

                        if (diffs.isEmpty()) {
                            Text(
                                text = stringResource(R.string.history_diff_no_changes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                diffs.forEach { diff ->
                                    HistoryFieldDiffRow(
                                        diff = diff,
                                        revealSensitive = effectiveReveal,
                                        isScreenRecordingActive = isScreenRecordingActive,
                                    )
                                }
                            }
                        }

                        if (!isReadOnly) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(enabled = !isBusy, onClick = { onRestoreHistory(ts) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(stringResource(R.string.history_rollback_action))
                                }
                                OutlinedButton(enabled = !isBusy, onClick = { onSaveAsNewEntry(ts) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(stringResource(R.string.history_save_as_new))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryFieldDiffRow(
    diff: HistoryFieldDiff,
    revealSensitive: Boolean,
    isScreenRecordingActive: Boolean,
) {
    val localizedLabel = when (diff.fieldKey) {
        "title" -> stringResource(R.string.history_diff_field_title)
        "username" -> stringResource(R.string.history_diff_field_username)
        "password" -> stringResource(R.string.history_diff_field_password)
        "urls" -> stringResource(R.string.history_diff_field_urls)
        "tags" -> stringResource(R.string.history_diff_field_tags)
        "notes" -> stringResource(R.string.history_diff_field_notes)
        else -> diff.label
    }
    VetraDiffRow(
        fieldLabel = localizedLabel,
        kind = diff.changeType.toVetraDiffKind(),
        oldValue = diff.oldValue,
        newValue = diff.newValue,
        isSensitive = diff.isSensitive,
        isScreenRecordingActive = isScreenRecordingActive,
        initiallyRevealed = revealSensitive,
        showInlineToggle = false,
        revealLabel = stringResource(R.string.detail_reveal),
        hideLabel = stringResource(R.string.detail_hide),
        maskedPlaceholder = MASKED_SECRET_BULLETS,
    )
}
