package de.mymiggi.tankblick.data.places

import de.mymiggi.tankblick.domain.Place
import java.util.Locale

/**
 * Looks up postcode areas by postcode, by place name, or both ("10407 Berlin").
 *
 * Holds the whole table in memory. For Germany that is roughly 20 000 rows -
 * small enough that a linear scan per keystroke takes about a millisecond, so
 * there is no index to build or keep in sync.
 */
class PlaceTable(places: List<Place>) {

    private val entries = places.map { Entry(it, nameForms(it.name)) }

    fun search(query: String, limit: Int = DEFAULT_LIMIT): List<Place> {
        val tokens = query.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || limit <= 0) return emptyList()

        val postCodePrefix = tokens.firstOrNull { token -> token.all { it.isDigit() } }
        val nameQuery = normalize(tokens.filter { it != postCodePrefix }.joinToString(" "))

        return entries
            .asSequence()
            .filter { postCodePrefix == null || it.place.postCode.startsWith(postCodePrefix) }
            .mapNotNull { entry -> entry.rank(nameQuery)?.let { rank -> entry to rank } }
            .sortedWith(
                compareBy<Pair<Entry, Int>> { it.second }
                    .thenBy { it.first.forms.first() }
                    .thenBy { it.first.place.postCode },
            )
            .take(limit)
            .map { it.first.place }
            .toList()
    }

    private class Entry(val place: Place, val forms: List<String>) {

        /** Lower is better; null means no match. An empty query matches everything equally. */
        fun rank(nameQuery: String): Int? =
            if (nameQuery.isEmpty()) 0 else forms.mapNotNull { rankForm(it, nameQuery) }.minOrNull()

        private fun rankForm(name: String, query: String): Int? = when {
            name == query -> 0
            name.startsWith(query) -> 1
            // "isenburg" finds "Neu-Isenburg", "oder" finds "Frankfurt (Oder)".
            WORD_START.split(name).any { it.startsWith(query) } -> 2
            name.contains(query) -> 3
            else -> null
        }
    }

    companion object {
        const val DEFAULT_LIMIT = 8

        private val WHITESPACE = Regex("\\s+")
        private val WORD_START = Regex("[\\s\\-/().,]+")

        /**
         * Lower case, umlauts folded to the plain vowel: what a query is
         * compared in. "München", "MÜNCHEN" and "Munchen" all become "munchen".
         */
        internal fun normalize(text: String): String = fold(text, ä = "a", ö = "o", ü = "u")

        /**
         * A name is matched in two spellings, so "Muenchen" - how München is
         * written on keyboards without umlauts - finds it too. Folding the
         * query's "ue" to "u" instead would break typing a prefix: "Neu"
         * would no longer find "Neuenhagen".
         */
        internal fun nameForms(name: String): List<String> =
            listOf(normalize(name), fold(name, ä = "ae", ö = "oe", ü = "ue")).distinct()

        private fun fold(text: String, ä: String, ö: String, ü: String): String {
            val lower = text.lowercase(Locale.GERMAN)
            val builder = StringBuilder(lower.length + 4)
            for (char in lower) {
                when (char) {
                    'ä' -> builder.append(ä)
                    'ö' -> builder.append(ö)
                    'ü' -> builder.append(ü)
                    'ß' -> builder.append("ss")
                    else -> builder.append(char)
                }
            }
            return builder.toString().replace(WHITESPACE, " ").trim()
        }
    }
}
