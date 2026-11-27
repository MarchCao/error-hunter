package top.haice.errorhunter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.haice.errorhunter.data.local.Migrations
import java.sql.DriverManager

/**
 * V0.2 Migration 1→2 测试（JVM，sqlite-jdbc）：
 * 直接执行与 Migration 同源的 STATEMENTS_1_2，验证旧数据零丢失、新表/新列就绪。
 *
 * 说明：测试中的 v1 DDL 按 V0.1 Entities.kt 手写（与 Room 生成的 v1 表结构同字段）；
 * 外键/索引定义由 Room 编译期校验，完整设备端升级仍需真机验收（见验收清单）。
 */
class MigrationTest {

    // V0.1 的 question / analysis_usage 表结构（v1 实体字段，不含 source 列）。
    private val v1Ddl = listOf(
        """CREATE TABLE `question` (
            `id` TEXT NOT NULL, `childId` TEXT NOT NULL, `displayNo` INTEGER NOT NULL,
            `subjectId` TEXT NOT NULL, `grade` INTEGER NOT NULL, `curriculumId` TEXT NOT NULL,
            `primaryNodeId` TEXT, `stemText` TEXT NOT NULL, `answerType` TEXT NOT NULL,
            `correctAnswer` TEXT, `solutionStepsJson` TEXT NOT NULL, `needsCleanImage` INTEGER NOT NULL,
            `cleanImagePath` TEXT, `textHash` TEXT, `status` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `revision` INTEGER NOT NULL,
            `archivedAt` INTEGER, PRIMARY KEY(`id`))""",
        """CREATE TABLE `analysis_usage` (
            `requestId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `model` TEXT NOT NULL,
            `status` TEXT NOT NULL, `inputTokens` INTEGER, `outputTokens` INTEGER,
            `estimatedCostCny` REAL, PRIMARY KEY(`requestId`))""",
    )

    private fun questionRow(id: String) =
        "'$id','child-1',1,'math',5,'PEP_PROVISIONAL',NULL,'计算：3.6 ÷ 0.4','NUMERIC','9','[]',0,NULL,'hash1','CONFIRMED',1000,1000,1,NULL"

    @Test
    fun migrate_preservesData_andAddsColumns() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                st.execute("PRAGMA foreign_keys=ON")
                v1Ddl.forEach { st.execute(it) }
                st.execute("INSERT INTO `question` VALUES (${questionRow("q-1")})")
                st.execute("INSERT INTO `analysis_usage` VALUES ('r-mock',1000,'mock-qwen3-vl-plus','OK',0,0,0.0)")
                st.execute("INSERT INTO `analysis_usage` VALUES ('r-real',1001,'qwen3-vl-plus','OK',10,20,0.01)")
                // 执行与 Migration 同源的 SQL
                Migrations.STATEMENTS_1_2.forEach { st.execute(it) }

                // 旧题保留，且 source 默认 manual
                st.executeQuery("SELECT source, stemText, status FROM `question` WHERE id='q-1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("manual", rs.getString(1))
                    assertEquals("计算：3.6 ÷ 0.4", rs.getString(2))
                    assertEquals("CONFIRMED", rs.getString(3))
                }
                // 用量 source 按 model 前缀回填
                st.executeQuery("SELECT source FROM `analysis_usage` WHERE requestId='r-mock'").use { rs ->
                    assertTrue(rs.next()); assertEquals("mock", rs.getString(1))
                }
                st.executeQuery("SELECT source FROM `analysis_usage` WHERE requestId='r-real'").use { rs ->
                    assertTrue(rs.next()); assertEquals("real", rs.getString(1))
                }
                // analysis_result 表已建，字段齐全
                st.executeQuery("PRAGMA table_info(`analysis_result`)").use { rs ->
                    val cols = mutableListOf<String>()
                    while (rs.next()) cols += rs.getString("name")
                    assertEquals(listOf("questionId", "analysisJson", "source", "model", "requestId", "createdAt"), cols)
                }
                // 写入一条分析结果，删题后级联删除
                st.execute("INSERT INTO `analysis_result` VALUES ('q-1','{}','mock','mock-qwen3-vl-plus','r-mock',1002)")
                st.execute("DELETE FROM `question` WHERE id='q-1'")
                st.executeQuery("SELECT COUNT(*) FROM `analysis_result`").use { rs ->
                    assertTrue(rs.next()); assertEquals(0, rs.getInt(1))
                }
            }
        }
    }

    @Test
    fun migrate_isIdempotent() {
        // CREATE TABLE IF NOT EXISTS：重复执行不报错（升级重试安全）。
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                v1Ddl.forEach { st.execute(it) }
                Migrations.STATEMENTS_1_2.forEach { st.execute(it) }
                // 第二次只重跑幂等的建表语句（ALTER TABLE 重跑会报错，属 SQLite 限制，Room 只跑一次）
                st.execute(Migrations.STATEMENTS_1_2[0])
            }
        }
    }
}
