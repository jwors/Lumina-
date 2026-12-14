package com.lumina.work

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 滤镜台手动调色参数（纯 JVM，无 Android 依赖）。
 * 所有参数默认 0（无改动），与 [EnhanceParams] / 3D LUT 可任意叠加，非破坏性渲染为 Work。
 */
data class ToneAdjustments(
    /** 曝光补偿（-1.5..+1.5 EV） */
    val exposure: Float = 0f,
    /** 对比度（-0.5..+0.5） */
    val contrast: Float = 0f,
    /** 高光（-1.0..+1.0，负值压高光、正值提亮高光） */
    val highlights: Float = 0f,
    /** 阴影（-1.0..+1.0，正值提暗部、负值压暗部） */
    val shadows: Float = 0f,
    /** 色温（-1.0..+1.0，负值冷调、正值暖调） */
    val warmth: Float = 0f,
    /** 饱和度（-1.0..+1.0） */
    val saturation: Float = 0f,
    /** 锐化（0..1.0） */
    val sharpen: Float = 0f,
) {
    fun clamped(): ToneAdjustments = ToneAdjustments(
        exposure = exposure.coerceIn(-1.5f, 1.5f),
        contrast = contrast.coerceIn(-0.5f, 0.5f),
        highlights = highlights.coerceIn(-1f, 1f),
        shadows = shadows.coerceIn(-1f, 1f),
        warmth = warmth.coerceIn(-1f, 1f),
        saturation = saturation.coerceIn(-1f, 1f),
        sharpen = sharpen.coerceIn(0f, 1f),
    )

    val hasColorAdjust: Boolean
        get() = abs(exposure) > EPS ||
            abs(contrast) > EPS ||
            abs(highlights) > EPS ||
            abs(shadows) > EPS ||
            abs(warmth) > EPS ||
            abs(saturation) > EPS

    val hasSharpen: Boolean
        get() = sharpen > EPS

    val isIdentity: Boolean
        get() = !hasColorAdjust && !hasSharpen

    fun valueOf(param: ToneParam): Float = when (param) {
        ToneParam.EXPOSURE -> exposure
        ToneParam.CONTRAST -> contrast
        ToneParam.HIGHLIGHTS -> highlights
        ToneParam.SHADOWS -> shadows
        ToneParam.WARMTH -> warmth
        ToneParam.SATURATION -> saturation
        ToneParam.SHARPEN -> sharpen
    }

    fun withValue(param: ToneParam, value: Float): ToneAdjustments = when (param) {
        ToneParam.EXPOSURE -> copy(exposure = value)
        ToneParam.CONTRAST -> copy(contrast = value)
        ToneParam.HIGHLIGHTS -> copy(highlights = value)
        ToneParam.SHADOWS -> copy(shadows = value)
        ToneParam.WARMTH -> copy(warmth = value)
        ToneParam.SATURATION -> copy(saturation = value)
        ToneParam.SHARPEN -> copy(sharpen = value)
    }.clamped()

    fun isModified(param: ToneParam): Boolean = abs(valueOf(param)) > EPS

    fun summary(): String {
        val parts = ArrayList<String>(4)
        if (abs(exposure) > EPS) parts += "曝光${formatSigned(exposure, 1)}"
        if (abs(contrast) > EPS) parts += "对比${formatPercent(contrast * 2f)}"
        if (abs(highlights) > EPS) parts += "高光${formatPercent(highlights)}"
        if (abs(shadows) > EPS) parts += "阴影${formatPercent(shadows)}"
        if (abs(warmth) > EPS) parts += "色温${formatPercent(warmth)}"
        if (abs(saturation) > EPS) parts += "饱和${formatPercent(saturation)}"
        if (sharpen > EPS) parts += "锐化${(sharpen * 100).roundToInt()}"
        return parts.take(3).joinToString(" · ")
    }

    companion object {
        private const val EPS = 0.005f
        val IDENTITY = ToneAdjustments()

        private fun formatSigned(v: Float, decimals: Int): String {
            val sign = if (v > 0f) "+" else ""
            return "$sign${String.format(java.util.Locale.US, "%.${decimals}f", v)}"
        }

        private fun formatPercent(v: Float): String {
            val n = (v * 100f).roundToInt()
            return if (n > 0) "+$n" else "$n"
        }
    }
}

enum class ToneParam(
    val label: String,
    val min: Float,
    val max: Float,
) {
    EXPOSURE("曝光", -1.5f, 1.5f),
    CONTRAST("对比", -0.5f, 0.5f),
    HIGHLIGHTS("高光", -1f, 1f),
    SHADOWS("阴影", -1f, 1f),
    WARMTH("色温", -1f, 1f),
    SATURATION("饱和", -1f, 1f),
    SHARPEN("锐化", 0f, 1f);

    fun formatValue(v: Float): String = when (this) {
        EXPOSURE -> {
            val s = if (v > 0.005f) "+" else ""
            "$s${String.format(java.util.Locale.US, "%.2f", v)}"
        }
        CONTRAST -> {
            val n = (v * 200f).roundToInt()
            if (n > 0) "+$n" else "$n"
        }
        SHARPEN -> "${(v * 100f).roundToInt()}"
        else -> {
            val n = (v * 100f).roundToInt()
            if (n > 0) "+$n" else "$n"
        }
    }
}

/**
 * 滤镜台完整可复用配方（可单张保存，也可批量应用到多选照片）。
 * 批量应用时，若 [enhanceEnabled] 为 true，会为每张照片独立分析其自身直方图。
 */
data class StudioRecipe(
    val selection: FilterSelection? = null,
    val enhanceEnabled: Boolean = false,
    val enhanceStrength: Float = 0.85f,
    val tone: ToneAdjustments = ToneAdjustments.IDENTITY,
) {
    val isEmpty: Boolean
        get() = selection == null && !enhanceEnabled && tone.isIdentity

    fun summary(): String = buildList {
        if (enhanceEnabled) add("智能增强 ${(enhanceStrength * 100).roundToInt()}%")
        if (!tone.isIdentity) add("调色(${tone.summary()})")
        if (selection != null) add("${selection.entry.name} ${selection.percent}%")
    }.joinToString(" + ")
}
