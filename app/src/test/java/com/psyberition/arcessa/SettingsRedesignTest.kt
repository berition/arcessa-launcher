package com.psyberition.arcessa

import com.psyberition.arcessa.data.CategoryDock
import com.psyberition.arcessa.data.HandOrder
import com.psyberition.arcessa.data.CardBackground
import com.psyberition.arcessa.data.GridSettings
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.data.SurfaceArea
import com.psyberition.arcessa.ui.AppInfo
import com.psyberition.arcessa.ui.SettingId
import com.psyberition.arcessa.ui.SettingKind
import com.psyberition.arcessa.ui.buildSettingEntries
import com.psyberition.arcessa.ui.filterSettings
import com.psyberition.arcessa.ui.settingsCategoryPage
import com.psyberition.arcessa.ui.settingsOf
import com.psyberition.arcessa.ui.settingsPagerUsesAnimation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 1.6 Settings: categories, their rows in order (item 1 nearest the thumb), and search across them. */
class SettingsRedesignTest {
    private val app = AppInfo("Arcessa Launcher", "1.6.0", 1L, "com.psyberition.arcessa")
    private fun all(style: IconStyle = IconStyle(), grid: GridSettings = GridSettings().resolveLabels(), importExport: Boolean = false) =
        buildSettingEntries(isDefaultLauncher = true, iconPackLabel = "System icons", style = style, app = app, gridSettings = grid, importExport = importExport)

    private fun titles(category: SettingsCategory) = settingsOf(all(), category).filter { it.kind != SettingKind.Header }.map { it.title }

    @Test
    fun everyCategoryListsItsRowsInTheIssueOrder() {
        assertEquals(listOf("Surface style", "Border", "Wallpaper", "Lefty Mode", "Force portrait", "Hidden apps"), titles(SettingsCategory.General))
        assertEquals(listOf("Surface style", "Border", "Name tags", "Icon pack", "Icon shape", "Force shape"), titles(SettingsCategory.Cards))
        assertEquals(
            listOf("Surface style", "Border", "Home mode", "Grid size", "Name tags"),
            titles(SettingsCategory.Home),
        )
        assertEquals(
            listOf("History grid", "History tags", "Add new apps", "Excluded", "Reset"),
            titles(SettingsCategory.History),
        )
        assertEquals(listOf("Surface style", "Border", "Grid size", "Name tags", "Order"), titles(SettingsCategory.Dock))
        assertEquals(
            listOf("Surface style", "Border", "Grid size", "Exclude favorites", "Name tags", "Search apps", "App shortcuts", "Contact info", "Device settings"),
            titles(SettingsCategory.Search),
        )
        assertEquals(listOf("Tags"), titles(SettingsCategory.Organization))
        assertEquals(listOf("Surface style", "Border", "Grid size", "Exclude favorites", "Name tags"), titles(SettingsCategory.Drawer))
        assertEquals(listOf("Calls", "Messages", "Set default launcher"), titles(SettingsCategory.Defaults))
        assertEquals(listOf("Reload Arcessa", "Updates", "Send feedback", "Arcessa Launcher", "Restore factory defaults"), titles(SettingsCategory.System))
    }

    @Test
    fun eachCategoryStartsWithItsHeaderAtTheBottom() {
        // #179: the reversed list draws index 0 at the bottom, between the category dock and the rows.
        for (category in SettingsCategory.entries) {
            val rows = settingsOf(all(), category)
            assertEquals(SettingKind.Header, rows.first().kind)
            assertEquals(category.label, rows.first().title)
            assertEquals(1, rows.count { it.kind == SettingKind.Header })
        }
    }

    @Test
    fun droppedRowsAreGone() {
        val ids = all().map { it.id }
        for (gone in listOf(SettingId.LargeIcons, SettingId.CompactSearchBar, SettingId.DefaultSearch, SettingId.PickWallpaper, SettingId.ChangeWallpaper)) {
            assertFalse(gone, gone in ids)
        }
        assertFalse(all().any { it.id == SettingId.gridCard(GridSurface.HiddenApps) })
    }

    @Test
    fun searchSpansEveryCategoryAndFiltersByTheTappedOnes() {
        val everything = filterSettings(all(), "surface")
        assertTrue(everything.map { it.category }.toSet().containsAll(listOf(SettingsCategory.General, SettingsCategory.Cards, SettingsCategory.Dock)))
        val docked = filterSettings(all(), "surface", setOf(SettingsCategory.Dock))
        assertTrue(docked.all { it.category == SettingsCategory.Dock })
        assertTrue(docked.any { it.id == SettingId.surfaceStyle(SurfaceArea.Dock) })
        val two = filterSettings(all(), "border", setOf(SettingsCategory.Dock, SettingsCategory.Search))
        assertEquals(setOf(SettingsCategory.Dock, SettingsCategory.Search), two.map { it.category }.toSet())
        assertTrue(filterSettings(all(), "surface").none { it.kind == SettingKind.Header })
    }

