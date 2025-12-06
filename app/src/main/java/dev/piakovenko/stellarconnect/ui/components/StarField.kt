package dev.piakovenko.stellarconnect.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import dev.piakovenko.stellarconnect.R
import dev.piakovenko.stellarconnect.config.AppConfig
import kotlin.math.sin
import kotlin.random.Random

// Cache for expensive star data calculations
private data class StarData(
    val x: Float,
    val y: Float,
    val baseAlpha: Float,
    val radius: Float,
    val phaseOffset: Float,
    val colorType: Int
)

@Composable
fun StarField(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "cosmic_animation")
    
    val nebulaRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = AppConfig.NEBULA_ROTATION_DURATION, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "nebula_rotation"
    )
    
    val twinklePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28f, // 2 * PI
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = AppConfig.TWINKLE_DURATION * 2, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "twinkle_phase"
    )

    // Cache night sky colors
    val nightSkyDark = colorResource(R.color.night_sky_dark)
    val nightSkyBlue = colorResource(R.color.night_sky_blue)
    val nightSkyDeep = colorResource(R.color.night_sky_deep)
    val horizonBlue = colorResource(R.color.horizon_blue)
    
    // Pre-calculate star data and cache color objects
    val starData = remember {
        generateStarData()
    }
    
    val starColors = remember {
        CachedStarColors()
    }
    
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("star_field")
    ) {
        // Draw background
        drawRect(color = nightSkyDark)
        
        // Create optimized gradients
        val cosmicGlow = Brush.radialGradient(
            colors = listOf(
                nightSkyDeep.copy(alpha = 0.8f),
                nightSkyBlue.copy(alpha = 0.5f),
                Color.Transparent
            ),
            center = center,
            radius = size.maxDimension * 0.9f
        )
        drawRect(brush = cosmicGlow)
        
        val horizonGradient = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                horizonBlue.copy(alpha = 0.2f),
                horizonBlue.copy(alpha = 0.6f)
            ),
            startY = size.height * 0.6f,
            endY = size.height
        )
        drawRect(brush = horizonGradient)
        
        val atmosphereHaze = Brush.radialGradient(
            colors = listOf(
                horizonBlue.copy(alpha = 0.3f),
                Color.Transparent
            ),
            center = androidx.compose.ui.geometry.Offset(size.width * 0.3f, size.height * 0.8f),
            radius = size.maxDimension * 0.7f
        )
        drawRect(brush = atmosphereHaze)
        
        drawOptimizedStars(starData, starColors, twinklePhase, size)
        drawSubtleEffects(nebulaRotation, nightSkyBlue, size)
    }
}

// Cache for expensive color objects and gradients
private class CachedStarColors {
    val warmWhite = Color(0xFFFFEECC)
    val coolWhite = Color(0xFFF0F8FF)
    val pureWhite = Color.White
}

private fun generateStarData(): List<StarData> {
    val random = Random(42) // Fixed seed for consistent star positions
    val stars = mutableListOf<StarData>()
    
    repeat(AppConfig.BACKGROUND_STARS_COUNT) {
        val x = random.nextFloat()
        val y = random.nextFloat()
        
        // Show fewer stars to reduce density and improve performance
        if (random.nextFloat() > 0.75f) return@repeat
        
        stars.add(
            StarData(
                x = x,
                y = y,
                baseAlpha = random.nextFloat() * 0.3f + 0.4f,
                radius = random.nextFloat() * 2f + 1f,
                phaseOffset = (x + y) * 0.01f,
                colorType = random.nextInt(20)
            )
        )
    }
    return stars
}


private fun DrawScope.drawOptimizedStars(
    starData: List<StarData>,
    starColors: CachedStarColors,
    twinklePhase: Float,
    canvasSize: androidx.compose.ui.geometry.Size
) {
    starData.forEach { star ->
        val x = star.x * canvasSize.width
        val y = star.y * canvasSize.height
        
        // Optimized twinkling calculation
        val twinkle = (sin(twinklePhase + star.phaseOffset) + 1) * 0.1f + 0.9f
        val finalAlpha = star.baseAlpha * twinkle
        
        // Use cached color objects instead of creating new ones
        val baseColor = when (star.colorType) {
            0 -> starColors.warmWhite
            1 -> starColors.coolWhite
            else -> starColors.pureWhite
        }
        
        val starColor = baseColor.copy(alpha = finalAlpha)
        val radiusPx = star.radius.dp.toPx()
        val center = androidx.compose.ui.geometry.Offset(x, y)
        
        drawCircle(
            color = starColor,
            radius = radiusPx,
            center = center
        )
        
        // Add subtle glow for brighter stars (less prominent)
        if (star.baseAlpha > 0.6f) {
            drawCircle(
                color = starColor.copy(alpha = finalAlpha * 0.2f),
                radius = radiusPx * 1.5f,
                center = center
            )
        }
    }
}

private fun DrawScope.drawSubtleEffects(
    nebulaRotation: Float, 
    nightSkyBlue: Color,
    canvasSize: androidx.compose.ui.geometry.Size
) {
    // Very subtle atmospheric glow
    val glowAlpha = (sin(nebulaRotation * 0.01f) + 1) * 0.02f + 0.01f
    val atmosphereGlow = Brush.radialGradient(
        colors = listOf(
            nightSkyBlue.copy(alpha = glowAlpha),
            Color.Transparent
        ),
        center = androidx.compose.ui.geometry.Offset(canvasSize.width * 0.8f, canvasSize.height * 0.9f),
        radius = canvasSize.maxDimension * 0.4f
    )
    
    drawRect(
        brush = atmosphereGlow,
        size = canvasSize
    )
}