package com.psyberition.arcessa.data

/** A shortcut linked to a contact, free of platform types, for the contact card's Linked section. */
data class LinkedShortcut(
    val key: String,
    val label: String,
    val packageName: String,
    val appLabel: String,
    val categories: Set<String> = emptySet(),
)

/** What the Linked section of a contact card shows, as item keys in the order they were linked. */
data class LinkedSplit(
    /** Per-person calling or messaging shortcuts that the buttons do not offer: shown as full rows. */
    val rows: List<String>,
    /** Shortcuts the Call or Message button already offers: tucked away, still linked. */
    val covered: List<String>,
    /** Everything else (apps, contacts, custom links, other shortcuts): small chips as before. */
    val chips: List<String>,
)

/**
 * Decides how the Linked section shows the shortcuts linked to a contact. A shortcut that the Call
 * or Message button already offers is a duplicate of that button and is covered. Covering only hides
 * it: the link stays (search still folds it into the contact, the picture chooser still lists it) and
 * the card keeps a "covered" line to show and unlink it. Plain functions, unit tested.
 */
object LinkedShortcuts {
    /**
     * Chat apps where a conversation belongs to an account or username, not to a phone number
     * (Discord DMs, Slack, Teams...). The buttons list such an app as a choice, but the card is the
     * only place that shows the particular conversation, so these are never covered.
     */
    private val accountChatPackages = setOf(
        "com.discord", "com.Slack", "com.microsoft.teams", "im.vector.app", "com.facebook.orca",
        "com.facebook.mlite", "com.snapchat.android", "com.instagram.android", "com.skype.raider",
        "com.google.android.apps.dynamite",
    )

    fun isAccountChat(packageName: String): Boolean = packageName in accountChatPackages

    /** Whether [s] is a per-person call or message shortcut (not a Contacts app shortcut). */
    fun actionOf(s: LinkedShortcut): ContactAction? =
        if (ShortcutFolding.isContactsApp(s.packageName)) null else ShortcutFolding.classify(s.label, s.packageName, s.categories)

    /**
     * The keys of [shortcuts] that the Call and Message buttons already offer. Nothing is covered
     * while the card has no button ([hasButtons] false: a contact without a number). [systemPackages]
     * is the dialer and SMS app per action: a shortcut of that app adds nothing to the button, except
     * a video call, which the button cannot start. Otherwise only the shortcut the chooser would
     * list (one per app, a plain call before a video call) is covered, so a video call that loses
     * out to the plain call, or a second chat of the same app, stays visible.
     */
    fun coveredByButtons(
        shortcuts: List<LinkedShortcut>,
        systemPackages: Map<ContactAction, String>,
        hasButtons: Boolean,
    ): Set<String> {
        if (!hasButtons) return emptySet()
        val covered = HashSet<String>()
        for (action in ContactAction.values()) {
            val system = systemPackages[action].orEmpty()
            val candidates = shortcuts.filter { actionOf(it) == action && !isAccountChat(it.packageName) }
            val options = ContactActionOptions.build(
                ActionOption(system, ""),
                candidates.map { ActionShortcut(it.key, it.label, it.packageName, it.appLabel) },
            )
            options.mapNotNullTo(covered) { it.shortcutKey }
            if (system.isNotBlank()) {
                candidates.filter { it.packageName == system && "video" !in it.label.lowercase() }.mapTo(covered) { it.key }
            }
        }
        return covered
    }

    /** Sorts the linked item keys [linked] into rows, covered duplicates and chips. */
    fun split(
        linked: List<String>,
        shortcutOf: (String) -> LinkedShortcut?,
        systemPackages: Map<ContactAction, String>,
        hasButtons: Boolean,
    ): LinkedSplit {
        val shortcuts = linked.mapNotNull(shortcutOf)
        val covered = coveredByButtons(shortcuts, systemPackages, hasButtons)
        val byKey = shortcuts.associateBy { it.key }
        val rows = ArrayList<String>()
        val hidden = ArrayList<String>()
        val chips = ArrayList<String>()
        for (key in linked) {
            val s = byKey[key]
            when {
                s == null -> chips += key
                key in covered -> hidden += key
                actionOf(s) != null -> rows += key
                else -> chips += key
            }
        }
        return LinkedSplit(rows, hidden, chips)
    }

    /** The TalkBack label of a row: the action, the person and the app ("Message Alex on Discord"). */
    fun openDescription(s: LinkedShortcut, personName: String): String {
        val verb = when {
            actionOf(s) == ContactAction.Call && "video" in s.label.lowercase() -> "Video call"
            actionOf(s) == ContactAction.Call -> "Call"
            actionOf(s) == ContactAction.Message -> "Message"
            else -> "Open"
        }
        val base = "$verb $personName on ${s.appLabel}"
        // A DM named differently from the contact (a nickname): say which conversation it is.
        return if (ShortcutFolding.matchesContact(s.label, personName)) base else "$base, ${s.label}"
    }

    /** The TalkBack label of the unlink control of a linked shortcut. */
    fun unlinkDescription(s: LinkedShortcut, personName: String): String =
        "Unlink ${s.label} on ${s.appLabel} from $personName"

    /**
     * Whether a contact card should show the link badge (#194). Phone (call) and messaging
     * shortcuts are the links contacts normally have, so they do not count. Any other linked
     * item does: an app, another contact, a custom link, a Contacts-app shortcut, or a shortcut
     * that is neither a call nor a message. A shortcut key that cannot be resolved is skipped,
     * because it cannot be classified and is not shown on the card.
     */
    fun showsLinkBadge(
        linked: List<String>,
        shortcutOf: (String) -> LinkedShortcut?,
    ): Boolean = linked.any { key ->
        val shortcut = shortcutOf(key)
        when {
            shortcut != null -> actionOf(shortcut) == null
            ItemKeys.isShortcut(key) -> false
            else -> true
        }
    }
}