    @Test
    fun oldNamesStillFindTheirRows() {
        assertTrue(filterSettings(all(), "card background").any { it.id == SettingId.CardBackground })
        assertTrue(filterSettings(all(), "default search").any { it.id == SettingId.SearchApps })
        assertTrue(filterSettings(all(), "left handed").any { it.id == SettingId.LeftHanded })
        assertTrue(filterSettings(all(), "factory reset").any { it.id == SettingId.FactoryReset })
        assertTrue(filterSettings(all(), "bug report").any { it.id == SettingId.SendFeedback })
        assertEquals(SettingId.HiddenApps, filterSettings(all(), "pin").first().id)
    }

    @Test
    fun cardsSurfaceStyleShowsTheCardBackgroundChoice() {
        val auto = all().first { it.id == SettingId.CardBackground }
        assertEquals(SettingsCategory.Cards, auto.category)
        assertTrue(auto.subtitle.orEmpty().startsWith("Auto"))
        assertEquals("Adaptive", all(IconStyle(cardBackground = CardBackground.Adaptive)).first { it.id == SettingId.CardBackground }.subtitle)
    }

    @Test
    fun nameTagRowsDefaultToAutoAndCardsIsTheAppWideToggle() {
        val rows = all()
        assertTrue(rows.first { it.id == SettingId.CardsNameTags }.checked)
        assertEquals("Auto (On)", rows.first { it.id == SettingId.nameTags(GridSurface.Dock) }.subtitle)
        val dockOff = all(grid = GridSettings().resolveLabels().withLabelChoice(GridSurface.Dock, false))
        assertEquals("Off", dockOff.first { it.id == SettingId.nameTags(GridSurface.Dock) }.subtitle)
        assertEquals(SettingKind.Toggle, rows.first { it.id == SettingId.nameTags(GridSurface.Drawer) }.kind)
        assertTrue(rows.first { it.id == SettingId.nameTags(GridSurface.Drawer) }.tri)
    }

    @Test
    fun gridRowsOpenAWindowAndKeepTheirIds() {
        val dock = all().first { it.id == SettingId.gridCard(GridSurface.Dock) }
        assertEquals(SettingKind.GridSize, dock.kind)
        assertEquals(SettingsCategory.Dock, dock.category)
        assertEquals(GridSurface.Dock, SettingId.gridSurface(dock.id))
    }

    @Test
    fun importExportIsListedOnlyWhenOffered() {
        assertFalse(all().any { it.id == SettingId.ImportExport })
        val rows = all(importExport = true)
        assertEquals(SettingsCategory.System, rows.first { it.id == SettingId.ImportExport }.category)
    }

    @Test
    fun settingsPagerAnimatesOnlyAdjacentPageJumps() {
        assertTrue(settingsPagerUsesAnimation(fromPage = 0, toPage = 0))
        assertTrue(settingsPagerUsesAnimation(fromPage = 0, toPage = 1))
        assertTrue(settingsPagerUsesAnimation(fromPage = 4, toPage = 3))
        // Multi-page jumps snap straight to the target so intermediate pages cannot settle (#195).
        assertFalse(settingsPagerUsesAnimation(fromPage = 0, toPage = 2))
        assertFalse(settingsPagerUsesAnimation(fromPage = 0, toPage = 4))
        assertFalse(settingsPagerUsesAnimation(fromPage = 9, toPage = 0))
    }

    @Test
    fun everyDisplayedCategoryButtonMapsToItsOwnPagerPage() {
        // Each dock button maps to its own index in SettingsCategory.entries across every page split
        // and both handedness modes (#195).
        val seen = mutableListOf<SettingsCategory>()
        for (perPage in 1..SettingsCategory.entries.size) {
            for (leftHanded in listOf(false, true)) {
                val displayed = CategoryDock.pages(perPage).flatMap { HandOrder.arrange(it, leftHanded) }
                assertEquals(SettingsCategory.entries.toSet(), displayed.toSet())
                assertEquals(SettingsCategory.entries.size, displayed.size)
                for (category in displayed) {
                    val page = settingsCategoryPage(category)
                    assertEquals(category, SettingsCategory.entries[page])
                }
                if (perPage == 5 && !leftHanded) seen += displayed
            }
        }
        assertEquals(SettingsCategory.entries.size, seen.size)
    }

    @Test
    fun dockCategoryMapsToPageFour() {
        assertEquals(4, settingsCategoryPage(SettingsCategory.Dock))
        assertEquals(SettingsCategory.Dock, SettingsCategory.entries[settingsCategoryPage(SettingsCategory.Dock)])
    }

    @Test
    fun surfaceRowIdsRoundTrip() {
        for (area in SurfaceArea.entries) {
            assertEquals(area, SettingId.surfaceStyleArea(SettingId.surfaceStyle(area)))
            assertEquals(area, SettingId.surfaceBorderArea(SettingId.surfaceBorder(area)))
        }
    }
}
