package com.lumina.work

import android.graphics.Bitmap
import android.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 拍摄参数摘要（纯 Kotlin，便于查看器信息浮层展示与 JVM 单测）。
 */
data class PhotoExifSummary(
    val camera: String = "",
    val focalLength: String = "",
    val aperture: String = "",
    val shutter: String = "",
    val iso: String = "",
    val dateTime: String = "",
    val dimensions: String = "",
    val fileSizeBytes: Long = 0L,
) {
    /** 紧凑曝光行，例如："35mm · f/4.0 · 1/500s · ISO 400" */
    fun exposureLine(): String = listOf(focalLength, aperture, shutter, iso)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
}

/**
 * 纯 JVM 亮度直方图与 EXIF 格式化工具。
 */
object PhotoMetaFormat {

    /** 计算归一化 Rec.709 亮度直方图（每个 bin 在 0f..1f）。 */
    fun lumaHistogram(argb: IntArray, bins: Int = 64): FloatArray {
        val n = bins.coerceIn(8, 256)
        val out = FloatArray(n)
        if (argb.isEmpty()) return out
        val counts = IntArray(n)
        val stride = max(1, argb.size / 16384)
        var i = 0
        while (i < argb.size) {
            val p = argb[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luma = ((2126 * r + 7152 * g + 722 * b) / 10000).coerceIn(0, 255)
            val idx = (luma * n / 256).coerceIn(0, n - 1)
            counts[idx]++
            i += stride
        }
        val peak = counts.maxOrNull() ?: 0
        if (peak <= 0) return out
        for (b in 0 until n) out[b] = counts[b].toFloat() / peak.toFloat()
        return out
    }

    /** 格式化快门秒数：0.002 → "1/500s"，0.5 → "1/2s"，2.0 → "2.0s"。 */
    fun formatShutter(seconds: Double?): String {
        if (seconds == null || seconds <= 0.0 || !seconds.isFinite()) return ""
        return if (seconds < 0.75) {
            val denom = (1.0 / seconds).roundToInt().coerceAtLeast(1)
            "1/${denom}s"
        } else if (seconds < 10.0) {
            String.format(java.util.Locale.US, "%.1fs", seconds)
        } else {
            "${seconds.roundToInt()}s"
        }
    }

    fun formatAperture(fNumber: Double?): String {
        if (fNumber == null || fNumber <= 0.0 || !fNumber.isFinite()) return ""
        return String.format(java.util.Locale.US, "f/%.1f", fNumber)
    }

    fun formatFocal(mm: Double?): String {
        if (mm == null || mm <= 0.0 || !mm.isFinite()) return ""
        return "${mm.roundToInt()}mm"
    }

    /** 解析 EXIF 分数串（如 "350/10" 或 "35.0"）为 Double。 */
    fun parseRational(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        if (s.contains('/')) {
            val parts = s.split('/')
            if (parts.size == 2) {
                val num = parts[0].toDoubleOrNull() ?: return null
                val den = parts[1].toDoubleOrNull() ?: return null
                return if (den != 0.0) num / den else null
            }
        }
        return s.toDoubleOrNull()
    }
}

/**
 * Android 侧 EXIF 读写工具：
 * - [copyToWork]：将 Master 的拍摄时间/机身/曝光/GPS 等关键 EXIF 写入渲染后的 Work JPEG，
 *   并强制 Orientation=NORMAL（因为渲染像素已旋转回正）。
 * - [readSummary]：读取本地文件的拍摄参数摘要，供查看器信息浮层展示。
 */
object ExifMetadata {

    private val COPY_TAGS = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        "ISOSpeedRatings",
        "PhotographicSensitivity",
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
    )

    /** 尽力把原片 EXIF 拷入成片 JPEG；任何解析/写入异常静默兜底，绝不阻塞出片。 */
    fun copyToWork(srcMaster: File, dstWork: File) {
        runCatching {
            if (!srcMaster.isFile || !dstWork.isFile) return
            val srcExif = ExifInterface(srcMaster.absolutePath)
            val dstExif = ExifInterface(dstWork.absolutePath)
            for (tag in COPY_TAGS) {
                val value = srcExif.getAttribute(tag)
                if (!value.isNullOrBlank()) dstExif.setAttribute(tag, value)
            }
            dstExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "Z·Lumina")
            dstExif.saveAttributes()
        }
    }

    fun readSummary(file: File): PhotoExifSummary {
        if (!file.isFile) return PhotoExifSummary()
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
            val camera = when {
                model.isBlank() -> make
                make.isNotBlank() && !model.startsWith(make, ignoreCase = true) -> "$make $model"
                else -> model
            }
            val focal = PhotoMetaFormat.formatFocal(
                PhotoMetaFormat.parseRational(exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)),
            )
            val aperture = PhotoMetaFormat.formatAperture(
                PhotoMetaFormat.parseRational(exif.getAttribute(ExifInterface.TAG_F_NUMBER)),
            )
            val shutter = PhotoMetaFormat.formatShutter(
                PhotoMetaFormat.parseRational(exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)),
            )
            val isoRaw = (exif.getAttribute("ISOSpeedRatings")
                ?: exif.getAttribute("PhotographicSensitivity"))
                ?.trim()?.takeIf { it.isNotBlank() }
            val iso = if (isoRaw != null) "ISO $isoRaw" else ""
            val dt = (exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME))?.trim().orEmpty()
            val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            val dims = if (w > 0 && h > 0) "$w × $h" else ""
            PhotoExifSummary(
                camera = camera,
                focalLength = focal,
                aperture = aperture,
                shutter = shutter,
                iso = iso,
                dateTime = dt,
                dimensions = dims,
                fileSizeBytes = file.length(),
            )
        }.getOrDefault(PhotoExifSummary(fileSizeBytes = file.length()))
    }

    fun bitmapHistogram(bitmap: Bitmap, bins: Int = 64): FloatArray {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return FloatArray(bins)
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        return PhotoMetaFormat.lumaHistogram(px, bins)
    }
}
