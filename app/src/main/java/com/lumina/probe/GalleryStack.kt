package com.lumina.probe

/**
 * 图库「合并 RAW+JPG」视图辅助（纯 Kotlin，可 JVM 直测）。
 * 只改变图库展示聚合，不改动 Ingest 逐张独立勾选（GLOSSARY）与 Master/Room 物理存储。
 */
data class StackedGalleryItem(
    val primary: GalleryItem,
    val pairedRaw: GalleryItem? = null,
) {
    val isRawPlusJpg: Boolean get() = pairedRaw != null
}

object GalleryStack {

    private fun isRaw(name: String): Boolean {
        val up = name.uppercase()
        return up.endsWith(".NEF") || up.endsWith(".NRW")
    }

    private fun isJpeg(name: String): Boolean {
        val up = name.uppercase()
        return up.endsWith(".JPG") || up.endsWith(".JPEG")
    }

    private fun stemKey(dateKey: String, name: String): String =
        "$dateKey|${name.substringBeforeLast('.', name).uppercase()}"

    /** 将同日期同文件名的 JPEG + NEF 成对折叠为单格（JPEG 为主、NEF 挂在 pairedRaw），保持原顺序。 */
    fun stack(items: List<GalleryItem>): List<StackedGalleryItem> {
        if (items.isEmpty()) return emptyList()
        val rawByKey = LinkedHashMap<String, GalleryItem>()
        val jpegKeys = HashSet<String>()
        for (it in items) {
            val key = stemKey(it.dateKey, it.name)
            if (isRaw(it.name) && !rawByKey.containsKey(key)) rawByKey[key] = it
            if (isJpeg(it.name)) jpegKeys += key
        }
        val pairedKeys = rawByKey.keys.intersect(jpegKeys)
        if (pairedKeys.isEmpty()) return items.map { StackedGalleryItem(it) }

        val out = ArrayList<StackedGalleryItem>(items.size)
        val emittedRawFor = HashSet<String>()
        for (it in items) {
            val key = stemKey(it.dateKey, it.name)
            if (key in pairedKeys) {
                if (isJpeg(it.name)) {
                    val raw = if (emittedRawFor.add(key)) rawByKey[key] else null
                    out += StackedGalleryItem(primary = it, pairedRaw = raw)
                } else if (isRaw(it.name)) {
                    // 该 RAW 已被同组 JPEG 折叠吸收，不再单列一格
                } else {
                    out += StackedGalleryItem(it)
                }
            } else {
                out += StackedGalleryItem(it)
            }
        }
        return out
    }
}
