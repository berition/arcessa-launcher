package com.psyberition.arcessa.data

/**
 * Search shows an app's shortcuts alongside it (#222): when an app matches the query, all of its
 * shortcuts follow it in the results, even those whose own label doesn't match.
 */
object SearchAppShortcuts {
    /** The app a shortcut belongs to: its package and its profile. */
    data class Owner(val packageName: String, val userHash: Int)

    /**
     * For each app in [apps] (the matching apps, in result order), the indexes into [shortcuts] of that
     * app's shortcuts, in the order of [shortcuts]. A shortcut belongs to the app with the same package
     * and profile. When several matching apps share a package and profile (two launcher activities of
     * one app), only the first of them gets the shortcuts, so none is listed twice.
     */
    fun indexesAfterApps(apps: List<Owner>, shortcuts: List<Owner>): List<List<Int>> {
        if (apps.isEmpty()) return emptyList()
        val byOwner = HashMap<Owner, MutableList<Int>>()
        shortcuts.forEachIndexed { index, owner -> byOwner.getOrPut(owner) { ArrayList() } += index }
        val placed = HashSet<Owner>()
        return apps.map { owner ->
            if (placed.add(owner)) byOwner[owner].orEmpty() else emptyList()
        }
    }
}
