package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import me.rerere.rikkahub.data.datastore.DisplaySetting

/** ChatPage 提供的聊天背景 layer；由 Backdrop 的 layerBackdrop 捕获。 */
val LocalLayerBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * 气泡玻璃背景，使用 AndroidLiquidGlass 的 drawBackdrop。
 *
 * layerBackdrop 负责捕获整个聊天背景，drawBackdrop 按气泡的全局位置采样这块背景，
 * 所以滚动时跟随，lens 也真正折射页面背景，而不是折射一个固定截图。
 */
@Composable
fun LiquidGlassBubbleBackground(
    backdrop: Backdrop?,
    shape: Shape,
    tint: Color,
    setting: DisplaySetting,
    modifier: Modifier = Modifier,
) {
    if (backdrop == null) {
        Box(modifier = modifier.background(tint))
        return
    }
    Box(
        modifier = modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                colorControls(
                    saturation = setting.liquidGlassSaturation,
                    contrast = setting.liquidGlassContrast,
                )
                blur(radius = setting.liquidGlassBlurRadius.dp.toPx())
                lens(
                    refractionHeight = (setting.liquidGlassRefraction * 40f).dp.toPx(),
                    refractionAmount = (setting.liquidGlassCurve * 64f).dp.toPx(),
                    depthEffect = true,
                    chromaticAberration = setting.liquidGlassDispersion > 0.002f,
                )
            },
            highlight = {
                Highlight(
                    width = (0.35f + setting.liquidGlassEdge * 1.8f).dp,
                    alpha = setting.liquidGlassGlowIntensity.coerceIn(0f, 1f),
                    blurRadius = ((1f - setting.liquidGlassGlowSharpness / 30f).coerceIn(0f, 1f) * 2f + 0.5f).dp,
                )
            },
            shadow = null,
            onDrawSurface = {
                drawRect(tint)
            },
        ),
    )
}
