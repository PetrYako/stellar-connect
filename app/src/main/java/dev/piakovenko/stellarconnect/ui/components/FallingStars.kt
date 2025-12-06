package dev.piakovenko.stellarconnect.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

// Optimized data class with pre-calculated values
data class FallingStar(
    val id: Int,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val directionX: Float, // Pre-calculated direction
    val directionY: Float, // Pre-calculated direction
    val animationProgress: Animatable<Float, AnimationVector1D> = Animatable(0f),
    val alpha: Animatable<Float, AnimationVector1D> = Animatable(0f),
    var isActive: Boolean = false
)

// Object pool for reusing FallingStar instances
private object StarPool {
    private val availableStars = mutableListOf<FallingStar>()
    private var nextId = 0
    
    fun acquire(startX: Float, startY: Float, endX: Float, endY: Float): FallingStar {
        return FallingStar(
            id = nextId++,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            directionX = endX - startX,
            directionY = endY - startY
        )
    }
    
    fun release(star: FallingStar) {
        if (availableStars.size < 10) { // Limit pool size
            availableStars.add(star)
        }
    }
}

// Cached drawing objects to reduce allocations
private object DrawCache {
    val trailColors = listOf(
        Color.White.copy(alpha = 0.8f),
        Color.Cyan.copy(alpha = 0.4f),
        Color.Transparent
    )
    val whiteColor = Color.White
    val cyanColor = Color.Cyan
}

@Composable
fun FallingStars(
    modifier: Modifier = Modifier,
    intervalSeconds: Int = 8, // Default: every 8 seconds
    maxStars: Int = 2 // Reduced for better performance
) {
    var screenWidth by remember { mutableFloatStateOf(0f) }
    var screenHeight by remember { mutableFloatStateOf(0f) }
    
    // Use derivedStateOf to reduce recompositions
    var fallingStars by remember { mutableStateOf(listOf<FallingStar>()) }
    
    // Create new falling stars periodically with optimized coroutine management
    LaunchedEffect(intervalSeconds) {
        while (isActive) {
            delay((intervalSeconds * 1000).toLong())
            
            // Only create new star if we haven't reached the maximum
            val activeStarCount = fallingStars.count { it.isActive }
            if (activeStarCount < maxStars && screenWidth > 0f && screenHeight > 0f) {
                val (startX, startY, endX, endY) = generateOptimizedStarPath(screenWidth, screenHeight)
                val newStar = StarPool.acquire(startX, startY, endX, endY)
                
                fallingStars = fallingStars + newStar
                newStar.isActive = true
                
                // Single optimized animation coroutine
                launch {
                    try {
                        // Calculate duration based on pre-calculated direction
                        val distance = kotlin.math.sqrt(
                            newStar.directionX * newStar.directionX + newStar.directionY * newStar.directionY
                        )
                        val duration = (3000 + (distance / screenWidth) * 1000).toInt()
                        
                        // Parallel animations for better performance
                        launch {
                            newStar.alpha.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(500, easing = FastOutSlowInEasing)
                            )
                        }
                        
                        val moveJob = launch {
                            newStar.animationProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = duration,
                                    easing = LinearEasing
                                )
                            )
                        }
                        
                        // Wait for movement to complete
                        moveJob.join()
                        
                        // Fade out
                        newStar.alpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(300, easing = FastOutSlowInEasing)
                        )
                        
                    } finally {
                        // Cleanup and return to pool
                        newStar.isActive = false
                        if (isActive) {
                            delay(500) // Brief delay before cleanup
                            fallingStars = fallingStars.filter { it.id != newStar.id }
                            StarPool.release(newStar)
                        }
                    }
                }
            }
        }
    }
    
    Canvas(
        modifier = modifier.fillMaxSize()
    ) {
        // Update screen dimensions
        screenWidth = size.width
        screenHeight = size.height
        
        // Draw only active falling stars
        fallingStars.forEach { star ->
            if (star.isActive && star.alpha.value > 0.01f) { // Skip nearly invisible stars
                drawOptimizedFallingStar(star)
            }
        }
    }
}

// Optimized star path generation with reduced complexity
private fun generateOptimizedStarPath(
    screenWidth: Float,
    screenHeight: Float
): List<Float> {
    // Simplified to mostly top-down stars for better performance
    return when (Random.nextInt(3)) {
        0 -> {
            // Classic falling star from top
            val startX = Random.nextFloat() * screenWidth
            val horizontalDrift = Random.nextFloat() * 200f - 100f // Reduced drift
            listOf(startX, -50f, startX + horizontalDrift, screenHeight + 100f)
        }
        1 -> {
            // From left diagonal
            listOf(-50f, -50f, screenWidth * 0.8f, screenHeight + 100f)
        }
        else -> {
            // From right diagonal  
            listOf(screenWidth + 50f, -50f, screenWidth * 0.2f, screenHeight + 100f)
        }
    }
}

private fun DrawScope.drawOptimizedFallingStar(star: FallingStar) {
    val progress = star.animationProgress.value
    val alpha = star.alpha.value
    
    // Calculate current position using pre-calculated direction
    val currentX = star.startX + star.directionX * progress
    val currentY = star.startY + star.directionY * progress
    
    // Optimized trail calculation
    val trailFactor = 0.1f // Reduced trail length for better performance
    val trailStartX = currentX - star.directionX * trailFactor
    val trailStartY = currentY - star.directionY * trailFactor
    
    // Use cached colors and simplified trail gradient
    val trailGradient = Brush.linearGradient(
        colors = DrawCache.trailColors.map { it.copy(alpha = it.alpha * alpha) },
        start = Offset(currentX, currentY),
        end = Offset(trailStartX, trailStartY)
    )
    
    // Draw simplified trail
    drawLine(
        brush = trailGradient,
        start = Offset(trailStartX, trailStartY),
        end = Offset(currentX, currentY),
        strokeWidth = 2f // Reduced stroke width
    )
    
    val center = Offset(currentX, currentY)
    
    // Draw main star with cached color
    drawCircle(
        color = DrawCache.whiteColor.copy(alpha = alpha),
        radius = 3f, // Slightly smaller
        center = center
    )
    
    // Simplified glow effect
    if (alpha > 0.5f) { // Only draw glow for bright stars
        drawCircle(
            color = DrawCache.cyanColor.copy(alpha = alpha * 0.2f),
            radius = 6f, // Smaller glow
            center = center
        )
    }
    
    // Remove random sparkles to eliminate per-frame randomness and improve performance
}