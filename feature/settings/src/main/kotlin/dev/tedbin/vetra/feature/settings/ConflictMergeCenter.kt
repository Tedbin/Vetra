package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDiffKind
import dev.tedbin.vetra.core.designsystem.VetraDiffRow
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import java.util.Locale

enum class ConflictFieldCategory {
    TITLE, USERNAME, PASSWORD, URL, NOTES, OTP, TAGS, CUSTOM_FIELD, PROTECTED_CUSTOM_FIELD,
}

enum class ConflictResolutionChoice { KEEP_LOCAL, USE_EXTERNAL }

@Immutable
data class EntryFieldSnapshot(
    val key: String,
    val value: String,
    val category: ConflictFieldCategory = ConflictFieldCategory.CUSTOM_FIELD,
    val isSensitive: Boolean = false,
)

@Immutable
data class EntryVersionSnapshot(
    val entryUuid: String,
    val displayTitle: String,
    val fields: Map<String, EntryFieldSnapshot>,
    val lastModifiedEpochSec: Long? = null,
)

@Immutable
data class FieldDiff(
    val fieldKey: String,
    val category: ConflictFieldCategory,
    val localValue: String?,
    val externalValue: String?,
    val isSensitive: Boolean,
    val defaultChoice: ConflictResolutionChoice = ConflictResolutionChoice.KEEP_LOCAL,
)

@Immutable
data class EntryConflictItem(
    val entryUuid: String,
    val entryTitle: String,
    val diffs: List<FieldDiff>,
    val ignoredPseudoConflictKeys: Set<String> = emptySet(),
    val localFields: Map<String, EntryFieldSnapshot> = emptyMap(),
    val externalFields: Map<String, EntryFieldSnapshot> = emptyMap(),
)

@Immutable
data class ResolvedEntryConflict(
    val entryUuid: String,
    val mergedFields: Map<String, EntryFieldSnapshot>,
    val choices: Map<String, ConflictResolutionChoice>,
)

/**
 * Pure conflict diffing and field-level merge engine.
 * Automatically ignores view-only metadata (`lastAccessTime`, `usageCount`) that otherwise cause
 * false-positive conflicts when viewing entries across Vetra and Monica.
 */
object ConflictMergeEngine {
    const val MASKED_PLACEHOLDER = "••••••••"

    private val PSEUDO_CONFLICT_KEYS: Set<String> = setOf(
        "lastaccesstime", "last_access_time", "usagecount", "usage_count", "lastaccess", "accesscount",
    )

    private val SENSITIVE_FIELD_KEYS: Set<String> = setOf(
        "password", "otp", "totp seed", "totpseed", "timeotp-secret", "timeotp-secret-base32",
        "timeotp-secret-hex", "timeotp-secret-base64", "hmacotp-secret", "hmacotp-secret-base32",
        "hmacotp-secret-hex", "hmacotp-secret-base64", "cardnumber", "card number", "cardcvv",
        "card cvv", "cardpin", "pin", "docnumber",
    )

    fun isPseudoConflictKey(key: String): Boolean =
        key.trim().lowercase(Locale.ROOT) in PSEUDO_CONFLICT_KEYS

    fun inferCategory(key: String, explicit: ConflictFieldCategory? = null): ConflictFieldCategory {
        if (explicit != null && explicit != ConflictFieldCategory.CUSTOM_FIELD) return explicit
        return when (key.trim().lowercase(Locale.ROOT)) {
            "title" -> ConflictFieldCategory.TITLE
            "username", "user_name" -> ConflictFieldCategory.USERNAME
            "password" -> ConflictFieldCategory.PASSWORD
            "url", "urls", "kp2a_url" -> ConflictFieldCategory.URL
            "notes" -> ConflictFieldCategory.NOTES
            "tags" -> ConflictFieldCategory.TAGS
            "otp", "totp seed", "totpseed", "totp settings", "timeotp-secret",
            "timeotp-secret-base32", "hmacotp-secret-base32", "hmacotp-counter" -> ConflictFieldCategory.OTP
            else -> explicit ?: ConflictFieldCategory.CUSTOM_FIELD
        }
    }

    fun isSensitiveField(
        key: String,
        category: ConflictFieldCategory,
        explicitSensitive: Boolean = false,
    ): Boolean = explicitSensitive ||
        category == ConflictFieldCategory.PASSWORD ||
        category == ConflictFieldCategory.OTP ||
        category == ConflictFieldCategory.PROTECTED_CUSTOM_FIELD ||
        key.trim().lowercase(Locale.ROOT) in SENSITIVE_FIELD_KEYS

    fun maskValue(
        value: String?,
        isSensitive: Boolean,
        isRevealed: Boolean,
        isScreenRecordingActive: Boolean,
    ): String {
        if (value == null) return ""
        if (!isSensitive) return value
        return if (isScreenRecordingActive || !isRevealed) MASKED_PLACEHOLDER else value
    }

