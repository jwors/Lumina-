package com.lumina.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneAdjustmentsTest {

    @Test
    fun `identity has no color or sharpen adjustments`() {
        val id = ToneAdjustments.IDENTITY
        assertTrue(id.isIdentity)
        assertFalse(id.hasColorAdjust)
        assertFalse(id.hasSharpen)
        assertEquals("", id.summary())
    }

    @Test
    fun `clamped keeps all parameters in safe bounds`() {
        val wild = ToneAdjustments(
            exposure = 5f,
            contrast = -3f,
            highlights = 2f,
            shadows = -2f,
            warmth = 9f,
            saturation = -4f,
            sharpen = 3f,
        ).clamped()
        assertEquals(1.5f, wild.exposure, 0.001f)
        assertEquals(-0.5f, wild.contrast, 0.001f)
        assertEquals(1f, wild.highlights, 0.001f)
        assertEquals(-1f, wild.shadows, 0.001f)
        assertEquals(1f, wild.warmth, 0.001f)
        assertEquals(-1f, wild.saturation, 0.001f)
        assertEquals(1f, wild.sharpen, 0.001f)
    }

    @Test
    fun `withValue updates and formats each ToneParam`() {
        var t = ToneAdjustments.IDENTITY
        t = t.withValue(ToneParam.EXPOSURE, 0.5f)
        t = t.withValue(ToneParam.WARMTH, 0.25f)
        t = t.withValue(ToneParam.SHARPEN, 0.4f)
        assertTrue(t.hasColorAdjust)
        assertTrue(t.hasSharpen)
        assertTrue(t.isModified(ToneParam.EXPOSURE))
        assertTrue(t.isModified(ToneParam.WARMTH))
        assertTrue(t.isModified(ToneParam.SHARPEN))
        assertFalse(t.isModified(ToneParam.SATURATION))
        assertEquals("+0.50", ToneParam.EXPOSURE.formatValue(t.exposure))
        assertEquals("+25", ToneParam.WARMTH.formatValue(t.warmth))
        assertEquals("40", ToneParam.SHARPEN.formatValue(t.sharpen))
        assertTrue(t.summary().contains("曝光+0.5"))
        assertTrue(t.summary().contains("色温+25"))
    }

    @Test
    fun `sharpen-only tone does not trigger color shader`() {
        val t = ToneAdjustments(sharpen = 0.5f)
        assertFalse(t.isIdentity)
        assertFalse(t.hasColorAdjust)
        assertTrue(t.hasSharpen)
    }

    @Test
    fun `StudioRecipe empty and summary semantics`() {
        val empty = StudioRecipe()
        assertTrue(empty.isEmpty)
        assertEquals("", empty.summary())

        val combined = StudioRecipe(
            selection = FilterSelection(FilterCatalog.builtins().first(), 0.7f),
            enhanceEnabled = true,
            enhanceStrength = 0.85f,
            tone = ToneAdjustments(exposure = 0.3f),
        )
        assertFalse(combined.isEmpty)
        val s = combined.summary()
        assertTrue(s.contains("智能增强 85%"))
        assertTrue(s.contains("调色"))
        assertTrue(s.contains("70%"))
    }
}
