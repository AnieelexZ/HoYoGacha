package com.hoyogacha.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        GachaAccountEntity::class,
        GachaRecordEntity::class,
        ZzzOfficialBannerSummaryEntity::class,
        ZzzOfficialSRankRecordEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gachaDao(): GachaDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `zzz_official_banner_summary` (
                        `uid` TEXT NOT NULL,
                        `bannerCode` TEXT NOT NULL,
                        `totalCount` INTEGER NOT NULL,
                        `sCount` INTEGER NOT NULL,
                        `upCount` INTEGER NOT NULL,
                        `currentPity` INTEGER NOT NULL,
                        `maxPityRemaining` INTEGER NOT NULL,
                        `fetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`uid`, `bannerCode`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `zzz_official_s_records` (
                        `uid` TEXT NOT NULL,
                        `bannerCode` TEXT NOT NULL,
                        `sort` INTEGER NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `itemType` TEXT NOT NULL,
                        `pityUsed` INTEGER NOT NULL,
                        `recordTimeSec` INTEGER NOT NULL,
                        `time` TEXT NOT NULL,
                        `isUp` INTEGER NOT NULL,
                        `upTag` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `iconUrl` TEXT NOT NULL,
                        PRIMARY KEY(`uid`, `bannerCode`, `sort`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_zzz_official_s_records_uid_bannerCode`
                    ON `zzz_official_s_records` (`uid`, `bannerCode`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_zzz_official_s_records_uid_recordTimeSec`
                    ON `zzz_official_s_records` (`uid`, `recordTimeSec`)
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hoyogacha.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
