package app.mymenu.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteTable
import androidx.room.migration.AutoMigrationSpec
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import app.mymenu.domain.Profiles

@Database(
    entities = [ProfileEntity::class, ProductEntity::class, LogEntryEntity::class, BodyMeasurementEntity::class],
    version = 4,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3, spec = AppDatabase.DropWeightEntries::class),
        AutoMigration(from = 3, to = 4, spec = AppDatabase.AddProfiles::class),
    ],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun logDao(): LogDao
    abstract fun bodyDao(): BodyDao
    abstract fun backupDao(): BackupDao

    /** The never-used weight table is replaced by body_measurements (merged from My Body). */
    @DeleteTable(tableName = "weight_entries")
    class DropWeightEntries : AutoMigrationSpec

    /** Existing data gets profileId 1 from the column default; this creates that profile. */
    class AddProfiles : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) = insertDefaultProfile(db)
    }

    companion object {
        fun insertDefaultProfile(db: SupportSQLiteDatabase) {
            db.execSQL(
                "INSERT OR IGNORE INTO profiles (id, name, createdAt) VALUES (?, ?, ?)",
                arrayOf<Any>(Profiles.DEFAULT_ID, "Me", System.currentTimeMillis()),
            )
        }
    }
}
