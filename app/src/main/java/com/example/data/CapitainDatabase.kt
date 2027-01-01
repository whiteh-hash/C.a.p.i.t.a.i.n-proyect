package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        EpisodeEntity::class,
        FactEntity::class,
        SearchCacheEntity::class,
        ConsentRecordEntity::class,
        AuditEntryEntity::class,
        TaskEntity::class,
        NoteEntity::class,
        NoteFtsEntity::class,
        RoutineEntity::class,
        BookmarkEntity::class,
        NotificationLogEntity::class,
        MediaQueueEntity::class,
        AppGrantEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class CapitainDatabase : RoomDatabase() {
    abstract fun episodeDao(): EpisodeDao
    abstract fun factDao(): FactDao
    abstract fun searchCacheDao(): SearchCacheDao
    abstract fun consentDao(): ConsentDao
    abstract fun auditDao(): AuditDao
    abstract fun taskDao(): TaskDao
    abstract fun noteDao(): NoteDao
    abstract fun routineDao(): RoutineDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun notificationLogDao(): NotificationLogDao
    abstract fun mediaQueueDao(): MediaQueueDao
    abstract fun appGrantDao(): AppGrantDao

    companion object {
        @Volatile
        private var instance: CapitainDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE VIRTUAL TABLE IF NOT EXISTS `notes_fts` USING FTS4(`title` TEXT NOT NULL, `content` TEXT NOT NULL, content=`notes`)"
                )
                db.execSQL(
                    "INSERT INTO `notes_fts`(`notes_fts`) VALUES('rebuild')"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `app_grants` (`packageName` TEXT NOT NULL, `level` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `confirmSensitive` INTEGER NOT NULL, PRIMARY KEY(`packageName`))"
                )
            }
        }

        fun getInstance(context: Context): CapitainDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CapitainDatabase::class.java,
                    "capitain_local.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
