package com.lumina.cull

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CullingTest {

    // ---------------------------------------------------------------- helpers

    private fun image(
        id: String,
        width: Int,
        height: Int,
        pixel: (x: Int, y: Int) -> Int,
    ): CullCandidate {
        val gray = IntArray(width * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) gray[row + x] = pixel(x, y).coerceIn(0, 255)
        }
        return CullCandidate(id, gray, width, height)
    }

    /** Strictly increasing ramp: ideal for a stable dHash. */
    private fun ramp(
        id: String,
        width: Int = 36,
        height: Int = 28,
        xStep: Int = 2,
        yStep: Int = 4,
        base: Int = 20,
    ): CullCandidate = image(id, width, height) { x, y -> base + xStep * x + yStep * y }

    /** Deterministic high-frequency texture; larger amplitude means sharper. */
    private fun detailed(id: String, amplitude: Int, width: Int = 24, height: Int = 20): CullCandidate =
        image(id, width, height) { x, y -> 10 + 6 * x + 3 * y + detailNoise(x, y, amplitude) }

    private fun detailNoise(x: Int, y: Int, amplitude: Int, seed: Int = 17): Int {
        var h = x * 374761393 + y * 668265263 + seed * 9973
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return Math.floorMod(h, 2 * amplitude + 1) - amplitude
    }

    private fun checker(id: String, width: Int, height: Int, block: Int): CullCandidate =
        image(id, width, height) { x, y ->
            if (((x / block) + (y / block)) % 2 == 0) 20 else 235
        }

    private fun boxBlur(candidate: CullCandidate, radius: Int, passes: Int): CullCandidate {
        val width = candidate.width
        val height = candidate.height
        var gray = candidate.gray.copyOf()
        repeat(passes) {
            val next = IntArray(gray.size)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    var sum = 0
                    var count = 0
                    for (dy in -radius..radius) {
                        val yy = y + dy
                        if (yy !in 0 until height) continue
                        for (dx in -radius..radius) {
                            val xx = x + dx
                            if (xx !in 0 until width) continue
                            sum += gray[yy * width + xx]
                            count++
                        }
                    }
                    next[y * width + x] = sum / count
                }
            }
            gray = next
        }
        return candidate.copy(gray = gray)
    }

    // ------------------------------------------------------------------ tests

    @Test
    fun `empty input yields empty result`() {
        val result = Culling.select(emptyList())
        assertEquals(emptySet<String>(), result.selectedIds)
        assertEquals(emptyList<List<String>>(), result.groups)
        assertEquals(emptyMap<String, Double>(), result.scores)
        assertEquals(emptySet<String>(), result.blurryIds)
    }

    @Test
    fun `sharp checkerboard outscores its blurred copy`() {
        val sharp = checker("sharp", 40, 40, block = 2)
        val blurred = boxBlur(sharp, radius = 2, passes = 3).copy(id = "blurred")

        val scores = Culling.select(listOf(sharp, blurred)).scores
        val sharpScore = scores.getValue("sharp")
        val blurredScore = scores.getValue("blurred")

        assertTrue("sharp=$sharpScore must beat blurred=$blurredScore", sharpScore > blurredScore)
        assertTrue("blur should collapse the score, was $blurredScore", blurredScore < sharpScore / 10.0)
        assertTrue("sharp score should be positive, was $sharpScore", sharpScore > 0.0)
    }

    @Test
    fun `sharpness does not grow with pixel count`() {
        // Same texture statistics on 4x the pixels: the mean-based score must not inflate.
        val small = checker("small", 32, 32, block = 2)
        val large = checker("large", 64, 64, block = 2)

        val scores = Culling.select(listOf(small, large)).scores
        val ratio = scores.getValue("large") / scores.getValue("small")

        assertTrue("scores should be comparable across sizes, ratio=$ratio", ratio in 0.8..1.25)
    }

    @Test
    fun `near-identical images group while an inverted image stays apart`() {
        val base = ramp("a")
        val brighter = base.copy(id = "b", gray = IntArray(base.gray.size) { base.gray[it] + 5 })
        val inverted = base.copy(id = "c", gray = IntArray(base.gray.size) { 255 - base.gray[it] })

        val result = Culling.select(listOf(base, brighter, inverted))

        assertEquals(listOf(listOf("a", "b"), listOf("c")), result.groups)
        assertEquals(2, result.selectedIds.size)
    }

    @Test
    fun `group keeps only its sharpest member`() {
        val flat = detailed("flat", amplitude = 0)
        val soft = detailed("soft", amplitude = 1)
        val crisp = detailed("crisp", amplitude = 2)

        val result = Culling.select(listOf(soft, crisp, flat))

        assertEquals(listOf(listOf("crisp", "flat", "soft")), result.groups)
        assertEquals(setOf("crisp"), result.selectedIds)
        assertTrue(result.scores.getValue("crisp") > result.scores.getValue("soft"))
        assertTrue(result.scores.getValue("soft") > result.scores.getValue("flat"))
        assertTrue("default threshold must not filter", result.blurryIds.isEmpty())
    }

    @Test
    fun `similarity threshold controls grouping`() {
        val base = ramp("a")
        val brighter = base.copy(id = "b", gray = IntArray(base.gray.size) { base.gray[it] + 5 })
        val inverted = base.copy(id = "c", gray = IntArray(base.gray.size) { 255 - base.gray[it] })
        val candidates = listOf(base, brighter, inverted)

        // Identical dHash groups at 0, the complement hash needs the full 64 bits.
        assertEquals(2, Culling.select(candidates, similarityThreshold = 0).groups.size)
        assertEquals(2, Culling.select(candidates, similarityThreshold = 8).groups.size)
        assertEquals(1, Culling.select(candidates, similarityThreshold = 64).groups.size)

        // Negative thresholds are clamped to 0 rather than throwing.
        assertEquals(2, Culling.select(candidates, similarityThreshold = -5).groups.size)
    }

    @Test
    fun `absolute blur filtering is opt in and never empties a group`() {
        val flat = detailed("flat", amplitude = 0)
        val crisp = detailed("crisp", amplitude = 2)
        val candidates = listOf(flat, crisp)

        val unfiltered = Culling.select(candidates)
        val flatScore = unfiltered.scores.getValue("flat")
        val crispScore = unfiltered.scores.getValue("crisp")
        assertTrue("default 0.0 means no filtering", unfiltered.blurryIds.isEmpty())

        val filtered = Culling.select(candidates, blurThreshold = (flatScore + crispScore) / 2.0)
        assertEquals(setOf("crisp"), filtered.selectedIds)
        assertEquals(setOf("flat"), filtered.blurryIds)

        // Everything below the threshold: the group still keeps its best pick.
        val allBlurry = Culling.select(candidates, blurThreshold = crispScore + 1.0)
        assertEquals(setOf("crisp"), allBlurry.selectedIds)
        assertEquals(setOf("flat"), allBlurry.blurryIds)

        // A single-member group can never be filtered away.
        val single = Culling.select(listOf(flat), blurThreshold = flatScore + 1.0)
        assertEquals(setOf("flat"), single.selectedIds)
        assertTrue(single.blurryIds.isEmpty())
    }

    @Test
    fun `degenerate candidates stay safe and are reported once`() {
        val degenerate = listOf(
            CullCandidate("empty", IntArray(0), 0, 0),
            CullCandidate("one", intArrayOf(128), 1, 1),
            CullCandidate("tiny", intArrayOf(0, 255, 255, 0), 2, 2),
            CullCandidate("short", IntArray(10) { 255 }, 8, 8),
            CullCandidate("long", IntArray(100) { if (it % 2 == 0) 0 else 255 }, 10, 5),
            CullCandidate("negative", IntArray(4) { 7 }, -3, -3),
        )

        val result = Culling.select(degenerate)

        assertEquals(degenerate.map { it.id }.sorted(), result.groups.flatten().sorted())
        assertEquals(result.groups.size, result.selectedIds.size)
        assertEquals(degenerate.map { it.id }.sorted(), result.scores.keys.toList())
        assertTrue(result.scores.values.all { it >= 0.0 && it.isFinite() })
        result.groups.forEach { group ->
            assertEquals("each group has exactly one pick", 1, group.count { it in result.selectedIds })
        }
    }

    @Test
    fun `duplicate ids are collapsed deterministically`() {
        val first = detailed("same", amplitude = 2)
        val second = detailed("same", amplitude = 0)

        val result = Culling.select(listOf(first, second))

        assertEquals(1, result.scores.size)
        assertEquals(1, result.groups.size)
        assertEquals(listOf("same"), result.groups.single())
        assertEquals(setOf("same"), result.selectedIds)
    }

    @Test
    fun `result is independent of input order`() {
        val a = ramp("a")
        val b = detailed("b", amplitude = 2)
        val c = checker("c", 40, 40, block = 2)
        val d = a.copy(id = "d", gray = IntArray(a.gray.size) { 255 - a.gray[it] })

        val forwards = Culling.select(listOf(a, b, c, d))
        val backwards = Culling.select(listOf(d, c, b, a))

        assertEquals(forwards, backwards)
        assertEquals(listOf("a", "b", "c", "d"), forwards.scores.keys.toList())
    }
}
