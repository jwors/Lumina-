package com.lumina.raw

import java.io.File

/**
 * NEF 内嵌 JPEG 预览提取（纯 JVM，无 Android 依赖）。
 *
 * 结构：NEF 是 TIFF 容器——头 8 字节（II/MM + magic 42 + IFD0 偏移）之后是目录链。
 * 目录里 JPEGInterchangeFormat(0x0201) / JPEGInterchangeFormatLength(0x0202)
 * 给出一段内嵌 JPEG 的偏移与长度（偏移相对 TIFF 头，即字节数组起点）。
 * 目录来源三处都收：IFD0 的 next-IFD 链、SubIFDs(0x014A)、ExifIFD(0x8769)。
 *
 * 只信校验通过的候选：SOI(FFD8) 在首、EOI(FFD9) 在尾、区间不越界；多个候选取最长
 * （同长取先遇到的，结果确定）。任何畸形、截断、越界或缺失预览一律返回 null，不抛异常。
 */
object NefPreview {

    private const val TIFF_MAGIC = 42

    private const val TAG_JPEG_OFFSET = 0x0201   // JPEGInterchangeFormat
    private const val TAG_JPEG_LENGTH = 0x0202   // JPEGInterchangeFormatLength
    private const val TAG_SUB_IFDS = 0x014A      // SubIFDs
    private const val TAG_EXIF_IFD = 0x8769      // ExifIFD 指针

    private const val TYPE_LONG = 4
    private const val TYPE_IFD = 13

    /** 防炸：目录/条目/子目录数量上限（正常 NEF 远小于此）。 */
    private const val MAX_IFD = 64
    private const val MAX_ENTRIES = 4096
    private const val MAX_SUB_IFDS = 16

    /** 最短合法 JPEG：SOI(2) + EOI(2)。 */
    private const val MIN_JPEG_BYTES = 4L

    /** 从文件读全量字节再解析；读失败/无权限/内存不足均视为无预览。 */
    fun extractJpeg(file: File): ByteArray? = try {
        if (file.isFile && file.length() > 0L) extractJpeg(file.readBytes()) else null
    } catch (t: Throwable) {
        null
    }

    /** 从 NEF 全量字节里取最大的内嵌 JPEG 预览；返回独立拷贝，失败返回 null。 */
    fun extractJpeg(bytes: ByteArray): ByteArray? = try {
        parse(bytes)
    } catch (t: Throwable) {
        null
    }

    private fun parse(bytes: ByteArray): ByteArray? {
        if (bytes.size < 8) return null
        val little = when {
            bytes[0] == 0x49.toByte() && bytes[1] == 0x49.toByte() -> true   // "II"
            bytes[0] == 0x4D.toByte() && bytes[1] == 0x4D.toByte() -> false  // "MM"
            else -> return null
        }
        val tiff = Tiff(bytes, little)
        if (tiff.u16(2) != TIFF_MAGIC) return null
        val firstIfd = tiff.u32(4)
        if (firstIfd < 8L) return null

        var bestOffset = -1L
        var bestLength = 0L
        val visited = HashSet<Long>()
        val pending = ArrayDeque<Long>()
        pending.add(firstIfd)

        while (pending.isNotEmpty() && visited.size < MAX_IFD) {
            val dir = pending.removeFirst()
            if (!visited.add(dir)) continue          // 环/重复指针直接跳过
            val ifd = readIfd(tiff, dir) ?: continue // 坏目录跳过，好目录仍有机会命中
            val offset = ifd.jpegOffset
            val length = ifd.jpegLength
            if (offset >= 0 && length >= MIN_JPEG_BYTES &&
                length > bestLength && isJpeg(bytes, offset, length)
            ) {
                bestOffset = offset
                bestLength = length
            }
            for (child in ifd.children) if (child > 0) pending.add(child)
            if (ifd.next > 0) pending.add(ifd.next)
        }

        if (bestOffset < 0) return null
        return bytes.copyOfRange(bestOffset.toInt(), (bestOffset + bestLength).toInt())
    }

