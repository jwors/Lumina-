package com.lumina.raw

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * NefPreview：用合成 TIFF（II/MM）走全路径——IFD0/SubIFDs/ExifIFD/next 链、
 * 选最大、坏偏移/坏长度/坏 SOI-EOI、截断、无预览、返回拷贝、文件入口。
 */
class NefPreviewTest {

    // ---------- 合成 TIFF ----------

    /** 条目值：字面量 / 某个 blob 的偏移或长度 / 某个目录的偏移。 */
    private sealed class V {
        data class Num(val v: Long) : V()
        data class JpegOffset(val blob: Int) : V()
        data class JpegLength(val blob: Int) : V()
        data class DirOffset(val dir: Int) : V()
    }

    private class DirSpec(val entries: List<Pair<Int, V>>, val next: Int = -1)

    /**
     * 布局：8 字节头 → 各 IFD（2 + 12n + 4）→ 各 JPEG blob。
     * 条目统一按 LONG/1 写；blob 引用在布局完成后解析成真实偏移/长度。
     */
    private fun tiff(little: Boolean, dirs: List<DirSpec>, blobs: List<ByteArray>): ByteArray {
        val dirOffsets = IntArray(dirs.size)
        var cursor = 8
        for (i in dirs.indices) {
            dirOffsets[i] = cursor
            cursor += 2 + dirs[i].entries.size * 12 + 4
        }
        val blobOffsets = IntArray(blobs.size)
        for (i in blobs.indices) {
            blobOffsets[i] = cursor
            cursor += blobs[i].size
        }

        val out = ByteArray(cursor)
        if (little) {
            out[0] = 0x49; out[1] = 0x49                       // "II"
        } else {
            out[0] = 0x4D; out[1] = 0x4D                       // "MM"
        }
        put16(out, 2, 42, little)
        put32(out, 4, 8L, little)

        for (i in dirs.indices) {
            val spec = dirs[i]
            var p = dirOffsets[i]
            put16(out, p, spec.entries.size, little)
            p += 2
            for ((tag, value) in spec.entries) {
                put16(out, p, tag, little)
                put16(out, p + 2, 4, little)                  // LONG
                put32(out, p + 4, 1L, little)                 // count = 1
                put32(out, p + 8, resolve(value, blobOffsets, blobs, dirOffsets), little)
                p += 12
            }
            put32(out, p, if (spec.next >= 0) dirOffsets[spec.next].toLong() else 0L, little)
        }

        for (i in blobs.indices) blobs[i].copyInto(out, blobOffsets[i])
        return out
    }

    private fun resolve(
        v: V,
        blobOffsets: IntArray,
        blobs: List<ByteArray>,
        dirOffsets: IntArray,
    ): Long = when (v) {
        is V.Num -> v.v
        is V.JpegOffset -> blobOffsets[v.blob].toLong()
        is V.JpegLength -> blobs[v.blob].size.toLong()
        is V.DirOffset -> dirOffsets[v.dir].toLong()
    }

    private fun put16(out: ByteArray, p: Int, v: Int, little: Boolean) {
        val lo = (v and 0xFF).toByte()
        val hi = ((v ushr 8) and 0xFF).toByte()
        if (little) {
            out[p] = lo; out[p + 1] = hi
        } else {
            out[p] = hi; out[p + 1] = lo
        }
    }

    private fun put32(out: ByteArray, p: Int, v: Long, little: Boolean) {
        val b0 = (v and 0xFF).toByte()
        val b1 = ((v ushr 8) and 0xFF).toByte()
        val b2 = ((v ushr 16) and 0xFF).toByte()
        val b3 = ((v ushr 24) and 0xFF).toByte()
        if (little) {
            out[p] = b0; out[p + 1] = b1; out[p + 2] = b2; out[p + 3] = b3
        } else {
            out[p] = b3; out[p + 1] = b2; out[p + 2] = b1; out[p + 3] = b0
        }
    }

