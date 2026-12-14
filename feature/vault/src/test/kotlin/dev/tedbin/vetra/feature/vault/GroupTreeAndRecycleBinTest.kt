package dev.tedbin.vetra.feature.vault

import dev.tedbin.vetra.core.model.GroupSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupTreeAndRecycleBinTest {
    private fun sampleGroups(): List<GroupSummary> = listOf(
        GroupSummary("root", null, "Root", "folder", false, 2),
        GroupSummary("work", "root", "Work", "folder", false, 3),
        GroupSummary("work-cloud", "work", "Cloud Ops", "folder", false, 4),
        GroupSummary("personal", "root", "Personal", "folder", false, 5),
        GroupSummary("bin", "root", "Recycle Bin", "delete", true, 9),
    )

    @Test
    fun activeEntryTotalExcludesRecycleBinEntries() {
        val groups = sampleGroups()
        assertEquals(14, computeActiveEntryTotal(groups))
        val bin = findRecycleBinGroup(groups)
        assertNotNull(bin)
        assertEquals(9, bin!!.entryCount)
    }

    @Test
    fun treeExcludesRecycleBinAndRespectsCollapseExpand() {
        val groups = sampleGroups()
        val expanded = buildVisibleGroupTreeNodes(groups, emptySet())
        assertTrue(expanded.none { it.group.isRecycleBin })
        assertEquals(listOf("root", "personal", "work", "work-cloud"), expanded.map { it.group.uuid })
        assertEquals(listOf(0, 1, 1, 2), expanded.map { it.depth })
        assertTrue(expanded.first { it.group.uuid == "work" }.hasChildren)
        assertTrue(expanded.first { it.group.uuid == "work" }.isExpanded)

        val collapsedWork = buildVisibleGroupTreeNodes(groups, setOf("work"))
        assertEquals(listOf("root", "personal", "work"), collapsedWork.map { it.group.uuid })
        assertFalse(collapsedWork.first { it.group.uuid == "work" }.isExpanded)
    }

    @Test
    fun groupPolicyFlagsDefaultToEnabledAndSupportExclusionToggles() {
        val defaults = GroupPolicyFlags()
        assertFalse(defaults.excludeFromSearch)
        assertFalse(defaults.excludeFromAutofill)
        assertFalse(defaults.excludeFromSecurityAudit)

        val excluded = defaults.copy(
            excludeFromSearch = true,
            excludeFromAutofill = true,
            excludeFromSecurityAudit = true,
        )
        assertTrue(excluded.excludeFromSearch)
        assertTrue(excluded.excludeFromAutofill)
        assertTrue(excluded.excludeFromSecurityAudit)
    }
}
