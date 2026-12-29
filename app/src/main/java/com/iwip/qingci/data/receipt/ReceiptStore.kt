package com.iwip.qingci.data.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.YearMonth
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** 相机拍摄的临时目标：FileProvider 授权的 URI + 缓存文件路径（放弃 / 取消时删除）。 */
data class CaptureTarget(val uri: Uri, val tempPath: String)

/** 孤儿收据清理结果：删除的无引用收据文件数 + 清理的相机临时文件数。 */
data class ReceiptCleanupResult(
    val deletedFiles: Int = 0,
    val clearedTempFiles: Int = 0,
)

/**
 * 收据图片存储（方案 6.1 / 9.4）：
 * - 拍照走系统相机 Intent（`ACTION_IMAGE_CAPTURE` + FileProvider 临时 URI），相册走 Photo Picker，均不需要存储 / 相机权限；
 * - 导入后按 EXIF 方向纠正，最长边缩到 [MAX_SIDE] 以内，重新编码为 WebP（只输出像素，EXIF / GPS 不保留）；
 * - 落盘 `filesDir/receipts/yyyy-MM/<uuid>.webp`，数据库只存相对路径；
 * - 未保存就放弃、替换或保存成功后，由编辑器调用 [delete] / [discardCapture] 清理文件。
 */
@Singleton
class ReceiptStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile
    private var pendingCapturePath: String? = null

    /** 为系统相机准备缓存临时文件与 FileProvider 授权 URI。 */
    fun createCaptureTarget(): CaptureTarget {
        val dir = File(context.cacheDir, ReceiptPaths.CAPTURE_DIR).apply { mkdirs() }
        val file = File(dir, "capture_${UUID.randomUUID()}.jpg")
        pendingCapturePath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return CaptureTarget(uri = uri, tempPath = file.absolutePath)
    }

    /** 取消拍摄 / 拍摄失败：删除缓存临时文件。 */
    fun discardCapture(tempPath: String?) {
        if (!tempPath.isNullOrBlank()) File(tempPath).delete()
        if (pendingCapturePath == tempPath) pendingCapturePath = null
    }

    /**
     * 导入一张收据：EXIF 方向纠正 → 最长边 ≤ [MAX_SIDE] → WebP 重编码 → 写入私有目录，
     * 返回相对路径（`receipts/yyyy-MM/<uuid>.webp`）；解码或写入失败返回 null。
     * 若来源为相机临时文件，无论成败都在结束时清理。
     */
    suspend fun importImage(source: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            val orientation = readOrientation(source)
            val options = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE)
            }
            val decoded = context.contentResolver.openInputStream(source)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@withContext null

            val oriented = applyOrientation(decoded, orientation)
            val scaled = scaleToMaxSide(oriented, MAX_SIDE)

            val relative = ReceiptPaths.relativePath(YearMonth.now(), UUID.randomUUID().toString())
            val target = resolve(relative)
            target.parentFile?.mkdirs()
            val written = FileOutputStream(target).use { out ->
                scaled.compress(webpFormat(), WEBP_QUALITY, out)
            }
            if (!written) {
                target.delete()
                return@withContext null
            }
            // 仅输出解码后的像素，不写入任何 EXIF / GPS 元数据
            relative
        } catch (_: Exception) {
            null
        } finally {
            cleanupPendingCapture()
        }
    }

    /** 相对路径 → 应用私有目录下的文件。 */
    fun resolve(relativePath: String): File = File(context.filesDir, relativePath)

    /** 删除收据文件（替换 / 移除 / 保存成功 / 物理删除流水时清理旧图）；非法路径忽略，返回是否实际删除。 */
    fun delete(relativePath: String?): Boolean {
        if (!ReceiptPaths.isValid(relativePath)) return false
        val file = resolve(relativePath!!)
        return runCatching { file.exists() && file.delete() }.getOrDefault(false)
    }

    /**
     * 清理孤儿收据（方案 5.5 / 15.11 承诺的「启动清理兜底」）：
     * - `filesDir/receipts/` 下不在 [referencedPaths] 中的文件（进程中断残留、恢复备份后旧图、
     *   编辑中途放弃的新图等）逐一删除，并顺手删除已空的月份目录；
     * - `cacheDir/receipts_tmp/` 中残留的相机临时文件（启动时进程刚创建，不会误删进行中的拍摄）。
     * 仅在启动引导（无编辑会话）时调用，避免删除正在编辑但尚未保存的新收据。
     */
    fun cleanOrphans(referencedPaths: Set<String>): ReceiptCleanupResult {
        var deletedFiles = 0
        val root = File(context.filesDir, ReceiptPaths.DIR)
        if (root.isDirectory) {
            root.walkBottomUp().forEach { file ->
                if (file == root) return@forEach
                if (file.isFile) {
                    val relative = file.relativeTo(context.filesDir).invariantSeparatorsPath
                    if (relative !in referencedPaths && runCatching { file.delete() }.getOrDefault(false)) {
                        deletedFiles++
                    }
                } else if (file.isDirectory) {
                    // 仅当目录已空（delete 对非空目录返回 false）时移除
                    runCatching { file.delete() }
                }
            }
        }
        var clearedTempFiles = 0
        val tempDir = File(context.cacheDir, ReceiptPaths.CAPTURE_DIR)
        if (tempDir.isDirectory) {
            tempDir.listFiles()?.forEach { file ->
                if (file.isFile && runCatching { file.delete() }.getOrDefault(false)) clearedTempFiles++
            }
        }
        return ReceiptCleanupResult(deletedFiles = deletedFiles, clearedTempFiles = clearedTempFiles)
    }

    /**
     * 清空全部数据时调用（方案 6.16）：删除私有目录下的收据目录与相机临时目录，并丢弃挂起的拍摄目标。
     * 仅删除应用自己生成的 `filesDir/receipts` 与 `cacheDir/receipts_tmp`。
     */
    fun clearAll() {
        pendingCapturePath = null
        File(context.filesDir, ReceiptPaths.DIR).deleteRecursively()
        File(context.cacheDir, ReceiptPaths.CAPTURE_DIR).deleteRecursively()
    }

    private fun cleanupPendingCapture() {
        val path = pendingCapturePath
        pendingCapturePath = null
        if (path != null) File(path).delete()
    }

    private fun readOrientation(uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleToMaxSide(bitmap: Bitmap, maxSide: Int): Bitmap {
        val maxDim = maxOf(bitmap.width, bitmap.height)
        if (maxDim <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / maxDim
        val width = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return bitmap.scale(width, height)
    }

    @Suppress("DEPRECATION")
    private fun webpFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

    companion object {
        /** 收据最长边上限（px） */
        const val MAX_SIDE = 1600
        const val WEBP_QUALITY = 82

        /** 解码采样倍率（2 的幂），保证采样后长边仍 ≥ 上限，再精确缩放。 */
        internal fun computeSampleSize(width: Int, height: Int, maxSide: Int): Int {
            val maxDim = maxOf(width, height)
            var sample = 1
            while (maxDim / (sample * 2) >= maxSide) sample *= 2
            return sample
        }
    }
}
