package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAppShortcutsTest {
    private fun owner(pkg: String, user: Int = 0) = SearchAppShortcuts.Owner(pkg, user)

    private val discord = owner("com.discord")
    private val chrome = owner("com.android.chrome")
    private val maps = owner("com.google.android.apps.maps")

    @Test fun eachAppGetsItsOwnShortcutsInShortcutOrder() {
        val shortcuts = listOf(discord, chrome, discord, maps, discord)
        assertEquals(
            listOf(listOf(0, 2, 4), listOf(1)),
            SearchAppShortcuts.indexesAfterApps(listOf(discord, chrome), shortcuts),
        )
    }

    @Test fun anAppWithoutShortcutsGetsNone() {
        assertEquals(
            listOf(emptyList<Int>(), listOf(0)),
            SearchAppShortcuts.indexesAfterApps(listOf(maps, discord), listOf(discord)),
        )
    }

    @Test fun shortcutsOfAppsThatDidNotMatchAreNotPlaced() {
        val placed = SearchAppShortcuts.indexesAfterApps(listOf(chrome), listOf(discord, discord)).flatten()
        assertTrue(placed.isEmpty())
    }

    @Test fun theSamePackageInAnotherProfileIsADifferentApp() {
        val workDiscord = owner("com.discord", 10)
        val shortcuts = listOf(discord, workDiscord, discord, workDiscord)
        assertEquals(
            listOf(listOf(1, 3), listOf(0, 2)),
            SearchAppShortcuts.indexesAfterApps(listOf(workDiscord, discord), shortcuts),
        )
    }

    @Test fun twoActivitiesOfOneAppListItsShortcutsOnce() {
        val shortcuts = listOf(discord, chrome, discord)
        assertEquals(
            listOf(listOf(0, 2), emptyList<Int>(), listOf(1)),
            SearchAppShortcuts.indexesAfterApps(listOf(discord, discord, chrome), shortcuts),
        )
    }

    @Test fun noMatchingAppsOrNoShortcuts() {
        assertEquals(emptyList<List<Int>>(), SearchAppShortcuts.indexesAfterApps(emptyList(), listOf(discord)))
        assertEquals(listOf(emptyList<Int>()), SearchAppShortcuts.indexesAfterApps(listOf(discord), emptyList()))
        assertEquals(emptyList<List<Int>>(), SearchAppShortcuts.indexesAfterApps(emptyList(), emptyList()))
    }

    @Test fun everyShortcutIsPlacedAtMostOnce() {
        val apps = listOf(discord, chrome, discord, maps, chrome)
        val shortcuts = listOf(discord, discord, chrome, maps, owner("other"))
        val placed = SearchAppShortcuts.indexesAfterApps(apps, shortcuts).flatten()
        assertEquals(placed.distinct(), placed)
        assertEquals(listOf(0, 1, 2, 3), placed.sorted())
    }

    @Test fun aShortcutListedBesideItsAppIsNotRepeatedAmongLabelMatches() {
        // Mirrors Directory.results: shortcuts beside their app come first, and the label matches skip them.
        data class Shortcut(val key: String, val owner: SearchAppShortcuts.Owner, val label: String)
        val shortcuts = listOf(
            Shortcut("discord-dm", discord, "Discord Dan"),
            Shortcut("discord-new", discord, "New message"),
            Shortcut("chrome-discord", chrome, "Discord web"),
        )
        val beside = SearchAppShortcuts.indexesAfterApps(listOf(discord), shortcuts.map { it.owner })
        val placed = beside.flatten().mapTo(HashSet()) { shortcuts[it].key }
        val labelMatches = filterByLabel(shortcuts, "discord", { it.label }).filter { it.key !in placed }
        assertEquals(listOf("discord-dm", "discord-new"), beside.single().map { shortcuts[it].key })
        assertEquals(listOf("chrome-discord"), labelMatches.map { it.key })
    }
}
