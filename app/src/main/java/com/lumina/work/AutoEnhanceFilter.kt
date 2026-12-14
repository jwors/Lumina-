package com.lumina.work

import android.graphics.Bitmap
import android.opengl.GLES20
import jp.co.cyberagent.android.gpuimage.filter.GPUImageFilter

/**
 * 本地离线「智能增强」单通道 GPUImage 着色器：
 * 在 [Lut3DFilter] 之前串联执行，按 色阶去雾 → 曝光 → 阴影/高光 → S 对比度 → 自然鲜艳度 的顺序运算，
 * 末段按 `uStrength` 与原图线性混合。
 */
class AutoEnhanceFilter(
    private val params: EnhanceParams,
    strength: Float = 1f,
) : GPUImageFilter(NO_FILTER_VERTEX_SHADER, FRAGMENT_SHADER) {

    private val strength: Float = strength.coerceIn(0f, 1f)

    override fun onInitialized() {
        super.onInitialized()
        setUniform("uBlackPoint", params.blackPoint)
        setUniform("uWhitePoint", params.whitePoint)
        setUniform("uExposure", params.exposure)
        setUniform("uShadows", params.shadows)
        setUniform("uHighlights", params.highlights)
        setUniform("uContrast", params.contrast)
        setUniform("uVibrance", params.vibrance)
        setUniform("uStrength", strength)
    }

    private fun setUniform(name: String, value: Float) {
        val loc = GLES20.glGetUniformLocation(getProgram(), name)
        if (loc >= 0) setFloat(loc, value)
    }

    companion object {
        /** Android 侧快捷入口：从已解码的 Bitmap 抽样像素并调用纯 JVM [AutoEnhance.analyze]。 */
        fun analyzeBitmap(bitmap: Bitmap): EnhanceParams {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return EnhanceParams.IDENTITY
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            return AutoEnhance.analyze(pixels)
        }

        private val FRAGMENT_SHADER = """
precision mediump float;
varying highp vec2 textureCoordinate;
uniform sampler2D inputImageTexture;

uniform float uBlackPoint;
uniform float uWhitePoint;
uniform float uExposure;
uniform float uShadows;
uniform float uHighlights;
uniform float uContrast;
uniform float uVibrance;
uniform float uStrength;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec4 src = texture2D(inputImageTexture, textureCoordinate);
    vec3 c = src.rgb;

    // 1. 色阶去雾（柔和黑/白点拉伸）
    float span = max(0.05, uWhitePoint - uBlackPoint);
    c = clamp((c - uBlackPoint) / span, 0.0, 1.0);

    // 2. 曝光补偿（EV）
    c = clamp(c * exp2(uExposure), 0.0, 1.0);

    // 3. 阴影提亮 & 高光压回（平滑亮度权重，不破坏纯黑/纯白）
    float y = dot(c, LUMA);
    float shadowMask = (1.0 - smoothstep(0.0, 0.55, y)) * smoothstep(0.0, 0.06, y);
    float highlightMask = smoothstep(0.55, 1.0, y);
    float toneScale = 1.0 + uShadows * shadowMask * 0.95 + uHighlights * highlightMask * 0.75;
    c = clamp(c * toneScale, 0.0, 1.0);

    // 4. 柔和 S 曲线对比度
    vec3 sCurve = c * c * (3.0 - 2.0 * c);
    float contrastAmt = clamp((uContrast - 1.0) * 1.4, -0.3, 0.45);
    c = clamp(mix(c, sCurve, contrastAmt), 0.0, 1.0);

    // 5. 自然鲜艳度（低饱和色增益大，高饱和与暖肤色受保护）
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float sat = (maxC > 0.001) ? ((maxC - minC) / maxC) : 0.0;
    float skinProtect = 1.0 - 0.35 * smoothstep(0.0, 0.4, c.r - c.b) * smoothstep(0.0, 0.3, c.r - c.g);
    float vibGain = uVibrance * (1.0 - sat) * skinProtect;
    float y2 = dot(c, LUMA);
    c = clamp(mix(vec3(y2), c, 1.0 + vibGain), 0.0, 1.0);

    gl_FragColor = vec4(mix(src.rgb, c, uStrength), src.a);
}
""".trimIndent()
    }
}
