package com.suzy.ai.ui.components

import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.systemBarsPadding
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
import androidx.compose.ui.platform.LocalContext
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
    val context = LocalContext.current
    val skin = SuzyCatalog.uiThemeSkins.firstOrNull { it.id == ActiveUiStyleHolder.skinId }
        ?: SuzyCatalog.uiThemeSkins.first()
    val isWatchingScreen by ScreenVisionBridge.isWatchingScreen.collectAsState()
    val hasSystemOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            content()
        }
        // Only draw in-app fallback border when system-wide overlay permission is NOT granted (prevents double borders!)
        if (isWatchingScreen && !hasSystemOverlay) {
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
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "neon_top_to_bottom_flow"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.86f,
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
        val cycleSpan = h * 1.4f
        val offsetY = flowProgress * cycleSpan
        val verticalFlowBrush = Brush.verticalGradient(
            colors = neonWaveColors,
            startY = offsetY - cycleSpan,
            endY = offsetY,
            tileMode = TileMode.Repeated
        )

        val radius = CornerRadius(24.dp.toPx(), 24.dp.toPx())
        val strokes = listOf(16.dp.toPx() to 0.22f, 8.dp.toPx() to 0.48f, 3.dp.toPx() to 0.95f)
        for ((strokePx, baseAlpha) in strokes) {
            drawRoundRect(
                brush = verticalFlowBrush,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(w - strokePx, h - strokePx),
                cornerRadius = radius,
                alpha = baseAlpha * glowPulse,
                style = Stroke(width = strokePx)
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
