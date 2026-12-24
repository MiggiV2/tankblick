package de.mymiggi.tankblick.data.places

import de.mymiggi.tankblick.domain.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceTableTest {

    private fun place(postCode: String, name: String) = Place(postCode, name, 50.0, 10.0)

    private val table = PlaceTable(
        listOf(
            place("10407", "Berlin"),
            place("10405", "Berlin"),
            place("80331", "München"),
            place("15366", "Neuenhagen"),
            place("15230", "Frankfurt (Oder)"),
            place("60311", "Frankfurt am Main"),
            place("63263", "Neu-Isenburg"),
            place("32545", "Bad Oeynhausen"),
            place("97688", "Bad Kissingen"),
            place("01067", "Dresden"),
        ),
    )

    private fun labels(query: String, limit: Int = PlaceTable.DEFAULT_LIMIT) =
        table.search(query, limit).map { it.label }

    @Test
    fun `finds a postcode by its prefix, in postcode order`() {
        assertEquals(listOf("10405 Berlin", "10407 Berlin"), labels("104"))
    }

    @Test
    fun `finds a place by name regardless of case`() {
        assertEquals(listOf("01067 Dresden"), labels("dresden"))
        assertEquals(listOf("01067 Dresden"), labels("DRESDEN"))
    }

    @Test
    fun `finds umlauts typed as umlauts, plain vowels or digraphs`() {
        assertEquals(listOf("80331 München"), labels("München"))
        assertEquals(listOf("80331 München"), labels("Munchen"))
        assertEquals(listOf("80331 München"), labels("Muenchen"))
    }

    @Test
    fun `a name typed with ue does not break a prefix`() {
        assertEquals(listOf("15366 Neuenhagen"), labels("Neuen"))
        assertTrue("63263 Neu-Isenburg" in labels("Neu"))
        assertTrue("15366 Neuenhagen" in labels("Neu"))
    }

    @Test
    fun `ranks prefix matches before matches inside a name`() {
        assertEquals(
            listOf("63263 Neu-Isenburg"),
            labels("Isenburg"),
        )
        assertEquals(
            listOf("97688 Bad Kissingen", "32545 Bad Oeynhausen"),
            labels("bad"),
        )
        assertEquals("15230 Frankfurt (Oder)", labels("oder").first())
    }

    @Test
    fun `postcode and name together narrow the result`() {
        assertEquals(listOf("15230 Frankfurt (Oder)"), labels("15 Frankfurt"))
        assertEquals(listOf("60311 Frankfurt am Main"), labels("Frankfurt 6"))
    }

    @Test
    fun `stops at the limit`() {
        assertEquals(1, labels("Frankfurt", limit = 1).size)
    }

    @Test
    fun `an empty query or nothing matching yields nothing`() {
        assertTrue(labels("").isEmpty())
        assertTrue(labels("   ").isEmpty())
        assertTrue(labels("Atlantis").isEmpty())
        assertTrue(labels("99").isEmpty())
    }
}
