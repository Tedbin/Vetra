package dev.tedbin.vetra

import dev.tedbin.vetra.core.model.GroupSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VetraVaultRoutesGroupInheritanceTest {

    private val groups = listOf(
        GroupSummary(uuid = "root", name = "Root", parentUuid = null, iconKey = null, entryCount = 2, isRecycleBin = false),
        GroupSummary(uuid = "work", name = "Work", parentUuid = "root", iconKey = null, entryCount = 5, isRecycleBin = false),
        GroupSummary(uuid = "bin", name = "Recycle Bin", parentUuid = "root", iconKey = null, entryCount = 1, isRecycleBin = true),
    )

    @Test
    fun resolveActiveNonRecycleBinGroupUuid_tracksNormalGroupAndRejectsRecycleBin() {
        assertEquals("work", resolveActiveNonRecycleBinGroupUuid("work", groups))
        assertNull(resolveActiveNonRecycleBinGroupUuid("bin", groups))
        assertNull(resolveActiveNonRecycleBinGroupUuid(null, groups))
    }

    @Test
    fun resolveEntryEditGroupUuid_inheritsActiveGroupOnFabNewEntry() {
        val resolved = resolveEntryEditGroupUuid(
            explicitGroupUuid = null,
            existingEntryGroupUuid = null,
            activeBrowsedGroupUuid = "work",
            groups = groups,
        )
        assertEquals("work", resolved)
    }

    @Test
    fun resolveEntryEditGroupUuid_prefersExplicitOrExistingAndFallsBackToRoot() {
        assertEquals(
            "work",
            resolveEntryEditGroupUuid(
                explicitGroupUuid = "work",
                existingEntryGroupUuid = "root",
                activeBrowsedGroupUuid = "root",
                groups = groups,
            ),
        )
        assertEquals(
            "work",
            resolveEntryEditGroupUuid(
                explicitGroupUuid = null,
                existingEntryGroupUuid = "work",
                activeBrowsedGroupUuid = null,
                groups = groups,
            ),
        )
        assertEquals(
            "root",
            resolveEntryEditGroupUuid(
                explicitGroupUuid = null,
                existingEntryGroupUuid = null,
                activeBrowsedGroupUuid = "bin",
                groups = groups,
            ),
        )
    }
}
