package top.haice.errorhunter.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 图片处理（设计书 §4.1）：校正旋转、最长边默认 2048px、JPEG 质量约 85%，
 * 生成独立脱敏副本并重编码清除 EXIF；只上传家长确认后的副本。
 * 所有本地资源只保存相对路径。
 *
 * V0.2：原始作答图与干净题图彻底分离——
 * 原始图（含作答/批注）只存 `images/original/`，干净题图只存 `images/clean/`；
 * 学生版 PDF、复习页、学生模式只读 `images/clean/`（经 cleanImagePath），永不读原始图。
 */
/**
 * 干净题图相对路径前缀：只有经 FileStore.saveCleanImage() 保存到
 * images/clean/ 的路径才是来源已确认的净题图。
 * V0.1 没有干净题图概念——其图片全在 images/ 根目录或 images/original/，
 * 一律视为来源不明的旧值。
 */
const val CLEAN_IMAGE_PATH_PREFIX = "images/clean/"

/**
 * 历史字段有值不等于可信：只有 images/clean/ 下的路径才是来源已确认的
 * 净题图。迁移与导入遇到来源不明的旧值时，调用方须不向学生展示
 * （小g 裁决 7265618875，第 1 项）。
 */
fun isVerifiedCleanImagePath(relativePath: String?): Boolean =
    relativePath != null && relativePath.startsWith(CLEAN_IMAGE_PATH_PREFIX)

class FileStore(private val context: Context) {
    private val imagesDir: File get() = File(context.filesDir, "images").also { it.mkdirs() }
    private val originalDir: File get() = File(imagesDir, "original").also { it.mkdirs() }
    private val cleanDir: File get() = File(imagesDir, "clean").also { it.mkdirs() }

    /** 兼容旧数据：V0.1 的图片在 images/ 根目录，resolve 仍能读到。 */
    private fun dirFor(subdir: String): File = when (subdir) {
        DIR_CLEAN -> cleanDir
        else -> originalDir
    }

    private fun saveBitmap(bitmap: Bitmap, subdir: String, name: String): ProcessedImage {
        val outFile = File(dirFor(subdir), name)
        FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        val outBytes = outFile.readBytes()
        val hash = top.haice.errorhunter.domain.Hashing.sha256Hex(outBytes)
        return ProcessedImage("images/$subdir/$name", hash, bitmap.width, bitmap.height)
    }

    private fun loadBitmap(relativePath: String): Bitmap =
        BitmapFactory.decodeFile(File(context.filesDir, relativePath).absolutePath)
            ?: throw IllegalArgumentException("无法读取图片：$relativePath")

    data class ProcessedImage(val relativePath: String, val sha256: String, val width: Int, val height: Int)

