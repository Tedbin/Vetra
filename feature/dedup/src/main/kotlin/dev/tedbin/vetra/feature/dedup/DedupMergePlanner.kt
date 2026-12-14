package dev.tedbin.vetra.feature.dedup

import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle

/**
 * Single field-level difference item displayed in the lossless merge preview dialog.
 * Never carries plaintext passwords or protected secret values.
 */
data class DedupFieldDiff(
    val category: String,
    val label: String,
    val sourceEntryTitle: String,
)

/**
 * Pure, immutable lossless merge plan for a duplicate site+username cluster.
 */
data class DedupMergePlan(
    val clusterId: String,
    val primaryEntryUuid: String,
    val primaryEntryTitle: String,
    val secondaryEntryUuids: List<String>,
    val secondaryUuidsWithDistinctPasswords: List<String>,
    val mergedUrls: List<String>,
    val mergedTags: List<String>,
    val mergedCustomFieldKeys: List<String>,
    val mergedAttachmentNames: List<String>,
    val fieldDiffs: List<DedupFieldDiff>,
)

/**
 * Builds diff-aware lossless merge plans and executes them while guaranteeing:
 * 1. The newer primary password is preserved as the active password.
 * 2. Distinct older passwords from secondary entries are archived into `<History>`
 *    without ever leaving plaintext passwords in UI state or logs.
 * 3. Complementary URLs, tags, notes, TOTP, custom fields, and attachments are merged
 *    losslessly and secondary copies are moved to the Recycle Bin.
 */
object DedupMergePlanner {

    fun buildPlan(
        handle: VaultHandle,
        cluster: DuplicateCluster,
        preferredPrimaryUuid: String? = null,
    ): DedupMergePlan {
        require(cluster.entries.size >= 2) { "Duplicate cluster must contain at least 2 entries" }
        val sorted = cluster.entries.sortedByDescending { it.updatedAtEpochSec }
        val primarySummary = preferredPrimaryUuid
            ?.let { id -> sorted.firstOrNull { it.uuid == id } }
            ?: sorted.first()
        val secondarySummaries = sorted.filterNot { it.uuid == primarySummary.uuid }

        val primaryDetail = handle.getEntryDetail(primarySummary.uuid)
        val existingUrls = primaryDetail.summary.urls.map { it.trim().lowercase() }.toMutableSet()
        val existingTags = primaryDetail.summary.tags.map { it.trim().lowercase() }.toMutableSet()
        val existingFieldKeys = primaryDetail.customFields.map { it.key }.toMutableSet()
        val existingAttachments = primaryDetail.attachments.map { it.name }.toMutableSet()

        val mergedUrls = mutableListOf<String>()
        val mergedTags = mutableListOf<String>()
        val mergedCustomFieldKeys = mutableListOf<String>()
        val mergedAttachmentNames = mutableListOf<String>()
        val diffs = mutableListOf<DedupFieldDiff>()
        val distinctPasswordSecondaries = mutableListOf<String>()

        val primaryPwBytes = runCatching {
            handle.revealSecretUtf8(primarySummary.uuid, SecretFieldKey.Password)
        }.getOrNull()

        try {
            for (secSummary in secondarySummaries) {
                val secDetail = handle.getEntryDetail(secSummary.uuid)

                // Compare password bytes without persisting plaintext
                val secPwBytes = runCatching {
                    handle.revealSecretUtf8(secSummary.uuid, SecretFieldKey.Password)
                }.getOrNull()
                if (secPwBytes != null) {
                    try {
                        val isDistinctNonEmpty = secPwBytes.isNotEmpty() &&
                            (primaryPwBytes == null || !secPwBytes.contentEquals(primaryPwBytes))
                        if (isDistinctNonEmpty) {
                            distinctPasswordSecondaries.add(secSummary.uuid)
                            diffs.add(
                                DedupFieldDiff(
                                    category = "history_password",
                                    label = "••••••••",
                                    sourceEntryTitle = secSummary.title,
                                ),
                            )
                        }
                    } finally {
                        secPwBytes.fill(0)
                    }
                }

                for (url in secDetail.summary.urls) {
                    val norm = url.trim().lowercase()
                    if (norm.isNotEmpty() && existingUrls.add(norm)) {
                        mergedUrls.add(url.trim())
                        diffs.add(DedupFieldDiff("url", url.trim(), secSummary.title))
                    }
                }
                for (tag in secDetail.summary.tags) {
                    val norm = tag.trim().lowercase()
                    if (norm.isNotEmpty() && existingTags.add(norm)) {
                        mergedTags.add(tag.trim())
                        diffs.add(DedupFieldDiff("tag", tag.trim(), secSummary.title))
                    }
                }
                for (field in secDetail.customFields) {
                    if (existingFieldKeys.add(field.key)) {
                        mergedCustomFieldKeys.add(field.key)
                        diffs.add(DedupFieldDiff("custom_field", field.key, secSummary.title))
                    }
                }
                for (att in secDetail.attachments) {
                    if (existingAttachments.add(att.name)) {
                        mergedAttachmentNames.add(att.name)
                        diffs.add(DedupFieldDiff("attachment", att.name, secSummary.title))
                    }
                }
            }
        } finally {
            primaryPwBytes?.fill(0)
        }

        return DedupMergePlan(
            clusterId = cluster.id,
            primaryEntryUuid = primarySummary.uuid,
            primaryEntryTitle = primarySummary.title,
            secondaryEntryUuids = secondarySummaries.map { it.uuid },
            secondaryUuidsWithDistinctPasswords = distinctPasswordSecondaries,
            mergedUrls = mergedUrls,
            mergedTags = mergedTags,
            mergedCustomFieldKeys = mergedCustomFieldKeys,
            mergedAttachmentNames = mergedAttachmentNames,
            fieldDiffs = diffs,
        )
    }

