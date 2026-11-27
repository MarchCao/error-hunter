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
 * 所有本地资源只保存相对路径（images/xxx.jpg）。
 */
class FileStore(private val context: Context) {
    private val imagesDir: File get() = File(context.filesDir, "images").also { it.mkdirs() }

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
            val outFile = File(imagesDir, name)
            FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            val outBytes = outFile.readBytes()
            val hash = top.haice.errorhunter.domain.Hashing.sha256Hex(outBytes)
            ProcessedImage("images/$name", hash, bitmap.width, bitmap.height).also { bitmap.recycle() }
        }

    /** 按归一化裁剪框（0..1）裁剪已保存的图片，返回新脱敏副本。 */
    suspend fun cropImage(relativePath: String, name: String, rect: CropRect): ProcessedImage =
        withContext(Dispatchers.IO) {
            val src = File(context.filesDir, relativePath)
            val bitmap = BitmapFactory.decodeFile(src.absolutePath)
                ?: throw IllegalArgumentException("无法读取图片：$relativePath")
            val x = (rect.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
            val y = (rect.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            val w = ((rect.right - rect.left) * bitmap.width).toInt().coerceIn(1, bitmap.width - x)
            val h = ((rect.bottom - rect.top) * bitmap.height).toInt().coerceIn(1, bitmap.height - y)
            val cropped = Bitmap.createBitmap(bitmap, x, y, w, h)
            val outFile = File(imagesDir, name)
            FileOutputStream(outFile).use { cropped.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            val hash = top.haice.errorhunter.domain.Hashing.sha256Hex(outFile.readBytes())
            bitmap.recycle()
            ProcessedImage("images/$name", hash, cropped.width, cropped.height).also { cropped.recycle() }
        }

    fun resolve(relativePath: String): File = File(context.filesDir, relativePath)


    /** 将已保存的图片旋转指定角度（90/180/270），重编码去 EXIF，返回新脱敏副本信息。 */
    suspend fun rotateImage(relativePath: String, name: String, degrees: Float): ProcessedImage =
        withContext(Dispatchers.IO) {
            val src = File(context.filesDir, relativePath)
            val bitmap = BitmapFactory.decodeFile(src.absolutePath)
                ?: throw IllegalArgumentException("无法读取图片：$relativePath")
            val m = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
            val outFile = File(imagesDir, name)
            FileOutputStream(outFile).use { rotated.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            val hash = top.haice.errorhunter.domain.Hashing.sha256Hex(outFile.readBytes())
            bitmap.recycle()
            ProcessedImage("images/$name", hash, rotated.width, rotated.height).also { rotated.recycle() }
        }

    fun delete(relativePath: String) {
        runCatching { File(context.filesDir, relativePath).delete() }
    }

    data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float)
}