    /** 目录内 0x0201/0x0202 必须成对出现才形成候选；缺失侧保持 -1 自然落选。 */
    private fun readIfd(tiff: Tiff, dir: Long): Ifd? {
        if (dir < 8L || !tiff.has(dir, 2)) return null
        val count = tiff.u16(dir.toInt())
        if (count > MAX_ENTRIES) return null
        val entriesStart = dir + 2
        if (!tiff.has(entriesStart, count.toLong() * 12 + 4)) return null

        var jpegOffset = -1L
        var jpegLength = -1L
        var exifIfd = -1L
        val subIfds = ArrayList<Long>(2)

        for (i in 0 until count) {
            val p = (entriesStart + i * 12L).toInt()
            val tag = tiff.u16(p)
            val type = tiff.u16(p + 2)
            val n = tiff.u32(p + 4)
            when (tag) {
                TAG_JPEG_OFFSET -> readLong(tiff, type, n, p + 8)?.let { jpegOffset = it }
                TAG_JPEG_LENGTH -> readLong(tiff, type, n, p + 8)?.let { jpegLength = it }
                TAG_EXIF_IFD -> readLong(tiff, type, n, p + 8)?.let { exifIfd = it }
                TAG_SUB_IFDS -> readLongs(tiff, type, n, p + 8, MAX_SUB_IFDS)?.let { arr ->
                    for (v in arr) subIfds.add(v)
                }
            }
        }

        val nextPos = entriesStart + count.toLong() * 12
        val next = tiff.u32(nextPos.toInt())

        val children = ArrayList<Long>(subIfds.size + 1)
        children.addAll(subIfds)
        if (exifIfd > 0) children.add(exifIfd)
        return Ifd(jpegOffset, jpegLength, children, next)
    }

    /** 读第一个 LONG/IFD 值（count=1 时值内联在 4 字节值域里）。 */
    private fun readLong(tiff: Tiff, type: Int, count: Long, valuePos: Int): Long? =
        readLongs(tiff, type, count, valuePos, 1)?.get(0)

    /**
     * 读 LONG/IFD 值数组：count==1 内联，count>1 时值域是指针。
     * 类型不符、数量异常、指针越界都返回 null（该条目丢弃，不影响其它候选）。
     */
    private fun readLongs(tiff: Tiff, type: Int, count: Long, valuePos: Int, max: Int): LongArray? {
        if (type != TYPE_LONG && type != TYPE_IFD) return null
        if (count <= 0L || count > max) return null
        if (!tiff.has(valuePos.toLong(), 4)) return null
        val n = count.toInt()
        val base = if (n == 1) {
            valuePos.toLong()
        } else {
            val ptr = tiff.u32(valuePos)
            if (!tiff.has(ptr, n.toLong() * 4)) return null
            ptr
        }
        return LongArray(n) { i -> tiff.u32((base + i * 4L).toInt()) }
    }

    private fun isJpeg(bytes: ByteArray, offset: Long, length: Long): Boolean {
        if (offset < 0 || length < MIN_JPEG_BYTES) return false
        if (offset > bytes.size.toLong() || length > bytes.size.toLong() - offset) return false
        val start = offset.toInt()
        val end = (offset + length).toInt() - 1
        return bytes[start] == 0xFF.toByte() && bytes[start + 1] == 0xD8.toByte() &&
            bytes[end - 1] == 0xFF.toByte() && bytes[end] == 0xD9.toByte()
    }

    private class Ifd(
        val jpegOffset: Long,
        val jpegLength: Long,
        val children: List<Long>,
        val next: Long,
    )

    /** 字节序感知的越界安全读取；任何越界读由上层 try/catch 兜底为 null。 */
    private class Tiff(val bytes: ByteArray, private val little: Boolean) {

        fun has(offset: Long, length: Long): Boolean =
            offset >= 0 && length >= 0 &&
                offset <= bytes.size.toLong() && length <= bytes.size.toLong() - offset

        fun u16(p: Int): Int = if (little) {
            u8(p) or (u8(p + 1) shl 8)
        } else {
            (u8(p) shl 8) or u8(p + 1)
        }

        fun u32(p: Int): Long = if (little) {
            u8(p).toLong() or
                (u8(p + 1).toLong() shl 8) or
                (u8(p + 2).toLong() shl 16) or
                (u8(p + 3).toLong() shl 24)
        } else {
            (u8(p).toLong() shl 24) or
                (u8(p + 1).toLong() shl 16) or
                (u8(p + 2).toLong() shl 8) or
                u8(p + 3).toLong()
        }

        private fun u8(p: Int): Int = bytes[p].toInt() and 0xFF
    }
}
