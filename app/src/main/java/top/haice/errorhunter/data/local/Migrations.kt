package top.haice.errorhunter.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * V0.2 数据库迁移 1 → 2（禁止破坏性迁移）。
 *
 * 变更：
 * 1. 新增 `analysis_result` 表：分析结果按 question_id 持久化，替代 AppContainer.lastAnalysis。
 * 2. `question` 新增 `source` 列（manual/mock/real，默认 manual）：隔离模拟错题。
 * 3. `analysis_usage` 新增 `source` 列，旧数据按 model 前缀 `mock-` 回填。
 *
 * 注意：ADD COLUMN 的 DEFAULT 必须与实体 `@ColumnInfo(defaultValue)` 一致，
 * 否则 Room 打开数据库时的 schema 校验会失败（Migration didn't properly handle）。
 *
 * [STATEMENTS] 与迁移 SQL 同源：[MigrationTest] 直接执行同一组语句做验证。
 */
object Migrations {
    val STATEMENTS_1_2: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `analysis_result` (`questionId` TEXT NOT NULL, `analysisJson` TEXT NOT NULL, `source` TEXT NOT NULL, `model` TEXT NOT NULL, `requestId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`questionId`), FOREIGN KEY(`questionId`) REFERENCES `question`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        "ALTER TABLE `question` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'manual'",
        "ALTER TABLE `analysis_usage` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'real'",
        "UPDATE `analysis_usage` SET `source` = 'mock' WHERE `model` LIKE 'mock-%'",
    )

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in STATEMENTS_1_2) db.execSQL(sql)
        }
    }

    /**
     * V0.2 修复 1（小g 裁决 7265618875）：学生端原图隔离——历史字段有值
     * 不等于可信。迁移时把来源不明的 cleanImagePath 置空（只有
     * images/clean/ 下的路径才是来源已确认的净题图）；原始证据保留在
     * question_attempt.originalImagePathsJson 与图片文件里，不删除。
     * [STATEMENTS_2_3] 与迁移 SQL 同源：[MigrationTest] 直接执行同一组语句做验证。
     */
    val STATEMENTS_2_3: List<String> = listOf(
        "UPDATE `question` SET `cleanImagePath` = NULL WHERE `cleanImagePath` IS NOT NULL AND `cleanImagePath` NOT LIKE 'images/clean/%'",
    )

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in STATEMENTS_2_3) db.execSQL(sql)
        }
    }
}
