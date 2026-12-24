package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkedShortcutsTest {
    private val dialer = "com.google.android.dialer"
    private val sms = "com.google.android.apps.messaging"
    private val system = mapOf(ContactAction.Call to dialer, ContactAction.Message to sms)

    private fun shortcut(pkg: String, app: String, label: String, id: String = label) =
        LinkedShortcut("shortcut:$pkg/$id#0", label, pkg, app)

    private val whatsappMessage = shortcut("com.whatsapp", "WhatsApp", "Jane Doe")
    private val whatsappCall = shortcut("com.whatsapp", "WhatsApp", "Call Jane Doe")
    private val whatsappVideo = shortcut("com.whatsapp", "WhatsApp", "Video call Jane Doe")
    private val signal = shortcut("org.signal.messenger", "Signal", "Jane Doe")
    private val discordDm = shortcut("com.discord", "Discord", "janed")
    private val contactsShortcut = shortcut("com.google.android.contacts", "Contacts", "Jane Doe")
    private val maps = shortcut("com.google.android.apps.maps", "Maps", "Jane's home")

    private fun covered(vararg s: LinkedShortcut, hasButtons: Boolean = true, systemPackages: Map<ContactAction, String> = system) =
        LinkedShortcuts.coveredByButtons(s.toList(), systemPackages, hasButtons)

    @Test fun aPlainCallAndAPlainMessageAreCoveredByTheButtons() {
        assertEquals(setOf(whatsappCall.key, signal.key), covered(whatsappCall, signal))
    }

    @Test fun oneShortcutPerAppIsCoveredAndTheVideoCallStaysVisible() {
        // The chooser keeps the plain call for WhatsApp, so the video call can only be reached from the card.
        assertEquals(setOf(whatsappCall.key), covered(whatsappCall, whatsappVideo))
        assertTrue(whatsappVideo.key !in covered(whatsappVideo, whatsappCall))
    }

    @Test fun aLoneVideoCallIsTheOptionTheChooserKeepsSoItIsCovered() {
        assertEquals(setOf(whatsappVideo.key), covered(whatsappVideo))
    }

    @Test fun aSecondChatOfTheSameAppStaysVisible() {
        val other = shortcut("com.whatsapp", "WhatsApp", "Janie D", id = "other")
        val result = covered(whatsappMessage, other)
        assertEquals(1, result.size)
    }

    @Test fun aShortcutOfTheSystemAppAddsNothingSoItIsCovered() {
        val messages = shortcut(sms, "Messages", "Jane Doe")
        val phone = shortcut(dialer, "Phone", "Call Jane Doe")
        assertEquals(setOf(messages.key, phone.key), covered(messages, phone))
    }

    @Test fun aVideoCallOfTheSystemAppIsNotCovered() {
        val video = shortcut(dialer, "Phone", "Video call Jane Doe")
        assertEquals(emptySet<String>(), covered(video))
    }

    @Test fun nothingIsCoveredWhenTheCardHasNoButtons() {
        assertEquals(emptySet<String>(), covered(whatsappCall, signal, hasButtons = false))
    }

    @Test fun discordAndOtherAccountChatsAreNeverCovered() {
        assertEquals(emptySet<String>(), covered(discordDm))
        assertEquals(setOf(signal.key), covered(discordDm, signal))
    }

    @Test fun contactsAppAndUnrelatedShortcutsAreNotCovered() {
        assertEquals(emptySet<String>(), covered(contactsShortcut, maps))
    }

    @Test fun unknownSystemAppsStillCoverTheChoosersShortcuts() {
        assertEquals(setOf(signal.key), covered(signal, systemPackages = emptyMap()))
    }

    @Test fun splitSortsRowsCoveredAndChips() {
        val items = mapOf(
            "app:x" to null,
            whatsappCall.key to whatsappCall,
            whatsappVideo.key to whatsappVideo,
            discordDm.key to discordDm,
            contactsShortcut.key to contactsShortcut,
            maps.key to maps,
            "custom:y" to null,
        )
        val split = LinkedShortcuts.split(items.keys.toList(), items::get, system, hasButtons = true)
        assertEquals(listOf(whatsappVideo.key, discordDm.key), split.rows)
        assertEquals(listOf(whatsappCall.key), split.covered)
        assertEquals(listOf("app:x", contactsShortcut.key, maps.key, "custom:y"), split.chips)
    }

    @Test fun splitKeepsEverythingWhenThereAreNoButtons() {
        val items = mapOf(whatsappCall.key to whatsappCall, signal.key to signal)
        val split = LinkedShortcuts.split(items.keys.toList(), items::get, system, hasButtons = false)
        assertEquals(listOf(whatsappCall.key, signal.key), split.rows)
        assertEquals(emptyList<String>(), split.covered)
    }

    @Test fun talkBackNamesThePersonAndTheApp() {
        assertEquals("Message Jane Doe on Signal", LinkedShortcuts.openDescription(signal, "Jane Doe"))
        assertEquals("Call Jane Doe on WhatsApp", LinkedShortcuts.openDescription(whatsappCall, "Jane Doe"))
        assertEquals("Video call Jane Doe on WhatsApp", LinkedShortcuts.openDescription(whatsappVideo, "Jane Doe"))
        // A DM named differently from the contact says which conversation it is.
        assertEquals("Message Jane Doe on Discord, janed", LinkedShortcuts.openDescription(discordDm, "Jane Doe"))
        assertEquals("Unlink janed on Discord from Jane Doe", LinkedShortcuts.unlinkDescription(discordDm, "Jane Doe"))
    }

    private fun badge(vararg items: Pair<String, LinkedShortcut?>): Boolean {
        val byKey = items.toMap()
        return LinkedShortcuts.showsLinkBadge(items.map { it.first }, byKey::get)
    }

    @Test fun theLinkBadgeHidesWhenTheOnlyLinksArePhoneAndMessaging() {
        assertFalse(badge(whatsappCall.key to whatsappCall))
        assertFalse(badge(signal.key to signal))
        assertFalse(badge(whatsappCall.key to whatsappCall, signal.key to signal, whatsappMessage.key to whatsappMessage))
        assertFalse(LinkedShortcuts.showsLinkBadge(emptyList()) { null })
    }

    @Test fun theLinkBadgeShowsWhenAContactHasALinkBeyondPhoneAndMessaging() {
        assertTrue(badge(whatsappCall.key to whatsappCall, "app:maps" to null))
        assertTrue(badge(signal.key to signal, maps.key to maps))
        assertTrue(badge(contactsShortcut.key to contactsShortcut))
        assertTrue(badge("contact:other" to null))
        assertTrue(badge("custom:home" to null))
    }
}