    /**
     * Executes [plan] against [handle]:
     * - Archives any distinct older secondary passwords into the primary entry's `<History>`
     *   while restoring the newer primary password as active.
     * - Invokes [VaultHandle.mergeDuplicateEntries] to merge complementary custom fields,
     *   URLs, tags, notes, TOTP, and attachments and recycle secondary copies.
     */
    fun executePlan(
        handle: VaultHandle,
        plan: DedupMergePlan,
    ) {
        if (plan.secondaryEntryUuids.isEmpty()) return

        if (plan.secondaryUuidsWithDistinctPasswords.isNotEmpty()) {
            val primaryDetail = handle.getEntryDetail(plan.primaryEntryUuid)
            val primaryPw = runCatching {
                handle.revealSecretUtf8(plan.primaryEntryUuid, SecretFieldKey.Password)
            }.getOrNull()
            try {
                for (secUuid in plan.secondaryUuidsWithDistinctPasswords) {
                    val oldPw = runCatching {
                        handle.revealSecretUtf8(secUuid, SecretFieldKey.Password)
                    }.getOrNull() ?: continue
                    try {
                        if (oldPw.isNotEmpty()) {
                            // 1. Temporarily write old secondary password so next update snapshots it into <History>
                            handle.updateEntry(
                                entryUuid = plan.primaryEntryUuid,
                                draft = buildPasswordSnapshotDraft(primaryDetail, oldPw.copyOf()),
                            )
                            // 2. Restore newer primary password; old password is now preserved in <History>
                            handle.updateEntry(
                                entryUuid = plan.primaryEntryUuid,
                                draft = buildPasswordSnapshotDraft(primaryDetail, primaryPw?.copyOf()),
                            )
                        }
                    } finally {
                        oldPw.fill(0)
                    }
                }
            } finally {
                primaryPw?.fill(0)
            }
        }

        handle.mergeDuplicateEntries(
            primaryUuid = plan.primaryEntryUuid,
            secondaryUuids = plan.secondaryEntryUuids,
        )
    }

    private fun buildPasswordSnapshotDraft(
        detail: EntryDetail,
        passwordUtf8: ByteArray?,
    ): EntryDraft {
        val plainFields = detail.customFields
            .filterNot { it.isProtected }
            .associate { it.key to (it.plainValue ?: "") }
        return EntryDraft(
            groupUuid = detail.summary.groupUuid,
            kind = detail.summary.kind,
            title = detail.summary.title,
            username = detail.username,
            passwordUtf8 = passwordUtf8,
            totpUriUtf8 = null,
            urls = detail.summary.urls,
            tags = detail.summary.tags,
            notes = detail.notes,
            isFavorite = detail.summary.isFavorite,
            iconKey = detail.summary.iconKey,
            plainCustomFields = plainFields,
            protectedCustomFieldsUtf8 = emptyMap(),
            preserveUnlistedProtectedFields = true,
            expires = detail.summary.expires,
            expiryTimeEpochSec = detail.summary.expiryTimeEpochSec,
        )
    }
}
