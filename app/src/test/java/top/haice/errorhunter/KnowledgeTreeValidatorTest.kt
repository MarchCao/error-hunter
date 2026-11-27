package top.haice.errorhunter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.haice.errorhunter.domain.KnowledgeNodeSeed
import top.haice.errorhunter.domain.KnowledgeTreeValidator

/** 设计书 §5 / 验收 T07：导入校验 ID 唯一/父存在/无环/叶标记正确。 */
class KnowledgeTreeValidatorTest {
    private fun node(id: String, parent: String? = null, leaf: Boolean = true) =
        KnowledgeNodeSeed(id, parent, id, 1, 1, leaf)

    @Test fun `valid tree passes`() {
        val nodes = listOf(node("A", null, false), node("A_01", "A"), node("A_02", "A"))
        assertTrue(KnowledgeTreeValidator.validate(nodes).isEmpty())
    }

    @Test fun `duplicate id rejected`() {
        val errors = KnowledgeTreeValidator.validate(listOf(node("A", null, false), node("A_01", "A"), node("A_01", "A")))
        assertTrue(errors.any { it is KnowledgeTreeValidator.ValidationError.DuplicateId })
    }

    @Test fun `missing parent rejected`() {
        val errors = KnowledgeTreeValidator.validate(listOf(node("A_01", "NOPE")))
        assertTrue(errors.any { it is KnowledgeTreeValidator.ValidationError.MissingParent })
    }

    @Test fun `cycle rejected`() {
        val errors = KnowledgeTreeValidator.validate(listOf(node("A", "B", false), node("B", "A", false)))
        assertTrue(errors.any { it is KnowledgeTreeValidator.ValidationError.Cycle })
    }

    @Test fun `leaf with children rejected`() {
        val errors = KnowledgeTreeValidator.validate(listOf(node("A", null, true), node("A_01", "A")))
        assertTrue(errors.any { it is KnowledgeTreeValidator.ValidationError.LeafMismatch })
    }

    @Test fun `empty tree rejected`() {
        assertEquals(1, KnowledgeTreeValidator.validate(emptyList()).size)
    }

    @Test fun `bundled seed asset is valid`() {
        val text = javaClass.classLoader!!.getResource("knowledge/math_grade5.json")?.readText()
            ?: error("测试资源缺失：请确认 assets 已同步到 test resources")
        val tree = KnowledgeTreeValidator.parse(text)
        val errors = KnowledgeTreeValidator.validate(tree.nodes)
        assertTrue("种子知识树校验失败：${errors.joinToString { it.message }}", errors.isEmpty())
        assertEquals("math-g5-v1", tree.version)
        val leaves = tree.nodes.count { it.isLeaf }
        assertTrue("叶节点数应在 40..60，实际 $leaves", leaves in 40..60)
        assertTrue(tree.nodes.any { it.id == "M_DEC_DIV_02" })
    }
}
