package app.nexus.messenger

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.dp

fun Modifier.glassLighting(): Modifier = if (Build.VERSION.SDK_INT < 33) this else drawWithCache {
    val shader = RuntimeShader("""
        uniform float2 resolution;
        half4 main(float2 p) {
            float2 uv = p / max(resolution, float2(1.0));
            float top = exp(-uv.y * 16.0);
            float glow = exp(-length((uv-float2(0.22,0.05))*float2(2.0,1.0))*5.0);
            float alpha = clamp(top*0.09 + glow*0.12,0.0,0.22);
            return half4(0.65*alpha,0.85*alpha,alpha,alpha);
        }
    """.trimIndent())
    shader.setFloatUniform("resolution", size.width, size.height)
    val brush = ShaderBrush(shader)
    val radius = CornerRadius(24.dp.toPx())
    onDrawBehind { drawRoundRect(brush, cornerRadius = radius) }
}
