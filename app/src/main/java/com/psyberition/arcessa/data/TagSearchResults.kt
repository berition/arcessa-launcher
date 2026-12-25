package com.psyberition.arcessa.data

/**
 * Settings > Organization > "Tag search results" (#177): what search shows when the query matches a tag.
 * Searching a tag used to return both the tag's folder card and the apps tagged with it; now it shows
 * one or the other.
 */
enum class TagSearchResults(val id: String, val label: String, val summary: String) {
    /** The apps that have the tag, and no folder card. How tags have always been found in search. */
    Apps("apps", "Apps", "Show the apps that have the tag"),

    /** The tag's folder card, and not the apps that matched only through that tag. */
    Folder("folder", "Folder", "Show the tag's folder instead of its apps"),
    ;

    companion object {
        /**
         * Apps by default: searching a tag still finds the tagged apps, as it did before folders were
         * listed in search, and nothing disappears when no folder card would take its place.
         */
        val DEFAULT: TagSearchResults = Apps

        /** The choice saved as [id]; anything unknown (or nothing saved) is [DEFAULT]. */
        fun fromId(id: String?): TagSearchResults = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** How the "Tag search results" choice shapes the search results (#177). Pure, so it is unit tested. */
object TagSearch {
    /** Whether the folder cards of matching tags are listed. */
    fun showsFolders(mode: TagSearchResults): Boolean = mode == TagSearchResults.Folder

    /** Whether [label] (the name shown) matches every word of [query] by itself, without any tag. */
    fun matchesName(label: String, query: String): Boolean {
        val words = queryWords(query)
        if (words.isEmpty()) return false
        val own = label.lowercase()
        return words.all { it in own }
    }

    /**
     * The apps [matched] by [query] (name matches first, then tag-only matches, as [filterByLabel] orders
     * them) that stay in the results. In Folder mode, once the query lists at least one folder card
     * ([foldersShown]), the apps that matched only through a tag are left out, since their folder stands
     * for them; an app whose own name matches stays. When no folder card is listed (Apps mode, the tags
     * not known yet, or no tag matching the query as a folder), every matched app stays, so a tag match
     * never vanishes with nothing in its place.
     */
    fun <T> apps(matched: List<T>, query: String, mode: TagSearchResults, foldersShown: Boolean, label: (T) -> String): List<T> =
        if (mode == TagSearchResults.Folder && foldersShown) matched.filter { matchesName(label(it), query) } else matched
}
