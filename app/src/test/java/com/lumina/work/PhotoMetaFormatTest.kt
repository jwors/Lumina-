package com.lumina.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoMetaFormatTest {

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun `lumaHistogram normalizes peak to 1 and places dark vs bright bins accurately`() {
        val px = IntArray(200) { i ->
            if (i < 150) argb(10, 10, 10) else argb(245, 245, 245)
        }
        val hist = PhotoMetaFormat.lumaHistogram(px, bins = 64)
        assertEquals(64, hist.size)
        assertEquals(1f, hist.maxOrNull() ?: 0f, 0.001f)
        // Dark pixels cluster near bin 2, bright pixels near bin 61
        assertTrue(hist.take(5).maxOrNull()!! >= 0.99f)
        assertTrue(hist.takeLast(5).maxOrNull()!! in 0.30f..0.36f)
    }

    @Test
    fun `formatShutter handles fractions and long exposures`() {
        assertEquals("1/500s", PhotoMetaFormat.formatShutter(0.002))
        assertEquals("1/2s", PhotoMetaFormat.formatShutter(0.5))
        assertEquals("2.5s", PhotoMetaFormat.formatShutter(2.5))
        assertEquals("15s", PhotoMetaFormat.formatShutter(15.0))
        assertEquals("", PhotoMetaFormat.formatShutter(null))
        assertEquals("", PhotoMetaFormat.formatShutter(0.0))
    }

    @Test
    fun `parseRational and formatters handle EXIF strings`() {
        assertEquals(35.0, PhotoMetaFormat.parseRational("350/10")!!, 0.001)
        assertEquals(4.0, PhotoMetaFormat.parseRational("4.0")!!, 0.001)
        assertNull(PhotoMetaFormat.parseRational("10/0"))
        assertEquals("35mm", PhotoMetaFormat.formatFocal(35.0))
        assertEquals("f/4.0", PhotoMetaFormat.formatAperture(4.0))
    }

    @Test
    fun `exposureLine joins only non-blank fields`() {
        val summary = PhotoExifSummary(
            focalLength = "35mm",
            aperture = "f/2.8",
            shutter = "1/1000s",
            iso = "ISO 200",
        )
        assertEquals("35mm · f/2.8 · 1/1000s · ISO 200", summary.exposureLine())
    }
}
