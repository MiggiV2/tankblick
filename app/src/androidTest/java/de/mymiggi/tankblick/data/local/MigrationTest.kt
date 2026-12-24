package de.mymiggi.tankblick.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Builds the database as an older app version left it and migrates it
 * forward. An update must never cost anyone their favourites, or the order
 * they had them in.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TankblickDatabase::class.java,
    )

    @Test
    fun keepsTheFavoritesInTheOrderTheyWereAdded() {
        helper.createDatabase(NAME, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO favorites (stationId, label, createdAt) VALUES
                    ('second', NULL, 200),
                    ('first', 'Zuhause', 100),
                    ('third', NULL, 300)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(NAME, 2, true, TankblickDatabase.MIGRATION_1_2)

        db.query("SELECT stationId, position, label FROM favorites ORDER BY position").use { cursor ->
            val rows = buildList {
                while (cursor.moveToNext()) {
                    add(Triple(cursor.getString(0), cursor.getInt(1), cursor.getString(2)))
                }
            }
            assertEquals(
                listOf(
                    Triple("first", 0, "Zuhause"),
                    Triple("second", 1, null),
                    Triple("third", 2, null),
                ),
                rows,
            )
        }
    }

    /** Two favourites added in the same millisecond still get distinct places. */
    @Test
    fun breaksTiesBetweenFavoritesAddedAtTheSameTime() {
        helper.createDatabase(NAME, 1).use { db ->
            db.execSQL(
                "INSERT INTO favorites (stationId, label, createdAt) VALUES ('b', NULL, 100), ('a', NULL, 100)",
            )
        }

        val db = helper.runMigrationsAndValidate(NAME, 2, true, TankblickDatabase.MIGRATION_1_2)

        db.query("SELECT stationId FROM favorites ORDER BY position").use { cursor ->
            val ids = buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            assertEquals(listOf("a", "b"), ids)
        }
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
