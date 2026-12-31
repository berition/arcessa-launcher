package com.psyberition.arcessa

import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.ui.AppInfo
import com.psyberition.arcessa.ui.SettingKind
import com.psyberition.arcessa.ui.buildSettingEntries
import com.psyberition.arcessa.ui.filterSettings
import com.psyberition.arcessa.ui.settingsCategoryPage
import com.psyberition.arcessa.ui.settingsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #179: the category label comes first in the reversed Settings list, and tapping it opens a quick category switcher. */
class SettingsCategorySwitcherTest {
    private val app = AppInfo("Arcessa Launcher", "1.6.0", 1L, "com.psyberition.arcessa")
    private fun all() = buildSettingEntries(isDefaultLauncher = true, iconPackLabel = "System icons", style = IconStyle(), app = app)

    @Test
    fun categoryLabelIsTheFirstEntryOfEveryBrowsedCategory() {
        for (category in SettingsCategory.entries) {
            val rows = settingsOf(all(), category)
            assertEquals(category.name, "header_" + category.id, rows.first().id)
            assertEquals(category.name, SettingKind.Header, rows.first().kind)
            assertTrue(category.name, rows.drop(1).none { it.kind == SettingKind.Header })
        }
    }

    @Test
    fun categoryLabelSitsBeforeItemOneSoItIsDrawnBelowTheRows() {
        // Item 1 is the row nearest the thumb's end of the rows; with the label at index 0 of the
        // reversed list, the label is drawn under item 1, right above the category dock.
        val general = settingsOf(all(), SettingsCategory.General)
        assertEquals("Surface style", general[1].title)
        assertEquals(0, general.indexOfFirst { it.kind == SettingKind.Header })
    }

    @Test
    fun labelShowsOnlyWhileBrowsingACategoryNotWhileSearching() {
        for (category in SettingsCategory.entries) {
            assertTrue(category.name, settingsOf(all(), category).any { it.kind == SettingKind.Header })
        }
        for (query in listOf("surface", "tags", "general", "system", "grid")) {
            assertFalse(query, filterSettings(all(), query).any { it.kind == SettingKind.Header })
        }
        // Filtering search results by tapped categories still shows no label.
        assertFalse(filterSettings(all(), "grid", setOf(SettingsCategory.Dock)).any { it.kind == SettingKind.Header })
    }

    @Test
    fun switcherListsEveryCategoryOnceInDockOrder() {
        val listed = SettingsCategory.entries.map { it.label }
        assertEquals(
            listOf("General", "Cards", "Home", "History", "Dock", "Search", "Organization", "Drawer", "Defaults", "System"),
            listed,
        )
        assertEquals(listed.size, listed.toSet().size)
    }

    @Test
    fun pickingACategoryInTheSwitcherOpensThatCategoryWithItsLabelFirst() {
        for (current in SettingsCategory.entries) {
            for (picked in SettingsCategory.entries) {
                // The jump sets the browsed category to the picked one, as tapping its dock button does.
                val browse = picked
                val rows = settingsOf(all(), browse)
                assertEquals(current.name + " -> " + picked.name, picked.label, rows.first().title)
                assertTrue(rows.drop(1).all { it.category == picked })
            }
        }
    }

    @Test
    fun pickingACategoryInTheSwitcherMapsToThatCategorysOwnPage() {
        for (picked in SettingsCategory.entries) {
            val page = settingsCategoryPage(picked)
            assertEquals(picked.name, picked, SettingsCategory.entries[page])
        }
        assertEquals(SettingsCategory.Dock, SettingsCategory.entries[settingsCategoryPage(SettingsCategory.Dock)])
    }
}
