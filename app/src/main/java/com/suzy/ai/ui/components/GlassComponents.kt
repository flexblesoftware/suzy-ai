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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
    val transition = rememberInfiniteTransition(label = "vision_neon_border")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "neon_sweep_angle"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "neon_pulse"
    )

    val rainbowColors = listOf(
        NeonCyan,
        NeonPurple,
        NeonPink,
        Color(0xFF34D399),
        Color(0xFFF59E0B),
        NeonCyan
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val center = Offset(w / 2f, h / 2f)
        val outerStroke = 14.dp.toPx()
        val innerStroke = 3.5.dp.toPx()
        val radius = CornerRadius(24.dp.toPx(), 24.dp.toPx())

        rotate(rotation, pivot = center) {
            val sweep = Brush.sweepGradient(rainbowColors, center = center)
            drawRoundRect(
                brush = sweep,
                topLeft = Offset(outerStroke / 2f, outerStroke / 2f),
                size = Size(w - outerStroke, h - outerStroke),
                cornerRadius = radius,
                alpha = 0.36f * glowPulse,
                style = Stroke(width = outerStroke)
            )
            drawRoundRect(
                brush = sweep,
                topLeft = Offset(innerStroke / 2f, innerStroke / 2f),
                size = Size(w - innerStroke, h - innerStroke),
                cornerRadius = radius,
                alpha = 0.95f * glowPulse,
                style = Stroke(width = innerStroke)
            )
        }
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