    fun analyzeEntryConflict(
        local: EntryVersionSnapshot,
        external: EntryVersionSnapshot,
    ): EntryConflictItem? {
        val allKeys = (local.fields.keys + external.fields.keys).sorted()
        val diffs = mutableListOf<FieldDiff>()
        val ignoredPseudo = mutableSetOf<String>()

        for (key in allKeys) {
            val localSnap = local.fields[key]
            val externalSnap = external.fields[key]
            if (localSnap?.value == externalSnap?.value) continue
            if (isPseudoConflictKey(key)) {
                ignoredPseudo += key
                continue
            }
            val category = inferCategory(key, localSnap?.category ?: externalSnap?.category)
            val sensitive = isSensitiveField(
                key = key,
                category = category,
                explicitSensitive = (localSnap?.isSensitive == true) || (externalSnap?.isSensitive == true),
            )
            diffs += FieldDiff(
                fieldKey = key,
                category = category,
                localValue = localSnap?.value,
                externalValue = externalSnap?.value,
                isSensitive = sensitive,
                defaultChoice = ConflictResolutionChoice.KEEP_LOCAL,
            )
        }

        if (diffs.isEmpty()) return null
        val title = local.displayTitle.ifBlank { external.displayTitle }.ifBlank { local.entryUuid }
        return EntryConflictItem(
            entryUuid = local.entryUuid,
            entryTitle = title,
            diffs = diffs,
            ignoredPseudoConflictKeys = ignoredPseudo,
            localFields = local.fields,
            externalFields = external.fields,
        )
    }

    fun analyzeConflicts(
        localEntries: List<EntryVersionSnapshot>,
        externalEntries: List<EntryVersionSnapshot>,
    ): List<EntryConflictItem> {
        val externalByUuid = externalEntries.associateBy { it.entryUuid }
        return localEntries.mapNotNull { local ->
            externalByUuid[local.entryUuid]?.let { external -> analyzeEntryConflict(local, external) }
        }
    }

    fun applyFieldResolutions(
        conflict: EntryConflictItem,
        choices: Map<String, ConflictResolutionChoice>,
    ): ResolvedEntryConflict {
        val merged = conflict.localFields.toMutableMap()
        val resolvedChoices = linkedMapOf<String, ConflictResolutionChoice>()
        for (diff in conflict.diffs) {
            val choice = choices[diff.fieldKey] ?: diff.defaultChoice
            resolvedChoices[diff.fieldKey] = choice
            val chosenSnap = when (choice) {
                ConflictResolutionChoice.KEEP_LOCAL -> conflict.localFields[diff.fieldKey]
                ConflictResolutionChoice.USE_EXTERNAL -> conflict.externalFields[diff.fieldKey]
            }
            if (chosenSnap != null) merged[diff.fieldKey] = chosenSnap else merged.remove(diff.fieldKey)
        }
        return ResolvedEntryConflict(conflict.entryUuid, merged.toMap(), resolvedChoices.toMap())
    }
}

private fun FieldDiff.toVetraDiffKind(): VetraDiffKind = when {
    localValue.isNullOrEmpty() && !externalValue.isNullOrEmpty() -> VetraDiffKind.ADDED
    !localValue.isNullOrEmpty() && externalValue.isNullOrEmpty() -> VetraDiffKind.DELETED
    else -> VetraDiffKind.MODIFIED
}

