package top.haice.errorhunter.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 设计书 §6：主键 UUID（知识节点为稳定字符串），时间戳 UTC epoch millis，复习日期 ISO LocalDate。 */
@Entity(tableName = "child")
@Serializable
data class ChildEntity(
    @PrimaryKey val id: String,
    val nickname: String,
    val grade: Int,
    val curriculumId: String,
    val createdAt: Long,
)

@Entity(
    tableName = "knowledge_node",
    foreignKeys = [ForeignKey(
        entity = KnowledgeNodeEntity::class,
        parentColumns = ["id"], childColumns = ["parentId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("parentId")],
)
@Serializable
data class KnowledgeNodeEntity(
    @PrimaryKey val id: String,
    val parentId: String?,
    val subjectId: String,
    val grade: Int,
    val curriculumId: String,
    val term: Int,
    val name: String,
    val orderNo: Int,
    val isLeaf: Boolean,
    val treeVersion: String,
    val active: Boolean,
)

@Entity(
    tableName = "question",
    foreignKeys = [
        ForeignKey(entity = ChildEntity::class, parentColumns = ["id"], childColumns = ["childId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = KnowledgeNodeEntity::class, parentColumns = ["id"], childColumns = ["primaryNodeId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["childId", "displayNo"], unique = true), Index("status"), Index("primaryNodeId")],
)
@Serializable
data class QuestionEntity(
    @PrimaryKey val id: String,
    val childId: String,
    /** 孩子内唯一且不复用（删除后序号不回收）。 */
    val displayNo: Int,
    val subjectId: String,
    val grade: Int,
    val curriculumId: String,
    val primaryNodeId: String?,
    val stemText: String,
    val answerType: String,
    val correctAnswer: String?,
    val solutionStepsJson: String,
    val needsCleanImage: Boolean,
    val cleanImagePath: String?,
    val textHash: String?,
    /** DRAFT / ANALYZING / NEED_CONFIRM / CONFIRMED */
    val status: String,
    /**
     * 数据来源：manual=手动录入 / mock=模拟分析 / real=真实千问分析。
     * V0.2 新增（Migration 1→2）：旧数据默认 manual；模拟数据必须打标，不得冒充真实。
     * defaultValue 须与 Migration 中的 ADD COLUMN DEFAULT 一致，否则 Room schema 校验会失败。
     */
    @ColumnInfo(defaultValue = "'manual'")
    val source: String = "manual",
    val createdAt: Long,
    val updatedAt: Long,
    val revision: Int,
    val archivedAt: Long?,
)

@Entity(
    tableName = "question_attempt",
    foreignKeys = [ForeignKey(entity = QuestionEntity::class, parentColumns = ["id"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("questionId")],
)
@Serializable
data class QuestionAttemptEntity(
    @PrimaryKey val id: String,
    val questionId: String,
    /** JSON 数组：原始图片相对路径 */
    val originalImagePathsJson: String,
    /** JSON 数组：与图片一一对应的 SHA-256 */
    val imageHashesJson: String,
    val originalAnswer: String?,
    val originalWork: String?,
    val capturedAt: Long,
)

@Entity(
    tableName = "error_summary",
    foreignKeys = [
        ForeignKey(entity = QuestionEntity::class, parentColumns = ["id"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = QuestionAttemptEntity::class, parentColumns = ["id"], childColumns = ["sourceAttemptId"], onDelete = ForeignKey.SET_NULL),
    ],
)
@Serializable
data class ErrorSummaryEntity(
    @PrimaryKey val questionId: String,
    val sourceAttemptId: String?,
    val errorType: String,
    val evidenceStatus: String,
    val errorLocation: String?,
    val observedError: String?,
    val possibleCause: String?,
    val correctAction: String?,
    val tip: String?,
    /** JSON：student_summary {where, why, next} */
    val studentSummaryJson: String,
    val confidence: Float?,
    val confirmedAt: Long?,
    val model: String?,
    val promptVersion: String?,
)

@Entity(
    tableName = "review_state",
    foreignKeys = [ForeignKey(entity = QuestionEntity::class, parentColumns = ["id"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["nextReviewDate", "status"])],
)
@Serializable
data class ReviewStateEntity(
    @PrimaryKey val questionId: String,
    val cycleStartDate: String,
    /** 0..4：0 待复习，4 已掌握 */
    val stage: Int,
    /** ISO LocalDate；已掌握时为 null */
    val nextReviewDate: String?,
    /** DUE / MASTERED */
    val status: String,
    val lastReviewAt: Long?,
    val stateRevision: Int,
)

@Entity(
    tableName = "review_history",
    foreignKeys = [ForeignKey(entity = QuestionEntity::class, parentColumns = ["id"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["eventId"], unique = true), Index(value = ["questionId", "reviewedAt"])],
)
@Serializable
data class ReviewHistoryEntity(
    @PrimaryKey val id: String,
    val questionId: String,
    /** 幂等键：同一事件重复提交只生效一次 */
    val eventId: String,
    /** APP / PAPER / NEW_ERROR */
    val source: String,
    val batchItemId: String?,
    val reviewedAt: Long,
    /** SOLO_OK / HINT_OK / WRONG / UNKNOWN */
    val result: String,
    val hintUsed: Boolean,
    val answerRevealed: Boolean,
    val responseText: String?,
    val stageBefore: Int,
    val stageAfter: Int,
    val resultingNextDate: String?,
)

@Entity(
    tableName = "print_batch",
    foreignKeys = [ForeignKey(entity = ChildEntity::class, parentColumns = ["id"], childColumns = ["childId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["batchNo"], unique = true), Index(value = ["childId", "createdAt"])],
)
data class PrintBatchEntity(
    @PrimaryKey val id: String,
    val childId: String,
    val batchNo: String,
    val createdAt: Long,
    val filterJson: String,
    val studentPdfPath: String?,
    val parentPdfPath: String?,
    /** DRAFT / EXPORTED */
    val status: String,
)

@Entity(
    tableName = "print_batch_item",
    foreignKeys = [
        ForeignKey(entity = PrintBatchEntity::class, parentColumns = ["id"], childColumns = ["batchId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = QuestionEntity::class, parentColumns = ["id"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["batchId", "questionId"], unique = true)],
)
data class PrintBatchItemEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val questionId: String,
    val questionRevision: Int,
    val stateRevisionAtExport: Int,
    val orderNo: Int,
    /** 题面/答案/错点快照 JSON */
    val questionSnapshotJson: String,
    val result: String?,
    val recordedAt: Long?,
    val eventId: String?,
)

@Entity(tableName = "analysis_usage", primaryKeys = ["requestId"])
data class AnalysisUsageEntity(
    val requestId: String,
    val createdAt: Long,
    val model: String,
    val status: String,
    val inputTokens: Int?,
    val outputTokens: Int?,
    val estimatedCostCny: Double?,
    /** 分析来源：mock=模拟 / real=真实（V0.2 新增；旧数据按 model 前缀 mock- 回填）。 */
    @ColumnInfo(defaultValue = "'real'")
    val source: String = "real",
)

/**
 * V0.2 新增：分析结果按 question_id 持久化（替代 AppContainer.lastAnalysis 全局临时变量）。
 * 存 Analysis 完整 JSON；进程重启后确认页仍能恢复；删除题目时级联删除。
 */
@Entity(
    tableName = "analysis_result",
    foreignKeys = [ForeignKey(entity = QuestionEntity::class, parentColumns = ["id"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE)],
)
data class AnalysisResultEntity(
    @PrimaryKey val questionId: String,
    /** Analysis 完整 JSON（kotlinx.serialization 编解码）。 */
    val analysisJson: String,
    /** mock / real：与 question.source 一致。 */
    val source: String,
    val model: String,
    val requestId: String,
    val createdAt: Long,
)
