package com.lumina.work

import java.io.File

/**
 * 用户 .cube 的磁盘侧契约（纯 JVM，可直测）：
 * - 文件落在 `<filesDir>/luts/`；
 * - 先解析校验，再落盘；解析失败不产生文件；
 * - 重名自动加 `_1`/`_2`，不覆盖已有 LUT；
 * - 删除只允许 `luts/` 子树，防路径穿越。
 *
 * DB 行（`LutLibraryEntity`）由调用方写入；本类只负责文件与校验。
 */
object LutLibrary {

    const val DIR = "luts"
    private const val MAX_BYTES = 32L * 1024 * 1024
    private const val MAX_NAME = 64

    data class Stored(
        val name: String,
        val relPath: String,
        val sizeBytes: Long,
        val lattice: Int,
    )

    sealed interface ImportResult {
        data class Ok(val stored: Stored) : ImportResult
        data class Invalid(val reason: String) : ImportResult
    }

    /** [displayName] 可带 .cube；[bytes] 为原文件内容。 */
    fun import(root: File, displayName: String, bytes: ByteArray): ImportResult {
        if (bytes.isEmpty()) return ImportResult.Invalid("文件为空")
        if (bytes.size > MAX_BYTES) return ImportResult.Invalid("文件过大（>32MB）")
        val text = runCatching { bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF") }
            .getOrElse { return ImportResult.Invalid("不是 UTF-8 文本") }
        val lut = runCatching { CubeParser.parse(text) }
            .getOrElse { e -> return ImportResult.Invalid(e.message ?: "LUT 解析失败") }

        val base = sanitize(displayName)
        val dir = File(root, DIR)
        if (!dir.exists() && !dir.mkdirs()) return ImportResult.Invalid("无法创建 LUT 目录")
        var name = base
        var file = File(dir, "$name.cube")
        var n = 1
        while (file.exists()) {
            name = "${base}_$n"
            file = File(dir, "$name.cube")
            n++
        }
        return runCatching {
            file.writeBytes(bytes)
            ImportResult.Ok(
                Stored(
                    name = name,
                    relPath = "$DIR/$name.cube",
                    sizeBytes = bytes.size.toLong(),
                    lattice = lut.size,
                ),
            )
        }.getOrElse {
            file.delete()
            ImportResult.Invalid("写入失败：${it.message}")
        }
    }

    /** 只删 `luts/` 下、且确实存在的文件；返回是否删掉了文件。 */
    fun delete(root: File, relPath: String): Boolean {
        val normalized = relPath.replace('\\', '/')
        if (!normalized.startsWith("$DIR/") || normalized.contains("..")) return false
        val file = File(root, normalized)
        val canonicalRoot = File(root, DIR).canonicalFile
        val canonicalFile = runCatching { file.canonicalFile }.getOrNull() ?: return false
        if (!canonicalFile.path.startsWith(canonicalRoot.path + File.separator)) return false
        return canonicalFile.isFile && canonicalFile.delete()
    }

    /** SAF 显示名 → 安全 LUT 名：去扩展、去路径、限长、空则 imported。 */
    fun sanitize(displayName: String): String {
        val noExt = displayName.substringBeforeLast('.', displayName)
        val cleaned = noExt
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
            .trimStart('.')
            .take(MAX_NAME)
        return cleaned.ifBlank { "imported" }
    }
}
