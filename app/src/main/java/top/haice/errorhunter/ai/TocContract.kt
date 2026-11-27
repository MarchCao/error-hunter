package top.haice.errorhunter.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 教材目录识别接口（补充规格 §5）：复用 /v1/analyze 的 envelope 与预算体系。
 * 代理路由：POST /v1/textbook/toc。仅发送家长勾选的必要页面（单次建议 ≤5 页），
 * 图片走脱敏副本 Base64 Data URL，不上传整本，不发送 child_id/昵称/设备标识。
 */
@Serializable
data class TocRequest(
    @SerialName("request_id")
    val requestId: String,
    @SerialName("schema_version")
    val schemaVersion: Int = 1,
    @SerialName("textbook_title")
    val textbookTitle: String,
    @SerialName("page_count")
    val pageCount: Int,
    val images: List<AnalyzeImage>,
    @SerialName("page_numbers")
    val pageNumbers: List<Int>, // 与 images 一一对应的 PDF 页码（1-based）
)

@Serializable
data class TocChapterCandidate(
    val title: String,
    val level: Int, // 1=章，2=节
    @SerialName("start_pdf_page")
    val startPdfPage: Int,
    @SerialName("end_pdf_page")
    val endPdfPage: Int? = null,
    val confidence: Float? = null,
)

@Serializable
data class TocResponse(
    @SerialName("request_id")
    val requestId: String,
    @SerialName("schema_version")
    val schemaVersion: Int,
    val model: String,
    @SerialName("prompt_version")
    val promptVersion: String,
    val usage: Usage,
    val chapters: List<TocChapterCandidate>,
    @SerialName("mapping_suggestions")
    val mappingSuggestions: List<TocMappingSuggestion> = emptyList(),
)

@Serializable
data class TocMappingSuggestion(
    @SerialName("chapter_title")
    val chapterTitle: String,
    @SerialName("knowledge_node_id")
    val knowledgeNodeId: String,
    val confidence: Float? = null,
)

interface TocRecognizer {
    suspend fun recognize(request: TocRequest): Result<TocResponse>
}

/** Mock 目录识别（与 MockAnalyzer 同模式，M1）：返回固定示例结构，不联网。 */
class MockTocRecognizer : TocRecognizer {
    override suspend fun recognize(request: TocRequest): Result<TocResponse> {
        kotlinx.coroutines.delay(500)
        return Result.success(
            TocResponse(
                requestId = request.requestId,
                schemaVersion = 1,
                model = "mock-qwen3-vl-plus",
                promptVersion = "prompt-toc-v1-mock",
                usage = Usage(0, 0, 0.0),
                chapters = listOf(
                    TocChapterCandidate("小数乘法", 1, 1, 8, 0.9f),
                    TocChapterCandidate("小数乘整数", 2, 1, 3, 0.88f),
                    TocChapterCandidate("小数乘小数", 2, 4, 8, 0.87f),
                    TocChapterCandidate("位置", 1, 9, 12, 0.9f),
                ),
                mappingSuggestions = listOf(
                    TocMappingSuggestion("小数乘整数", "M_MUL_01", 0.85f),
                    TocMappingSuggestion("小数乘小数", "M_MUL_02", 0.84f),
                ),
            ),
        )
    }
}

/** TOC 结果三重关卡之 ①②（补充规格 §5）：Schema 校验 + 节点白名单校验；③ 家长确认在 UI 层。 */
object TocValidator {
    fun validate(response: TocResponse, pageCount: Int, leafNodeIds: Set<String>): List<String> {
        val errors = mutableListOf<String>()
        if (response.schemaVersion != 1) errors += "schema_version 非法：${response.schemaVersion}"
        for (c in response.chapters) {
            if (c.title.isBlank()) errors += "章节标题为空"
            if (c.level !in 1..2) errors += "章节层级非法：${c.title} level=${c.level}"
            if (c.startPdfPage !in 1..pageCount) errors += "章节起始页越界：${c.title} ${c.startPdfPage}"
            if (c.endPdfPage != null && (c.endPdfPage < c.startPdfPage || c.endPdfPage > pageCount)) {
                errors += "章节结束页越界：${c.title}"
            }
            if (c.confidence != null && (c.confidence < 0f || c.confidence > 1f)) errors += "章节置信度越界：${c.title}"
        }
        for (m in response.mappingSuggestions) {
            if (m.knowledgeNodeId !in leafNodeIds) errors += "映射建议节点不在白名单：${m.knowledgeNodeId}"
        }
        return errors
    }
}
