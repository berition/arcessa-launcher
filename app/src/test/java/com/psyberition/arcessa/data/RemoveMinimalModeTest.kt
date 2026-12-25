package com.psyberition.arcessa.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Minimal home mode and the empty Home hints are gone (#188). */
class RemoveMinimalModeTest {
    private fun backupWithHomeMode(id: String): String = SettingsBackup.encode(
        SettingsBackup.Backup("1.6.1", mapOf(SettingsBackup.MAIN to mapOf(AppRepository.PREF_HOME_MODE to SettingsBackup.Value.S(id)))),
    )

    private fun restoredPlan(id: String): SettingsBackup.Value? {
        val backup = SettingsBackup.decode(backupWithHomeMode(id))!!
        val plan = SettingsBackup.plan(SettingsBackup.MAIN, emptyMap(), backup.files[SettingsBackup.MAIN]!!, emptySet())
        return plan[AppRepository.PREF_HOME_MODE]
    }

    /** What the launcher reads back after the import restarts it. */
    private fun restoredHomeMode(id: String): HomeMode =
        HomeMode.fromId((restoredPlan(id) as SettingsBackup.Value.S).v)

    @Test fun onlyHistoryAndGridCanBeChosen() {
        assertEquals(listOf("History", "Grid"), HomeMode.entries.map { it.label })
    }

    @Test fun restoringABackupWithMinimalSavedLandsOnGrid() {
        for (id in listOf("minimal", "MINIMAL")) {
            assertEquals(id, SettingsBackup.Value.S(HomeMode.Grid.id), restoredPlan(id))
            assertEquals(id, HomeMode.Grid, restoredHomeMode(id))
        }
    }

    @Test fun restoringABackupKeepsHistoryAndGrid() {
        assertEquals(HomeMode.History, restoredHomeMode("off"))
        assertEquals(HomeMode.Grid, restoredHomeMode("free_arrange"))
    }

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/psyberition/arcessa/$path"), File("app/src/main/java/com/psyberition/arcessa/$path"))
        val file = candidates.firstOrNull { it.isFile } ?: error("missing $path")
        return file.readText()
    }

    @Test fun emptyGridHomeAndEmptyExtraPagesShowNoHint() {
        val home = source("ui/HomePage.kt")
        val pages = source("ui/HomePages.kt")
        for (text in listOf("Your Home is empty", "drag it up here", "An empty page", "EMPTY_HOME_HINT", "EMPTY_PAGE_HINT", "EmptyHome(", "homeEmpty")) {
            assertFalse(text, home.contains(text))
            assertFalse(text, pages.contains(text))
        }
        // The empty-history message on the History home is a different thing and stays.
        assertTrue(source("ui/LauncherPages.kt").contains("EmptyHistory("))
    }
}
