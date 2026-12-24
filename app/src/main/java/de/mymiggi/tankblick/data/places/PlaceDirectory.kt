package de.mymiggi.tankblick.data.places

import android.content.Context
import de.mymiggi.tankblick.domain.Place
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Finds a postcode area to search around. Offline: nothing here touches the network. */
interface PlaceDirectory {

    suspend fun search(query: String): List<Place>

    /** For screens and tests that do not search by place. */
    object None : PlaceDirectory {
        override suspend fun search(query: String): List<Place> = emptyList()
    }
}

/**
 * The GeoNames postcode table shipped in the APK, see scripts/places-from-geonames.py.
 *
 * Read on first use rather than at startup: most sessions never search for a
 * place, and they should not pay for parsing 16 000 rows.
 */
class AssetPlaceDirectory(context: Context) : PlaceDirectory {

    private val assets = context.applicationContext.assets
    private val mutex = Mutex()
    private var table: PlaceTable? = null

    override suspend fun search(query: String): List<Place> = withContext(Dispatchers.Default) {
        loadedTable().search(query)
    }

    private suspend fun loadedTable(): PlaceTable = mutex.withLock {
        table ?: withContext(Dispatchers.IO) { readTable() }.also { table = it }
    }

    /** A missing or unreadable table means no suggestions, not a crash. */
    private fun readTable(): PlaceTable = try {
        assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).useLines { lines ->
            PlaceTable(parsePlaceTable(lines))
        }
    } catch (e: IOException) {
        PlaceTable(emptyList())
    }

    companion object {
        const val ASSET_PATH = "places/postcodes_de.tsv"
    }
}

/**
 * Parses the generated table: postcode, name, latitude, longitude, separated by
 * tabs. Lines starting with '#' carry the source and licence notice.
 *
 * Lenient on purpose - a malformed line is skipped rather than failing the
 * whole search, since the table is data and not code.
 */
fun parsePlaceTable(lines: Sequence<String>): List<Place> = lines
    .filter { it.isNotBlank() && !it.startsWith("#") }
    .mapNotNull { line ->
        val fields = line.split('\t')
        if (fields.size < 4) return@mapNotNull null
        val latitude = fields[2].toDoubleOrNull() ?: return@mapNotNull null
        val longitude = fields[3].toDoubleOrNull() ?: return@mapNotNull null
        Place(
            postCode = fields[0],
            name = fields[1],
            latitude = latitude,
            longitude = longitude,
        )
    }
    .toList()
