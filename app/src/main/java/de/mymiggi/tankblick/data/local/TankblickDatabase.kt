package de.mymiggi.tankblick.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        StationEntity::class,
        NearbyResultEntity::class,
        FavoriteEntity::class,
        PriceSnapshotEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class TankblickDatabase : RoomDatabase() {

    abstract fun stationDao(): StationDao

    companion object {
        private const val NAME = "tankblick.db"

        fun create(context: Context): TankblickDatabase =
            Room.databaseBuilder(context, TankblickDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2)
                .build()

        /**
         * Adds the favourites' own order. Existing favourites are numbered in
         * the order they were added, which is how the list showed them so far,
         * so nothing moves on the update.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE favorites ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    UPDATE favorites SET position = (
                        SELECT COUNT(*) FROM favorites AS earlier
                        WHERE earlier.createdAt < favorites.createdAt
                           OR (earlier.createdAt = favorites.createdAt
                               AND earlier.stationId < favorites.stationId)
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}
