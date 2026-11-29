package me.rerere.rikkahub.ui.components.message

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.skydoves.cloudy.liquidGlass
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import me.rerere.rikkahub.data.datastore.DisplaySetting

/** ChatPage 提供的聊天背景采样状态。 */
val LocalLiquidGlassHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * 气泡背景：Haze 负责按气泡位置实时采样背后背景，Cloudy 只负责边缘折射/色散/高光。
 *
 * Haze 的采样是按节点全局位置计算的，所以滚动时不会出现“固定截一块背景”的残影；
 * Cloudy 的 liquidGlass 作用在这层已经模糊的背景上，文字则画在它上面。
 */
@Composable
fun Modifier.liquidGlassBubble(
    hazeState: HazeState?,
    size: IntSize,
    shape: Shape,
    cornerRadius: Dp,
    tint: Color,
    setting: DisplaySetting,
): Modifier {
    if (hazeState == null || size.width <= 0 || size.height <= 0) return this
    val density = LocalDensity.current
    val blurRadius = setting.liquidGlassBlurRadius.dp
    val cornerPx = with(density) { cornerRadius.toPx() }
    val blurStyle = remember(blurRadius) {
        HazeBlurStyle { blurRadius(blurRadius) }
    }
    return this
        .clip(shape)
        .hazeBlur(
            input = HazeInput.Sources(hazeState),
            style = blurStyle,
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
