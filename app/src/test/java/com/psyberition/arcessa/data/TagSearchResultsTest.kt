package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tag search results (#177): a tag search shows either the tagged apps or the tag's folder, not both.
 * Apps are plain (name, tags) pairs, matched the way search matches them ([filterByLabel]).
 */
class TagSearchResultsTest {
    private data class App(val label: String, val tags: List<String> = emptyList())

    private val apps = listOf(
        App("Camera"),
        App("Files", tags = listOf("work")),
        App("Mail", tags = listOf("work", "home")),
        App("Workshop", tags = listOf("home")),
        App("Notes", tags = listOf("homework")),
    )

    /** Tags that exist, as folders. */
    private val tags = setOf("work", "home", "homework", "empty")

    /** The folders search lists for [query], as Directory.matchingFolders picks them. */
    private fun folders(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val (starts, contains) = tags.filter { q in it }.sorted().partition { it.startsWith(q) }
        return starts + contains
    }

    private fun matched(query: String) = filterByLabel(apps, query, { it.label }, tags = { it.tags })

    /** The app and folder cards search shows for [query], as Directory.results builds them. */
    private fun results(query: String, mode: TagSearchResults, knownTags: Boolean = true): List<String> {
        val shownFolders = if (knownTags && TagSearch.showsFolders(mode)) folders(query) else emptyList()
        val kept = TagSearch.apps(matched(query), query, mode, shownFolders.isNotEmpty()) { it.label }
        return kept.map { it.label } + shownFolders.map { "folder:" + it }
    }

    @Test
    fun appsIsTheDefaultAndUnknownSavedValuesFallBackToIt() {
        assertEquals(TagSearchResults.Apps, TagSearchResults.DEFAULT)
        assertEquals(TagSearchResults.Apps, TagSearchResults.fromId(null))
        assertEquals(TagSearchResults.Apps, TagSearchResults.fromId("both"))
        assertEquals(TagSearchResults.Folder, TagSearchResults.fromId("folder"))
        assertEquals(TagSearchResults.Apps, TagSearchResults.fromId("apps"))
    }

    @Test
    fun appsModeListsTheTaggedAppsAndNoFolder() {
        assertEquals(listOf("Workshop", "Files", "Mail", "Notes"), results("work", TagSearchResults.Apps))
    }

    @Test
    fun folderModeListsTheFolderAndLeavesOutAppsMatchedOnlyByTheTag() {
        assertEquals(listOf("Workshop", "folder:work", "folder:homework"), results("work", TagSearchResults.Folder))
    }

    @Test
    fun folderModeKeepsAnAppWhoseOwnNameMatchesEvenWhenItHasTheTag() {
        // "Workshop" carries "home", and its name contains "work" too: a name match, so it stays.
        assertTrue("Workshop" in results("work", TagSearchResults.Folder))
        assertFalse("Files" in results("work", TagSearchResults.Folder))
        // A name match that starts with the query comes before other name matches, as before.
        val more = apps + App("Work chat", tags = listOf("work"))
        val kept = TagSearch.apps(filterByLabel(more, "work", { it.label }, tags = { it.tags }), "work", TagSearchResults.Folder, true) { it.label }
        assertEquals(listOf("Workshop", "Work chat"), kept.map { it.label })
    }

    @Test
    fun matchingIgnoresCase() {
        assertEquals(results("work", TagSearchResults.Folder), results("WORK", TagSearchResults.Folder))
        assertEquals(results("work", TagSearchResults.Apps), results("Work", TagSearchResults.Apps))
        assertEquals(results("work", TagSearchResults.Folder), results("  WoRk ", TagSearchResults.Folder))
    }

    @Test
    fun anAppWithSeveralTagsIsLeftOutWhenAnyMatchingFolderIsShown() {
        // Mail has "work" and "home": in Folder mode each tag's folder stands for it.
        assertEquals(listOf("folder:home", "folder:homework"), results("home", TagSearchResults.Folder))
        assertEquals(listOf("Mail", "Workshop", "Notes"), results("home", TagSearchResults.Apps))
    }

    @Test
    fun aPartialTagQueryStillShowsTheFoldersItMatches() {
        assertEquals(listOf("Workshop", "folder:work", "folder:homework"), results("wor", TagSearchResults.Folder))
        assertEquals(listOf("folder:homework"), results("homew", TagSearchResults.Folder))
    }

    @Test
    fun anEmptyFolderIsStillShownInFolderMode() {
        assertEquals(listOf("folder:empty"), results("empty", TagSearchResults.Folder))
        assertEquals(emptyList<String>(), results("empty", TagSearchResults.Apps))
    }

    @Test
    fun tagOnlyAppsStayWhenNoFolderCardIsListed() {
        // Tags not known yet: no folders can be listed, so Folder mode keeps the tagged apps.
        assertEquals(results("work", TagSearchResults.Apps), results("work", TagSearchResults.Folder, knownTags = false))
        // Words spread over two tags match the apps, but no single tag contains the whole query as a folder.
        assertEquals(listOf("Mail", "Workshop", "Notes"), results("work home", TagSearchResults.Folder))
        assertEquals(listOf("Mail", "Workshop", "Notes"), results("work home", TagSearchResults.Apps))
    }

    @Test
    fun queriesThatMatchNoTagAreUnchangedInBothModes() {
        assertEquals(listOf("Camera"), results("cam", TagSearchResults.Apps))
        assertEquals(listOf("Camera"), results("cam", TagSearchResults.Folder))
        assertEquals(emptyList<String>(), results("zzz", TagSearchResults.Folder))
    }

    @Test
    fun nameMatchingUsesTheShownNameOnly() {
        assertTrue(TagSearch.matchesName("Workshop", "work"))
        assertTrue(TagSearch.matchesName("Play Store", "store play"))
        assertFalse(TagSearch.matchesName("Files", "work"))
        assertFalse(TagSearch.matchesName("Camera", "   "))
    }

    @Test
    fun theChoiceIsBackedUpAsAStringSetting() {
        assertEquals(SettingsBackup.Kind.S, SettingsBackup.expectedKind(SettingsBackup.MAIN, "tag_search_results"))
        assertEquals("tag_search_results", AppRepository.PREF_TAG_SEARCH_RESULTS)
    }
}
