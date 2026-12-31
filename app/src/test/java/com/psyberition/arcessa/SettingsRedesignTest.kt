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
import com.psyberition.arcessa.ui.settingsCategoryAfterSettle
import com.psyberition.arcessa.ui.settingsCategoryOpenedByTap
import com.psyberition.arcessa.ui.settingsCategoryPage
import com.psyberition.arcessa.ui.settingsOf
import com.psyberition.arcessa.ui.settingsPagerAnimates
import com.psyberition.arcessa.ui.settingsRequestedPageAfterSwipe
import com.psyberition.arcessa.ui.settingsTapStillPending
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
    fun eachCategoryEndsWithItsHeaderOnTop() {
        for (category in SettingsCategory.entries) {
            val rows = settingsOf(all(), category)
            assertEquals(SettingKind.Header, rows.last().kind)
            assertEquals(category.label, rows.last().title)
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
    fun settingsPagerAnimatesOnlyWhenTheTargetPageDiffers() {
        assertTrue(settingsPagerAnimates(target = 2, currentPage = 0))
        assertFalse(settingsPagerAnimates(target = 1, currentPage = 1))
        assertFalse(settingsPagerAnimates(target = -1, currentPage = 0))
        // A pre-jump can leave currentPage on the target while the pager has not settled there.
        assertTrue(settingsPagerAnimates(target = 4, currentPage = 4, settledPage = 0))
    }

    @Test
    fun tappingACategoryIconOpensThatCategory() {
        for (category in SettingsCategory.entries) {
            assertEquals(category, settingsCategoryOpenedByTap(category))
            assertEquals(category, settingsCategoryAfterSettle(settingsCategoryPage(category), settingsCategoryPage(category)))
        }
    }

    @Test
    fun everyDisplayedCategoryButtonMapsToItsOwnPagerPage() {
        // Each dock button calls back with the category it draws, on every page split and both handedness
        // modes, and that category's pager page is its own index in category order (#195).
        val seen = mutableListOf<SettingsCategory>()
        for (perPage in 1..SettingsCategory.entries.size) {
            for (leftHanded in listOf(false, true)) {
                val displayed = CategoryDock.pages(perPage).flatMap { HandOrder.arrange(it, leftHanded) }
                assertEquals(SettingsCategory.entries.toSet(), displayed.toSet())
                assertEquals(SettingsCategory.entries.size, displayed.size)
                for (category in displayed) {
                    val opened = settingsCategoryOpenedByTap(category)
                    val page = settingsCategoryPage(opened)
                    assertEquals(category, SettingsCategory.entries[page])
                    assertEquals(category, settingsCategoryAfterSettle(settledPage = page, requestedPage = page))
                    // A pre-jump landing on any other page keeps the tapped category.
                    for (other in SettingsCategory.entries.indices) {
                        if (other != page) assertEquals(category, settingsCategoryAfterSettle(settledPage = other, requestedPage = page))
                    }
                }
                if (perPage == 5 && !leftHanded) seen += displayed
            }
        }
        assertEquals(SettingsCategory.entries.size, seen.size)
    }

    @Test
    fun tappingTheDockIconOpensDockSettings() {
        val dockPage = settingsCategoryPage(SettingsCategory.Dock)
        assertEquals(4, dockPage)
        assertEquals(SettingsCategory.Dock, settingsCategoryOpenedByTap(SettingsCategory.Dock))
        assertEquals(SettingsCategory.Dock, settingsCategoryAfterSettle(dockPage, dockPage))
        // From General, Dock is far enough that the pager pre-jumps; that landing must not open Home or History.
        assertEquals(SettingsCategory.Dock, settingsCategoryAfterSettle(settledPage = 2, requestedPage = dockPage))
        assertEquals(SettingsCategory.Dock, settingsCategoryAfterSettle(settledPage = 3, requestedPage = dockPage))
        assertTrue(settingsTapStillPending(settledPage = 2, requestedPage = dockPage))
        assertFalse(settingsTapStillPending(settledPage = dockPage, requestedPage = dockPage))
        assertTrue(settingsPagerAnimates(target = dockPage, currentPage = 0))
    }

    @Test
    fun swipingWithoutATapFollowsTheSettledCategory() {
        assertEquals(SettingsCategory.Cards, settingsCategoryAfterSettle(settledPage = 1, requestedPage = -1))
        assertEquals(SettingsCategory.Search, settingsCategoryAfterSettle(settledPage = 5, requestedPage = -1))
        assertFalse(settingsTapStillPending(settledPage = 1, requestedPage = -1))
    }

    @Test
    fun swipingDuringATapLetsLaterSwipesFollowTheSettledCategory() {
        val dockPage = settingsCategoryPage(SettingsCategory.Dock)
        // Tap Dock, then a swipe cancels the animation before it settles on Dock.
        assertEquals(SettingsCategory.Dock, settingsCategoryAfterSettle(settledPage = 2, requestedPage = dockPage))
        val afterSwipe = settingsRequestedPageAfterSwipe()
        assertEquals(-1, afterSwipe)
        // With the pending tap cleared, the swipe settle and later swipes follow the pager.
        assertEquals(SettingsCategory.Home, settingsCategoryAfterSettle(settledPage = 2, requestedPage = afterSwipe))
        assertEquals(SettingsCategory.Cards, settingsCategoryAfterSettle(settledPage = 1, requestedPage = afterSwipe))
        assertEquals(SettingsCategory.Search, settingsCategoryAfterSettle(settledPage = 5, requestedPage = afterSwipe))
        assertFalse(settingsTapStillPending(settledPage = 2, requestedPage = afterSwipe))
    }

    @Test
    fun surfaceRowIdsRoundTrip() {
        for (area in SurfaceArea.entries) {
            assertEquals(area, SettingId.surfaceStyleArea(SettingId.surfaceStyle(area)))
            assertEquals(area, SettingId.surfaceBorderArea(SettingId.surfaceBorder(area)))
        }
    }
}
