package com.bladderdiary.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private const val APP_DATABASE_VERSION = 9

@Database(
    entities = [VoidingEventEntity::class, LegacyMigrationEntity::class],
    version = APP_DATABASE_VERSION,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun voidingEventDao(): VoidingEventDao
    abstract fun legacyMigrationDao(): LegacyMigrationDao

    companion object {
        const val DATABASE_VERSION = APP_DATABASE_VERSION

        private const val DATABASE_NAME = "bladder_diary.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE voiding_events ADD COLUMN memo TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE voiding_events ADD COLUMN memo_ciphertext TEXT")
                db.execSQL(
                    "ALTER TABLE voiding_events " +
                        "ADD COLUMN memo_encryption TEXT NOT NULL DEFAULT 'NONE'"
                )
                db.execSQL(
                    "UPDATE voiding_events " +
                        "SET memo_ciphertext = memo WHERE memo IS NOT NULL"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE voiding_events ADD COLUMN volume_ml INTEGER")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE voiding_events ADD COLUMN urgency INTEGER")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE voiding_events " +
                        "ADD COLUMN has_incontinence INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE voiding_events " +
                        "ADD COLUMN is_nocturia INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE voiding_events ADD COLUMN record_ciphertext TEXT")
                db.execSQL(
                    "ALTER TABLE voiding_events " +
                        "ADD COLUMN record_encryption TEXT NOT NULL DEFAULT 'NONE'"
                )
            }
        }

        /**
         * @param legacySessionUserIdProvider 1.0.x 세션 저장소에 남은 마지막 계정 식별자를 읽는다.
         * 8에서 9로 마이그레이션할 때만 호출한다.
         */
        fun create(context: Context, legacySessionUserIdProvider: () -> String?): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    LegacyAccountMigration(legacySessionUserIdProvider)
                )
                .build()
    }
}
