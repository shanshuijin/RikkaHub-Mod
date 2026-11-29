package me.rerere.rikkahub.ui.components.message

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.skydoves.cloudy.LiquidGlassDefaults
import com.skydoves.cloudy.LiquidGlassGlow
import com.skydoves.cloudy.Sky
import com.skydoves.cloudy.cloudy
import com.skydoves.cloudy.liquidGlass
import me.rerere.rikkahub.data.datastore.DisplaySetting

/** ChatPage 提供的背景快照；只在开启液态玻璃气泡时存在。 */
val LocalCloudySky = staticCompositionLocalOf<Sky?> { null }

/**
 * 把 Cloudy 的“背景采样 -> 边缘折射”组合成一个气泡背景层。
 *
 * 调用方需要把这个 Modifier 放在一个 matchParentSize 的透明 Box 上，
 * 文字内容画在它上面，这样折射只作用于背景，不会把文字一起扭曲。
 */
@Composable
fun Modifier.liquidGlassBubble(
    sky: Sky?,
    size: IntSize,
    shape: Shape,
    cornerRadius: Dp,
    tint: Color,
    setting: DisplaySetting,
): Modifier {
    if (sky == null || size.width <= 0 || size.height <= 0) return this
    val density = LocalDensity.current
    val blurRadius = with(density) { setting.liquidGlassBlurRadius.dp.roundToPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    return this
        .cloudy(
            sky = sky,
            radius = blurRadius,
            shape = shape,
        )
        .liquidGlass(
            lensCenter = Offset(size.width / 2f, size.height / 2f),
            lensSize = Size(size.width.toFloat(), size.height.toFloat()),
            cornerRadius = cornerPx,
            refraction = setting.liquidGlassRefraction,
            curve = setting.liquidGlassCurve,
            dispersion = setting.liquidGlassDispersion,
            saturation = setting.liquidGlassSaturation,
            contrast = setting.liquidGlassContrast,
            tint = tint,
            edge = setting.liquidGlassEdge,
            light = LiquidGlassDefaults.Light,
            glow = LiquidGlassGlow(
                intensity = setting.liquidGlassGlowIntensity,
                sharpness = setting.liquidGlassGlowSharpness,
            ),
        )
}
