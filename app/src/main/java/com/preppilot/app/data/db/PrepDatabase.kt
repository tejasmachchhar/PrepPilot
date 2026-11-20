package com.preppilot.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProjectEntity::class,
        ExamPhaseEntity::class,
        SubjectEntity::class,
        TopicEntity::class,
        SubtopicEntity::class,
        MasteryTemplateEntity::class,
        MasteryStepEntity::class,
        TopicMasteryProgressEntity::class,
        StudyResourceEntity::class,
        VideoItemEntity::class,
        ResourceProgressEntity::class,
        AvailabilityProfileEntity::class,
        WeeklyAvailabilityEntity::class,
        ShiftPatternEntity::class,
        DailyAvailabilityOverrideEntity::class,
        WeeklyStudyPlanEntity::class,
        TopicWeeklyAllocationEntity::class,
        DailyPlanBlockEntity::class,
        StudySessionEntity::class,
        MockTestEntity::class,
        MockSectionScoreEntity::class,
        ErrorLogEntity::class,
        ActivityTypeEntity::class,
        AppSettingsEntity::class,
        NotificationRecordEntity::class,
        SyncMetadataEntity::class,
        SyllabusSourceEntity::class,
        SyllabusImportEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class PrepDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun syllabusDao(): SyllabusDao
    abstract fun syllabusSourceDao(): SyllabusSourceDao
    abstract fun syllabusImportDao(): SyllabusImportDao
    abstract fun resourceDao(): ResourceDao
    abstract fun availabilityDao(): AvailabilityDao
    abstract fun planDao(): PlanDao
    abstract fun sessionDao(): SessionDao
    abstract fun mockDao(): MockDao
    abstract fun settingsDao(): SettingsDao
    abstract fun backupDao(): BackupDao

    companion object {
        const val NAME = "preppilot.db"

        fun build(context: Context): PrepDatabase =
            Room.databaseBuilder(context, PrepDatabase::class.java, NAME)
                 .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN behindToleranceHours REAL NOT NULL DEFAULT 1.0",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE exam_phases ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE subjects ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE topics ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE topics ADD COLUMN difficulty TEXT")
                database.execSQL("ALTER TABLE topics ADD COLUMN targetQuestionCount INTEGER")
                database.execSQL("ALTER TABLE topics ADD COLUMN targetMarks REAL")
                database.execSQL("ALTER TABLE topics ADD COLUMN weightagePercent REAL")
                database.execSQL("ALTER TABLE topics ADD COLUMN weightageBasis TEXT")
                database.execSQL("ALTER TABLE subtopics ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE subtopics ADD COLUMN difficulty TEXT")
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS syllabus_sources (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "importedKey TEXT, " +
                        "title TEXT NOT NULL, " +
                        "sourceType TEXT NOT NULL, " +
                        "publisher TEXT, " +
                        "url TEXT, " +
                        "publicationDate TEXT, " +
                        "relevantSection TEXT, " +
                        "reliability TEXT, " +
                        "createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_syllabus_sources_projectId ON syllabus_sources(projectId)")
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS syllabus_imports (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "schemaVersion INTEGER NOT NULL, " +
                        "importedAt INTEGER NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "sourceCount INTEGER NOT NULL, " +
                        "topicCount INTEGER NOT NULL, " +
                        "subtopicCount INTEGER NOT NULL, " +
                        "warningCount INTEGER NOT NULL, " +
                        "errorCount INTEGER NOT NULL, " +
                        "notes TEXT NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_syllabus_imports_projectId ON syllabus_imports(projectId)")
            }
        }
    }
}
