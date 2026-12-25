package com.psyberition.arcessa

import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.ui.AppInfo
import com.psyberition.arcessa.ui.SettingId
import com.psyberition.arcessa.ui.SettingKind
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.ui.buildSettingEntries
import com.psyberition.arcessa.ui.filterSettings
import com.psyberition.arcessa.ui.infoButtonOnLeft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLayoutTest {
    private val app = AppInfo("Arcessa Launcher", "0.9.2", 24, "com.psyberition.arcessa")
    private fun entries() = buildSettingEntries(isDefaultLauncher = true, iconPackLabel = "System icons", style = IconStyle(), app = app)

    @Test fun infoButtonIsAlwaysOppositeTheGlyphOrSwitch() {
        // Right column / full-width right-handed cards: glyph right, info left.
        assertTrue(infoButtonOnLeft(glyphOnRight = true))
        // Left column / full-width left-handed cards: glyph left, info right.
        assertFalse(infoButtonOnLeft(glyphOnRight = false))
    }



    @Test fun maxHistoryIsGone() {
        assertTrue(entries().none { it.id == "history_max" || it.title == "Max" })
    }

    @Test fun dockOrderIsAChoiceThatDefaultsToCustomAndIsSearchable() {
        val row = entries().first { it.id == SettingId.DockOrder }
        assertEquals(SettingKind.Choice, row.kind)
        assertEquals("Custom", row.subtitle)
        val recent = buildSettingEntries(true, "System icons", IconStyle(), app, dockOrderLabel = "Most used")
            .first { it.id == SettingId.DockOrder }
        assertEquals("Most used", recent.subtitle)
        for (query in listOf("dock order", "sort favorites", "most used", "reorder")) {
            assertTrue(query, filterSettings(entries(), query).any { it.id == SettingId.DockOrder })
        }
        // It sits in the Dock category, between the Home and History categories.
        val ids = entries().map { it.id }
        assertTrue(ids.indexOf(SettingId.DockOrder) < ids.indexOf("header_dock"))
        assertTrue(ids.indexOf(SettingId.DockOrder) > ids.indexOf("header_home"))
    }



    @Test fun showHistoryOnOpenReplacesHomeMode() {
        // #200: the Home mode choice is gone; a toggle takes its place in the Home category.
        assertTrue(entries().none { it.id == "home_mode" })
        val row = entries().first { it.id == SettingId.ShowHistoryOnOpen }
        assertEquals("Show history on open", row.title)
        assertEquals(SettingKind.Toggle, row.kind)
        assertEquals(SettingsCategory.Home, row.category)
        assertFalse(row.checked)
        val help = row.description.orEmpty()
        assertTrue(help.contains("history"))
        assertTrue(help.contains("History mode"))
    }
}