    /** 从 Uri 读图：EXIF 校正旋转 → 缩放至最长边 maxEdge → 重编码去 EXIF 存私有目录。 */
    suspend fun importImage(uri: Uri, name: String, maxEdge: Int = 2048): ProcessedImage =
        withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalArgumentException("无法读取图片")
            processBytes(bytes, name, maxEdge)
        }

    suspend fun processBytes(bytes: ByteArray, name: String, maxEdge: Int = 2048): ProcessedImage =
        withContext(Dispatchers.IO) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sample = 1
            val longest = maxOf(opts.outWidth, opts.outHeight)
            while (longest / sample > maxEdge) sample *= 2
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: throw IllegalArgumentException("无法解码图片")
            // EXIF 旋转校正
            val exif = runCatching { ExifInterface(bytes.inputStream()) }.getOrNull()
            val orientation = exif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL,
            ) ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (degrees != 0f) {
                val m = Matrix().apply { postRotate(degrees) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
                if (rotated != bitmap) bitmap.recycle()
                bitmap = rotated
            }
            saveBitmap(bitmap, DIR_ORIGINAL, name).also { bitmap.recycle() }
        }

    /** 按归一化裁剪框（0..1）裁剪已保存的图片，返回新脱敏副本（仍属原始证据，存 original 目录）。 */
    suspend fun cropImage(relativePath: String, name: String, rect: CropRect): ProcessedImage =
        withContext(Dispatchers.IO) {
            val bitmap = loadBitmap(relativePath)
            val x = (rect.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
            val y = (rect.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            val w = ((rect.right - rect.left) * bitmap.width).toInt().coerceIn(1, bitmap.width - x)
            val h = ((rect.bottom - rect.top) * bitmap.height).toInt().coerceIn(1, bitmap.height - y)
            val cropped = Bitmap.createBitmap(bitmap, x, y, w, h)
            bitmap.recycle()
            saveBitmap(cropped, DIR_ORIGINAL, name).also { cropped.recycle() }
        }

    fun resolve(relativePath: String): File = File(context.filesDir, relativePath)


    /** 将已保存的图片旋转指定角度（90/180/270），重编码去 EXIF，返回新脱敏副本信息。 */
    suspend fun rotateImage(relativePath: String, name: String, degrees: Float): ProcessedImage =
        withContext(Dispatchers.IO) {
            val bitmap = loadBitmap(relativePath)
            val m = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
            bitmap.recycle()
            saveBitmap(rotated, DIR_ORIGINAL, name).also { rotated.recycle() }
        }

    /**
     * V0.2：把当前处理好的图片另存为干净题图（images/clean/，独立于原始作答图）。
     * 只有经此方法保存的路径才能写入 question.cleanImagePath，进入学生版 PDF 与复习。
     */
    suspend fun saveCleanImage(sourceRelativePath: String, name: String): ProcessedImage =
        withContext(Dispatchers.IO) {
            val bitmap = loadBitmap(sourceRelativePath)
            saveBitmap(bitmap, DIR_CLEAN, name).also { bitmap.recycle() }
        }

    /**
     * V0.2：图像增强——对比度 ×1.25、饱和度 ×1.1、亮度 +8（ColorMatrix），改善昏暗/偏色照片的可读性。
     * 返回 original 目录下的新副本；原图保留。
     */
    suspend fun enhanceImage(relativePath: String, name: String): ProcessedImage =
        withContext(Dispatchers.IO) {
            val src = loadBitmap(relativePath)
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            // 注意：ColorMatrix.setSaturation() 会整体替换矩阵，必须用 postConcat 叠加，不能先调对比度再调 setSaturation。
            val matrix = android.graphics.ColorMatrix(
                floatArrayOf(
                    1.25f, 0f, 0f, 0f, 8f,
                    0f, 1.25f, 0f, 0f, 8f,
                    0f, 0f, 1.25f, 0f, 8f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            matrix.postConcat(android.graphics.ColorMatrix().apply { setSaturation(1.1f) })
            val paint = android.graphics.Paint().apply {
                colorFilter = android.graphics.ColorMatrixColorFilter(matrix)
            }
            canvas.drawBitmap(src, 0f, 0f, paint)
            src.recycle()
            saveBitmap(out, DIR_ORIGINAL, name).also { out.recycle() }
        }

    /**
     * V0.2：手动遮挡答案——在归一化矩形区域涂黑（用于遮住正确答案/老师批注），返回新副本。
     * 遮挡后的图仍属原始证据（存 original）；如需作干净题图，须再经“设为干净题图”另存。
     */
    suspend fun maskImage(relativePath: String, name: String, masks: List<CropRect>): ProcessedImage =
        withContext(Dispatchers.IO) {
            require(masks.isNotEmpty()) { "请先框选要遮挡的区域" }
            val src = loadBitmap(relativePath)
            val out = src.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = android.graphics.Canvas(out)
            val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK; style = android.graphics.Paint.Style.FILL }
            for (r in masks) {
                val left = (r.left * out.width).coerceIn(0f, out.width.toFloat())
                val top = (r.top * out.height).coerceIn(0f, out.height.toFloat())
                val right = (r.right * out.width).coerceIn(0f, out.width.toFloat())
                val bottom = (r.bottom * out.height).coerceIn(0f, out.height.toFloat())
                if (right > left && bottom > top) canvas.drawRect(left, top, right, bottom, paint)
            }
            src.recycle()
            saveBitmap(out, DIR_ORIGINAL, name).also { out.recycle() }
        }

    fun delete(relativePath: String) {
        runCatching { File(context.filesDir, relativePath).delete() }
    }

    data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

    companion object {
        const val DIR_ORIGINAL = "original"
        const val DIR_CLEAN = "clean"
    }
}
