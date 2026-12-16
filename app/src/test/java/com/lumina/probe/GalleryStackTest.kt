package com.lumina.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryStackTest {

    private fun item(date: String, name: String) = GalleryItem(
        relPath = "$date/$name",
        name = name,
        dateKey = date,
        sizeBytes = 1000L,
    )

    @Test
    fun `collapses matching same-day JPG and NEF into one RAW+JPG entry`() {
        val list = listOf(
            item("2026-11-01", "DSC_0001.JPG"),
            item("2026-11-01", "DSC_0001.NEF"),
            item("2026-11-01", "DSC_0002.NEF"),
        )
        val stacked = GalleryStack.stack(list)
        assertEquals(2, stacked.size)
        assertEquals("DSC_0001.JPG", stacked[0].primary.name)
        assertTrue(stacked[0].isRawPlusJpg)
        assertEquals("DSC_0001.NEF", stacked[0].pairedRaw?.name)

        assertEquals("DSC_0002.NEF", stacked[1].primary.name)
        assertFalse(stacked[1].isRawPlusJpg)
        assertNull(stacked[1].pairedRaw)
    }

    @Test
    fun `same filename on different dates stays separate`() {
        val list = listOf(
            item("2026-11-01", "DSC_0001.JPG"),
            item("2026-11-02", "DSC_0001.NEF"),
        )
        val stacked = GalleryStack.stack(list)
        assertEquals(2, stacked.size)
        assertFalse(stacked[0].isRawPlusJpg)
        assertFalse(stacked[1].isRawPlusJpg)
    }
}
