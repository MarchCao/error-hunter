package top.haice.errorhunter.data.repository

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.haice.errorhunter.ai.Analysis
import top.haice.errorhunter.data.local.AppDatabase
import top.haice.errorhunter.data.local.ChildEntity
import top.haice.errorhunter.data.local.ErrorSummaryEntity
import top.haice.errorhunter.data.local.KnowledgeNodeEntity
import top.haice.errorhunter.data.local.PrintBatchEntity
import top.haice.errorhunter.data.local.PrintBatchItemEntity
import top.haice.errorhunter.data.local.QuestionAttemptEntity
import top.haice.errorhunter.data.local.QuestionEntity
import top.haice.errorhunter.data.local.ReviewHistoryEntity
import top.haice.errorhunter.data.local.ReviewStateEntity
import top.haice.errorhunter.domain.Hashing
import top.haice.errorhunter.domain.KnowledgeTreeValidator
import top.haice.errorhunter.domain.ReviewEngine
import top.haice.errorhunter.platform.BackupManager
import top.haice.errorhunter.platform.isVerifiedCleanImagePath
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class ErrorHunterRepository(private val db: AppDatabase) {
    private val json = Json { ignoreUnknownKeys = true }
    val zone: ZoneId = ZoneId.of("Asia/Shanghai") // 设计书 §6：家庭时区默认 Asia/Shanghai，可配置
    fun today(): LocalDate = LocalDate.now(zone)

    // ---------- 孩子 ----------
    fun observeChildren(): Flow<List<ChildEntity>> = db.childDao().observeAll()
    suspend fun getFirstChild(): ChildEntity? = db.childDao().getFirst()
    suspend fun createChild(nickname: String, grade: Int, curriculumId: String): ChildEntity {
        val child = ChildEntity(UUID.randomUUID().toString(), nickname, grade, curriculumId, System.currentTimeMillis())
        db.childDao().insert(child)
        return child
    }

    // ---------- 知识树 ----------
    suspend fun seedKnowledgeTree(context: Context, assetPath: String = "knowledge/math_grade5.json"): Result<String> {
        val text = context.assets.open(assetPath).bufferedReader().readText()
        val tree = KnowledgeTreeValidator.parse(text)
        val errors = KnowledgeTreeValidator.validate(tree.nodes)
        if (errors.isNotEmpty()) return Result.failure(IllegalStateException(errors.joinToString("; ") { it.message }))
        db.withTransaction {
            db.knowledgeNodeDao().deleteByVersion(tree.version)
            db.knowledgeNodeDao().insertAll(tree.nodes.map {
                KnowledgeNodeEntity(it.id, it.parentId, "math", 5, tree.curriculumId, it.term, it.name, it.orderNo, it.isLeaf, tree.version, true)
            })
        }
        return Result.success(tree.version)
    }

    fun observeNodes(version: String): Flow<List<KnowledgeNodeEntity>> = db.knowledgeNodeDao().observeByVersion(version)
    suspend fun getLeafNodes(version: String): List<KnowledgeNodeEntity> =
        db.knowledgeNodeDao().getByVersion(version).filter { it.isLeaf }
    suspend fun getNode(id: String): KnowledgeNodeEntity? = db.knowledgeNodeDao().getById(id)

    // ---------- 分析结果持久化（V0.2：替代 AppContainer.lastAnalysis） ----------
    /** 分析成功后立即落库（与草稿状态更新同一次调用链内完成，进程重启可恢复）。 */
    suspend fun saveAnalysisResult(
        questionId: String, analysis: Analysis, source: String, model: String, requestId: String,
    ) {
        db.analysisResultDao().insert(
            top.haice.errorhunter.data.local.AnalysisResultEntity(
                questionId, json.encodeToString(analysis), source, model, requestId, System.currentTimeMillis(),
            ),
        )
        setQuestionSource(questionId, source)
    }

    suspend fun getAnalysisResult(questionId: String): Analysis? {
        val row = db.analysisResultDao().getByQuestion(questionId) ?: return null
        return runCatching { json.decodeFromString(Analysis.serializer(), row.analysisJson) }.getOrNull()
    }

    suspend fun getAnalysisSource(questionId: String): String? =
        db.analysisResultDao().getByQuestion(questionId)?.source

    suspend fun setQuestionSource(questionId: String, source: String) {
        val q = db.questionDao().getById(questionId) ?: return
        db.questionDao().update(q.copy(source = source, updatedAt = System.currentTimeMillis()))
    }

    /** 模拟错题隔离：列出该孩子全部模拟来源的错题（列表打标、重新分析、清理都用它）。 */
    suspend fun getMockQuestions(childId: String): List<QuestionEntity> =
        db.questionDao().getMockByChild(childId)

    /**
     * 清理模拟数据：删除模拟来源的全部错题（级联清 attempt/summary/review/analysis_result），
     * 并返回涉及的图片相对路径，调用方负责删文件。真实/手动数据不受影响。
     */
    suspend fun deleteMockQuestions(childId: String): List<String> {
        val mocks = getMockQuestions(childId)
        val paths = mutableListOf<String>()
        db.withTransaction {
            for (q in mocks) {
                getAttempts(q.id).forEach { attempt ->
                    runCatching {
                        json.decodeFromString<List<String>>(attempt.originalImagePathsJson)
                    }.getOrNull()?.let { paths += it }
                }
                q.cleanImagePath?.let { paths += it }
                db.questionDao().deleteById(q.id)
            }
        }
        return paths.distinct()
    }

    // ---------- 错题 ----------
    fun observeQuestions(childId: String): Flow<List<QuestionEntity>> = db.questionDao().observeByChild(childId)
    fun observeConfirmed(childId: String): Flow<List<QuestionEntity>> = db.questionDao().observeConfirmedByChild(childId)
    suspend fun getQuestion(id: String): QuestionEntity? = db.questionDao().getById(id)
    suspend fun getErrorSummary(questionId: String): ErrorSummaryEntity? = db.errorSummaryDao().getByQuestion(questionId)
    suspend fun getAttempts(questionId: String): List<QuestionAttemptEntity> = db.questionAttemptDao().getByQuestion(questionId)
    suspend fun getReviewState(questionId: String): ReviewStateEntity? = db.reviewStateDao().getByQuestion(questionId)
    suspend fun getReviewHistory(questionId: String): List<ReviewHistoryEntity> = db.reviewHistoryDao().getByQuestion(questionId)

    /** display_no 孩子内唯一不复用：取当前最大值 +1。 */
    suspend fun nextDisplayNo(childId: String): Int = db.questionDao().maxDisplayNo(childId) + 1

    /** 手工创建草稿（DRAFT，无网可用）。source：manual=手动 / mock=模拟分析 / real=真实分析。 */
    suspend fun createDraft(
        childId: String, stemText: String, answerType: String, correctAnswer: String?,
        primaryNodeId: String?, imagePaths: List<String>, imageHashes: List<String>,
        originalAnswer: String?, originalWork: String?,
        source: String = "manual",
    ): QuestionEntity {
        val now = System.currentTimeMillis()
        val question = QuestionEntity(
            id = UUID.randomUUID().toString(), childId = childId, displayNo = nextDisplayNo(childId),
            subjectId = "math", grade = 5, curriculumId = "PEP_PROVISIONAL",
            primaryNodeId = primaryNodeId, stemText = stemText, answerType = answerType,
            correctAnswer = correctAnswer, solutionStepsJson = "[]", needsCleanImage = false,
            // V0.2 修正：干净题图必须由家长显式保存（“设为干净题图”），不得默认等于原始作答图。
            cleanImagePath = null, textHash = Hashing.stemHash(stemText),
            status = "DRAFT", source = source, createdAt = now, updatedAt = now, revision = 1, archivedAt = null,
        )
        db.withTransaction {
            db.questionDao().insert(question)
            if (imagePaths.isNotEmpty()) {
                db.questionAttemptDao().insert(
                    QuestionAttemptEntity(UUID.randomUUID().toString(), question.id,
                        json.encodeToString(imagePaths), json.encodeToString(imageHashes),
                        originalAnswer, originalWork, now),
                )
            }
        }
        return question
    }

    /** 判重：同图 SHA-256 或同题干 hash 命中即提示疑似重复，不覆盖。 */
    suspend fun findDuplicateByImage(childId: String, imageHash: String): QuestionEntity? {
        val attempts = db.questionAttemptDao().findByImageHash(imageHash)
        for (a in attempts) {
            val q = db.questionDao().getById(a.questionId)
            if (q != null && q.childId == childId && q.archivedAt == null) return q
        }
        return null
    }

    suspend fun findDuplicateByStem(childId: String, stemText: String): List<QuestionEntity> =
        db.questionDao().findByTextHash(childId, Hashing.stemHash(stemText))

    /**
     * 家长确认（设计书 §4.1/§6）：同一事务内保存错题 + 错点卡 + 初始复习状态。
     * 主知识点和正确答案未确认、干净题面未就绪则不得进入复习（调用方须先校验）。
     */
    suspend fun confirmQuestion(
        questionId: String, stemText: String, answerType: String, correctAnswer: String?,
        solutionSteps: List<String>, primaryNodeId: String?, analysis: Analysis,
        cleanImagePath: String?,
    ) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val q = db.questionDao().getById(questionId) ?: throw IllegalStateException("题目不存在：$questionId")
            val updated = q.copy(
                stemText = stemText, answerType = answerType, correctAnswer = correctAnswer,
                solutionStepsJson = json.encodeToString(solutionSteps),
                primaryNodeId = primaryNodeId, cleanImagePath = cleanImagePath,
                needsCleanImage = analysis.needsCleanImage && cleanImagePath == null,
                textHash = Hashing.stemHash(stemText), status = "CONFIRMED",
                updatedAt = now, revision = q.revision + 1,
            )
            db.questionDao().update(updated)
            val attempts = db.questionAttemptDao().getByQuestion(questionId)
            db.errorSummaryDao().insert(
                ErrorSummaryEntity(
                    questionId = questionId, sourceAttemptId = attempts.firstOrNull()?.id,
                    errorType = analysis.errorType, evidenceStatus = analysis.evidenceStatus,
                    errorLocation = analysis.errorLocation, observedError = analysis.observedError,
                    possibleCause = analysis.possibleCause, correctAction = analysis.correctAction,
                    tip = analysis.tip,
                    studentSummaryJson = json.encodeToString(analysis.studentSummary),
                    confidence = analysis.confidence, confirmedAt = now,
                    model = null, promptVersion = null,
                ),
            )
            val initial = ReviewEngine.initial(today())
            db.reviewStateDao().insert(
                ReviewStateEntity(questionId, today().toString(),
                    0, initial.nextReviewDate.toString(), "DUE", null, 1),
            )
        }
    }

    /** 分析成功后，把 AI 转录的原作答写回首条作答证据（不覆盖图片与时间）。 */
    suspend fun updateAttemptEvidence(questionId: String, originalAnswer: String?, originalWork: String?) {
        val first = db.questionAttemptDao().getByQuestion(questionId).firstOrNull() ?: return
        db.questionAttemptDao().update(first.copy(originalAnswer = originalAnswer, originalWork = originalWork))
    }

    suspend fun setQuestionStatus(questionId: String, status: String) {
        val q = db.questionDao().getById(questionId) ?: return
        db.questionDao().update(q.copy(status = status, updatedAt = System.currentTimeMillis()))
    }

    /** 设计书 §4.1：重启时未完成 ANALYZING 回 DRAFT，并保留图片。 */
    suspend fun resetStaleAnalyzing() {
        // Room 无批量按状态查询时，用全部草稿扫描（数据量小，家庭自用可接受）
        db.questionDao().getAll()
            .filter { it.status == "ANALYZING" }
            .forEach { q -> db.questionDao().update(q.copy(status = "DRAFT", updatedAt = System.currentTimeMillis())) }
    }

    suspend fun updateDraft(questionId: String, mutate: (QuestionEntity) -> QuestionEntity) {
        val q = db.questionDao().getById(questionId) ?: return
        db.questionDao().update(mutate(q).copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun archiveQuestion(questionId: String) {
        val q = db.questionDao().getById(questionId) ?: return
        db.questionDao().update(q.copy(archivedAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteQuestion(questionId: String) {
        db.questionDao().deleteById(questionId) // 级联清理 attempt/summary/review_state/history/batch_item
    }

    // ---------- 复习 ----------
    /** 今日队列：已确认、未归档、题面可用、next_review_date≤今日；逾期降序，其次创建时间、ID；最多 3 道。 */
    suspend fun todayQueue(childId: String, limit: Int = 3): List<QuestionEntity> {
        val todayStr = today().toString()
        val due = db.reviewStateDao().getDue(todayStr)
        val questions = db.questionDao().getByIds(due.map { it.questionId })
            .filter { it.childId == childId && it.status == "CONFIRMED" && it.archivedAt == null && !it.needsCleanImage }
        val stateById = due.associateBy { it.questionId }
        return questions.sortedWith(
            compareByDescending<QuestionEntity> { stateById[it.id]?.nextReviewDate }
                .thenBy { it.createdAt }.thenBy { it.id },
        ).take(limit)
    }

    fun observeDueCount(childId: String): Flow<Int> = db.reviewStateDao().observeDueCount(childId, today().toString())

    /**
     * 提交复习结果（设计书 §7）：同一 event_id 重复提交不重复推进；
     * 事务内追加历史 + 更新状态，并核对 state_revision。
     * @return true=本次生效；false=重复事件，已忽略
     */
    suspend fun submitReview(
        questionId: String, source: String, result: ReviewEngine.ReviewResult,
        hintUsed: Boolean, answerRevealed: Boolean, responseText: String?,
        batchItemId: String?, eventId: String = UUID.randomUUID().toString(),
    ): Boolean {
        val now = System.currentTimeMillis()
        val todayDate = today()
        var applied = false
        db.withTransaction {
            if (db.reviewHistoryDao().countByEventId(eventId) > 0) return@withTransaction
            val state = db.reviewStateDao().getByQuestion(questionId) ?: return@withTransaction
            val transition = ReviewEngine.apply(state.stage, result, hintUsed, answerRevealed, todayDate)
            val resultName = when (result) {
                ReviewEngine.ReviewResult.SOLO_OK -> if (hintUsed || answerRevealed) "HINT_OK" else "SOLO_OK"
                ReviewEngine.ReviewResult.HINT_OK -> "HINT_OK"
                ReviewEngine.ReviewResult.WRONG -> "WRONG"
                ReviewEngine.ReviewResult.UNKNOWN -> "UNKNOWN"
            }
            db.reviewHistoryDao().insert(
                ReviewHistoryEntity(UUID.randomUUID().toString(), questionId, eventId, source, batchItemId,
                    now, resultName, hintUsed, answerRevealed, responseText,
                    state.stage, transition.stageAfter, transition.nextReviewDate?.toString()),
            )
            db.reviewStateDao().update(
                state.copy(stage = transition.stageAfter, nextReviewDate = transition.nextReviewDate?.toString(),
                    status = transition.status, lastReviewAt = now, stateRevision = state.stateRevision + 1),
            )
            applied = true
        }
        return applied
    }

    /** 新错题再次发生：重新开启复习周期（stage=0，次日到期），并记 NEW_ERROR 历史。 */
    suspend fun reopenForNewError(questionId: String) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val state = db.reviewStateDao().getByQuestion(questionId) ?: return@withTransaction
            val initial = ReviewEngine.initial(today())
            db.reviewHistoryDao().insert(
                ReviewHistoryEntity(UUID.randomUUID().toString(), questionId, UUID.randomUUID().toString(),
                    "NEW_ERROR", null, now, "WRONG", false, false, null,
                    state.stage, 0, initial.nextReviewDate.toString()),
            )
            db.reviewStateDao().update(
                state.copy(stage = 0, nextReviewDate = initial.nextReviewDate.toString(),
                    status = "DUE", stateRevision = state.stateRevision + 1),
            )
        }
    }

    // ---------- 打印批次 ----------
    suspend fun createBatch(childId: String, questionIds: List<String>, filterJson: String): PrintBatchEntity {
        val count = db.printBatchDao().countByChild(childId) + 1
        val batchNo = "B%03d".format(count)
        val batch = PrintBatchEntity(UUID.randomUUID().toString(), childId, batchNo,
            System.currentTimeMillis(), filterJson, null, null, "DRAFT")
        db.withTransaction {
            db.printBatchDao().insert(batch)
            val questions = db.questionDao().getByIds(questionIds)
            val items = questions.mapIndexed { idx, q ->
                PrintBatchItemEntity(UUID.randomUUID().toString(), batch.id, q.id, q.revision,
                    db.reviewStateDao().getByQuestion(q.id)?.stateRevision ?: 0,
                    idx + 1, q.stemText, null, null, null)
            }
            db.printBatchItemDao().insertAll(items)
        }
        return batch
    }

    fun observeBatches(childId: String): Flow<List<PrintBatchEntity>> = db.printBatchDao().observeByChild(childId)
    suspend fun getBatch(id: String): PrintBatchEntity? = db.printBatchDao().getById(id)
    suspend fun getBatchItems(batchId: String): List<PrintBatchItemEntity> = db.printBatchItemDao().getByBatch(batchId)
    suspend fun setBatchPdfPaths(batchId: String, studentPath: String?, parentPath: String?) {
        val b = db.printBatchDao().getById(batchId) ?: return
        db.printBatchDao().update(b.copy(studentPdfPath = studentPath ?: b.studentPdfPath,
            parentPdfPath = parentPath ?: b.parentPdfPath, status = "EXPORTED"))
    }

    /** 纸质登记：同一批次每题一次有效提交；状态已被其他渠道更新时不覆盖（调用方比对 stateRevisionAtExport）。 */
    suspend fun recordBatchResult(
        batchId: String, questionId: String, result: ReviewEngine.ReviewResult,
        hintUsed: Boolean, answerRevealed: Boolean, eventId: String = UUID.randomUUID().toString(),
    ): Boolean {
        val item = db.printBatchItemDao().getByBatchAndQuestion(batchId, questionId) ?: return false
        if (item.result != null) return false // 本批次该题已登记
        val current = db.reviewStateDao().getByQuestion(questionId)
        if (current != null && current.stateRevision != item.stateRevisionAtExport) {
            // 状态已被其他渠道更新：仅记历史，不推进（设计书 §7/§8 冲突规则）
            db.withTransaction {
                db.reviewHistoryDao().insert(
                    ReviewHistoryEntity(UUID.randomUUID().toString(), questionId, eventId, "PAPER",
                        item.id, System.currentTimeMillis(), "WRONG", hintUsed, answerRevealed,
                        "批次 $batchId 补登：状态已变更，仅记历史", current.stage, current.stage, current.nextReviewDate),
                )
                db.printBatchItemDao().update(item.copy(result = "STALE", recordedAt = System.currentTimeMillis(), eventId = eventId))
            }
            return true
        }
        val applied = submitReview(questionId, "PAPER", result, hintUsed, answerRevealed, null, item.id, eventId)
        if (applied) {
            val resultName = if (result == ReviewEngine.ReviewResult.SOLO_OK && !hintUsed && !answerRevealed) "SOLO_OK"
                else if (result == ReviewEngine.ReviewResult.HINT_OK) "HINT_OK"
                else if (result == ReviewEngine.ReviewResult.UNKNOWN) "UNKNOWN" else "WRONG"
            db.printBatchItemDao().update(item.copy(result = resultName, recordedAt = System.currentTimeMillis(), eventId = eventId))
        }
        return applied
    }

    // ---------- 教材（补充规格 §4/§6/§7） ----------
    fun observeTextbooks(childId: String): Flow<List<top.haice.errorhunter.data.local.TextbookEntity>> =
        db.textbookDao().observeByChild(childId)

    suspend fun getTextbook(id: String): top.haice.errorhunter.data.local.TextbookEntity? =
        db.textbookDao().getById(id)

    suspend fun findTextbookBySha256(childId: String, sha256: String): top.haice.errorhunter.data.local.TextbookEntity? =
        db.textbookDao().findBySha256(childId, sha256)

    suspend fun insertTextbook(textbook: top.haice.errorhunter.data.local.TextbookEntity) =
        db.textbookDao().insert(textbook)

    suspend fun updateTextbook(textbook: top.haice.errorhunter.data.local.TextbookEntity) =
        db.textbookDao().update(textbook)

    /** 删教材：只删三张表自身行，question / error_summary / review_state / review_history / print_batch 不动。文件由调用方删。 */
    suspend fun deleteTextbook(textbookId: String) {
        db.withTransaction {
            db.textbookMappingDao().deleteByTextbook(textbookId)
            db.textbookChapterDao().deleteByTextbook(textbookId)
            db.textbookDao().deleteById(textbookId)
        }
    }

    suspend fun getChapters(textbookId: String): List<top.haice.errorhunter.data.local.TextbookChapterEntity> =
        db.textbookChapterDao().getByTextbook(textbookId)

    suspend fun insertChapter(chapter: top.haice.errorhunter.data.local.TextbookChapterEntity) =
        db.textbookChapterDao().insert(chapter)

    suspend fun updateChapter(chapter: top.haice.errorhunter.data.local.TextbookChapterEntity) =
        db.textbookChapterDao().update(chapter)

    suspend fun deleteChapter(chapterId: String) = db.textbookChapterDao().deleteById(chapterId)

    suspend fun getMappings(textbookId: String): List<top.haice.errorhunter.data.local.TextbookMappingEntity> =
        db.textbookMappingDao().getByTextbook(textbookId)

    /** 映射写入：knowledge_node_id 必须在本地知识树白名单（叶节点）内，否则拒绝。 */
    suspend fun insertMapping(mapping: top.haice.errorhunter.data.local.TextbookMappingEntity): Result<Unit> {
        val leaves = getLeafNodes("math-g5-v1").map { it.id }.toSet()
        if (mapping.knowledgeNodeId !in leaves) {
            return Result.failure(IllegalArgumentException("知识节点不在白名单：${mapping.knowledgeNodeId}"))
        }
        db.textbookMappingDao().insert(mapping)
        return Result.success(Unit)
    }

    suspend fun deleteMapping(mappingId: String) = db.textbookMappingDao().deleteById(mappingId)

    /** 错题详情“教材跳转”：该题主节点在教材中的全部映射（多本/多处列出由家长选）。 */
    suspend fun getTextbookJumps(nodeId: String): List<top.haice.errorhunter.domain.textbook.TextbookJump> {
        val mappings = db.textbookMappingDao().getByNode(nodeId)
        val out = mutableListOf<top.haice.errorhunter.domain.textbook.TextbookJump>()
        for (m in mappings) {
            val book = db.textbookDao().getById(m.textbookId) ?: continue
            val chapter = m.chapterId?.let { db.textbookChapterDao().getById(it) }
            out += top.haice.errorhunter.domain.textbook.TextbookJump(
                textbookId = book.id,
                textbookTitle = book.title,
                chapterTitle = chapter?.title,
                startPdfPage = m.startPdfPage,
                startPrintedPage = top.haice.errorhunter.domain.textbook.PageOffset.pdfToPrinted(m.startPdfPage, book.pageOffset),
            )
        }
        return out.sortedBy { it.startPdfPage }
    }

    /** 阅读器反查：当前 PDF 页覆盖的章节与已映射知识节点（只读提示，补充规格 §7）。 */
    suspend fun lookupPage(textbookId: String, pdfPage: Int): Pair<List<top.haice.errorhunter.data.local.TextbookChapterEntity>, List<String>> {
        val chapters = db.textbookChapterDao().getByTextbook(textbookId).filter {
            pdfPage >= it.startPdfPage && (it.endPdfPage == null || pdfPage <= it.endPdfPage)
        }
        val nodeIds = db.textbookMappingDao().getByTextbook(textbookId)
            .filter { pdfPage >= it.startPdfPage && (it.endPdfPage == null || pdfPage <= it.endPdfPage) }
            .map { it.knowledgeNodeId }.distinct()
        return chapters to nodeIds
    }

    // ---------- 用量 / 预算 ----------
    suspend fun monthCostSoFar(): Double {
        val now = LocalDate.now(zone)
        val monthStart = now.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return db.analysisUsageDao().sumCostSince(monthStart)
    }

    suspend fun recordUsage(requestId: String, model: String, status: String, inputTokens: Int?, outputTokens: Int?, cost: Double?) {
        val source = if (model.startsWith("mock-")) "mock" else "real"
        db.analysisUsageDao().insert(
            top.haice.errorhunter.data.local.AnalysisUsageEntity(requestId, System.currentTimeMillis(), model, status, inputTokens, outputTokens, cost, source),
        )
    }

    // ---------- 备份快照 ----------
    suspend fun buildBackupSnapshot(): BackupManager.Snapshot =
        BackupManager.Snapshot(
            children = db.childDao().getAll(),
            questions = db.questionDao().getAll(),
            attempts = db.questionAttemptDao().getAll(),
            errorSummaries = db.errorSummaryDao().getAll(),
            reviewStates = db.reviewStateDao().getAll(),
            reviewHistory = db.reviewHistoryDao().getAll(),
            textbooks = db.textbookDao().getAll(),
            textbookChapters = db.textbookChapterDao().getAll(),
            textbookMappings = db.textbookMappingDao().getAll(),
            // 修复 2：快照自带知识节点（恢复时不再依赖目标库残留的知识树）。
            knowledgeNodes = db.knowledgeNodeDao().getByVersion("math-g5-v1"),
            treeVersion = "math-g5-v1",
        )

    /**
     * 恢复入口预检（小g Review 7271709502，第 1 项）：设置页选文件后、确认
     * 前做——解密、解码、清单版本与知识节点引用全过才可确认。只读，不改动
     * 数据库与文件；失败返回原因，调用方清除旧候选。解密与解码在 IO 线程
     * 做（密钥派生 210,000 轮，不可占主线程）。
     */
    data class RestorePrecheck(
        val snapshot: BackupManager.Snapshot,
        val treeVersion: String,
        val childCount: Int,
        val questionCount: Int,
    )

    suspend fun precheckRestore(
        context: Context,
        backupManager: BackupManager,
        bytes: ByteArray,
        password: String,
    ): Result<RestorePrecheck> = runCatching {
        val verified = withContext(Dispatchers.IO) {
            backupManager.decryptAndVerify(password, bytes).getOrThrow()
        }
        val snapshot = json.decodeFromString(BackupManager.Snapshot.serializer(), verified.dataJson)
        // 清单版本预检：清单的 treeVersion 须是本机有内置资产的版本，否则
        // 旧树不兼容，拒绝（不静默重建、不改归类）。
        val manifestTreeVersion = verified.manifest.treeVersion
        if (snapshot.knowledgeNodes.isNotEmpty()) {
            require(snapshot.treeVersion == manifestTreeVersion) {
                "备份清单与快照的知识树版本不一致：清单 $manifestTreeVersion，快照 ${snapshot.treeVersion}。"
            }
        }
        val nodes = resolveRestoreNodes(context, snapshot, manifestTreeVersion)
        validateNodeReferences(snapshot, nodes)
        RestorePrecheck(snapshot, manifestTreeVersion, snapshot.children.size, snapshot.questions.size)
    }

    /**
     * 决定恢复后知识树节点集合（只读，不改动数据库）：新格式用快照自带
     * 节点；旧格式（节点为空）按清单的 treeVersion 从内置资产重建。
     */
    private fun resolveRestoreNodes(
        context: Context,
        snapshot: BackupManager.Snapshot,
        manifestTreeVersion: String,
    ): List<KnowledgeNodeEntity> =
        if (snapshot.knowledgeNodes.isNotEmpty()) {
            snapshot.knowledgeNodes
        } else {
            loadBundledTreeNodes(context, manifestTreeVersion).getOrElse {
                throw IllegalStateException("无法重建知识树（版本 $manifestTreeVersion）：${it.message}")
            }
        }

    /**
     * 导入前验证全部知识节点引用；未知节点一律报错——不静默丢题、不改归类。
     */
    private fun validateNodeReferences(
        snapshot: BackupManager.Snapshot,
        nodes: List<KnowledgeNodeEntity>,
    ) {
        val nodeIds = nodes.map { it.id }.toSet()
        val unknownQuestions = snapshot.questions.mapNotNull { it.primaryNodeId }
            .filter { it !in nodeIds }.distinct()
        val unknownMappings = snapshot.textbookMappings.mapNotNull { it.knowledgeNodeId }
            .filter { it !in nodeIds }.distinct()
        require(unknownQuestions.isEmpty() && unknownMappings.isEmpty()) {
            buildString {
                append("备份引用了未知知识节点，恢复已中止，原数据未动。")
                if (unknownQuestions.isNotEmpty()) append(" 题目：${unknownQuestions.joinToString()}。")
                if (unknownMappings.isNotEmpty()) append(" 教材映射：${unknownMappings.joinToString()}。")
            }
        }
    }

    /**
     * 恢复：先核验（调用方完成），确认后完整替换本地数据；失败保留原库。
     * 修复 1（小g 裁决 7265618875）：导入时来源不明的 cleanImagePath
     * 不可信，置空（只有 images/clean/ 下的路径保留）；原始证据保留在
     * attempt 记录与图片文件里，不删除。
     *
     * 修复 2（同裁决）：导入前验证全部知识节点引用；旧格式快照缺知识树
     * 时按其 treeVersion 从内置资产重建（稳定节点 ID）。未知节点一律
     * 报错中止——不静默丢题、不改归类。验证发生在任何改动之前，恢复全程
     * 在同一事务内，失败回滚，目标实例的原库与原文件保留。
     *
     * 小g Review 7271709502，第 1 项：确认时不再解密一次——调用方先做
     * precheckRestore，确认只传已验证的快照进来；此处仍保留同一验证作
     * 为最后一道关（防调用方绕过预检直接调恢复）。
     */
    suspend fun restoreSnapshot(snapshot: BackupManager.Snapshot, context: Context) {
        // 1. 决定恢复后知识树节点集合（只读，不改动数据库）。
        val nodes = resolveRestoreNodes(context, snapshot, snapshot.treeVersion)
        // 2. 导入前验证全部知识节点引用。
        validateNodeReferences(snapshot, nodes)
        // 3. 事务内完整替换。
        db.withTransaction {
            db.clearAllTables()
            db.knowledgeNodeDao().insertAll(nodes)
            snapshot.children.forEach { db.childDao().insert(it) }
            snapshot.questions.forEach { q ->
                db.questionDao().insert(
                    if (isVerifiedCleanImagePath(q.cleanImagePath)) q
                    else q.copy(cleanImagePath = null),
                )
            }
            snapshot.attempts.forEach { db.questionAttemptDao().insert(it) }
            snapshot.errorSummaries.forEach { db.errorSummaryDao().insert(it) }
            snapshot.reviewStates.forEach { db.reviewStateDao().insert(it) }
            snapshot.reviewHistory.forEach { db.reviewHistoryDao().insert(it) }
            snapshot.textbooks.forEach { db.textbookDao().insert(it) }
            snapshot.textbookChapters.forEach { db.textbookChapterDao().insert(it) }
            snapshot.textbookMappings.forEach { db.textbookMappingDao().insert(it) }
        }
    }

    /**
     * 按版本从内置资产加载知识树节点（与 seedKnowledgeTree 同一映射），
     * 只读、不写库，供旧格式备份恢复时重建知识树。
     */
    private fun loadBundledTreeNodes(context: Context, treeVersion: String): Result<List<KnowledgeNodeEntity>> =
        runCatching {
            val assetPath = when (treeVersion) {
                "math-g5-v1" -> "knowledge/math_grade5.json"
                else -> throw IllegalStateException("无内置知识树资产：$treeVersion")
            }
            val text = context.assets.open(assetPath).bufferedReader().readText()
            val tree = KnowledgeTreeValidator.parse(text)
            require(tree.version == treeVersion) {
                "内置知识树版本不符：期望 $treeVersion，实际 ${tree.version}"
            }
            val errors = KnowledgeTreeValidator.validate(tree.nodes)
            require(errors.isEmpty()) { errors.joinToString("; ") { it.message } }
            tree.nodes.map {
                KnowledgeNodeEntity(
                    it.id, it.parentId, "math", 5, tree.curriculumId,
                    it.term, it.name, it.orderNo, it.isLeaf, tree.version, true,
                )
            }
        }
}
