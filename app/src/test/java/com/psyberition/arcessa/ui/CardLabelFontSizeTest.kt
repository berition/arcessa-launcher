package com.psyberition.arcessa.ui

import com.psyberition.arcessa.data.NameTags
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #176: 2-column Grid home and dock name tags use the drawer card label size, like every card surface. */
class CardLabelFontSizeTest {
    private val surfaces = listOf("HomePage.kt", "FavoritesDock.kt", "ResultList.kt")

    /** Material 3 default sizes, in sp. */
    private val roleSizes = mapOf("bodyLarge" to 16f, "labelMedium" to 12f, "labelSmall" to 11f)

    private fun source(name: String): String {
        val root = listOf("src/main/java", "app/src/main/java").map(::File).first { it.isDirectory }
        return File(root, "com/psyberition/arcessa/ui/" + name).readText()
    }

    /** The type role each name tag on [name] is drawn with, following the shared [cardLabelTextStyle]. */
    private fun labelRoles(name: String): List<String> {
        val text = source(name)
        val shared = Regex("""fun cardLabelTextStyle\(\): TextStyle = MaterialTheme\.typography\.(\w+)""").find(source("ResultList.kt"))?.groupValues?.get(1)
        val scope = when (name) {
            "HomePage.kt" -> text.substringAfter("private fun HomeTile(").substringBefore("/** A quiet hint")
            "FavoritesDock.kt" -> text.substringAfter("folderShowsMicroCards(item)) {").substringBefore("internal val DockLabelSpacing")
            else -> text.substringAfter("private fun ResultCard(").substringBefore("internal fun rememberRenderedIcon")
        }
        return scope.lineSequence().map { it.trim() }.filter { it.startsWith("style = ") }.flatMap { line ->
            if (line.contains("cardLabelTextStyle()")) listOfNotNull(shared).asSequence()
            else Regex("""typography\.(\w+)""").findAll(line).map { it.groupValues[1] }
        }.toList()
    }

    private fun labelSizes(name: String, columns: Int): List<Float> =
        if (!NameTags.visible(labels = true, columns = columns)) emptyList() else labelRoles(name).map { roleSizes.getValue(it) }

    @Test fun everyNameTagOnEachSurfaceIsFound() {
        // Grid home: folder name over micro cards, and the card label. Dock: the same two. Drawer: the same two, plus CardLabel.
        assertEquals(listOf("bodyLarge", "bodyLarge"), labelRoles("HomePage.kt"))
        assertEquals(listOf("bodyLarge", "bodyLarge"), labelRoles("FavoritesDock.kt"))
        assertEquals(listOf("bodyLarge", "bodyLarge"), labelRoles("ResultList.kt"))
    }

    @Test fun twoColumnCardsUseTheDrawerLabelSizeOnEverySurface() {
        for (name in surfaces) {
            val sizes = labelSizes(name, 2)
            assertTrue(name, sizes.isNotEmpty())
            for (size in sizes) assertEquals(name, 16f, size)
        }
    }

    @Test fun oneColumnCardsUseTheSameLabelSizeOnEverySurface() {
        for (name in surfaces) {
            val sizes = labelSizes(name, 1)
            assertTrue(name, sizes.isNotEmpty())
            for (size in sizes) assertEquals(name, 16f, size)
        }
    }

    @Test fun threeFourFiveAndMoreColumnsShowNoNameTagsOnAnySurface() {
        for (columns in 3..8) for (name in surfaces) assertTrue("$name $columns", labelSizes(name, columns).isEmpty())
    }

    @Test fun gridHomeDockAndDrawerLabelsMatchAtEveryColumnCount() {
        for (columns in 1..8) {
            val drawer = labelSizes("ResultList.kt", columns).toSet()
            assertEquals("Grid home $columns", drawer, labelSizes("HomePage.kt", columns).toSet())
            assertEquals("Dock $columns", drawer, labelSizes("FavoritesDock.kt", columns).toSet())
        }
    }

    @Test fun oldUnderIconSizesWereSmallerThanTheCardLabel() {
        assertTrue(roleSizes.getValue("labelMedium") < roleSizes.getValue("bodyLarge"))
        assertTrue(roleSizes.getValue("labelSmall") < roleSizes.getValue("labelMedium"))
    }

    @Test fun sharedStyleIsTheDrawerCardLabel() {
        val result = source("ResultList.kt")
        assertTrue(result.contains("internal fun cardLabelTextStyle(): TextStyle = MaterialTheme.typography.bodyLarge"))
        assertTrue(result.contains("internal const val CardLabelMaxLines = CardTitleMaxLines"))
        val cardLabel = result.substringAfter("private fun CardLabel(")
        assertTrue(cardLabel.contains("style = cardLabelTextStyle().let"))
        assertTrue(cardLabel.contains("maxLines = CardLabelMaxLines"))
    }

    @Test fun gridHomeNameTagsDrawWithTheSharedStyle() {
        val tile = source("HomePage.kt").substringAfter("private fun HomeTile(").substringBefore("/** A quiet hint")
        assertFalse(tile.contains("typography.labelMedium"))
        assertFalse(tile.contains("typography.labelSmall"))
        assertTrue(tile.contains("style = cardLabelTextStyle(),"))
        assertTrue(tile.contains("!fill.labelShadow) cardLabelTextStyle() else cardLabelTextStyle().copy(shadow = LabelShadow)"))
    }

    @Test fun dockNameTagsDrawWithTheSharedStyleAndTwoLines() {
        val dock = source("FavoritesDock.kt")
        assertFalse(dock.contains("typography.labelSmall"))
        assertTrue(dock.contains("style = cardLabelTextStyle(),"))
        assertTrue(dock.contains("style = cardLabelTextStyle().let { if (fill.labelShadow) it.copy(shadow = LabelShadow) else it }"))
        val cell = dock.substringAfter("private fun DockCell(").substringBefore("internal val DockLabelSpacing")
        assertTrue(cell.contains("maxLines = CardLabelMaxLines"))
    }

    @Test fun folderNameTagsOnMicroCardsUseTheSharedStyleEverywhere() {
        for (name in listOf("HomePage.kt", "FavoritesDock.kt", "ResultList.kt")) {
            val overlays = source(name).split("color = FolderNameOnMicroCards,").drop(1)
            assertTrue(name, overlays.isNotEmpty())
            for (overlay in overlays) {
                val style = overlay.lineSequence().first { it.trim().startsWith("style = ") }.trim()
                assertEquals(name, "style = cardLabelTextStyle(),", style)
            }
        }
    }
}
