package de.mymiggi.tankblick.ui.favorites

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderTest {

    private val list = listOf("a", "b", "c", "d")

    @Test
    fun `moves an element down`() {
        assertEquals(listOf("b", "c", "a", "d"), list.moved(from = 0, to = 2))
    }

    @Test
    fun `moves an element up`() {
        assertEquals(listOf("d", "a", "b", "c"), list.moved(from = 3, to = 0))
    }

    @Test
    fun `swaps neighbours`() {
        assertEquals(listOf("a", "c", "b", "d"), list.moved(from = 1, to = 2))
    }

    @Test
    fun `leaves the list alone when nothing moves`() {
        assertEquals(list, list.moved(from = 2, to = 2))
    }

    /** A drag can end on a row that has just been removed. */
    @Test
    fun `ignores indices outside the list`() {
        assertEquals(list, list.moved(from = 0, to = 4))
        assertEquals(list, list.moved(from = -1, to = 1))
    }
}