@Composable
fun ConflictMergeCenter(
    conflictItems: List<EntryConflictItem>,
    onApplyMergedConflicts: (List<ResolvedEntryConflict>) -> Unit,
    isScreenRecordingActive: Boolean = false,
    isBusy: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (conflictItems.isEmpty()) return
    val selectionMap = remember(conflictItems) {
        mutableStateMapOf<Pair<String, String>, ConflictResolutionChoice>().apply {
            conflictItems.forEach { item ->
                item.diffs.forEach { diff -> put(item.entryUuid to diff.fieldKey, diff.defaultChoice) }
            }
        }
    }
    val revealedMap = remember(conflictItems) { mutableStateMapOf<Pair<String, String>, Boolean>() }
    val totalIgnoredPseudo = remember(conflictItems) {
        conflictItems.sumOf { it.ignoredPseudoConflictKeys.size }
    }
    fun selectAll(choice: ConflictResolutionChoice) {
        conflictItems.forEach { item ->
            item.diffs.forEach { diff -> selectionMap[item.entryUuid to diff.fieldKey] = choice }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.m5_t2_conflict_center_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.m5_t2_conflict_center_summary, conflictItems.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (totalIgnoredPseudo > 0) {
            Text(
                text = stringResource(R.string.m5_t2_pseudo_conflicts_ignored, totalIgnoredPseudo),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (isScreenRecordingActive) {
            Text(
                text = stringResource(R.string.m5_t2_screen_recording_mask_notice),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                enabled = !isBusy,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                onClick = { selectAll(ConflictResolutionChoice.KEEP_LOCAL) },
            ) {
                Text(stringResource(R.string.m5_t2_select_all_local))
            }
            OutlinedButton(
                enabled = !isBusy,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                onClick = { selectAll(ConflictResolutionChoice.USE_EXTERNAL) },
            ) {
                Text(stringResource(R.string.m5_t2_select_all_external))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
            conflictItems.forEachIndexed { index, item ->
                ConflictEntryCard(
                    index = index,
                    totalCount = conflictItems.size,
                    item = item,
                    selectionFor = { key -> selectionMap[item.entryUuid to key] ?: ConflictResolutionChoice.KEEP_LOCAL },
                    onSelect = { key, choice -> selectionMap[item.entryUuid to key] = choice },
                    isRevealed = { key -> !isScreenRecordingActive && (revealedMap[item.entryUuid to key] == true) },
                    onSetRevealed = { key, next ->
                        if (!isScreenRecordingActive) {
                            revealedMap[item.entryUuid to key] = next
                        }
                    },
                    isScreenRecordingActive = isScreenRecordingActive,
                    isBusy = isBusy,
                )
            }
        }
        Button(
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            onClick = {
                val resolved = conflictItems.map { item ->
                    val perEntryChoices = item.diffs.associate { diff ->
                        diff.fieldKey to (selectionMap[item.entryUuid to diff.fieldKey] ?: diff.defaultChoice)
                    }
                    ConflictMergeEngine.applyFieldResolutions(item, perEntryChoices)
                }
                onApplyMergedConflicts(resolved)
            },
        ) {
            Text(stringResource(R.string.m5_t2_apply_merge))
        }
    }
}

@Composable
private fun ConflictEntryCard(
    index: Int,
    totalCount: Int,
    item: EntryConflictItem,
    selectionFor: (String) -> ConflictResolutionChoice,
    onSelect: (String, ConflictResolutionChoice) -> Unit,
    isRevealed: (String) -> Boolean,
    onSetRevealed: (String, Boolean) -> Unit,
    isScreenRecordingActive: Boolean,
    isBusy: Boolean,
) {
    val emptyLabel = stringResource(R.string.m5_t2_empty_value)
    val localTag = stringResource(R.string.m5_t2_label_local)
    val externalTag = stringResource(R.string.m5_t2_label_external)
    val sensitiveBadge = stringResource(R.string.m5_t2_field_sensitive_badge)
    val revealLabel = stringResource(R.string.m5_t2_reveal_value)
    val hideLabel = stringResource(R.string.m5_t2_hide_value)

    VetraConnectedCard(index = index, count = totalCount) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = item.entryTitle, style = MaterialTheme.typography.titleSmall)
            item.diffs.forEach { diff ->
                val choice = selectionFor(diff.fieldKey)
                val revealed = isRevealed(diff.fieldKey)
                val fieldLabel = if (diff.isSensitive) "${diff.fieldKey} · $sensitiveBadge" else diff.fieldKey
                val oldDisplay = if (diff.isSensitive) {
                    diff.localValue
                } else {
                    "$localTag: ${diff.localValue?.ifEmpty { emptyLabel } ?: emptyLabel}"
                }
                val newDisplay = if (diff.isSensitive) {
                    diff.externalValue
                } else {
                    "$externalTag: ${diff.externalValue?.ifEmpty { emptyLabel } ?: emptyLabel}"
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VetraDiffRow(
                        fieldLabel = fieldLabel,
                        kind = diff.toVetraDiffKind(),
                        oldValue = oldDisplay,
                        newValue = newDisplay,
                        isSensitive = diff.isSensitive,
                        isScreenRecordingActive = isScreenRecordingActive,
                        initiallyRevealed = revealed,
                        revealLabel = revealLabel,
                        hideLabel = hideLabel,
                        maskedPlaceholder = ConflictMergeEngine.MASKED_PLACEHOLDER,
                        onRevealToggle = { next -> onSetRevealed(diff.fieldKey, next) },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = choice == ConflictResolutionChoice.KEEP_LOCAL,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            onClick = { onSelect(diff.fieldKey, ConflictResolutionChoice.KEEP_LOCAL) },
                            label = { Text(stringResource(R.string.m5_t2_choice_local)) },
                        )
                        FilterChip(
                            selected = choice == ConflictResolutionChoice.USE_EXTERNAL,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            onClick = { onSelect(diff.fieldKey, ConflictResolutionChoice.USE_EXTERNAL) },
                            label = { Text(stringResource(R.string.m5_t2_choice_external)) },
                        )
                    }
                }
            }
        }
    }
}
