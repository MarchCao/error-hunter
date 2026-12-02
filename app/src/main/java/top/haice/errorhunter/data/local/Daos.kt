package top.haice.errorhunter.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChildDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(child: ChildEntity)

    @Query("SELECT * FROM child ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<ChildEntity>>

    @Query("SELECT * FROM child WHERE id = :id")
    suspend fun getById(id: String): ChildEntity?

    @Query("SELECT * FROM child ORDER BY createdAt ASC LIMIT 1")
    suspend fun getFirst(): ChildEntity?

    @Query("DELETE FROM child WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM child")
    suspend fun getAll(): List<ChildEntity>
}

@Dao
interface KnowledgeNodeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(nodes: List<KnowledgeNodeEntity>)

    @Query("SELECT * FROM knowledge_node WHERE treeVersion = :version AND active = 1 ORDER BY orderNo ASC")
    fun observeByVersion(version: String): Flow<List<KnowledgeNodeEntity>>

    @Query("SELECT * FROM knowledge_node WHERE treeVersion = :version AND active = 1 ORDER BY orderNo ASC")
    suspend fun getByVersion(version: String): List<KnowledgeNodeEntity>

    @Query("SELECT * FROM knowledge_node WHERE id = :id")
    suspend fun getById(id: String): KnowledgeNodeEntity?

    @Query("DELETE FROM knowledge_node WHERE treeVersion = :version")
    suspend fun deleteByVersion(version: String)

    @Query("SELECT COUNT(*) FROM knowledge_node WHERE treeVersion = :version")
    suspend fun countByVersion(version: String): Int
}

@Dao
interface QuestionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(question: QuestionEntity)

    @Update
    suspend fun update(question: QuestionEntity)

    @Query("SELECT * FROM question WHERE id = :id")
    suspend fun getById(id: String): QuestionEntity?

    @Query("SELECT * FROM question WHERE childId = :childId ORDER BY displayNo DESC")
    fun observeByChild(childId: String): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM question WHERE childId = :childId AND status = 'CONFIRMED' AND archivedAt IS NULL ORDER BY displayNo DESC")
    fun observeConfirmedByChild(childId: String): Flow<List<QuestionEntity>>

    @Query("SELECT COALESCE(MAX(displayNo), 0) FROM question WHERE childId = :childId")
    suspend fun maxDisplayNo(childId: String): Int

    @Query("SELECT * FROM question WHERE childId = :childId AND textHash = :textHash AND archivedAt IS NULL")
    suspend fun findByTextHash(childId: String, textHash: String): List<QuestionEntity>

    @Query("SELECT * FROM question WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<QuestionEntity>

    @Query("SELECT * FROM question WHERE childId = :childId AND source = 'mock' AND archivedAt IS NULL ORDER BY displayNo DESC")
    suspend fun getMockByChild(childId: String): List<QuestionEntity>

    @Query("SELECT * FROM question")
    suspend fun getAll(): List<QuestionEntity>

    @Query("DELETE FROM question WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface AnalysisResultDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(result: AnalysisResultEntity)

    @Query("SELECT * FROM analysis_result WHERE questionId = :questionId")
    suspend fun getByQuestion(questionId: String): AnalysisResultEntity?

    @Query("DELETE FROM analysis_result WHERE questionId = :questionId")
    suspend fun deleteByQuestion(questionId: String)
}

@Dao
interface QuestionAttemptDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attempt: QuestionAttemptEntity)

    @Query("SELECT * FROM question_attempt WHERE questionId = :questionId ORDER BY capturedAt ASC")
    suspend fun getByQuestion(questionId: String): List<QuestionAttemptEntity>

    @Update
    suspend fun update(attempt: QuestionAttemptEntity)

    @Query("SELECT * FROM question_attempt WHERE imageHashesJson LIKE '%' || :hash || '%'")
    suspend fun findByImageHash(hash: String): List<QuestionAttemptEntity>

    @Query("SELECT * FROM question_attempt")
    suspend fun getAll(): List<QuestionAttemptEntity>
}

