package top.haice.errorhunter.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class KnowledgeTreeFile(
    val version: String,
    @SerialName("curriculum_id")
    val curriculumId: String,
    val nodes: List<KnowledgeNodeSeed>,
)

@Serializable
data class KnowledgeNodeSeed(
    val id: String,
    @SerialName("parent_id")
    val parentId: String? = null,
    val name: String,
    @SerialName("order_no")
    val orderNo: Int,
    val term: Int,
    @SerialName("is_leaf")
    val isLeaf: Boolean,
)

object KnowledgeTreeValidator {
    sealed class ValidationError(val message: String) {
        class DuplicateId(id: String) : ValidationError("重复节点 ID：$id")
        class MissingParent(id: String, parentId: String) : ValidationError("节点 $id 的父节点不存在：$parentId")
        class Cycle(id: String) : ValidationError("节点存在环：$id")
        class LeafMismatch(id: String) : ValidationError("叶标记错误（叶节点仍有子节点，或非叶节点无子节点）：$id")
        class EmptyTree : ValidationError("知识树为空")
    }

    /** 设计书 §5：导入时检查 ID 唯一、父节点存在、无环、叶标记正确；树坏则拒绝替换已有资产。 */
    fun validate(nodes: List<KnowledgeNodeSeed>): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        if (nodes.isEmpty()) return listOf(ValidationError.EmptyTree())
        val byId = mutableMapOf<String, KnowledgeNodeSeed>()
        for (n in nodes) {
            if (byId.putIfAbsent(n.id, n) != null) errors += ValidationError.DuplicateId(n.id)
        }
        val children = nodes.groupBy { it.parentId }
        for (n in nodes) {
            val parent = n.parentId
            if (parent != null && !byId.containsKey(parent)) {
                errors += ValidationError.MissingParent(n.id, parent)
            }
        }
        // 环检测：沿父链上行，遇重复即成环
        for (n in nodes) {
            val seen = mutableSetOf<String>()
            var cur: KnowledgeNodeSeed? = n
            while (cur?.parentId != null) {
                if (!seen.add(cur.id)) {
                    errors += ValidationError.Cycle(n.id)
                    break
                }
                cur = byId[cur.parentId]
            }
        }
        // 叶标记：叶节点不得有子节点；非叶（有子节点者）不得标为叶；根下非叶节点无子节点也算错
        for (n in nodes) {
            val hasChildren = !children[n.id].isNullOrEmpty()
            if (n.isLeaf && hasChildren) errors += ValidationError.LeafMismatch(n.id)
            if (!n.isLeaf && !hasChildren) errors += ValidationError.LeafMismatch(n.id)
        }
        return errors
    }

    fun parse(jsonText: String): KnowledgeTreeFile =
        Json { ignoreUnknownKeys = true }.decodeFromString(KnowledgeTreeFile.serializer(), jsonText)
}
