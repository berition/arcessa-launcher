package com.psyberition.arcessa.ui

import com.psyberition.arcessa.data.SettingsCategory

/**
 * The Settings category whose list a pager page shows (#180).
 *
 * Each pager page is bound to its own category by [page] alone. It never depends on which page is
 * current, so when `currentPage` flips at the halfway point of a swipe, no page changes its content
 * or its list state.
 */
internal fun settingsPagerPageCategory(
    page: Int,
    categories: List<SettingsCategory> = SettingsCategory.entries,
): SettingsCategory = categories[page.coerceIn(0, categories.lastIndex)]

/**
 * Whether a change of the browsed category should move the Settings pager (#180).
 *
 * Only when the pager is idle and not already on [target]. While a swipe or its fling is running the
 * pager is left alone, so the page keeps following the finger and settles on its own; the settled
 * page then updates the browsed category.
 */
internal fun settingsPagerFollowsBrowse(target: Int, currentPage: Int, scrollInProgress: Boolean): Boolean =
    target >= 0 && target != currentPage && !scrollInProgress
