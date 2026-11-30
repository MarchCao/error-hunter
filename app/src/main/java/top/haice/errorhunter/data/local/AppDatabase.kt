package top.haice.errorhunter.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChildEntity::class,
        KnowledgeNodeEntity::class,
        QuestionEntity::class,
        QuestionAttemptEntity::class,
        ErrorSummaryEntity::class,
        ReviewStateEntity::class,
        ReviewHistoryEntity::class,
        PrintBatchEntity::class,
        PrintBatchItemEntity::class,
        AnalysisUsageEntity::class,
        AnalysisResultEntity::class,
        TextbookEntity::class,
        TextbookChapterEntity::class,
        TextbookMappingEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun childDao(): ChildDao
    abstract fun knowledgeNodeDao(): KnowledgeNodeDao
    abstract fun questionDao(): QuestionDao
    abstract fun questionAttemptDao(): QuestionAttemptDao
    abstract fun errorSummaryDao(): ErrorSummaryDao
    abstract fun reviewStateDao(): ReviewStateDao
    abstract fun reviewHistoryDao(): ReviewHistoryDao
    abstract fun printBatchDao(): PrintBatchDao
    abstract fun printBatchItemDao(): PrintBatchItemDao
    abstract fun analysisUsageDao(): AnalysisUsageDao
    abstract fun analysisResultDao(): AnalysisResultDao
    abstract fun textbookDao(): TextbookDao
    abstract fun textbookChapterDao(): TextbookChapterDao
    abstract fun textbookMappingDao(): TextbookMappingDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "error-hunter.db")
                // 设计书 §6 + V0.2 约束：禁止正式版 destructive migration；升级须走 Migration。
                .addMigrations(Migrations.MIGRATION_1_2, Migrations.MIGRATION_2_3)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
