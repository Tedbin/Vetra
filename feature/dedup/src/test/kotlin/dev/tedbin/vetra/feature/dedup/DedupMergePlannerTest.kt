package dev.tedbin.vetra.feature.dedup

import dev.tedbin.vetra.core.model.AttachmentMeta
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DedupMergePlannerTest {

    @Test
    fun buildsDiffPlanArchivesDistinctOldPasswordToHistoryAndMergesFieldsAndAttachments() {
        val newest = EntrySummary(
            uuid = "e-new",
            groupUuid = "g-1",
            kind = EntryKind.Login,
            title = "GitHub",
            subtitle = "alice",
            urls = listOf("https://www.github.com/login"),
            tags = listOf("work"),
            isFavorite = true,
            hasTotp = true,
            hasPasskey = false,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 2_000L,
        )
        val older = EntrySummary(
            uuid = "e-old",
            groupUuid = "g-1",
            kind = EntryKind.Login,
            title = "GitHub Legacy",
            subtitle = "alice",
            urls = listOf("https://github.com/settings"),
            tags = listOf("legacy"),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = false,
            hasAttachments = true,
            iconKey = null,
            updatedAtEpochSec = 1_000L,
        )

        val details = mapOf(
            "e-new" to EntryDetail(
                summary = newest,
                username = "alice",
                notes = "Current note",
                customFields = listOf(CustomFieldMeta("Region", "us-east-1", false)),
                attachments = emptyList(),
                historyTimestampsEpochSec = emptyList(),
                createdAtEpochSec = 1_500L,
            ),
            "e-old" to EntryDetail(
                summary = older,
                username = "alice",
                notes = "Old recovery note",
                customFields = listOf(
                    CustomFieldMeta("Region", "us-west-2", false),
                    CustomFieldMeta("RecoveryCode", null, true),
                ),
                attachments = listOf(AttachmentMeta("recovery-codes.txt", 128L, "a".repeat(64))),
                historyTimestampsEpochSec = emptyList(),
                createdAtEpochSec = 900L,
            ),
        )

        val revealedBuffers = mutableListOf<ByteArray>()
        val updatedPasswordsOrder = mutableListOf<String>()
        var mergeCalledWith: Pair<String, List<String>>? = null

        val handle = Proxy.newProxyInstance(
            VaultHandle::class.java.classLoader,
            arrayOf(VaultHandle::class.java),
        ) { _, method, args ->
            when (method.name) {
                "isLocked" -> false
                "listGroups" -> listOf(GroupSummary("g-1", null, "Root", null, false, 2))
                "listEntries" -> listOf(newest, older)
                "getEntryDetail" -> details.getValue(args[0] as String)
                "revealSecretUtf8" -> {
                    val pw = if (args[0] == "e-new") "NewStrongPass!99" else "OldLegacyPass!11"
                    pw.encodeToByteArray().also { revealedBuffers.add(it) }
                }
                "updateEntry" -> {
                    val draft = args[1] as EntryDraft
                    updatedPasswordsOrder.add(draft.passwordUtf8?.decodeToString() ?: "")
                    Unit
                }
                "mergeDuplicateEntries" -> {
                    @Suppress("UNCHECKED_CAST")
                    mergeCalledWith = (args[0] as String) to (args[1] as List<String>)
                    Unit
                }
                else -> error("Unexpected call: ${method.name}")
            }
        } as VaultHandle

        // 1. Analyzer strips www. and clusters both entries under normalized domain + username
        val clusters = VaultDedupAnalyzer.analyze(handle)
        val siteCluster = clusters.first { it.reason == DuplicateReason.SAME_SITE_AND_USERNAME }
        assertEquals("site:github.com|alice", siteCluster.id)
        assertEquals(2, siteCluster.entries.size)

        // 2. Plan identifies newest primary, distinct old password, complementary URL/tag/field/attachment
        val plan = DedupMergePlanner.buildPlan(handle, siteCluster)
        assertEquals("e-new", plan.primaryEntryUuid)
        assertEquals(listOf("e-old"), plan.secondaryEntryUuids)
        assertEquals(listOf("e-old"), plan.secondaryUuidsWithDistinctPasswords)
        assertEquals(listOf("https://github.com/settings"), plan.mergedUrls)
        assertEquals(listOf("legacy"), plan.mergedTags)
        assertEquals(listOf("RecoveryCode"), plan.mergedCustomFieldKeys)
        assertEquals(listOf("recovery-codes.txt"), plan.mergedAttachmentNames)

        // 3. Execute plan: archives older password into <History>, restores newer password, then merges
        DedupMergePlanner.executePlan(handle, plan)
        assertEquals(listOf("OldLegacyPass!11", "NewStrongPass!99"), updatedPasswordsOrder)
        assertEquals("e-new" to listOf("e-old"), mergeCalledWith)

        // 4. All revealed password buffers are zeroized
        assertTrue(revealedBuffers.isNotEmpty())
        assertTrue(revealedBuffers.all { buf -> buf.all { it == 0.toByte() } })
    }
}
