package com.psyberition.arcessa

import com.psyberition.arcessa.data.GridSettings
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.ui.AppInfo
import com.psyberition.arcessa.ui.SettingId
import com.psyberition.arcessa.ui.SettingKind
import com.psyberition.arcessa.ui.buildSettingEntries
import com.psyberition.arcessa.ui.filterSettings
import com.psyberition.arcessa.ui.settingsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #160: the Organization category holds Tags (and so the folders tags back), moved out of Search. */
class SettingsOrganizationTest {
    private val app = AppInfo("Arcessa Launcher", "1.6.0", 1L, "com.psyberition.arcessa")
    private fun all() = buildSettingEntries(
        isDefaultLauncher = true, iconPackLabel = "System icons", style = IconStyle(), app = app,
        gridSettings = GridSettings().resolveLabels(),
    )

    @Test
    fun organizationSitsBetweenSearchAndDrawer() {
        val order = SettingsCategory.entries
        assertTrue(SettingsCategory.Organization in order)
        assertEquals("organization", SettingsCategory.Organization.id)
        assertEquals("Organization", SettingsCategory.Organization.label)
        assertEquals(SettingsCategory.Organization, SettingsCategory.byId("organization"))
        assertEquals(order.indexOf(SettingsCategory.Search) + 1, order.indexOf(SettingsCategory.Organization))
        assertEquals(order.indexOf(SettingsCategory.Organization) + 1, order.indexOf(SettingsCategory.Drawer))
    }

    @Test
    fun tagsLiveInOrganization() {
        val org = settingsOf(all(), SettingsCategory.Organization)
        val tags = org.single { it.id == SettingId.Tags }
        assertEquals("Tags", tags.title)
        assertEquals(SettingKind.Choice, tags.kind)
        assertEquals(SettingsCategory.Organization, tags.category)
        assertEquals(SettingKind.Header, org.first().kind)
        assertEquals("Organization", org.first().title)
        assertEquals(1, all().count { it.id == SettingId.Tags })
    }

    @Test
    fun searchNoLongerListsTags() {
        assertFalse(settingsOf(all(), SettingsCategory.Search).any { it.id == SettingId.Tags })
        assertTrue(filterSettings(all(), "tags", setOf(SettingsCategory.Search)).none { it.id == SettingId.Tags })
    }

    @Test
    fun settingsSearchStillFindsTagsAndFolders() {
        for (word in listOf("tag", "tags", "folder", "folders", "organization", "organisation", "organize", "organise")) {
            val hits = filterSettings(all(), word)
            assertTrue(word, hits.any { it.id == SettingId.Tags })
            assertEquals(word, SettingId.Tags, hits.first().id)
        }
        assertEquals(SettingId.Tags, filterSettings(all(), "organization", setOf(SettingsCategory.Organization)).first().id)
        // Filtering results by Search no longer shows Tags.
        assertTrue(filterSettings(all(), "folder", setOf(SettingsCategory.Search)).none { it.id == SettingId.Tags })
    }

    @Test
    fun tagsExplainThatFoldersAreTags() {
        val tags = all().first { it.id == SettingId.Tags }
        assertTrue(tags.description.orEmpty().contains("Folders on Home are tags"))
        assertFalse(tags.unavailable)
    }

    @Test
    fun organizationKeepsTheRowsAroundItInOrder() {
        val ids = all().map { it.category }.distinct()
        assertEquals(SettingsCategory.entries.toList(), ids)
    }
}
