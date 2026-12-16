package com.lumina.probe

import com.lumina.raw.NefPreview
import java.io.File

/**
 * M3 工单 01：缩略位图缓存。
 * 图库网格墙 3 列、一次可见 ~12-15 个方格，解码目标 256px 级；
 * 双份 decode（MainActivity 内 decodeSampled/WorkThumbDecode）以及"每进页重算"的 M1 策略
 * 收敛到这里的一处真相。
 *
 * 缝隙纪律：缓存账记与淘汰策略是纯 Kotlin（LinkedHashMap 手写字节预算 LRU），
 * 可 JVM 直测；Android Bitmap 解码入口单独 StaticDecode，不进测试面。
 */
object ThumbCache {

    private val cache = LinkedHashMap<String, Any>(16, 0.75f, true)
    private var totalBytes: Long = 0

    /** 字节预算（~48MB 量级：3 列网格 + 查看器中屏图的余量）。 */
    var maxBudgetBytes: Long = 48L * 1024 * 1024

    /** 取（命中即视为最近使用，LRU 语义靠 LinkedHashMap accessOrder=true）。 */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: String): T? {
        synchronized(cache) { return cache[key] as T? }
    }

    /** 存（超预算即触发淘汰；单条超预算也要硬收下——否则查看器大图永远进不了账）。 */
    fun put(key: String, value: Any, sizeBytes: Long) {
        synchronized(cache) {
            if (cache.containsKey(key)) totalBytes -= sizeOfCacheKey(key)
            cache[key] = value
            unitSizes[key] = sizeBytes
            totalBytes += sizeBytes
            evictIfNeeded()
        }
    }

    fun remove(key: String) {
        synchronized(cache) {
            totalBytes -= sizeOfCacheKey(key)
            unitSizes.remove(key)
            cache.remove(key)
        }
    }

    fun clear() {
        synchronized(cache) {
            cache.clear()
            unitSizes.clear()
            totalBytes = 0
        }
    }

    fun sizeEntries(): Int = synchronized(cache) { cache.size }

    fun totalBytes(): Long = synchronized(cache) { totalBytes }

    /** 网格缩略图键（256px 档），与查看器大图键隔离，避免互相覆盖/误命中。 */
    fun thumbKey(relPath: String): String = "thumb:$relPath"

    /** 查看器大图键（屏宽档）。 */
    fun viewerKey(relPath: String): String = "viewer:$relPath"

    /** 失效同一相对路径关联的全部缓存（原键 + 网格 + 查看器 + 分享预览）。 */
    fun invalidatePath(relPath: String) {
        synchronized(cache) {
            val targets = cache.keys.filter { key ->
                key == relPath ||
                    key == thumbKey(relPath) ||
                    key == viewerKey(relPath) ||
                    key.startsWith("share-$relPath-")
            }
            for (key in targets) {
                totalBytes -= sizeOfCacheKey(key)
                unitSizes.remove(key)
                cache.remove(key)
            }
        }
    }

    private val unitSizes = mutableMapOf<String, Long>()

    private fun sizeOfCacheKey(key: String): Long = unitSizes[key] ?: 0L

    private fun evictIfNeeded() {
        while (totalBytes > maxBudgetBytes && cache.size > 1) {
            // accessOrder=true 的 LinkedHashMap：eldest = 链头
            val eldest = cache.keys.firstOrNull() ?: break
            remove(eldest)
        }
    }
}

/**Android 解码的单一入口（设备侧专用；JVM 单测不进这里）。 */
object ThumbDecode {

    /** NEF 预览提取要整文件读入；同一时刻只放一个，避免网格首屏并发解码把内存打爆。 */
    private val nefLock = Any()

