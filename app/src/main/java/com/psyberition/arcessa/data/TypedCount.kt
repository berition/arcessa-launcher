package com.psyberition.arcessa.data

/**
 * A grid count typed into a grid size window (1.6): a whole number from 1 to [MAX], for columns and rows
 * alike. [MAX] is the least a window accepts; a screen whose grid maximum is higher accepts up to that
 * maximum ([max]).
 */
object TypedCount {
    const val MAX = 12

    /** The highest count a window accepts for an axis whose screen maximum is [axisMax]. */
    fun max(axisMax: Int): Int = maxOf(MAX, axisMax)

    /** The typed count, or null when [text] isn't a number from 1 to [max]. */
    fun parse(text: String, max: Int = MAX): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..max(max) }
}
