package com.psyberition.arcessa.data

/** What the home screen's empty-space long-press menu offers (#145). */
enum class HomeMenuItem { AddWidget, Wallpaper }

object HomeMenu {
    /**
     * The entries of the empty-space menu on the home of [mode]. Widgets live on the Grid home only, so only Grid
     * offers Add widget (and Wallpaper). The History home
     * offer Wallpaper only.
     */
    fun items(mode: HomeMode): List<HomeMenuItem> =
        if (mode == HomeMode.Grid) listOf(HomeMenuItem.AddWidget, HomeMenuItem.Wallpaper)
        else listOf(HomeMenuItem.Wallpaper)
}
