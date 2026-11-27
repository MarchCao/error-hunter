package top.haice.errorhunter.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * 补充规格 §4：教材三张表，与 §6 现有表同库同版本线管理。
 * 标准知识树与教材目录独立：删教材只删三张表自身行与私有目录文件，不动错题与复习历史。
 * 外键用 NO ACTION + 应用层校验，不在 DB 层 CASCADE 误删历史。
 */
@Serializable
@Entity(
    tableName = "textbook",
    foreignKeys = [ForeignKey(entity = ChildEntity::class, parentColumns = ["id"], childColumns = ["childId"], onDelete = ForeignKey.NO_ACTION)],
    indices = [Index(value = ["childId", "fileSha256"], unique = true)],
)
data class TextbookEntity(
    @PrimaryKey val id: String,
    val childId: String,
    val title: String,
    val publisher: String,
    val grade: Int,
    val term: Int,
    val edition: String,
    val fileSha256: String,
    /** 相对路径：textbooks/<id>/xxx.pdf */
    val filePath: String,
    val pageCount: Int,
    val pageOffset: Int,
    val importedAt: Long,
    val updatedAt: Long,
)

@Serializable
@Entity(
    tableName = "textbook_chapter",
    foreignKeys = [
        ForeignKey(entity = TextbookEntity::class, parentColumns = ["id"], childColumns = ["textbookId"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = TextbookChapterEntity::class, parentColumns = ["id"], childColumns = ["parentId"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [Index(value = ["textbookId", "orderNo"])],
)
data class TextbookChapterEntity(
    @PrimaryKey val id: String,
    val textbookId: String,
    val parentId: String?,
    val title: String,
    val orderNo: Int,
    val startPdfPage: Int,
    val endPdfPage: Int?,
    /** 由 startPdfPage − offset 派生的印刷页快照，便于导出。 */
    val startPrintedPage: Int,
    val createdAt: Long,
)

@Serializable
@Entity(
    tableName = "textbook_knowledge_mapping",
    foreignKeys = [
        ForeignKey(entity = TextbookEntity::class, parentColumns = ["id"], childColumns = ["textbookId"], onDelete = ForeignKey.NO_ACTION),
        ForeignKey(entity = TextbookChapterEntity::class, parentColumns = ["id"], childColumns = ["chapterId"], onDelete = ForeignKey.NO_ACTION),
    ],
    indices = [
        Index(value = ["textbookId", "chapterId", "knowledgeNodeId", "startPdfPage"], unique = true),
        Index(value = ["textbookId", "knowledgeNodeId"]),
    ],
)
data class TextbookMappingEntity(
    @PrimaryKey val id: String,
    val textbookId: String,
    val chapterId: String?,
    /** 标准知识树叶节点 ID，必须在知识树白名单内。 */
    val knowledgeNodeId: String,
    val startPdfPage: Int,
    val endPdfPage: Int?,
    val note: String?,
    val createdAt: Long,
)

@Dao
interface TextbookDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(textbook: TextbookEntity)

    @Update
    suspend fun update(textbook: TextbookEntity)

    @Query("SELECT * FROM textbook WHERE childId = :childId ORDER BY importedAt DESC")
    fun observeByChild(childId: String): Flow<List<TextbookEntity>>

    @Query("SELECT * FROM textbook WHERE id = :id")
    suspend fun getById(id: String): TextbookEntity?

    @Query("SELECT * FROM textbook WHERE childId = :childId AND fileSha256 = :sha256")
    suspend fun findBySha256(childId: String, sha256: String): TextbookEntity?

    @Query("DELETE FROM textbook WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM textbook")
    suspend fun getAll(): List<TextbookEntity>
}

@Dao
interface TextbookChapterDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(chapter: TextbookChapterEntity)

    @Update
    suspend fun update(chapter: TextbookChapterEntity)

    @Query("SELECT * FROM textbook_chapter WHERE textbookId = :textbookId ORDER BY orderNo ASC")
    suspend fun getByTextbook(textbookId: String): List<TextbookChapterEntity>

    @Query("SELECT * FROM textbook_chapter WHERE id = :id")
    suspend fun getById(id: String): TextbookChapterEntity?

    @Query("DELETE FROM textbook_chapter WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM textbook_chapter WHERE textbookId = :textbookId")
    suspend fun deleteByTextbook(textbookId: String)

    @Query("SELECT * FROM textbook_chapter")
    suspend fun getAll(): List<TextbookChapterEntity>
}

@Dao
interface TextbookMappingDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(mapping: TextbookMappingEntity)

    @Update
    suspend fun update(mapping: TextbookMappingEntity)

    @Query("SELECT * FROM textbook_knowledge_mapping WHERE textbookId = :textbookId ORDER BY startPdfPage ASC")
    suspend fun getByTextbook(textbookId: String): List<TextbookMappingEntity>

    @Query("SELECT * FROM textbook_knowledge_mapping WHERE knowledgeNodeId = :nodeId ORDER BY startPdfPage ASC")
    suspend fun getByNode(nodeId: String): List<TextbookMappingEntity>

    @Query("DELETE FROM textbook_knowledge_mapping WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM textbook_knowledge_mapping WHERE textbookId = :textbookId")
    suspend fun deleteByTextbook(textbookId: String)

    @Query("SELECT * FROM textbook_knowledge_mapping")
    suspend fun getAll(): List<TextbookMappingEntity>
}
