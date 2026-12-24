package de.mymiggi.tankblick.ui.favorites

/**
 * This list with the element at [from] moved to [to], everything in between
 * shifting by one. Out-of-range indices leave the list as it is: a drag can
 * end on a row that has just disappeared, and that must not crash.
 */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
