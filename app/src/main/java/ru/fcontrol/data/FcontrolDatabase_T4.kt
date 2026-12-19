package ru.fcontrol.data

import android.content.Context
import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Index
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "managed_apps")
data class ManagedAppEntity_T4(
    @PrimaryKey val packageName: String,
    val label: String,
    val allowed: Boolean,
    val technical: Boolean = false,
)

@Entity(tableName = "daily_limits", primaryKeys = ["packageName", "dayOfWeek"])
data class DailyLimitEntity_T4(
    val packageName: String,
    val dayOfWeek: Int,
    val minutes: Int,
    val unlimited: Boolean,
    @ColumnInfo(defaultValue = "0") val startMinute: Int = 0,
    @ColumnInfo(defaultValue = "1440") val endMinute: Int = 1440,
)

@Entity(tableName = "daily_usage", primaryKeys = ["packageName", "epochDay"])
data class DailyUsageEntity_T4(
    val packageName: String,
    val epochDay: Long,
    val durationMillis: Long,
)

@Entity(
    tableName = "usage_sessions",
    indices = [Index("epochDay"), Index(value = ["packageName", "epochDay"])],
)
data class UsageSessionEntity_T6(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val epochDay: Long,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val durationMillis: Long,
)

@Entity(tableName = "settings")
data class SettingEntity_T4(
    @PrimaryKey val key: String,
    val value: String,
)

@Dao
interface FcontrolDao_T4 {
    @Query("SELECT * FROM managed_apps ORDER BY label COLLATE NOCASE")
    suspend fun managedApps(): List<ManagedAppEntity_T4>

    @Query("SELECT * FROM managed_apps WHERE allowed = 1 ORDER BY label COLLATE NOCASE")
    suspend fun allowedApps(): List<ManagedAppEntity_T4>

    @Query("SELECT * FROM managed_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun managedApp(packageName: String): ManagedAppEntity_T4?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveManagedApp(app: ManagedAppEntity_T4)

    @Query("DELETE FROM managed_apps WHERE packageName = :packageName")
    suspend fun deleteManagedApp(packageName: String)

    @Query("SELECT * FROM daily_limits WHERE packageName = :packageName AND dayOfWeek = :dayOfWeek LIMIT 1")
    suspend fun dailyLimit(packageName: String, dayOfWeek: Int): DailyLimitEntity_T4?

    @Query("SELECT * FROM daily_limits WHERE packageName = :packageName ORDER BY dayOfWeek")
    suspend fun dailyLimits(packageName: String): List<DailyLimitEntity_T4>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDailyLimits(limits: List<DailyLimitEntity_T4>)

    @Query("DELETE FROM daily_limits WHERE packageName = :packageName")
    suspend fun deleteDailyLimits(packageName: String)

    @Query("SELECT * FROM daily_usage WHERE packageName = :packageName AND epochDay = :epochDay LIMIT 1")
    suspend fun dailyUsage(packageName: String, epochDay: Long): DailyUsageEntity_T4?

    @Query("SELECT * FROM daily_usage ORDER BY epochDay DESC, packageName")
    suspend fun usageHistory(): List<DailyUsageEntity_T4>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDailyUsage(usage: DailyUsageEntity_T4)

    @Query("SELECT * FROM usage_sessions WHERE id = :id LIMIT 1")
    suspend fun usageSession(id: Long): UsageSessionEntity_T6?

    @Query("SELECT * FROM usage_sessions ORDER BY epochDay DESC, startedAtMillis")
    suspend fun usageSessions(): List<UsageSessionEntity_T6>

    @Insert
    suspend fun insertUsageSession(session: UsageSessionEntity_T6): Long

    @Update
    suspend fun updateUsageSession(session: UsageSessionEntity_T6)

    @Query("SELECT * FROM settings WHERE `key` = :key LIMIT 1")
    suspend fun setting(key: String): SettingEntity_T4?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSetting(setting: SettingEntity_T4)

    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun deleteSetting(key: String)
}

@Database(
    entities = [
        ManagedAppEntity_T4::class,
        DailyLimitEntity_T4::class,
        DailyUsageEntity_T4::class,
        UsageSessionEntity_T6::class,
        SettingEntity_T4::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class FcontrolDatabase_T4 : RoomDatabase() {
    abstract fun dao(): FcontrolDao_T4

    companion object {
        @JvmField
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS usage_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        packageName TEXT NOT NULL,
                        epochDay INTEGER NOT NULL,
                        startedAtMillis INTEGER NOT NULL,
                        endedAtMillis INTEGER NOT NULL,
                        durationMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_usage_sessions_epochDay ON usage_sessions (epochDay)")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_usage_sessions_packageName_epochDay ON usage_sessions (packageName, epochDay)",
                )
            }
        }

        @JvmField
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_limits ADD COLUMN startMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE daily_limits ADD COLUMN endMinute INTEGER NOT NULL DEFAULT 1440")
            }
        }

        fun create(context: Context): FcontrolDatabase_T4 =
            Room.databaseBuilder(context, FcontrolDatabase_T4::class.java, "fcontrol.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
