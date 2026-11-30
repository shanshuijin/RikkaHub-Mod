package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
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
 * 关键性能点：drawBackdrop 的 shape/effects/highlight/onDrawSurface 都是函数，
 * 如果每次重组都新建 lambda，Backdrop 会判定配置变化并重新录制背景 + 重跑 shader。
 * 这里全部 remember，抽屉/导航动画期间不会把所有气泡的玻璃层重新录一遍。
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

    val refractionHeight = (setting.liquidGlassRefraction * 40f).dp
    val refractionAmount = (setting.liquidGlassCurve * 64f).dp
    val chromaticAberration = setting.liquidGlassDispersion > 0.002f
    val blurRadius = setting.liquidGlassBlurRadius.dp
    val saturation = setting.liquidGlassSaturation
    val contrast = setting.liquidGlassContrast
    val highlightWidth = (0.35f + setting.liquidGlassEdge * 1.8f).dp
    val highlightAlpha = setting.liquidGlassGlowIntensity.coerceIn(0f, 1f)
    val highlightBlur = ((1f - setting.liquidGlassGlowSharpness / 30f).coerceIn(0f, 1f) * 2f + 0.5f).dp

    val effects: BackdropEffectScope.() -> Unit = remember(
        saturation, contrast, blurRadius, refractionHeight, refractionAmount, chromaticAberration,
    ) {
        {
            colorControls(saturation = saturation, contrast = contrast)
            blur(radius = blurRadius.toPx())
            lens(
                refractionHeight = refractionHeight.toPx(),
                refractionAmount = refractionAmount.toPx(),
                depthEffect = true,
                chromaticAberration = chromaticAberration,
            )
        }
    }
    val shapeProvider: () -> Shape = remember(shape) { { shape } }
    val highlightProvider: () -> Highlight = remember(highlightWidth, highlightAlpha, highlightBlur) {
        { Highlight(width = highlightWidth, alpha = highlightAlpha, blurRadius = highlightBlur) }
    }
    val onDrawSurface: DrawScope.() -> Unit = remember(tint) { { drawRect(tint) } }

    val glassModifier = remember(backdrop, effects, shapeProvider, highlightProvider, onDrawSurface) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = shapeProvider,
            effects = effects,
            highlight = highlightProvider,
            shadow = null,
            onDrawSurface = onDrawSurface,
        )
    }

    Box(modifier = modifier.then(glassModifier))
}
