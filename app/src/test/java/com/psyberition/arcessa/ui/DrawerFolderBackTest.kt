package com.psyberition.arcessa.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrawerFolderBackTest {
    @Test fun openFolderDrawerShowsItsFolder() {
        assertEquals("Games", drawerShownFolderTag(live = "Games", held = null, leaving = false))
    }

    @Test fun backFromFolderDrawerKeepsTheFolderWhileItFadesOut() {
        // Back clears the folder and leaves the drawer in the same step: the fading drawer keeps the folder.
        var held: String? = drawerShownFolderTag(live = "Games", held = null, leaving = false)
        val fading = drawerShownFolderTag(live = null, held = held, leaving = true)
        assertEquals("Games", fading)
        // Later frames of the fade still keep it.
        held = fading
        assertEquals("Games", drawerShownFolderTag(live = null, held = held, leaving = true))
    }

    @Test fun leavingAnotherWayKeepsTheFolderWhileItFadesOut() {
        // Dragging an app onto Home leaves first; the folder is cleared right after.
        val held = drawerShownFolderTag(live = "Games", held = null, leaving = true)
        assertEquals("Games", held)
        assertEquals("Games", drawerShownFolderTag(live = null, held = held, leaving = true))
    }

    @Test fun folderClosedWhileTheDrawerStaysShowsEveryApp() {
        assertNull(drawerShownFolderTag(live = null, held = "Games", leaving = false))
    }

    @Test fun renamedFolderFollowsTheNewNameEvenWhileLeaving() {
        assertEquals("Arcade", drawerShownFolderTag(live = "Arcade", held = "Games", leaving = true))
    }

    @Test fun plainDrawerStaysUnfiltered() {
        assertNull(drawerShownFolderTag(live = null, held = null, leaving = false))
        assertNull(drawerShownFolderTag(live = null, held = null, leaving = true))
    }
}
