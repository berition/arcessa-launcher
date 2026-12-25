package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimalHomeTest {
    @Test fun onlyHistoryAndGridAreHomeModesAndHistoryStaysTheDefault() {
        assertEquals(listOf(HomeMode.History, HomeMode.Grid), HomeMode.entries)
        assertEquals(HomeMode.History, HomeMode.DEFAULT)
        assertEquals(listOf("off", "free_arrange"), HomeMode.entries.map { it.id })
        assertTrue(HomeMode.entries.none { it.id.equals("minimal", ignoreCase = true) || it.label == "Minimal" })
    }

    @Test fun aSavedMinimalLandsOnGrid() {
        // Minimal was removed (#188): whoever had it saved, in prefs or a backup, gets Grid.
        for (id in listOf("minimal", "MINIMAL", "Minimal")) assertEquals(id, HomeMode.Grid, HomeMode.fromId(id))
        assertEquals(HomeMode.History, HomeMode.fromId("off"))
        assertEquals(HomeMode.Grid, HomeMode.fromId("free_arrange"))
    }

    @Test fun modeNamesInSettingsAreHistoryAndGrid() {
        assertEquals(listOf("History", "Grid"), HomeMode.entries.map { it.label })
    }

    @Test fun historyIsHiddenUntilRevealedOrTheSearchBarIsFocused() {
        assertFalse(MinimalHome.historyShown(revealed = false, searchFocused = false))
        assertTrue(MinimalHome.historyShown(revealed = true, searchFocused = false))
        assertTrue(MinimalHome.historyShown(revealed = false, searchFocused = true))
        assertTrue(MinimalHome.historyShown(revealed = true, searchFocused = true))
    }

    @Test fun onlyALongEnoughSwipeUpReveals() {
        assertTrue(MinimalHome.revealsOnSwipe(-MinimalHome.SWIPE_UP_DP))
        assertTrue(MinimalHome.revealsOnSwipe(-300f))
        assertFalse(MinimalHome.revealsOnSwipe(-MinimalHome.SWIPE_UP_DP + 1f))
        assertFalse(MinimalHome.revealsOnSwipe(0f))
        assertFalse(MinimalHome.revealsOnSwipe(200f)) // down never reveals
    }

    @Test fun onlyALongEnoughPullDownHides() {
        assertTrue(MinimalHome.hidesOnPull(MinimalHome.PULL_DOWN_DP))
        assertFalse(MinimalHome.hidesOnPull(MinimalHome.PULL_DOWN_DP - 1f))
        assertFalse(MinimalHome.hidesOnPull(-100f)) // up never hides
        // Hiding asks for a bit more than revealing so a scroll that ends at the top is not a close.
        assertTrue(MinimalHome.PULL_DOWN_DP > MinimalHome.SWIPE_UP_DP)
    }

    @Test fun aPullHidesOnlyWhenTheListDidNotTakePartInTheDrag() {
        // A history that does not scroll: a long drag down hides it.
        val still = MinimalHome.PullToHide().apply { start() }
        assertFalse(still.onDrag(MinimalHome.PULL_DOWN_DP / 2))
        assertTrue(still.onDrag(MinimalHome.PULL_DOWN_DP / 2))
        // The list scrolls during the same drag (even before it ever reached its end): never a hide.
        val scrolling = MinimalHome.PullToHide().apply { start() }
        assertFalse(scrolling.onDrag(MinimalHome.PULL_DOWN_DP / 2))
        scrolling.listTookPart()
        assertFalse(scrolling.onDrag(MinimalHome.PULL_DOWN_DP * 3))
        assertFalse(scrolling.onDrag(MinimalHome.PULL_DOWN_DP * 3))
        // The next drag starts clean.
        scrolling.start()
        assertTrue(scrolling.onDrag(MinimalHome.PULL_DOWN_DP))
        // Short pulls and upward drags never hide.
        val short = MinimalHome.PullToHide().apply { start() }
        assertFalse(short.onDrag(MinimalHome.PULL_DOWN_DP - 1f))
        assertFalse(short.onDrag(-200f))
    }

    @Test fun backClearsTheQueryFirstThenClosesTheHistory() {
        assertTrue(MinimalHome.revealedAfterBack(queryNotEmpty = true, revealed = true))
        assertFalse(MinimalHome.revealedAfterBack(queryNotEmpty = false, revealed = true))
        assertFalse(MinimalHome.revealedAfterBack(queryNotEmpty = false, revealed = false))
    }

    @Test fun screenReaderLabelsNameTheActions() {
        assertEquals("Show history", MinimalHome.SHOW_ACTION)
        assertEquals("Hide history", MinimalHome.HIDE_ACTION)
        assertTrue(MinimalHome.HOME_DESCRIPTION.contains("History is hidden"))
    }

    @Test fun leavingTheLauncherResetsHomeOutOfSight() {
        // #39: launching an app (the launcher stops) collapses the history at once, with no animation.
        assertTrue(MinimalHome.resetsOnStop(changingConfigurations = false, toSystemScreen = false))
        val reset = MinimalHome.onStop
        assertFalse(MinimalHome.historyShown(reset.revealed, reset.searchFocused))
        assertFalse(reset.animateHide)
        assertEquals("", reset.query)
        // A rotation, or a trip to App info or the uninstall prompt, keeps things as they are.
        assertFalse(MinimalHome.resetsOnStop(changingConfigurations = true, toSystemScreen = false))
        assertFalse(MinimalHome.resetsOnStop(changingConfigurations = false, toSystemScreen = true))
    }

    @Test fun stopResetsRunRightInOnStopUntilUnregistered() {
        val resets = MinimalHome.StopResets()
        val ran = ArrayList<String>()
        val a = Any()
        val b = Any()
        resets.register(a) { ran += "query" }
        resets.register(b) { ran += "history" }
        // Nothing happens until the launcher stops; then every screen's reset has run by the time run() returns.
        assertTrue(ran.isEmpty())
        resets.run()
        assertEquals(listOf("query", "history"), ran)
        // A screen that left the composition is not reset any more, and registering again replaces its reset.
        resets.unregister(a)
        resets.register(b) { ran += "history2" }
        resets.run()
        assertEquals(listOf("query", "history", "history2"), ran)
    }

    @Test fun gridKeepsTheHistorySliderAndHistoryModeDoesNot() {
        assertTrue(MinimalHome.hasSlider(HomeMode.Grid))
        assertFalse(MinimalHome.hasSlider(HomeMode.History))
    }

    @Test fun gridSummaryMentionsTheSwipeUp() {
        assertTrue(HomeMode.Grid.summary.contains("Swipe up"))
    }

    @Test fun gridSwipeUpRevealsOnlyWhenNothingElseUsedTheDrag() {
        val watch = MinimalHome.SwipeUpWatch()
        watch.start()
        watch.onMove(-30f, consumed = false)
        watch.onMove(-30f, consumed = false)
        assertTrue(watch.end())

        // Too short, or downward.
        watch.start()
        watch.onMove(-20f, consumed = false)
        assertFalse(watch.end())
        watch.start()
        watch.onMove(200f, consumed = false)
        assertFalse(watch.end())

        // A page swipe, item drag or scroll took the drag.
        watch.start()
        watch.onMove(-80f, consumed = false)
        watch.onMove(-10f, consumed = true)
        assertFalse(watch.end())
        watch.start()
        watch.onMove(-80f, consumed = false)
        watch.takenByOther()
        assertFalse(watch.end())

        // The next drag starts clean.
        watch.start()
        watch.onMove(-60f, consumed = false)
        assertTrue(watch.end())
        assertFalse(watch.end())
    }
}
