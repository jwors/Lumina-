package com.lumina.raw

import java.io.File
import java.io.RandomAccessFile

/**
 * NEF 内嵌 JPEG 预览提取（纯 JVM，无 Android 依赖）。
 *
 * 结构：NEF 是 TIFF 容器——头 8 字节（II/MM + magic 42 + IFD0 偏移）之后是目录链。
 * 目录里 JPEGInterchangeFormat(0x0201) / JPEGInterchangeFormatLength(0x0202)
 * 给出一段内嵌 JPEG 的偏移与长度（偏移相对 TIFF 头，即文件起点）。
 * 目录来源三处都收：IFD0 的 next-IFD 链、SubIFDs(0x014A)、ExifIFD(0x8769)。
 *
 * 流式随机读取（File 重载）：通过 RandomAccessFile 只寻址 IFD 目录与最终命中的 JPEG 区间，
 * 不再把整张 20–30 MB 的 NEF 全量读入堆内存。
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

    /** 防炸：目录/条目/子目录数量与单段预览大小上限（正常 NEF 远小于此）。 */
    private const val MAX_IFD = 64
    private const val MAX_ENTRIES = 4096
    private const val MAX_SUB_IFDS = 16
    private const val MAX_PREVIEW_BYTES = 16L * 1024 * 1024

    /** 最短合法 JPEG：SOI(2) + EOI(2)。 */
    private const val MIN_JPEG_BYTES = 4L

    /** 流式按需读取 IFD 与命中的 JPEG 字节区间；读失败/无权限/内存不足均视为无预览。 */
    fun extractJpeg(file: File): ByteArray? = try {
        if (file.isFile && file.length() >= 8L) {
            RandomAccessFile(file, "r").use { raf -> parse(RafSource(raf)) }
        } else {
            null
        }
    } catch (t: Throwable) {
        null
    }

    /** 从 NEF 全量字节里取最大的内嵌 JPEG 预览；返回独立拷贝，失败返回 null。 */
    fun extractJpeg(bytes: ByteArray): ByteArray? = try {
        parse(ArraySource(bytes))
    } catch (t: Throwable) {
        null
    }

    private fun parse(source: ByteSource): ByteArray? {
        if (source.size < 8L) return null
        val header = ByteArray(8)
        if (!source.readFully(0L, header, 8)) return null
        val little = when {
            header[0] == 0x49.toByte() && header[1] == 0x49.toByte() -> true   // "II"
            header[0] == 0x4D.toByte() && header[1] == 0x4D.toByte() -> false  // "MM"
            else -> return null
        }
        val tiff = Tiff(source, little)
        if (tiff.u16(header, 2) != TIFF_MAGIC) return null
        val firstIfd = tiff.u32(header, 4)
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
            if (offset >= 0 && length >= MIN_JPEG_BYTES && length <= MAX_PREVIEW_BYTES &&
                length > bestLength && isJpeg(source, offset, length)
            ) {
                bestOffset = offset
                bestLength = length
            }
            for (child in ifd.children) if (child > 0) pending.add(child)
            if (ifd.next > 0) pending.add(ifd.next)
        }

        if (bestOffset < 0 || bestLength > Int.MAX_VALUE) return null
        val out = ByteArray(bestLength.toInt())
        return if (source.readFully(bestOffset, out, out.size)) out else null
    }

    /** 目录内 0x0201/0x0202 必须成对出现才形成候选；缺失侧保持 -1 自然落选。 */
    private fun readIfd(tiff: Tiff, dir: Long): Ifd? {
        if (dir < 8L || !tiff.has(dir, 2)) return null
        val countBuf = ByteArray(2)
        if (!tiff.source.readFully(dir, countBuf, 2)) return null
        val count = tiff.u16(countBuf, 0)
        if (count > MAX_ENTRIES) return null
        val entriesStart = dir + 2
        val bodyLen = count.toLong() * 12L + 4L
        if (!tiff.has(entriesStart, bodyLen)) return null

        // 整段 IFD 一次性读入（通常 < 1 KB），避免逐条目 seek
        val body = ByteArray(bodyLen.toInt())
        if (!tiff.source.readFully(entriesStart, body, body.size)) return null

        var jpegOffset = -1L
        var jpegLength = -1L
        var exifIfd = -1L
        val subIfds = ArrayList<Long>(2)

        for (i in 0 until count) {
            val p = i * 12
            val tag = tiff.u16(body, p)
            val type = tiff.u16(body, p + 2)
            val n = tiff.u32(body, p + 4)
            when (tag) {
                TAG_JPEG_OFFSET -> readLong(tiff, body, type, n, p + 8)?.let { jpegOffset = it }
                TAG_JPEG_LENGTH -> readLong(tiff, body, type, n, p + 8)?.let { jpegLength = it }
                TAG_EXIF_IFD -> readLong(tiff, body, type, n, p + 8)?.let { exifIfd = it }
                TAG_SUB_IFDS -> readLongs(tiff, body, type, n, p + 8, MAX_SUB_IFDS)?.let { arr ->
                    for (v in arr) subIfds.add(v)
                }
            }
        }

        val next = tiff.u32(body, count * 12)
        val children = ArrayList<Long>(subIfds.size + 1)
        children.addAll(subIfds)
        if (exifIfd > 0) children.add(exifIfd)
        return Ifd(jpegOffset, jpegLength, children, next)
    }

    /** 读第一个 LONG/IFD 值（count=1 时值内联在 4 字节值域里）。 */
    private fun readLong(tiff: Tiff, buf: ByteArray, type: Int, count: Long, valuePos: Int): Long? =
        readLongs(tiff, buf, type, count, valuePos, 1)?.get(0)

    /**
     * 读 LONG/IFD 值数组：count==1 内联，count>1 时值域是文件偏移指针。
     * 类型不符、数量异常、指针越界都返回 null（该条目丢弃，不影响其它候选）。
     */
    private fun readLongs(
        tiff: Tiff,
        buf: ByteArray,
        type: Int,
        count: Long,
        valuePos: Int,
        max: Int,
    ): LongArray? {
        if (type != TYPE_LONG && type != TYPE_IFD) return null
        if (count <= 0L || count > max) return null
        if (valuePos < 0 || valuePos + 4 > buf.size) return null
        val n = count.toInt()
        if (n == 1) return longArrayOf(tiff.u32(buf, valuePos))
        val ptr = tiff.u32(buf, valuePos)
        val needBytes = n.toLong() * 4L
        if (!tiff.has(ptr, needBytes)) return null
        val remote = ByteArray(needBytes.toInt())
        if (!tiff.source.readFully(ptr, remote, remote.size)) return null
        return LongArray(n) { i -> tiff.u32(remote, i * 4) }
    }

    private fun isJpeg(source: ByteSource, offset: Long, length: Long): Boolean {
        if (offset < 0 || length < MIN_JPEG_BYTES) return false
        if (offset > source.size || length > source.size - offset) return false
        val soi = ByteArray(2)
        val eoi = ByteArray(2)
        if (!source.readFully(offset, soi, 2)) return false
        if (!source.readFully(offset + length - 2, eoi, 2)) return false
        return soi[0] == 0xFF.toByte() && soi[1] == 0xD8.toByte() &&
            eoi[0] == 0xFF.toByte() && eoi[1] == 0xD9.toByte()
    }

    private class Ifd(
        val jpegOffset: Long,
        val jpegLength: Long,
        val children: List<Long>,
        val next: Long,
    )

    private interface ByteSource {
        val size: Long
        fun readFully(offset: Long, dst: ByteArray, length: Int): Boolean
    }

    private class ArraySource(private val bytes: ByteArray) : ByteSource {
        override val size: Long = bytes.size.toLong()
        override fun readFully(offset: Long, dst: ByteArray, length: Int): Boolean {
            if (offset < 0 || length < 0 || offset > size || length > size - offset) return false
            System.arraycopy(bytes, offset.toInt(), dst, 0, length)
            return true
        }
    }

    private class RafSource(private val raf: RandomAccessFile) : ByteSource {
        override val size: Long = raf.length()
        override fun readFully(offset: Long, dst: ByteArray, length: Int): Boolean {
            if (offset < 0 || length < 0 || offset > size || length > size - offset) return false
            raf.seek(offset)
            raf.readFully(dst, 0, length)
            return true
        }
    }

    /** 字节序感知的越界安全读取；任何越界读由上层 try/catch 兜底为 null。 */
    private class Tiff(val source: ByteSource, private val little: Boolean) {

        fun has(offset: Long, length: Long): Boolean =
            offset >= 0 && length >= 0 &&
                offset <= source.size && length <= source.size - offset

        fun u16(buf: ByteArray, p: Int): Int = if (little) {
            u8(buf, p) or (u8(buf, p + 1) shl 8)
        } else {
            (u8(buf, p) shl 8) or u8(buf, p + 1)
        }

        fun u32(buf: ByteArray, p: Int): Long = if (little) {
            u8(buf, p).toLong() or
                (u8(buf, p + 1).toLong() shl 8) or
                (u8(buf, p + 2).toLong() shl 16) or
                (u8(buf, p + 3).toLong() shl 24)
        } else {
            (u8(buf, p).toLong() shl 24) or
                (u8(buf, p + 1).toLong() shl 16) or
                (u8(buf, p + 2).toLong() shl 8) or
                u8(buf, p + 3).toLong()
        }

        private fun u8(buf: ByteArray, p: Int): Int = buf[p].toInt() and 0xFF
    }
}
