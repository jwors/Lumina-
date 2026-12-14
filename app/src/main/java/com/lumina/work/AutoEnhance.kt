package com.lumina.work

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 本地离线「智能增强」分析参数（纯 JVM，无 Android 依赖）。
 *
 * 数值设计原则（户外徒步 / 尼康 Z30 实拍）：
 * - 克制自然：绝不拉爆高光、不把暗部抬成灰雾、不把日落/肤色洗白；
 * - 所有字段都有安全边界，且可乘以 strength(0..1) 连续混合回原图。
 */
data class EnhanceParams(
    /** 暗场黑点裁切（0..0.12）：去除山谷薄雾/发灰暗部。 */
    val blackPoint: Float = 0f,
    /** 高光白点拉伸（0.88..1.0）：补足欠曝画面的通透度。 */
    val whitePoint: Float = 1f,
    /** 曝光补偿（-0.35..+0.45 EV）：向自然中灰微调。 */
    val exposure: Float = 0f,
    /** 阴影提亮（0..0.38）：救回逆光树林/山脊暗部细节。 */
    val shadows: Float = 0f,
    /** 高光压回（-0.30..0）：保护亮云/雪顶不过曝。 */
    val highlights: Float = 0f,
    /** S 曲线对比度（0.96..1.18）：平淡阴天增立体感。 */
    val contrast: Float = 1f,
    /** 自然饱和度/鲜艳度（0..0.32）：优先提低饱和色，保护已有高饱和与肤色。 */
    val vibrance: Float = 0f,
) {
    val isIdentity: Boolean
        get() = blackPoint <= 0.001f &&
            whitePoint >= 0.999f &&
            abs(exposure) <= 0.005f &&
            shadows <= 0.005f &&
            highlights >= -0.005f &&
            abs(contrast - 1f) <= 0.005f &&
            vibrance <= 0.005f

    /** 面向用户的中文摘要，让用户知道这次增强具体做了什么。 */
    fun summary(): String {
        val tags = ArrayList<String>(4)
        if (exposure > 0.08f) tags += "提亮曝光"
        else if (exposure < -0.08f) tags += "压低曝光"
        if (shadows > 0.07f) tags += "提暗部"
        if (highlights < -0.06f) tags += "保高光"
        if (blackPoint > 0.025f || contrast > 1.05f) tags += "通透对比"
        if (vibrance > 0.08f) tags += "自然鲜艳"
        return if (tags.isEmpty()) "画面均衡 · 轻微润色" else tags.take(3).joinToString(" · ")
    }

    companion object {
        val IDENTITY = EnhanceParams()
    }
}

/**
 * 纯 JVM 离线直方图与色彩分析器：
 * 采样 ARGB 像素 → 256 级 Rec.709 亮度直方图 + 平均饱和度 → 推算 [EnhanceParams]。
 */
object AutoEnhance {

    /**
     * 分析 ARGB 像素数组（可为任意尺寸，自动按步长抽样到 ~16K 像素内，保证毫秒级耗时）。
     */
    fun analyze(argb: IntArray): EnhanceParams {
        if (argb.isEmpty()) return EnhanceParams.IDENTITY

        val hist = IntArray(256)
        val stride = max(1, argb.size / 16384)
        var count = 0
        var satSum = 0.0
        var satCount = 0
        var shadowCount = 0
        var highlightCount = 0

        var i = 0
        while (i < argb.size) {
            val p = argb[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            // Rec.709 亮度（定点近似，0..255）
            val luma = ((2126 * r + 7152 * g + 722 * b) / 10000).coerceIn(0, 255)
            hist[luma]++
            if (luma < 64) shadowCount++
            if (luma > 218) highlightCount++

            val maxC = max(r, max(g, b))
            if (maxC >= 20) {
                val minC = min(r, min(g, b))
                satSum += (maxC - minC).toDouble() / maxC.toDouble()
                satCount++
            }
            count++
            i += stride
        }
        if (count == 0) return EnhanceParams.IDENTITY

        val p02 = percentile(hist, count, 0.02) / 255f
        val p50 = percentile(hist, count, 0.50) / 255f
        val p98 = percentile(hist, count, 0.98) / 255f
        val span = (p98 - p02).coerceAtLeast(0.01f)
        val shadowFrac = shadowCount.toFloat() / count
        val highlightFrac = highlightCount.toFloat() / count
        val meanSat = if (satCount > 0) (satSum / satCount).toFloat() else 0.3f

        // 1. 黑/白点温和去雾拉伸（保留 2% 边缘避免死黑死白）
        val blackPoint = ((p02 - 0.025f) * 0.65f).coerceIn(0f, 0.11f)
        val whitePoint = (1f - (0.975f - p98) * 0.55f).coerceIn(0.88f, 1f)

        // 2. 曝光微调：目标中灰 ~0.46，亮高光占比高时收敛提亮幅度防止云层过曝
        val targetMid = 0.46f
        val rawEv = (targetMid - p50) * 1.15f
        val highlightGuard = if (rawEv > 0f) (1f - highlightFrac * 1.8f).coerceIn(0.25f, 1f) else 1f
        val exposure = (rawEv * highlightGuard).coerceIn(-0.32f, 0.42f)

        // 3. 阴影提亮：暗部占比高（如逆光林道/剪影）时温和拉起暗部细节
        val shadows = ((shadowFrac - 0.18f) * 0.65f).coerceIn(0f, 0.34f)

        // 4. 高光压回：高光占比高（亮云/雪山）时压回高光保纹理
        val highlights = (-(highlightFrac - 0.10f) * 0.70f).coerceIn(-0.28f, 0f)

        // 5. 对比度：直方图跨度偏窄（阴天/平光）时轻微加 S 曲线对比
        val contrast = when {
            span < 0.78f -> (1.03f + (0.78f - span) * 0.25f).coerceIn(1.03f, 1.16f)
            else -> 1.03f
        }

        // 6. 自然鲜艳度：低饱和灰蒙蒙时给足活力，本身已鲜艳则克制
        val vibrance = ((0.44f - meanSat) * 0.80f).coerceIn(0.04f, 0.30f)

        return EnhanceParams(
            blackPoint = blackPoint,
            whitePoint = whitePoint,
            exposure = exposure,
            shadows = shadows,
            highlights = highlights,
            contrast = contrast,
            vibrance = vibrance,
        )
    }

    private fun percentile(hist: IntArray, total: Int, fraction: Double): Int {
        val target = (total * fraction).toInt().coerceIn(0, total - 1)
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc > target) return v
        }
        return 255
    }
}