@Dao
interface ErrorSummaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(summary: ErrorSummaryEntity)

    @Query("SELECT * FROM error_summary WHERE questionId = :questionId")
    suspend fun getByQuestion(questionId: String): ErrorSummaryEntity?

    @Query("DELETE FROM error_summary WHERE questionId = :questionId")
    suspend fun deleteByQuestion(questionId: String)

    @Query("SELECT * FROM error_summary")
    suspend fun getAll(): List<ErrorSummaryEntity>
}

@Dao
interface ReviewStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(state: ReviewStateEntity)

    @Update
    suspend fun update(state: ReviewStateEntity)

    @Query("SELECT * FROM review_state WHERE questionId = :questionId")
    suspend fun getByQuestion(questionId: String): ReviewStateEntity?

    @Query("SELECT * FROM review_state WHERE nextReviewDate IS NOT NULL AND nextReviewDate <= :today AND status = 'DUE'")
    suspend fun getDue(today: String): List<ReviewStateEntity>

    @Query("SELECT COUNT(*) FROM review_state WHERE questionId IN (SELECT id FROM question WHERE childId = :childId) AND status = 'DUE' AND nextReviewDate IS NOT NULL AND nextReviewDate <= :today")
    fun observeDueCount(childId: String, today: String): Flow<Int>

    @Query("SELECT * FROM review_state")
    suspend fun getAll(): List<ReviewStateEntity>
}

@Dao
interface ReviewHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(history: ReviewHistoryEntity): Long

    @Query("SELECT * FROM review_history WHERE questionId = :questionId ORDER BY reviewedAt DESC")
    suspend fun getByQuestion(questionId: String): List<ReviewHistoryEntity>

    @Query("SELECT * FROM review_history")
    suspend fun getAll(): List<ReviewHistoryEntity>

    @Query("SELECT COUNT(*) FROM review_history WHERE eventId = :eventId")
    suspend fun countByEventId(eventId: String): Int
}

@Dao
interface PrintBatchDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(batch: PrintBatchEntity)

    @Update
    suspend fun update(batch: PrintBatchEntity)

    @Query("SELECT * FROM print_batch WHERE childId = :childId ORDER BY createdAt DESC")
    fun observeByChild(childId: String): Flow<List<PrintBatchEntity>>

    @Query("SELECT * FROM print_batch WHERE id = :id")
    suspend fun getById(id: String): PrintBatchEntity?

    @Query("SELECT COUNT(*) FROM print_batch WHERE childId = :childId")
    suspend fun countByChild(childId: String): Int
}

@Dao
interface PrintBatchItemDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: PrintBatchItemEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(items: List<PrintBatchItemEntity>)

    @Update
    suspend fun update(item: PrintBatchItemEntity)

    @Query("SELECT * FROM print_batch_item WHERE batchId = :batchId ORDER BY orderNo ASC")
    suspend fun getByBatch(batchId: String): List<PrintBatchItemEntity>

    @Query("SELECT * FROM print_batch_item WHERE batchId = :batchId AND questionId = :questionId")
    suspend fun getByBatchAndQuestion(batchId: String, questionId: String): PrintBatchItemEntity?

    @Query("SELECT * FROM print_batch_item WHERE batchId = :batchId AND result IS NULL ORDER BY orderNo ASC")
    suspend fun getUnrecorded(batchId: String): List<PrintBatchItemEntity>
}

@Dao
interface AnalysisUsageDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(usage: AnalysisUsageEntity)

    @Query("SELECT COALESCE(SUM(estimatedCostCny), 0) FROM analysis_usage WHERE createdAt >= :monthStart")
    suspend fun sumCostSince(monthStart: Long): Double

    @Query("SELECT * FROM analysis_usage WHERE requestId = :requestId")
    suspend fun getByRequestId(requestId: String): AnalysisUsageEntity?
}
