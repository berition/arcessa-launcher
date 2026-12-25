package com.psyberition.arcessa.data

import com.psyberition.arcessa.ui.CardBackgroundChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardBackgroundTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val yellow = 0xFFFFEB3B.toInt()
    private val navy = 0xFF1A237E.toInt()
    private val pastel = 0xFFF8C8DC.toInt()
    private val appBlue = 0xFF2196F3.toInt()

    // ---- Migration ----

    @Test fun coloredCardsOnBecomesAdaptive() {
        assertEquals(CardBackground.Adaptive, CardBackground.resolve(null, legacyColoredCards = true))
    }

    @Test fun neverSavedBecomesAdaptive() {
        // #189: Adaptive is the default for Cards when no Cards choice was saved.
        assertEquals(CardBackground.Adaptive, CardBackground.resolve(null, legacyColoredCards = false))
        assertEquals(CardBackground.Adaptive, IconStyle().cardBackground)
        assertEquals(CardBackground.Adaptive, CardBackgroundChoice().mode)
    }

    @Test fun savedChoicesStayAsSaved() {
        // #189: a Cards choice that was already saved stays as it is, including the old default (Auto).
        assertEquals(CardBackground.Surface, CardBackground.resolve("Surface", legacyColoredCards = false))
        assertEquals(CardBackground.Dark, CardBackground.resolve("Dark", legacyColoredCards = false))
        assertEquals(CardBackground.Transparent, CardBackground.resolve("Transparent", legacyColoredCards = false))
        assertEquals(CardBackground.ForYou, CardBackground.resolve("ForYou", legacyColoredCards = false))
        assertEquals(CardBackground.Custom, CardBackground.resolve("Custom", legacyColoredCards = false))
        assertEquals(CardBackground.Adaptive, CardBackground.resolve("Adaptive", legacyColoredCards = false))
    }

    @Test fun legacyFullCardShapeBecomesAdaptive() {
        assertEquals(CardBackground.Adaptive, CardBackground.resolve(null, legacyColoredCards = false, legacyFullCard = true))
    }

    @Test fun aSavedChoiceWinsOverTheOldToggle() {
        assertEquals(CardBackground.Custom, CardBackground.resolve("Custom", legacyColoredCards = true))
        assertEquals(CardBackground.Surface, CardBackground.resolve("Surface", legacyColoredCards = true))
        assertEquals(CardBackground.Adaptive, CardBackground.resolve("Adaptive", legacyColoredCards = false))
        // An unknown saved value falls back to the migration.
        assertEquals(CardBackground.Adaptive, CardBackground.resolve("Nope", legacyColoredCards = true))
    }

    @Test fun onlyAdaptiveDrawsGlyphOnlyIcons() {
        assertTrue(IconStyle(cardBackground = CardBackground.Adaptive).coloredCards)
        assertFalse(IconStyle(cardBackground = CardBackground.Surface).coloredCards)
        assertFalse(IconStyle(cardBackground = CardBackground.Custom).coloredCards)
    }

    // ---- Label contrast ----

    @Test fun lightBackgroundsGetADarkLabelAndDarkOnesAWhiteLabel() {
        assertTrue(darkLabelOn(white))
        assertTrue(darkLabelOn(yellow))
        assertTrue(darkLabelOn(pastel))
        assertFalse(darkLabelOn(black))
        assertFalse(darkLabelOn(navy))
        assertEquals(DARK_CARD_LABEL, labelColorOn(0xFFEEEEEE.toInt()))
        assertEquals(LIGHT_CARD_LABEL, labelColorOn(0xFF333333.toInt()))
    }

    @Test fun theLabelChoiceHasTheHigherContrast() {
        for (c in listOf(white, black, yellow, navy, pastel, appBlue, 0xFF808080.toInt(), 0xFF767676.toInt())) {
            val dark = contrastRatio(DARK_CARD_LABEL, c)
            val light = contrastRatio(LIGHT_CARD_LABEL, c)
            val chosen = contrastRatio(labelColorOn(c), c)
            assertEquals("color=%08X".format(c), maxOf(dark, light), chosen, 1e-9)
        }
        assertEquals(21.0, contrastRatio(white, black), 0.01)
    }

    // ---- Fill resolver ----

    private fun spec(mode: CardBackground, contact: Boolean = false, contactFill: ContactCardFill? = null, app: Int? = appBlue, dark: Boolean = false, custom: Int = navy) =
        cardFillSpec(mode, custom, contact, contactFill, app, dark)

    @Test fun surfaceStyleUsesTheSurfaceForAppAndContactCards() {
        assertEquals(CardFillSpec.Surface, spec(CardBackground.Surface))
        assertEquals(CardFillSpec.Surface, spec(CardBackground.Surface, contact = true, contactFill = ContactCardFill.Photo(pastel)))
        assertEquals(CardFillSpec.Surface, spec(CardBackground.Surface, contact = true, contactFill = ContactCardFill.Surface))
    }

    @Test fun adaptiveKeepsTheFormerColoredCardsLook() {
        assertEquals(CardFillSpec.Solid(appBlue, darkLabel = false), spec(CardBackground.Adaptive))
        assertEquals(CardFillSpec.Solid(yellow, darkLabel = true), spec(CardBackground.Adaptive, app = yellow, dark = true))
        assertEquals(CardFillSpec.Pending, spec(CardBackground.Adaptive, app = null))
        assertEquals(CardFillSpec.Solid(pastel, darkLabel = true), spec(CardBackground.Adaptive, contact = true, contactFill = ContactCardFill.Photo(pastel)))
        assertEquals(CardFillSpec.Surface, spec(CardBackground.Adaptive, contact = true, contactFill = ContactCardFill.Surface))
        assertEquals(CardFillSpec.Surface, spec(CardBackground.Adaptive, contact = true, contactFill = null))
    }

    @Test fun customUsesOneOpaqueColorForEveryCardWithAContrastLabel() {
        assertEquals(CardFillSpec.Solid(navy, darkLabel = false), spec(CardBackground.Custom))
        assertEquals(CardFillSpec.Solid(navy, darkLabel = false), spec(CardBackground.Custom, contact = true, contactFill = ContactCardFill.Photo(pastel)))
        assertEquals(CardFillSpec.Solid(yellow, darkLabel = true), spec(CardBackground.Custom, custom = yellow))
        assertEquals(CardFillSpec.Solid(yellow, darkLabel = true), spec(CardBackground.Custom, contact = true, contactFill = null, custom = yellow))
        // A colour stored without alpha is made opaque.
        assertEquals(CardFillSpec.Solid(white, darkLabel = true), spec(CardBackground.Custom, custom = 0x00FFFFFF))
    }

    // ---- Colour maths for the picker ----

    @Test fun hsvRoundTripsAndHexParses() {
        for (c in listOf(white, black, yellow, navy, pastel, appBlue)) {
            val hsv = CardColorMath.toHsv(c)
            assertEquals(CardColorMath.toHex(c), c, CardColorMath.fromHsv(hsv[0], hsv[1], hsv[2]))
        }
        assertEquals(navy, CardColorMath.parseHex("#1a237e"))
        assertEquals(white, CardColorMath.parseHex("fff"))
        assertEquals(null, CardColorMath.parseHex("#12"))
        assertEquals(null, CardColorMath.parseHex("xyzxyz"))
    }

    private fun assertEquals(message: String, expected: Int, actual: Int) = assertEquals(message, expected.toLong(), actual.toLong())
}
