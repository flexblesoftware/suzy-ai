package com.suzy.ai.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.suzy.ai.data.SuzyCatalog
import com.suzy.ai.service.ScreenVisionBridge
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple

object ActiveUiStyleHolder {
    var skinId: String = "cyberpunk"
    var cornerRadiusDp: Int = 20
    var backdropPreset: String = "starfield"
}

@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val skin = SuzyCatalog.uiThemeSkins.firstOrNull { it.id == ActiveUiStyleHolder.skinId }
        ?: SuzyCatalog.uiThemeSkins.first()
    val isWatchingScreen by ScreenVisionBridge.isWatchingScreen.collectAsState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(skin.bgTop, skin.bgBottom, skin.bgTop)
                )
            )
    ) {
        if (ActiveUiStyleHolder.backdropPreset != "amoled" && skin.id != "amoled") {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    color = skin.primary.copy(alpha = 0.08f),
                    radius = w * 0.45f,
                    center = Offset(w * 0.2f, h * 0.25f)
                )
                drawCircle(
                    color = skin.secondary.copy(alpha = 0.07f),
                    radius = w * 0.4f,
                    center = Offset(w * 0.85f, h * 0.72f)
                )
            }
        }
        content()
        if (isWatchingScreen) {
            ScreenVisionNeonBorder()
        }
    }
}

@Composable
fun ScreenVisionNeonBorder() {
    val transition = rememberInfiniteTransition(label = "vision_neon_flow")
    val flowProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "neon_top_to_bottom_flow"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "neon_pulse"
    )

    val neonWaveColors = listOf(
        NeonCyan,
        Color(0xFF3B82F6),
        NeonPurple,
        NeonPink,
        Color(0xFF34D399),
        NeonCyan
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val wideStroke = 18.dp.toPx()
        val midStroke = 7.dp.toPx()
        val innerStroke = 3.dp.toPx()
        val radius = CornerRadius(26.dp.toPx(), 26.dp.toPx())

        // Vertical gradient translating smoothly from TOP to BOTTOM along all 4 edges (zero rotation!)
        val cycleSpan = h * 1.5f
        val offsetY = flowProgress * cycleSpan
        val verticalFlowBrush = Brush.verticalGradient(
            colors = neonWaveColors,
            startY = offsetY - cycleSpan,
            endY = offsetY,
            tileMode = TileMode.Repeated
        )

        // 1. Soft outer neon aura
        drawRoundRect(
            brush = verticalFlowBrush,
            topLeft = Offset(wideStroke / 2f, wideStroke / 2f),
            size = Size(w - wideStroke, h - wideStroke),
            cornerRadius = radius,
            alpha = 0.24f * glowPulse,
            style = Stroke(width = wideStroke)
        )
        // 2. Medium luminous edge glow
        drawRoundRect(
            brush = verticalFlowBrush,
            topLeft = Offset(midStroke / 2f, midStroke / 2f),
            size = Size(w - midStroke, h - midStroke),
            cornerRadius = radius,
            alpha = 0.52f * glowPulse,
            style = Stroke(width = midStroke)
        )
        // 3. Crisp neon border locked cleanly to all 4 screen edges
        drawRoundRect(
            brush = verticalFlowBrush,
            topLeft = Offset(innerStroke / 2f, innerStroke / 2f),
            size = Size(w - innerStroke, h - innerStroke),
            cornerRadius = radius,
            alpha = 0.96f * glowPulse,
            style = Stroke(width = innerStroke)
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ActiveUiStyleHolder.cornerRadiusDp.dp),
    accentBorder: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val skin = SuzyCatalog.uiThemeSkins.firstOrNull { it.id == ActiveUiStyleHolder.skinId }
        ?: SuzyCatalog.uiThemeSkins.first()

    val borderBrush = if (accentBorder != null) {
        Brush.linearGradient(listOf(accentBorder.copy(alpha = 0.78f), accentBorder.copy(alpha = 0.25f)))
    } else {
        Brush.linearGradient(listOf(skin.primary.copy(alpha = 0.26f), skin.secondary.copy(alpha = 0.14f)))
    }

    Box(
        modifier = modifier
            .background(
                color = Color(0xFF101326).copy(alpha = if (skin.id == "amoled") 0.88f else 0.72f),
                shape = shape
            )
            .border(width = 1.dp, brush = borderBrush, shape = shape),
        content = content
    )
}
