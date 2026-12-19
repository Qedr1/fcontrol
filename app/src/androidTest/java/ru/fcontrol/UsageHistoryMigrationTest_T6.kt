package ru.fcontrol

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.fcontrol.data.FcontrolDatabase_T4

@RunWith(AndroidJUnit4::class)
class UsageHistoryMigrationTest_T6 {
    @Before
    fun target() {
        DeviceTestSupport_T4.requireTargetPhone()
        DeviceTestSupport_T4.context.deleteDatabase(TEST_DATABASE)
    }

    @After
    fun cleanup() {
        DeviceTestSupport_T4.context.deleteDatabase(TEST_DATABASE)
    }

    @Test
    fun migrationPreservesVersionOneDataAndAddsUsageSessions() {
        createVersionOneDatabase()

        val migration = FcontrolDatabase_T4::class.java
            .getDeclaredField("MIGRATION_1_2")
            .get(null) as Migration
        val helper = openHelper(2, object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) = error("Ожидалась миграция существующей базы")

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                assertEquals(1, oldVersion)
                assertEquals(2, newVersion)
                migration.migrate(db)
            }
        })
        helper.writableDatabase.apply {
            query("SELECT value FROM settings WHERE `key` = 'pin_salt'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("salt", cursor.getString(0))
            }
            query("SELECT durationMillis FROM daily_usage WHERE packageName = 'test.app' AND epochDay = 20000").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(120_000L, cursor.getLong(0))
            }
            query("SELECT COUNT(*) FROM usage_sessions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
        helper.close()
    }

    @Test fun migrationPreservesLimitsAndAddsFullDayPeriods() {
        createVersionOneDatabase()
        val helper = openHelper(3, object : SupportSQLiteOpenHelper.Callback(3) {
            override fun onCreate(db: SupportSQLiteDatabase) = error("Ожидалась существующая база")
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                assertEquals(1, oldVersion)
                assertEquals(3, newVersion)
                FcontrolDatabase_T4.MIGRATION_1_2.migrate(db)
                db.execSQL("INSERT INTO usage_sessions (packageName, epochDay, startedAtMillis, endedAtMillis, durationMillis) VALUES ('test.app', 20000, 1000, 2000, 1000)")
                FcontrolDatabase_T4.MIGRATION_2_3.migrate(db)
            }
        })
        try {
            val db = helper.writableDatabase
            db.query("SELECT minutes, unlimited, startMinute, endMinute FROM daily_limits WHERE packageName='test.app' AND dayOfWeek=1").use {
                assertTrue(it.moveToFirst())
                assertEquals(60, it.getInt(0))
                assertEquals(0, it.getInt(1))
                assertEquals(0, it.getInt(2))
                assertEquals(1440, it.getInt(3))
            }
            db.query("SELECT value FROM settings WHERE `key`='pin_salt'").use {
                assertTrue(it.moveToFirst())
                assertEquals("salt", it.getString(0))
            }
            db.query("SELECT durationMillis FROM daily_usage WHERE packageName='test.app'").use {
                assertTrue(it.moveToFirst())
                assertEquals(120_000L, it.getLong(0))
            }
            db.query("SELECT durationMillis FROM usage_sessions WHERE packageName='test.app'").use {
                assertTrue(it.moveToFirst())
                assertEquals(1000L, it.getLong(0))
            }
        } finally { helper.close() }
    }

    private fun createVersionOneDatabase() {
        val helper = openHelper(1, object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS managed_apps (packageName TEXT NOT NULL, label TEXT NOT NULL, allowed INTEGER NOT NULL, technical INTEGER NOT NULL, PRIMARY KEY(packageName))")
                db.execSQL("CREATE TABLE IF NOT EXISTS daily_limits (packageName TEXT NOT NULL, dayOfWeek INTEGER NOT NULL, minutes INTEGER NOT NULL, unlimited INTEGER NOT NULL, PRIMARY KEY(packageName, dayOfWeek))")
                db.execSQL("CREATE TABLE IF NOT EXISTS daily_usage (packageName TEXT NOT NULL, epochDay INTEGER NOT NULL, durationMillis INTEGER NOT NULL, PRIMARY KEY(packageName, epochDay))")
                db.execSQL("CREATE TABLE IF NOT EXISTS settings (`key` TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(`key`))")
                db.execSQL("INSERT INTO settings (`key`, `value`) VALUES ('pin_salt', 'salt')")
                db.execSQL("INSERT INTO managed_apps (packageName, label, allowed, technical) VALUES ('test.app', 'Test App', 1, 0)")
                db.execSQL("INSERT INTO daily_limits (packageName, dayOfWeek, minutes, unlimited) VALUES ('test.app', 1, 60, 0)")
                db.execSQL("INSERT INTO daily_usage (packageName, epochDay, durationMillis) VALUES ('test.app', 20000, 120000)")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                error("Неожиданное обновление тестовой базы")
        })
        helper.writableDatabase
        helper.close()
    }

    private fun openHelper(version: Int, callback: SupportSQLiteOpenHelper.Callback): SupportSQLiteOpenHelper =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(DeviceTestSupport_T4.context)
                .name(TEST_DATABASE)
                .callback(callback)
                .build(),
        ).also { require(callback.version == version) }

    companion object {
        private const val TEST_DATABASE = "history-migration-t6.db"
    }
}