    /** 伪造 JPEG：SOI + 指定长度 payload + EOI（总长 = payload + 4）。 */
    private fun jpeg(payload: Int, marker: Int = 0x41): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte()) +
            ByteArray(payload) { marker.toByte() } +
            byteArrayOf(0xFF.toByte(), 0xD9.toByte())

    private fun preview(blob: Int = 0) = listOf(
        TAG_JPEG_OFFSET to V.JpegOffset(blob),
        TAG_JPEG_LENGTH to V.JpegLength(blob),
    )

    // ---------- 正常提取 ----------

    @Test
    fun `extracts preview from little endian ifd0`() {
        val jpg = jpeg(32, 0x11)
        val nef = tiff(true, listOf(DirSpec(preview())), listOf(jpg))
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    @Test
    fun `extracts preview from big endian ifd0`() {
        val jpg = jpeg(32, 0x12)
        val nef = tiff(false, listOf(DirSpec(preview())), listOf(jpg))
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    @Test
    fun `preview found through next ifd pointer`() {
        val jpg = jpeg(24, 0x13)
        val nef = tiff(
            false,
            listOf(
                DirSpec(emptyList(), next = 1),
                DirSpec(preview()),
            ),
            listOf(jpg),
        )
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    @Test
    fun `preview found through sub ifds`() {
        val jpg = jpeg(24, 0x14)
        val nef = tiff(
            true,
            listOf(
                DirSpec(listOf(TAG_SUB_IFDS to V.DirOffset(1))),
                DirSpec(preview()),
            ),
            listOf(jpg),
        )
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    @Test
    fun `preview found through exif ifd pointer`() {
        val jpg = jpeg(20, 0x15)
        val nef = tiff(
            true,
            listOf(
                DirSpec(listOf(TAG_EXIF_IFD to V.DirOffset(1))),
                DirSpec(preview()),
            ),
            listOf(jpg),
        )
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    // ---------- 选择策略 ----------

    @Test
    fun `largest preview wins across ifd0 and sub ifd`() {
        val small = jpeg(16, 0x21)
        val big = jpeg(200, 0x22)
        val nef = tiff(
            true,
            listOf(
                DirSpec(
                    listOf(
                        TAG_JPEG_OFFSET to V.JpegOffset(0),
                        TAG_JPEG_LENGTH to V.JpegLength(0),
                        TAG_SUB_IFDS to V.DirOffset(1),
                    )
                ),
                DirSpec(preview(blob = 1)),
            ),
            listOf(small, big),
        )
        assertArrayEquals(big, NefPreview.extractJpeg(nef))
    }

    @Test
    fun `equal sizes keep the first candidate`() {
        val a = jpeg(40, 0x23)
        val b = jpeg(40, 0x24)
        val nef = tiff(
            true,
            listOf(
                DirSpec(
                    listOf(
                        TAG_JPEG_OFFSET to V.JpegOffset(0),
                        TAG_JPEG_LENGTH to V.JpegLength(0),
                        TAG_SUB_IFDS to V.DirOffset(1),
                    )
                ),
                DirSpec(preview(blob = 1)),
            ),
            listOf(a, b),
        )
        assertArrayEquals(a, NefPreview.extractJpeg(nef))
    }

    @Test
    fun `invalid ifd0 candidate does not hide valid sub ifd candidate`() {
        val jpg = jpeg(16, 0x25)
        val nef = tiff(
            true,
            listOf(
                DirSpec(
                    listOf(
                        TAG_JPEG_OFFSET to V.Num(99_999L),
                        TAG_JPEG_LENGTH to V.Num(16L),
                        TAG_SUB_IFDS to V.DirOffset(1),
                    )
                ),
                DirSpec(preview(blob = 0)),
            ),
            listOf(jpg),
        )
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    @Test
    fun `minimal soi eoi only preview is accepted`() {
        val jpg = jpeg(payload = 0)
        val nef = tiff(false, listOf(DirSpec(preview())), listOf(jpg))
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    // ---------- 坏偏移 / 坏长度 ----------

    @Test
    fun `offset beyond file yields null`() {
        val nef = tiff(
            true,
            listOf(DirSpec(listOf(TAG_JPEG_OFFSET to V.Num(99_999L), TAG_JPEG_LENGTH to V.Num(16L)))),
            emptyList(),
        )
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `length overrunning file yields null`() {
        val jpg = jpeg(16, 0x31)
        val nef = tiff(
            true,
            listOf(DirSpec(listOf(TAG_JPEG_OFFSET to V.JpegOffset(0), TAG_JPEG_LENGTH to V.Num(99_999L)))),
            listOf(jpg),
        )
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `negative style offset of max uint yields null`() {
        val jpg = jpeg(16, 0x32)
        val nef = tiff(
            true,
            listOf(DirSpec(listOf(TAG_JPEG_OFFSET to V.Num(0xFFFFFFFFL), TAG_JPEG_LENGTH to V.Num(16L)))),
            listOf(jpg),
        )
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `too small declared length yields null`() {
        val jpg = jpeg(16, 0x33)
        val nef = tiff(
            true,
            listOf(DirSpec(listOf(TAG_JPEG_OFFSET to V.JpegOffset(0), TAG_JPEG_LENGTH to V.Num(3L)))),
            listOf(jpg),
        )
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `offset without length yields null`() {
        val jpg = jpeg(16, 0x34)
        val nef = tiff(true, listOf(DirSpec(listOf(TAG_JPEG_OFFSET to V.JpegOffset(0)))), listOf(jpg))
        assertNull(NefPreview.extractJpeg(nef))
    }

    // ---------- SOI / EOI 校验 ----------

    @Test
    fun `bad soi yields null`() {
        val jpg = jpeg(16, 0x41)
        jpg[0] = 0x00
        val nef = tiff(true, listOf(DirSpec(preview())), listOf(jpg))
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `bad eoi yields null`() {
        val jpg = jpeg(16, 0x42)
        jpg[jpg.size - 1] = 0x00
        val nef = tiff(true, listOf(DirSpec(preview())), listOf(jpg))
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `trailing garbage after eoi outside declared range is ignored`() {
        val jpg = jpeg(16, 0x43)
        val nef = tiff(
            true,
            // 声明长度只覆盖 jpg 本身；blob 后面还跟 3 字节垃圾（不属预览区间）
            listOf(DirSpec(listOf(TAG_JPEG_OFFSET to V.JpegOffset(0), TAG_JPEG_LENGTH to V.Num(jpg.size.toLong())))),
            listOf(jpg + byteArrayOf(0x77, 0x77, 0x77)),
        )
        assertArrayEquals(jpg, NefPreview.extractJpeg(nef))
    }

    // ---------- 无预览 / 畸形 / 截断 ----------

    @Test
    fun `no preview tags yields null`() {
        val nef = tiff(
            true,
            listOf(DirSpec(listOf(0x0100 to V.Num(32L), 0x0101 to V.Num(24L)))),
            emptyList(),
        )
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `empty and too short inputs yield null`() {
        assertNull(NefPreview.extractJpeg(ByteArray(0)))
        assertNull(NefPreview.extractJpeg(byteArrayOf(0x49, 0x49, 0x2A, 0x00)))
    }

    @Test
    fun `non tiff byte order yields null`() {
        assertNull(NefPreview.extractJpeg(ByteArray(64) { 0x5A }))
    }

    @Test
    fun `wrong magic yields null`() {
        val jpg = jpeg(16, 0x51)
        val nef = tiff(true, listOf(DirSpec(preview())), listOf(jpg))
        nef[2] = 43                                            // 42 -> 43
        assertNull(NefPreview.extractJpeg(nef))
    }

    @Test
    fun `truncated ifd yields null`() {
        val jpg = jpeg(16, 0x52)
        val nef = tiff(true, listOf(DirSpec(preview())), listOf(jpg))
        assertNull(NefPreview.extractJpeg(nef.copyOf(8)))       // 只剩头
        assertNull(NefPreview.extractJpeg(nef.copyOf(20)))      // 目录半截
    }

    @Test
    fun `ifd offset outside file yields null`() {
        val jpg = jpeg(16, 0x53)
        val nef = tiff(true, listOf(DirSpec(preview())), listOf(jpg))
        put32(nef, 4, 9_999L, little = true)                    // IFD0 指针越界
        assertNull(NefPreview.extractJpeg(nef))
    }

    // ---------- 返回值隔离 ----------

    @Test
    fun `returned bytes are an independent copy`() {
        val jpg = jpeg(16, 0x61)
        val nef = tiff(true, listOf(DirSpec(preview())), listOf(jpg))
        val a = NefPreview.extractJpeg(nef)!!
        val b = NefPreview.extractJpeg(nef)!!
        assertNotSame(a, b)
        a[4] = 0x00
        assertArrayEquals(b, NefPreview.extractJpeg(nef))
    }

    // ---------- 文件入口 ----------

    @Test
    fun `file overload reads the same preview`() {
        val jpg = jpeg(20, 0x71)
        val nef = tiff(false, listOf(DirSpec(preview())), listOf(jpg))
        val file = File.createTempFile("lumina-nef-", ".nef")
        try {
            file.writeBytes(nef)
            assertArrayEquals(jpg, NefPreview.extractJpeg(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `missing file yields null`() {
        assertNull(NefPreview.extractJpeg(File("lumina-does-not-exist.nef")))
    }

    @Test
    fun `empty file yields null`() {
        val file = File.createTempFile("lumina-nef-empty-", ".nef")
        try {
            assertNull(NefPreview.extractJpeg(file))
        } finally {
            file.delete()
        }
    }

    private companion object {
        const val TAG_JPEG_OFFSET = 0x0201
        const val TAG_JPEG_LENGTH = 0x0202
        const val TAG_SUB_IFDS = 0x014A
        const val TAG_EXIF_IFD = 0x8769
    }
}
