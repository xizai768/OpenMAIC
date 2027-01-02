package com.openmaic.nativeapp.data

import android.content.Context
import androidx.room.migration.Migration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CourseEntity::class, ChapterEntity::class, ClassroomMessageEntity::class, ExerciseEntity::class],
    version = 3,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun courseDao(): CourseDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE courses ADD COLUMN currentChapterIndex INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `classroom_messages` (" +
                        "`id` TEXT NOT NULL, `courseId` TEXT NOT NULL, `chapterIndex` INTEGER NOT NULL, " +
                        "`role` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_classroom_messages_courseId` " +
                        "ON `classroom_messages` (`courseId`)",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `exercises` (" +
                        "`id` TEXT NOT NULL, `courseId` TEXT NOT NULL, `chapterIndex` INTEGER NOT NULL, " +
                        "`orderIndex` INTEGER NOT NULL, `type` TEXT NOT NULL, `question` TEXT NOT NULL, " +
                        "`options` TEXT NOT NULL, `answerIndex` INTEGER NOT NULL, " +
                        "`referenceAnswer` TEXT NOT NULL, `explanation` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `userAnswer` TEXT, `correct` INTEGER, " +
                        "`feedback` TEXT, `answeredAt` INTEGER, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`courseId`) REFERENCES `courses`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_exercises_courseId` ON `exercises` (`courseId`)",
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "openmaic.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}
