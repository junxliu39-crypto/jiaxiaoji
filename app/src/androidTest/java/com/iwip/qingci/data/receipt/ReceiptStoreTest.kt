package com.iwip.qingci.data.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * 收据存储测试（设备 / 模拟器）：重编码为 WebP、最长边上限 1600、EXIF 方向纠正、非法来源返回 null、删除清理。
 */
@RunWith(AndroidJUnit4::class)
class ReceiptStoreTest {

    private lateinit var context: Context
    private lateinit var store: ReceiptStore
    private val tempSources = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = ReceiptStore(context)
    }

    @After
    fun tearDown() {
        tempSources.forEach { it.delete() }
    }

    private fun writeJpeg(name: String, width: Int, height: Int, color: Int = Color.RED): File {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        tempSources.add(file)
        return file
    }

    private fun decodeBounds(file: File): BitmapFactory.Options {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        return options
    }

    @Test
    fun importImage_reencodesToWebp_withMaxSide1600() = runBlocking {
        val source = writeJpeg("receipt-src-large.jpg", width = 2400, height = 1200)

        val relative = store.importImage(Uri.fromFile(source))

        assertNotNull(relative)
        assertTrue(relative!!.startsWith("receipts/"))
        assertTrue(relative.endsWith(".webp"))
        assertTrue(ReceiptPaths.isValid(relative))

        val saved = store.resolve(relative)
        assertTrue(saved.exists())

        // 文件头 RIFF....WEBP：确实是 WebP 编码（不含原 JPEG 的 EXIF 块）
        val header = saved.readBytes().take(12).toByteArray()
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WEBP", String(header, 8, 4, Charsets.US_ASCII))

        // 2400x1200 → 1600x800
        val bounds = decodeBounds(saved)
        assertEquals(1600, bounds.outWidth)
        assertEquals(800, bounds.outHeight)

        store.delete(relative)
        assertFalse(saved.exists())
        // 非法 / 空路径删除是安全空操作
        store.delete(null)
        store.delete("other/evil.webp")
    }

    @Test
    fun importImage_appliesExifOrientation() = runBlocking {
        // 200x100 横图，EXIF 标记顺时针旋转 90° → 应输出 100x200 竖图
        val source = writeJpeg("receipt-src-rotated.jpg", width = 200, height = 100)
        ExifInterface(source.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val relative = store.importImage(Uri.fromFile(source))

        assertNotNull(relative)
        val bounds = decodeBounds(store.resolve(relative!!))
        assertEquals(100, bounds.outWidth)
        assertEquals(200, bounds.outHeight)
        store.delete(relative)
    }

    @Test
    fun importImage_smallImageIsNotUpscaled() = runBlocking {
        val source = writeJpeg("receipt-src-small.jpg", width = 320, height = 240)

        val relative = store.importImage(Uri.fromFile(source))

        assertNotNull(relative)
        val bounds = decodeBounds(store.resolve(relative!!))
        assertEquals(320, bounds.outWidth)
        assertEquals(240, bounds.outHeight)
        store.delete(relative)
    }

    @Test
    fun importImage_invalidSourceReturnsNull() = runBlocking {
        val bogus = File(context.cacheDir, "receipt-not-image.bin").apply { writeText("not an image") }
        tempSources.add(bogus)

        assertNull(store.importImage(Uri.fromFile(bogus)))
    }

    @Test
    fun computeSampleSize_keepsDecodeAtOrAboveMaxSide() {
        assertEquals(1, ReceiptStore.computeSampleSize(800, 600, 1600))
        assertEquals(1, ReceiptStore.computeSampleSize(2400, 1200, 1600))
        assertEquals(2, ReceiptStore.computeSampleSize(4000, 3000, 1600))
        assertEquals(4, ReceiptStore.computeSampleSize(8000, 6000, 1600))
    }
}
