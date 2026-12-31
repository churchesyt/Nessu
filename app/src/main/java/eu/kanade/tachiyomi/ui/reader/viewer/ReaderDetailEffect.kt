package eu.kanade.tachiyomi.ui.reader.viewer

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.view.View
import androidx.annotation.RequiresApi
import exh.log.xLogE

// KMK -->
@RequiresApi(33)
internal fun View.setReaderDetailEffect(gamma: Int, sharpness: Int) {
    if (gamma == 100 && sharpness == 0) {
        setRenderEffect(null)
        return
    }
    try {
        val shader = RuntimeShader(DETAIL_SHADER).apply {
            setFloatUniform("gammaPower", 100f / gamma)
            setFloatUniform("sharpness", sharpness / 200f)
        }
        setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "page"))
    } catch (e: IllegalArgumentException) {
        xLogE("Could not apply the reader detail shader", e)
        setRenderEffect(null)
    }
}

private const val DETAIL_SHADER = """
    uniform shader page;
    uniform float gammaPower;
    uniform float sharpness;

    half4 main(float2 position) {
        float4 pixel = page.eval(position);
        if (pixel.a <= 0.0) return half4(pixel);
        float3 color = pixel.rgb / pixel.a;
        if (sharpness > 0.0) {
            float4 neighbors =
                page.eval(position + float2(-1.0, 0.0)) +
                page.eval(position + float2(1.0, 0.0)) +
                page.eval(position + float2(0.0, -1.0)) +
                page.eval(position + float2(0.0, 1.0));
            if (neighbors.a > 0.0) {
                color += sharpness * (color - neighbors.rgb / neighbors.a);
            }
        }
        color = pow(clamp(color, 0.0, 1.0), float3(gammaPower));
        return half4(color * pixel.a, pixel.a);
    }
"""
// KMK <--
