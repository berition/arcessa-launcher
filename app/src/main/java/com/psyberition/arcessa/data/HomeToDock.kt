package com.psyberition.arcessa.data

/**
 * Dragging a Grid home item down onto the dock. Dock to Home is a move (the dock slot empties, [DockToHome]),
 * so Home to dock is a move too: the item joins the dock and its Home cell is left empty. It is never removed.
 *
 * [slots] are the dock's slots as drawn (every slot of its grid while a drag shows the empty ones, null where
 * empty), in slot order; [target] is the slot under the finger, or null when it is over the dock but no slot.
 */
object HomeToDock {
    /** Where the item ends up in the dock, or why it can't. */
    sealed class Drop {
        /** The dock's slots afterwards ([slots] is every slot, null where empty). */
        class Place(val slots: List<String?>) : Drop()
        /** Already in the dock, and the dock is sorted: it can't be repositioned, so nothing changes anywhere. */
        object AlreadyThere : Drop()
        /** Not in the dock, and the dock has no room for it. */
        object Full : Drop()
    }

    /**
     * The dock after dropping [key] on slot [target]. [canReorder] is false for a sorted dock (Recent or Most
     * used), whose order isn't the user's: there a new item goes to the first empty slot and one already there
     * stays put. [dynamic] packs the dock, so a new item is inserted at [target] and the ones after it shift up.
     * [capacity] is how many favorites the dock holds.
     */
    fun drop(
        slots: List<String?>,
        key: String,
        target: Int?,
        canReorder: Boolean,
        dynamic: Boolean,
        capacity: Int,
    ): Drop {
        val existing = slots.indexOf(key)
        if (existing >= 0) {
            if (!canReorder || target == null || target == existing || target !in slots.indices) return Drop.AlreadyThere
            // Reposition: swap with what is there (an empty slot just moves), as a drag inside the dock does.
            return Drop.Place(slots.toMutableList().also { it[target] = it[existing]; it[existing] = slots[target] })
        }
        val room = slots.count { it != null } < capacity || slots.any { it == null }
        if (!room) return Drop.Full
        val at = target?.takeIf { it in slots.indices }
        if (dynamic) {
            // A temporary or kept page leaves empty slots on screen. Place into those slots so the page
            // stays; packing would drop it whenever the favorite count still fits earlier pages (#192).
            if (slots.any { it == null }) {
                val out = slots.toMutableList()
                val slot = at ?: out.indexOfFirst { it == null }.takeIf { it >= 0 } ?: out.size
                if (slot in out.indices && out[slot] == null) out[slot] = key
                else out.add(slot.coerceIn(0, out.size), key)
                return Drop.Place(out)
            }
            val packed = slots.filterNotNull().toMutableList()
            packed.add((at ?: packed.size).coerceAtMost(packed.size), key)
            return Drop.Place(packed)
        }
        val out = slots.toMutableList()
        if (!canReorder) {
            // A sorted dock shows its own order: the new favorite goes to the first empty slot.
            val free = out.indexOfFirst { it == null }
            if (free >= 0) out[free] = key else out += key
            return Drop.Place(out)
        }
        if (at == null) {
            val free = out.indexOfFirst { it == null }
            if (free >= 0) out[free] = key else if (out.size < capacity) out += key else return Drop.Full
            return Drop.Place(out)
        }
        if (out[at] == null) {
            out[at] = key
            return Drop.Place(out)
        }
        // Occupied: what is there moves to the empty slot nearest to it (by slot distance), or into a new slot
        // at the end when the dock can still grow; with nowhere to go the drop is refused.
        val free = out.indices.filter { out[it] == null }.minByOrNull { kotlin.math.abs(it - at) }
        when {
            free != null -> { out[free] = out[at]; out[at] = key }
            out.size < capacity -> { out += out[at]; out[at] = key }
            else -> return Drop.Full
        }
        return Drop.Place(out)
    }
}
