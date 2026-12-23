package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The home's empty-space long-press menu (#145), with widgets Grid-only. */
class HomeMenuTest {
    @Test
    fun gridOffersAddWidgetAndWallpaper() {
        assertEquals(listOf(HomeMenuItem.AddWidget, HomeMenuItem.Wallpaper), HomeMenu.items(HomeMode.Grid))
    }

    @Test
    fun historyOffersWallpaperOnly() {
        assertEquals(listOf(HomeMenuItem.Wallpaper), HomeMenu.items(HomeMode.History))
    }

    @Test
    fun onlyGridOffersAddWidget() {
        for (mode in HomeMode.entries) {
            assertEquals(mode.name, mode == HomeMode.Grid, HomeMenuItem.AddWidget in HomeMenu.items(mode))
        }
        assertFalse(HomeMenuItem.AddWidget in HomeMenu.items(HomeMode.History))
    }
}
