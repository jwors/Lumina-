package com.lumina.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LutLibraryTest {

    private fun tempRoot(): File = Files.createTempDirectory("lumina-lut").toFile()

    private fun cube(n: Int = 2): String = buildString {
        appendLine("TITLE \"test\"")
        appendLine("LUT_3D_SIZE $n")
        repeat(n * n * n) { i ->
            val r = (i % n) / (n - 1f)
            val g = ((i / n) % n) / (n - 1f)
            val b = (i / (n * n)) / (n - 1f)
            appendLine("$r $g $b")
        }
    }

    @Test
    fun importsValidCube() {
        val root = tempRoot()
        val result = LutLibrary.import(root, "My Look.cube", cube().toByteArray())
        assertTrue(result is LutLibrary.ImportResult.Ok)
        val stored = (result as LutLibrary.ImportResult.Ok).stored
        assertEquals("My Look", stored.name)
        assertEquals("luts/My Look.cube", stored.relPath)
        assertEquals(2, stored.lattice)
        assertTrue(File(root, stored.relPath).isFile)
    }

    @Test
    fun acceptsUtf8Bom() {
        val root = tempRoot()
        val bytes = ("\uFEFF" + cube()).toByteArray()
        val result = LutLibrary.import(root, "bom.cube", bytes)
        assertTrue(result is LutLibrary.ImportResult.Ok)
    }

    @Test
    fun rejects1dAndWritesNothing() {
        val root = tempRoot()
        val text = "LUT_1D_SIZE 2\n0 0 0\n1 1 1\n"
        val result = LutLibrary.import(root, "bad.cube", text.toByteArray())
        assertTrue(result is LutLibrary.ImportResult.Invalid)
        assertFalse(File(root, "luts").exists())
    }

    @Test
    fun duplicateNamesGetSuffix() {
        val root = tempRoot()
        val a = LutLibrary.import(root, "look.cube", cube().toByteArray()) as LutLibrary.ImportResult.Ok
        val b = LutLibrary.import(root, "look.cube", cube().toByteArray()) as LutLibrary.ImportResult.Ok
        assertEquals("look", a.stored.name)
        assertEquals("look_1", b.stored.name)
        assertTrue(File(root, b.stored.relPath).isFile)
    }

    @Test
    fun sanitizesUnsafeNames() {
        assertEquals("_a_b_c", LutLibrary.sanitize("../a:b*c.cube"))
        assertEquals("imported", LutLibrary.sanitize("   .cube"))
        assertTrue(LutLibrary.sanitize("x".repeat(200)).length <= 64)
    }

    @Test
    fun deleteOnlyInsideLuts() {
        val root = tempRoot()
        val ok = LutLibrary.import(root, "look.cube", cube().toByteArray()) as LutLibrary.ImportResult.Ok
        assertTrue(LutLibrary.delete(root, ok.stored.relPath))
        assertFalse(File(root, ok.stored.relPath).exists())
        assertFalse(LutLibrary.delete(root, "../outside.cube"))
        assertFalse(LutLibrary.delete(root, "luts/../outside.cube"))
    }
}