    /** 带磁盘缓存的降采样解码（图库 256px 网格专用，重开 App 秒出缩略图，避免重复解析 NEF）。
     *  缓存键包含路径 + 修改时间 + 文件体积 + 目标尺寸，源文件覆写后自动失效。 */
    fun sampledCached(cacheDir: File, file: File, target: Int): android.graphics.Bitmap? {
        if (!file.isFile) return null
        val thumbDir = File(cacheDir, "thumbs")
        val keyHash = diskKey(file.absolutePath, file.lastModified(), file.length(), target)
        val cached = File(thumbDir, "$keyHash.jpg")
        if (cached.isFile && cached.length() > 0L) {
            val hit = runCatching { android.graphics.BitmapFactory.decodeFile(cached.absolutePath) }.getOrNull()
            if (hit != null) return hit
            cached.delete()
        }
        val bmp = sampled(file.absolutePath, target) ?: return null
        runCatching {
            if (!thumbDir.exists()) thumbDir.mkdirs()
            java.io.FileOutputStream(cached).use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
            }
            pruneDiskCacheIfNeeded(thumbDir)
        }
        return bmp
    }

    internal fun diskKey(path: String, lastModified: Long, length: Long, target: Int): String {
        val raw = "$path|$lastModified|$length|$target"
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun pruneDiskCacheIfNeeded(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= 600) return
        files.sortedBy { it.lastModified() }
            .take(files.size - 450)
            .forEach { it.delete() }
    }

    /** 通用降采样解码（对齐 M1 的 bounds-then-decode 两段式；缺图/非图返回 null）。
     *  NEF/NRW 先抽内嵌 JPEG 预览，再做同样的降采样——不解 RAW 像素；
     *  两路均按 EXIF Orientation 旋转/翻转，确保竖拍照片在网格、查看器与滤镜台方向正确。 */
    fun sampled(path: String, target: Int): android.graphics.Bitmap? {
        val lower = path.lowercase()
        if (lower.endsWith(".nef") || lower.endsWith(".nrw")) {
            val jpeg = synchronized(nefLock) { NefPreview.extractJpeg(File(path)) } ?: return null
            val bmp = sampledJpeg(jpeg, target) ?: return null
            val orientation = readExifOrientation(jpeg).takeIf { it > 1 }
                ?: readExifOrientation(path)
            return applyOrientation(bmp, orientation)
        }
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight, target)
        }
        val bmp = android.graphics.BitmapFactory.decodeFile(path, opts) ?: return null
        return applyOrientation(bmp, readExifOrientation(path))
    }

    /** EXIF Orientation（1..8）对应的旋转角与水平翻转（纯 JVM 可测）。 */
    internal data class OrientationTransform(val degrees: Int, val flipH: Boolean)

    internal fun orientationTransform(exifOrientation: Int): OrientationTransform = when (exifOrientation) {
        2 -> OrientationTransform(0, true)     // FLIP_HORIZONTAL
        3 -> OrientationTransform(180, false)  // ROTATE_180
        4 -> OrientationTransform(180, true)   // FLIP_VERTICAL (= 180 + flipH)
        5 -> OrientationTransform(90, true)    // TRANSPOSE (= flipH then 270 = 90 + flipH)
        6 -> OrientationTransform(90, false)   // ROTATE_90
        7 -> OrientationTransform(270, true)   // TRANSVERSE (= 270 + flipH)
        8 -> OrientationTransform(270, false)  // ROTATE_270
        else -> OrientationTransform(0, false) // NORMAL / UNDEFINED
    }

    private fun readExifOrientation(path: String): Int = runCatching {
        android.media.ExifInterface(path).getAttributeInt(
            android.media.ExifInterface.TAG_ORIENTATION,
            android.media.ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

    private fun readExifOrientation(jpegBytes: ByteArray): Int = runCatching {
        android.media.ExifInterface(java.io.ByteArrayInputStream(jpegBytes)).getAttributeInt(
            android.media.ExifInterface.TAG_ORIENTATION,
            android.media.ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

    private fun applyOrientation(
        bmp: android.graphics.Bitmap,
        exifOrientation: Int,
    ): android.graphics.Bitmap {
        val t = orientationTransform(exifOrientation)
        if (t.degrees == 0 && !t.flipH) return bmp
        val matrix = android.graphics.Matrix().apply {
            if (t.degrees != 0) postRotate(t.degrees.toFloat())
            if (t.flipH) postScale(-1f, 1f)
        }
        return runCatching {
            val rotated = android.graphics.Bitmap.createBitmap(
                bmp, 0, 0, bmp.width, bmp.height, matrix, true,
            )
            if (rotated !== bmp) bmp.recycle()
            rotated
        }.getOrDefault(bmp)
    }

    private fun sampledJpeg(bytes: ByteArray, target: Int): android.graphics.Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sampleFor(bounds.outWidth, bounds.outHeight, target)
        }
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun sampleFor(width: Int, height: Int, target: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= target && height / (sample * 2) >= target) sample *= 2
        return maxOf(1, sample)
    }
}
