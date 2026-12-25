package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemMenuTest {
    private fun app(
        source: ItemMenuSource,
        onHome: Boolean = true,
        favorite: Boolean = true,
        homeActions: Boolean = true,
        uninstall: Boolean = true,
    ) = ItemMenuFacts(source, homeActions, onHome, canFavorite = true, isFavorite = favorite, isApp = true, isContact = false, isShortcut = false, linked = false, canUninstall = uninstall)

    /** The menu as drawn, top row first, each row left to right (null = empty cell), for [leftHanded]. */
    private fun layout(f: ItemMenuFacts, leftHanded: Boolean): List<List<ItemMenuAction?>> {
        val slots = ItemMenu.slots(f)
        val count = slots.size
        val rows = (count + 1) / 2
        return (0 until rows).map { row ->
            (0 until 2).map { col ->
                val i = HandOrder.indexAt(row * 2 + col, count, 2, leftHanded)
                if (i in 0 until count) slots[i] else null
            }
        }
    }

    private val RH = ItemMenuAction.RemoveFromHome
    private val RF = ItemMenuAction.RemoveFromFavorites
    private val AI = ItemMenuAction.AppInfo

    @Test
    fun homeMenuWithTwoRemovesRightHanded() {
        // Thumb on the right: thumb side is the right column, far side the left.
        assertEquals(
            listOf(
                listOf(ItemMenuAction.Uninstall, null),
                listOf(ItemMenuAction.Hide, ItemMenuAction.ExcludeFromHistory),
                listOf(RF, ItemMenuAction.EditTags),
                listOf(RH, AI),
            ),
            layout(app(ItemMenuSource.Home), leftHanded = false),
        )
    }

    @Test
    fun homeMenuWithTwoRemovesLeftHanded() {
        // Thumb on the left: mirrored.
        assertEquals(
            listOf(
                listOf(null, ItemMenuAction.Uninstall),
                listOf(ItemMenuAction.ExcludeFromHistory, ItemMenuAction.Hide),
                listOf(ItemMenuAction.EditTags, RF),
                listOf(AI, RH),
            ),
            layout(app(ItemMenuSource.Home), leftHanded = true),
        )
    }

    @Test
    fun dockPutsRemoveFromFavoritesFirstOnTheFarSide() {
        val right = layout(app(ItemMenuSource.Dock), leftHanded = false)
        assertEquals(listOf(RF, AI), right.last())
        assertEquals(RH, right[right.size - 2][0])
        val left = layout(app(ItemMenuSource.Dock), leftHanded = true)
        assertEquals(listOf(AI, RF), left.last())
        assertEquals(RH, left[left.size - 2][1])
    }

    @Test
    fun historyPutsRemoveFromHistoryFirstOnTheFarSide() {
        val bottom = layout(app(ItemMenuSource.History), leftHanded = false).last()
        assertEquals(ItemMenuAction.RemoveFromHistory, bottom[0])
        assertEquals(AI, bottom[1])
    }

    @Test
    fun removeNeverSitsInTheThumbCorner() {
        for (source in ItemMenuSource.entries) for (leftHanded in listOf(false, true)) {
            val bottom = layout(app(source), leftHanded).last()
            val thumb = if (leftHanded) bottom[0] else bottom[1]
            assertFalse(thumb != null && ItemMenu.isRemove(thumb))
            assertFalse(thumb != null && ItemMenu.isFarSide(thumb))
        }
    }

    @Test
    fun notOnHomeHasNoAddToHomeAndAppInfoTakesTheThumbCorner() {
        // #92: things go on Home by dragging them there, so the menu has no Add to Home.
        val f = app(ItemMenuSource.Grid, onHome = false, favorite = false)
        assertTrue(ItemMenuAction.RemoveFromHome !in ItemMenu.actions(f))
        val right = layout(f, leftHanded = false).last()
        assertEquals(ItemMenuAction.AppInfo, right[1])
        val left = layout(f, leftHanded = true).last()
        assertEquals(ItemMenuAction.AppInfo, left[0])
    }

    @Test
    fun destructiveActionsWithoutRemoveStartAboveTheBottomRow() {
        // History home, not a favorite: no Remove at all, but Hide app and Uninstall remain.
        val f = app(ItemMenuSource.Grid, homeActions = false, favorite = false)
        val right = layout(f, leftHanded = false)
        assertEquals(listOf(null, AI), right.last())
        assertEquals(ItemMenuAction.Hide, right[right.size - 2][0])
        assertTrue(right.none { RH in it || RF in it })
    }

    @Test
    fun singleRemoveStaysOnTheFarSideOfTheBottomRow() {
        // A settings page on Home: only Remove from Home.
        val f = ItemMenuFacts(ItemMenuSource.Home, homeActions = true, onHome = true, canFavorite = false, isFavorite = false, isApp = false, isContact = false, isShortcut = false, linked = false, canUninstall = false)
        assertEquals(listOf(listOf<ItemMenuAction?>(RH, null)), layout(f, leftHanded = false))
        assertEquals(listOf(listOf<ItemMenuAction?>(null, RH)), layout(f, leftHanded = true))
        assertNull(layout(f, leftHanded = false)[0][1])
    }

    @Test
    fun removesAreMarked() {
        assertTrue(ItemMenu.isRemove(RH))
        assertTrue(ItemMenu.isRemove(RF))
        assertFalse(ItemMenu.isRemove(ItemMenuAction.Uninstall))
    }

    @Test
    fun noMoveActions() {
        assertTrue(ItemMenu.actions(app(ItemMenuSource.Home)).none { it.name.startsWith("Move") })
    }

    @Test
    fun noRenameAction() {
        // Renaming is a tap on the menu title instead (#65).
        assertTrue(ItemMenuAction.entries.none { it.name == "Rename" })
        val contact = ItemMenuFacts(ItemMenuSource.Grid, homeActions = true, onHome = false, canFavorite = true, isFavorite = false, isApp = false, isContact = true, isShortcut = false, linked = true, canUninstall = false)
        val shortcut = contact.copy(isContact = false, isShortcut = true)
        for (source in ItemMenuSource.entries) {
            assertTrue(ItemMenu.actions(app(source)).none { it.name == "Rename" })
        }
        assertTrue(ItemMenu.actions(contact).none { it.name == "Rename" })
        assertTrue(ItemMenu.actions(shortcut).none { it.name == "Rename" })
    }

    @Test fun folderMenuOffersItsAppsAndRemoveFromHomeOnTheFarSide() {
        // #143: a folder can't be favorited; its tag editor is on the thumb side, Remove from Home away from it.
        val f = ItemMenuFacts(ItemMenuSource.Home, homeActions = true, onHome = true, canFavorite = false, isFavorite = false, isApp = false, isContact = false, isShortcut = false, linked = false, canUninstall = false, isFolder = true)
        assertEquals(listOf(ItemMenuAction.EditFolderApps, ItemMenuAction.RemoveFromHome), ItemMenu.slots(f))
        assertTrue(ItemMenu.isFarSide(ItemMenuAction.RemoveFromHome))
        assertFalse(ItemMenu.isFarSide(ItemMenuAction.EditFolderApps))
    }

    @Test fun appInAFolderPutsRemoveFromFolderFirstOnTheFarSide() {
        val f = app(ItemMenuSource.Grid, onHome = false, favorite = false).copy(inFolder = true)
        val slots = ItemMenu.slots(f)
        // Logical 1 is the bottom row's far-side cell.
        assertEquals(ItemMenuAction.RemoveFromFolder, slots[1])
        assertTrue(ItemMenu.isRemove(ItemMenuAction.RemoveFromFolder))
        assertTrue(ItemMenu.isFarSide(ItemMenuAction.RemoveFromFolder))
    }

    @Test fun noRemoveFromFolderOutsideAFolder() {
        assertFalse(ItemMenuAction.RemoveFromFolder in ItemMenu.slots(app(ItemMenuSource.Grid)))
    }
}
