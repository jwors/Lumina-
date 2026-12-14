package com.lumina.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoEnhanceTest {

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun `empty input returns identity`() {
        val p = AutoEnhance.analyze(IntArray(0))
        assertEquals(EnhanceParams.IDENTITY, p)
        assertTrue(p.isIdentity)
    }

    @Test
    fun `dark underexposed photo lifts exposure and shadows`() {
        val dark = IntArray(400) { i ->
            val v = 25 + (i % 35) // luma ~ 25..60
            argb(v, v + 5, v)
        }
        val p = AutoEnhance.analyze(dark)
        assertFalse(p.isIdentity)
        assertTrue("expected positive exposure, got ${p.exposure}", p.exposure > 0.15f)
        assertTrue("expected shadow lift, got ${p.shadows}", p.shadows > 0.15f)
        assertTrue("summary should mention exposure or shadows: ${p.summary()}", p.summary().contains("提"))
    }

    @Test
    fun `bright overexposed photo pulls down exposure and highlights`() {
        val bright = IntArray(400) { i ->
            val v = 215 + (i % 35) // luma ~ 215..250
            argb(v, v, v)
        }
        val p = AutoEnhance.analyze(bright)
        assertTrue("expected negative exposure, got ${p.exposure}", p.exposure < -0.15f)
        assertTrue("expected highlight recovery, got ${p.highlights}", p.highlights < -0.10f)
        assertEquals(0f, p.shadows, 0.001f)
    }

    @Test
    fun `hazy flat mountain scene stretches black white points and adds contrast and vibrance`() {
        // Low-contrast gray mist: luma clustered in 90..150, low saturation
        val hazy = IntArray(600) { i ->
            val v = 90 + (i % 60)
            argb(v, v + 2, v + 4)
        }
        val p = AutoEnhance.analyze(hazy)
        assertTrue("expected blackPoint > 0.05 for hazy blacks, got ${p.blackPoint}", p.blackPoint > 0.05f)
        assertTrue("expected whitePoint < 0.95 for hazy whites, got ${p.whitePoint}", p.whitePoint < 0.95f)
        assertTrue("expected contrast boost, got ${p.contrast}", p.contrast > 1.08f)
        assertTrue("expected vibrance boost for muted colors, got ${p.vibrance}", p.vibrance > 0.20f)
    }

    @Test
    fun `already vibrant photo keeps vibrance restrained`() {
        // High saturation vivid greens/blues
        val vivid = IntArray(400) { i ->
            if (i % 2 == 0) argb(20, 190, 60) else argb(30, 110, 220)
        }
        val p = AutoEnhance.analyze(vivid)
        assertTrue("vibrance should stay subtle on vivid photo, got ${p.vibrance}", p.vibrance <= 0.06f)
    }

    @Test
    fun `extreme inputs stay within safe parameter bounds`() {
        val cases = listOf(
            IntArray(100) { argb(0, 0, 0) },
            IntArray(100) { argb(255, 255, 255) },
            IntArray(100) { i -> if (i % 2 == 0) argb(0, 0, 0) else argb(255, 255, 255) },
        )
        for (px in cases) {
            val p = AutoEnhance.analyze(px)
            assertTrue(p.blackPoint in 0f..0.11f)
            assertTrue(p.whitePoint in 0.88f..1f)
            assertTrue(p.exposure in -0.32f..0.42f)
            assertTrue(p.shadows in 0f..0.34f)
            assertTrue(p.highlights in -0.28f..0f)
            assertTrue(p.contrast in 1f..1.16f)
            assertTrue(p.vibrance in 0.04f..0.30f)
        }
    }
}
