package com.ekaai.callcanvas.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

/**
 * CallCanvas data only. Dialer data (call log, contacts, Commons databases) lives elsewhere and is never touched.
 * Schemas are exported to `app/schemas`. Add a [Migration] to [MIGRATIONS] for every version bump; destructive
 * migration is intentionally not enabled.
 */
@Database(
    entities = [DesignEntity::class, AssignmentEntity::class, AssetEntity::class, DesignAssetRef::class],
    version = 1,
    exportSchema = true,
)
abstract class CallCanvasDatabase : RoomDatabase() {
    abstract fun designDao(): DesignDao
    abstract fun assignmentDao(): AssignmentDao
    abstract fun assetDao(): AssetDao

    companion object {
        const val NAME = "callcanvas.db"
        val MIGRATIONS = emptyArray<Migration>()

        @Volatile
        private var instance: CallCanvasDatabase? = null

        // The array copy from the spread happens once per process.
        @Suppress("SpreadOperator")
        fun get(context: Context): CallCanvasDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CallCanvasDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .build()
                .also { instance = it }
        }
    }
}
