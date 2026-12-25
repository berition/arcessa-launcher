package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceAreasTest {
    @Test
    fun droppedStylesBecomeDark() {
        for (old in listOf("Amoled", "Light", "Flashbang")) assertEquals(SurfaceStyle.Dark, SurfaceStyle.resolve(old, 34))
        assertEquals(SurfaceStyle.Custom, SurfaceStyle.resolve("Custom", 34))
        assertEquals(SurfaceStyle.ForYou, SurfaceStyle.resolve(null, 34))
        assertEquals(SurfaceStyle.Dark, SurfaceStyle.resolve("ForYou", 30))
    }

    @Test
    fun optionsPerRow() {
        assertEquals(listOf(AreaStyle.Dark, AreaStyle.Transparent, AreaStyle.ForYou, AreaStyle.Custom), SurfaceAreas.options(null))
        assertEquals(AreaStyle.Auto, SurfaceAreas.options(SurfaceArea.Home)[2])
        assertFalse(AreaStyle.Adaptive in SurfaceAreas.options(SurfaceArea.Dock))
        assertTrue(AreaStyle.Adaptive in SurfaceAreas.options(SurfaceArea.Cards))
    }

    @Test
    fun adaptiveIsFirstInTheCardsSelector() {
        // #189: Adaptive leads the Cards Surface style selector; the rest keep their order.
        assertEquals(
            listOf(AreaStyle.Adaptive, AreaStyle.Dark, AreaStyle.Transparent, AreaStyle.Auto, AreaStyle.ForYou, AreaStyle.Custom),
            SurfaceAreas.options(SurfaceArea.Cards),
        )
        // Other rows keep their order.
        assertEquals(listOf(AreaStyle.Dark, AreaStyle.Transparent, AreaStyle.ForYou, AreaStyle.Custom), SurfaceAreas.options(null))
        for (area in listOf(SurfaceArea.Home, SurfaceArea.Dock, SurfaceArea.Search, SurfaceArea.Drawer)) {
            assertEquals(area.name, listOf(AreaStyle.Dark, AreaStyle.Transparent, AreaStyle.Auto, AreaStyle.ForYou, AreaStyle.Custom), SurfaceAreas.options(area))
            // Other areas with nothing saved stay on Auto.
            assertEquals(area.name, AreaStyle.Auto, SurfaceAreas.parse(null, area))
            assertEquals(area.name, AreaSurface().style, SurfaceChoices()[area].style)
        }
    }

    @Test
    fun autoFollowsGeneral() {
        val choices = SurfaceChoices(general = SurfaceStyle.Transparent, generalCustomColor = 0xFF112233.toInt(), generalBorder = true)
        assertEquals(ResolvedSurface(SurfaceStyle.Transparent, 0xFF112233.toInt(), true), choices.resolve(SurfaceArea.Dock))
        val own = choices.with(SurfaceArea.Dock, AreaSurface(AreaStyle.Custom, 0xFFAA0000.toInt(), border = false))
        assertEquals(ResolvedSurface(SurfaceStyle.Custom, 0xFFAA0000.toInt(), false), own.resolve(SurfaceArea.Dock))
        assertEquals("Auto (Transparent)", SurfaceAreas.summary(SurfaceArea.Home, choices))
        assertEquals("Custom", SurfaceAreas.summary(SurfaceArea.Dock, own))
    }

    @Test
    fun parseKeepsAdaptiveForCardsOnly() {
        assertEquals(AreaStyle.Auto, SurfaceAreas.parse(null, SurfaceArea.Home))
        assertEquals(AreaStyle.Auto, SurfaceAreas.parse("Adaptive", SurfaceArea.Home))
        assertEquals(AreaStyle.Adaptive, SurfaceAreas.parse("Adaptive", SurfaceArea.Cards))
        assertEquals(AreaStyle.Dark, SurfaceAreas.parse("Dark", SurfaceArea.Search))
    }

    @Test
    fun cardsStyleRoundTripsThroughCardBackground() {
        for (style in SurfaceAreas.options(SurfaceArea.Cards)) assertEquals(style, SurfaceAreas.cardsStyle(SurfaceAreas.cardBackground(style)))
        // The old default, Surface style, is Auto.
        assertEquals(AreaStyle.Auto, SurfaceAreas.cardsStyle(CardBackground.Surface))
        assertEquals(CardFillSpec.Style(SurfaceStyle.Dark), cardFillSpec(CardBackground.Dark, 0, false, null, null, false))
    }

    @Test
    fun nameTagsAutoFollowsCards() {
        assertTrue(NameTags.effective(null, true))
        assertFalse(NameTags.effective(null, false))
        assertFalse(NameTags.effective(false, true))
        assertEquals("Auto (On)", NameTags.summary(null, true))
        assertEquals("Off", NameTags.summary(false, true))
    }

    @Test
    fun existingInstallsKeepTheDockWithoutNames() {
        val writes = NameTags.legacyDefaults(existingInstall = true, saved = { false }, cardsDefault = true)
        assertEquals(mapOf(GridSurface.Dock to false), writes)
        assertTrue(NameTags.legacyDefaults(existingInstall = false, saved = { false }, cardsDefault = true).isEmpty())
        assertTrue(NameTags.legacyDefaults(existingInstall = true, saved = { it == GridSurface.Dock }, cardsDefault = true).isEmpty())
    }

    @Test
    fun gridSettingsResolveLabels() {
        val base = GridSettings(cardsLabels = true).resolveLabels()
        assertTrue(base[GridSurface.Dock].labels)
        val off = base.withCardsLabels(false)
        assertFalse(off[GridSurface.Drawer].labels)
        val drawerOn = off.withLabelChoice(GridSurface.Drawer, true)
        assertTrue(drawerOn[GridSurface.Drawer].labels)
        // Hidden apps follows the drawer.
        assertTrue(drawerOn[GridSurface.HiddenApps].labels)
        assertEquals(true, drawerOn.labelChoice(GridSurface.Drawer))
        assertNull(drawerOn.withLabelChoice(GridSurface.Drawer, null).labelChoice(GridSurface.Drawer))
    }
}
