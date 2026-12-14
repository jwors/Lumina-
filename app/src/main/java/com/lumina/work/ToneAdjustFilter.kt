package com.lumina.work

import android.opengl.GLES20
import jp.co.cyberagent.android.gpuimage.filter.GPUImageFilter

/**
 * 手动调色单通道 GPUImage 着色器：曝光 → 阴影/高光 → 对比度 → 色温 → 饱和度。
 * 锐化由 [jp.co.cyberagent.android.gpuimage.filter.GPUImageSharpenFilter] 串在 LUT 之后执行，
 * 避免色彩拉伸放大锐化白边。
 */
class ToneAdjustFilter(
    tone: ToneAdjustments,
) : GPUImageFilter(NO_FILTER_VERTEX_SHADER, FRAGMENT_SHADER) {

    private val t = tone.clamped()

    override fun onInitialized() {
        super.onInitialized()
        setUniform("uExposure", t.exposure)
        setUniform("uContrast", t.contrast)
        setUniform("uHighlights", t.highlights)
        setUniform("uShadows", t.shadows)
        setUniform("uWarmth", t.warmth)
        setUniform("uSaturation", t.saturation)
    }

    private fun setUniform(name: String, value: Float) {
        val loc = GLES20.glGetUniformLocation(getProgram(), name)
        if (loc >= 0) setFloat(loc, value)
    }

    companion object {
        private val FRAGMENT_SHADER = """
precision mediump float;
varying highp vec2 textureCoordinate;
uniform sampler2D inputImageTexture;

uniform float uExposure;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uWarmth;
uniform float uSaturation;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec4 src = texture2D(inputImageTexture, textureCoordinate);
    vec3 c = src.rgb;

    // 1. 曝光补偿（EV）
    c = clamp(c * exp2(uExposure), 0.0, 1.0);

    // 2. 阴影 & 高光（亮度平滑权重）
    float y = dot(c, LUMA);
    float shadowMask = (1.0 - smoothstep(0.0, 0.55, y)) * smoothstep(0.0, 0.04, y);
    float highlightMask = smoothstep(0.48, 1.0, y);
    float toneScale = 1.0 + uShadows * shadowMask * 0.65 + uHighlights * highlightMask * 0.45;
    c = clamp(c * toneScale, 0.0, 1.0);

    // 3. 对比度（以中灰 0.5 为中心）
    float contrastFactor = 1.0 + uContrast;
    c = clamp((c - 0.5) * contrastFactor + 0.5, 0.0, 1.0);

    // 4. 色温（暖偏橙黄、冷偏青蓝，保持整体亮度均衡）
    vec3 warmShift = vec3(1.0 + uWarmth * 0.16, 1.0 + uWarmth * 0.04, 1.0 - uWarmth * 0.16);
    c = clamp(c * warmShift, 0.0, 1.0);

    // 5. 饱和度
    float y2 = dot(c, LUMA);
    c = clamp(mix(vec3(y2), c, 1.0 + uSaturation), 0.0, 1.0);

    gl_FragColor = vec4(c, src.a);
}
""".trimIndent()
    }
}
