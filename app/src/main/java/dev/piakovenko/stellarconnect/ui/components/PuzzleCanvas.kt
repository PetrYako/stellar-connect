package dev.piakovenko.stellarconnect.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.piakovenko.stellarconnect.managers.GameStateManager
import dev.piakovenko.stellarconnect.managers.SoundManager
import dev.piakovenko.stellarconnect.models.Puzzle
import dev.piakovenko.stellarconnect.models.PuzzleStar
import dev.piakovenko.stellarconnect.ui.theme.ConstellationErrorColor
import dev.piakovenko.stellarconnect.ui.theme.ConstellationHintColor
import dev.piakovenko.stellarconnect.ui.theme.ConstellationLineColor
import dev.piakovenko.stellarconnect.ui.theme.CosmicPurple
import dev.piakovenko.stellarconnect.ui.theme.StarGlowColor
import dev.piakovenko.stellarconnect.ui.theme.StarSparkleColor
import kotlin.math.cos
import kotlin.math.sin

// Cache for expensive drawing objects
private object PuzzleDrawCache {
    // Pre-calculated sparkle positions for better performance
    val sparkleAngles = (0 until 6).map { i -> (360f / 6) * i }
    
    // Cached color objects
    val transparentColor = Color.Transparent
    val blackOutline = Color.Black.copy(alpha = 0.3f)
    val whiteColor = Color.White
    
    // Cached brush templates (colors will be modified with alpha)
    fun createHintBrush(start: Offset, end: Offset) = Brush.linearGradient(
        colors = listOf(
            ConstellationHintColor.copy(alpha = 0.6f),
            ConstellationHintColor.copy(alpha = 0.6f)
        ),
        start = start,
        end = end
    )
    
    fun createLineBrush(color: Color, start: Offset, end: Offset) = Brush.linearGradient(
        colors = listOf(
            color.copy(alpha = 0.8f),
            color.copy(alpha = 0.6f)
        ),
        start = start,
        end = end
    )
    
    // Cached gradient creation for star glows
    fun createStarGlowBrush(glowColor: Color, position: Offset, radius: Float) = Brush.radialGradient(
        colors = listOf(
            glowColor,
            glowColor.copy(alpha = 0.2f),
            transparentColor
        ),
        center = position,
        radius = radius
    )
}

// Cache star lookups for better performance
private class StarLookupCache(stars: List<PuzzleStar>) {
    private val starMap = stars.associateBy { it.id }
    
    fun findStar(id: Int): PuzzleStar? = starMap[id]
}

@Composable
fun PuzzleCanvas(
    modifier: Modifier = Modifier,
    puzzle: Puzzle,
    showHints: Boolean = false,
    onCreateConnection: (PuzzleStar, PuzzleStar) -> Unit
) {
    val playerConnections by GameStateManager.playerConnections.collectAsState()
    val isCompleted by GameStateManager.isCompleted.collectAsState()
    val currentHintConnection by GameStateManager.currentHintConnection.collectAsState()
    val shouldShake by GameStateManager.shouldShake.collectAsState()
    val wrongConnection by GameStateManager.wrongConnection.collectAsState()
    val isInTutorialMode by GameStateManager.isInTutorialMode.collectAsState()
    val tutorialStep by GameStateManager.tutorialStep.collectAsState()
    val tutorialHasStartedDragging by GameStateManager.tutorialHasStartedDragging.collectAsState()

    val localContext = LocalContext.current
    
    // Cache star lookup for performance
    val starLookupCache = remember(puzzle) { StarLookupCache(puzzle.stars) }
    
    // State for drag gesture drawing
    // Anchor star for the current segment while dragging
    var dragStartStar by remember { mutableStateOf<PuzzleStar?>(null) }
    // Last star the finger was inside (to avoid duplicate connections)
    var lastHoverStarId by remember { mutableStateOf<Int?>(null) }
    var dragEndPosition by remember { mutableStateOf<Offset?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    
    // Reset drag state when tutorial step changes
    LaunchedEffect(tutorialStep) {
        if (isInTutorialMode) {
            dragStartStar = null
            lastHoverStarId = null
            dragEndPosition = null
            isDragging = false
        }
    }
    
    // Precompute layout transform to gently spread stars on crowded puzzles
    val minX = remember(puzzle) { puzzle.stars.minOf { it.position.x } }
    val maxX = remember(puzzle) { puzzle.stars.maxOf { it.position.x } }
    val minY = remember(puzzle) { puzzle.stars.minOf { it.position.y } }
    val maxY = remember(puzzle) { puzzle.stars.maxOf { it.position.y } }
    val centerX = remember(puzzle) { (minX + maxX) / 2f }
    val centerY = remember(puzzle) { (minY + maxY) / 2f }

    val starCount = puzzle.stars.size
    // Increase spread more aggressively for dense puzzles
    val baseExtraSpread = when {
        starCount >= 18 -> 0.30f
        starCount >= 14 -> 0.20f
        starCount >= 10 -> 0.12f
        else -> 0.06f
    }
    // Allow a bit more room to push stars outward
    val marginNormalized = 0.05f

    fun transformNormalized(pos: Offset): Offset {
        val maxDistX = maxOf(kotlin.math.abs(minX - centerX), kotlin.math.abs(maxX - centerX))
        val maxDistY = maxOf(kotlin.math.abs(minY - centerY), kotlin.math.abs(maxY - centerY))
        val allowedX = (0.5f - marginNormalized)
        val allowedY = (0.5f - marginNormalized)
        val limitScaleX = if (maxDistX > 0f) allowedX / maxDistX else 10f
        val limitScaleY = if (maxDistY > 0f) allowedY / maxDistY else 10f
        val limitScale = minOf(limitScaleX, limitScaleY)

        val spreadScale = minOf(1f + baseExtraSpread, limitScale)
        val dx = pos.x - centerX
        val dy = pos.y - centerY
        val tx = centerX + dx * spreadScale
        val ty = centerY + dy * spreadScale
        return Offset(
            tx.coerceIn(marginNormalized, 1f - marginNormalized),
            ty.coerceIn(marginNormalized, 1f - marginNormalized)
        )
    }

    // Helper function to find star at position (using transformed positions)
    fun findStarAtPosition(position: Offset, canvasSize: androidx.compose.ui.unit.IntSize, touchRadiusPx: Float): PuzzleStar? {
        return puzzle.stars.firstOrNull { star ->
            val tp = transformNormalized(star.position)
            val starPos = Offset(tp.x * canvasSize.width, tp.y * canvasSize.height)
            val distance = (position - starPos).getDistance()
            distance <= touchRadiusPx
        }
    }
    
    // Helper function to check if star is clickable in tutorial
    fun isStarClickableInTutorial(star: PuzzleStar): Boolean {
        if (!isInTutorialMode) return true
        // Determine dynamic tutorial star IDs from current puzzle
        val sortedIds = puzzle.stars.map { it.id }.sorted()
        val firstId = sortedIds.firstOrNull()
        val secondId = sortedIds.getOrNull(1)
        val lastId = sortedIds.lastOrNull()
        val thirdId = sortedIds.getOrNull(2)

        return when (tutorialStep) {
            0 -> false // Step 0: Welcome message, no stars clickable
            1 -> (star.id == firstId || star.id == secondId || star.id == thirdId) // Step 1: show 1 & 3; allow 2 as intermediate
            2 -> (star.id == firstId || star.id == lastId) // Step 2: Wrong connection demo uses first + last
            3 -> false // Step 3: Hearts system message (disable stars)
            4 -> true // Step 4: All stars for hint demonstration
            5 -> true // Step 5: Complete the puzzle
            6 -> true // Step 6: Tutorial complete
            else -> false // Other steps: no stars clickable
        }
    }
    
    // Shake animation
    val shakeOffset = remember { Animatable(0f) }
    
    LaunchedEffect(shouldShake) {
        if (shouldShake) {
            // Play error sound and trigger vibration
            SoundManager.playErrorSound(localContext)
            
            // Create shake animation
            repeat(3) {
                shakeOffset.animateTo(10f, animationSpec = tween(50))
                shakeOffset.animateTo(-10f, animationSpec = tween(50))
            }
            shakeOffset.animateTo(0f, animationSpec = tween(50))
            
            // Don't clear wrong connection automatically - wait for user click
            // Reset shake state
            GameStateManager.resetShake()
        }
    }

    // Auto-hide red error connection after 1 second
    LaunchedEffect(wrongConnection) {
        if (wrongConnection != null) {
            delay(1000)
            GameStateManager.clearWrongConnection()
        }
    }

    // Animation for completion
    val completionAnimation = remember { Animatable(0f) }
    
    LaunchedEffect(isCompleted) {
        if (isCompleted) {
            completionAnimation.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        } else {
            completionAnimation.snapTo(0f)
        }
    }
    
    // Pulsing animation for selected star
    val pulseAnimation = rememberInfiniteTransition(label = "pulse")
    val pulseFactor by pulseAnimation.animateFloat(
        initialValue = 1f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseFactor"
    )
    
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .offset(x = shakeOffset.value.dp)
            .pointerInput(puzzle, isInTutorialMode, tutorialStep) {
                awaitPointerEventScope {
                    while (true) {
                        try {
                            val downEvent = awaitFirstDown(requireUnconsumed = true)
                            val downPosition = downEvent.position
                            
                            // Compute dynamic sizes based on canvas dimensions and star count
                            val minDimPx = minOf(size.width, size.height).toFloat()
                            val baseRadiusPx = (minDimPx * 0.018f).coerceIn(14f, 24f)
                            val countFactor = when {
                                starCount >= 18 -> 0.68f
                                starCount >= 14 -> 0.80f
                                starCount >= 10 -> 0.90f
                                else -> 1f
                            }
                            val starRadiusPx = baseRadiusPx * countFactor
                            val touchRadiusPx = (starRadiusPx * 3f).coerceIn(60f, 100f)

                            // Find if we're starting on a star
                            val startStar = findStarAtPosition(downPosition, size, touchRadiusPx)
                        
                        if (startStar != null && isStarClickableInTutorial(startStar)) {
                            GameStateManager.clearWrongConnection()
                            
                            // Mark tutorial interaction if in tutorial mode
                            if (isInTutorialMode) {
                                GameStateManager.markTutorialDragStarted()
                            }
                            
                            // Start tracking for drag from star center
                            // Set the initial anchor star and remember initial hover
                            dragStartStar = startStar
                            val ts = transformNormalized(startStar.position)
                            val starCenterPos = Offset(ts.x * size.width, ts.y * size.height)
                            dragEndPosition = starCenterPos
                            lastHoverStarId = startStar.id
                            isDragging = false // Start with dragging false
                            
                            var hasDragged = false
                            
                            // Consume the initial down event to prevent interference
                            downEvent.consume()
                            
                            // Wait for either drag or release
                            // Flag to cancel current gesture if a wrong connection is made
                            var cancelGesture = false
                            do {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull { it.id == downEvent.id }

                                if (pointer != null) {
                                    val currentPos = pointer.position
                                    // Calculate distance from star center, not initial touch
                                    val distance = (currentPos - starCenterPos).getDistance()
                                    
                                    // If moved more than threshold from star center, it's a drag
                                    if (distance > 15f && !hasDragged) {
                                        hasDragged = true
                                        isDragging = true
                                        // Immediately start showing the drag line
                                        dragEndPosition = currentPos
                                    }
                                    
                                    if (hasDragged) {
                                        dragEndPosition = currentPos
                                        pointer.consume()

                                        // Continuous connect: as finger passes over stars, connect them
                                        val hoverStar = findStarAtPosition(currentPos, size, touchRadiusPx)
                                        if (hoverStar != null && isStarClickableInTutorial(hoverStar)) {
                                            // Only react when entering a new star
                                            if (hoverStar.id != lastHoverStarId && dragStartStar != null && hoverStar.id != dragStartStar!!.id) {
                                                // Build the connection to attempt
                                                val candidate = dev.piakovenko.stellarconnect.models.StarConnection(
                                                    dragStartStar!!.id,
                                                    hoverStar.id
                                                )

                                                // Skip if already connected to avoid toggling removal
                                                val existing = GameStateManager.playerConnections.value
                                                val isAlreadyConnected = existing.contains(candidate)

                                                // Determine if this connection is correct according to puzzle
                                                val isCorrect = puzzle.targetConnections.contains(candidate)

                                                if (!isAlreadyConnected) {
                                                    onCreateConnection(dragStartStar!!, hoverStar)
                                                }

                                                // Update hover tracking regardless to avoid duplicate triggers
                                                lastHoverStarId = hoverStar.id

                                                // If wrong connection, cancel gesture to force restart
                                                if (!isCorrect) {
                                                    cancelGesture = true
                                                } else {
                                                    // Advance the anchor to allow chaining
                                                    dragStartStar = hoverStar
                                                }
                                            }
                                        }
                                    }
                                    
                                    // Check if released
                                    if (!pointer.pressed) {
                                        if (hasDragged) {
                                            // Handle drag end: try to close last segment if finger ended on a new star
                                            val endStar = findStarAtPosition(currentPos, size, touchRadiusPx)
                                            val anchor = dragStartStar
                                            if (endStar != null && anchor != null && endStar.id != anchor.id && isStarClickableInTutorial(endStar)) {
                                                // Play sound when connection is made
                                                SoundManager.playStarPlacementSound(localContext)
                                                val lastCandidate = dev.piakovenko.stellarconnect.models.StarConnection(anchor.id, endStar.id)
                                                if (!GameStateManager.playerConnections.value.contains(lastCandidate)) {
                                                    onCreateConnection(anchor, endStar)
                                                }
                                            }
                                        }
                                        break
                                    }
                                }
                            } while (!cancelGesture && event.changes.any { it.id == downEvent.id && it.pressed })

                            // Reset drag state
                            dragStartStar = null
                            lastHoverStarId = null
                            dragEndPosition = null
                            isDragging = false
                        }
                        } catch (e: Exception) {
                            // Handle cancellation when tutorial step changes
                            // Reset state and continue
                            dragStartStar = null
                            lastHoverStarId = null
                            dragEndPosition = null
                            isDragging = false
                        }
                    }
                }
            }
    ) {
        // Draw current hint connection only when showHints is true
        if (!isCompleted && showHints && currentHintConnection != null) {
            val connection = currentHintConnection!!
            val star1 = starLookupCache.findStar(connection.startId)
            val star2 = starLookupCache.findStar(connection.endId)
            
            if (star1 != null && star2 != null && !playerConnections.contains(connection)) {
                val t1 = transformNormalized(star1.position)
                val t2 = transformNormalized(star2.position)
                val start = Offset(t1.x * size.width, t1.y * size.height)
                val end = Offset(t2.x * size.width, t2.y * size.height)

                // Dynamic stroke size relative to star size
                val minDimPx = size.minDimension.toFloat()
                val baseRadiusPx = (minDimPx * 0.018f).coerceIn(14f, 24f)
                val countFactor = when {
                    starCount >= 18 -> 0.68f
                    starCount >= 14 -> 0.80f
                    starCount >= 10 -> 0.90f
                    else -> 1f
                }
                val starRadiusPx = baseRadiusPx * countFactor
                val hintStroke = (starRadiusPx * 0.28f).coerceIn(3f, 6f)

                // Use cached brush creation
                drawLine(
                    brush = PuzzleDrawCache.createHintBrush(start, end),
                    start = start,
                    end = end,
                    strokeWidth = hintStroke,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(starRadiusPx * 1.1f, starRadiusPx * 0.6f),
                        phase = 0f
                    )
                )
            }
        }
        
        // Draw player connections with optimized lookups
        playerConnections.forEach { connection ->
            val star1 = starLookupCache.findStar(connection.startId)
            val star2 = starLookupCache.findStar(connection.endId)
            
            if (star1 != null && star2 != null) {
                val t1 = transformNormalized(star1.position)
                val t2 = transformNormalized(star2.position)
                val start = Offset(t1.x * size.width, t1.y * size.height)
                val end = Offset(t2.x * size.width, t2.y * size.height)

                val lineColor = if (puzzle.targetConnections.contains(connection)) {
                    ConstellationLineColor
                } else {
                    ConstellationErrorColor
                }
                
                val minDimPx = size.minDimension.toFloat()
                val baseRadiusPx = (minDimPx * 0.018f).coerceIn(14f, 24f)
                val countFactor = when {
                    starCount >= 18 -> 0.68f
                    starCount >= 14 -> 0.80f
                    starCount >= 10 -> 0.90f
                    else -> 1f
                }
                val starRadiusPx = baseRadiusPx * countFactor
                val lineStroke = (starRadiusPx * 0.35f).coerceIn(4f, 8f) * (1f + completionAnimation.value * 0.5f)

                drawLine(
                    brush = PuzzleDrawCache.createLineBrush(lineColor, start, end),
                    start = start,
                    end = end,
                    strokeWidth = lineStroke,
                    cap = StrokeCap.Round
                )
            }
        }
        
        // Draw wrong connection (if any) in red
        wrongConnection?.let { connection ->
            val star1 = starLookupCache.findStar(connection.startId)
            val star2 = starLookupCache.findStar(connection.endId)
            
            if (star1 != null && star2 != null) {
                val t1 = transformNormalized(star1.position)
                val t2 = transformNormalized(star2.position)
                val start = Offset(t1.x * size.width, t1.y * size.height)
                val end = Offset(t2.x * size.width, t2.y * size.height)

                val minDimPx = size.minDimension.toFloat()
                val baseRadiusPx = (minDimPx * 0.018f).coerceIn(14f, 24f)
                val countFactor = when {
                    starCount >= 18 -> 0.68f
                    starCount >= 14 -> 0.80f
                    starCount >= 10 -> 0.90f
                    else -> 1f
                }
                val starRadiusPx = baseRadiusPx * countFactor
                val errorStroke = (starRadiusPx * 0.32f).coerceIn(4f, 7f)

                drawLine(
                    brush = PuzzleDrawCache.createLineBrush(ConstellationErrorColor, start, end),
                    start = start,
                    end = end,
                    strokeWidth = errorStroke, // Slightly thicker to make it more visible
                    cap = StrokeCap.Round
                )
            }
        }
        
        // Draw real-time drag line during finger drawing
        if (isDragging && dragStartStar != null && dragEndPosition != null) {
            val ts = transformNormalized(dragStartStar!!.position)
            val startPos = Offset(ts.x * size.width, ts.y * size.height)

            val minDimPx = size.minDimension.toFloat()
            val baseRadiusPx = (minDimPx * 0.018f).coerceIn(14f, 24f)
            val countFactor = when {
                starCount >= 18 -> 0.68f
                starCount >= 14 -> 0.80f
                starCount >= 10 -> 0.90f
                else -> 1f
            }
            val starRadiusPx = baseRadiusPx * countFactor
            val dragStroke = (starRadiusPx * 0.32f).coerceIn(4f, 7f)

            drawLine(
                brush = PuzzleDrawCache.createLineBrush(CosmicPurple, startPos, dragEndPosition!!),
                start = startPos,
                end = dragEndPosition!!,
                strokeWidth = dragStroke,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(starRadiusPx, starRadiusPx * 0.6f),
                    phase = 0f
                )
            )
        }
        
        // Determine tutorial highlight targets
        // - Step 1: highlight stars 1 and 3 (example connection)
        // - Step 2: highlight stars 1 and last (wrong connection demo)
        val tutorialHighlightIds: Set<Int> = if (isInTutorialMode) {
            val sortedIds = puzzle.stars.map { it.id }.sorted()
            when (tutorialStep) {
                1 -> setOfNotNull(sortedIds.firstOrNull(), sortedIds.getOrNull(2))
                2 -> setOfNotNull(sortedIds.firstOrNull(), sortedIds.lastOrNull())
                else -> emptySet()
            }
        } else emptySet()

        // Draw stars with subtle animation for all stars (no selection highlighting)
        val minDimPx = size.minDimension.toFloat()
        val baseRadiusPx = (minDimPx * 0.018f).coerceIn(14f, 24f)
        val countFactor = when {
            starCount >= 18 -> 0.75f
            starCount >= 14 -> 0.85f
            starCount >= 10 -> 0.92f
            else -> 1f
        }
        val starRadiusPx = baseRadiusPx * countFactor
        puzzle.stars.forEach { star ->
            val tp = transformNormalized(star.position)
            val position = Offset(tp.x * size.width, tp.y * size.height)
            val isClickable = isStarClickableInTutorial(star)

            // All stars get a subtle pulse
            val starPulseFactor = 1f + (pulseFactor - 1f) * 0.3f

            drawPuzzleStar(
                position = position,
                isSelected = false,
                pulseFactor = starPulseFactor,
                completionFactor = completionAnimation.value,
                isClickable = isClickable,
                isInTutorial = isInTutorialMode,
                starRadiusPx = starRadiusPx
            )

            // Additional visual emphasis on stars 1 and 3 during tutorial step 1
            if (tutorialHighlightIds.contains(star.id)) {
                // outer ring highlight sized to star
                drawCircle(
                    color = Color.Yellow.copy(alpha = 0.6f),
                    radius = (starRadiusPx * 1.7f).coerceIn(28f, 40f),
                    center = position,
                    style = Stroke(width = 4f)
                )
            }
        }
    }
}

private fun DrawScope.drawPuzzleStar(
    position: Offset,
    isSelected: Boolean,
    pulseFactor: Float,
    completionFactor: Float,
    isClickable: Boolean = true,
    isInTutorial: Boolean = false,
    starRadiusPx: Float
) {
    val baseRadius = starRadiusPx
    val glowRadius = (starRadiusPx * 3.5f) * pulseFactor
    
    // Dim non-clickable stars in tutorial mode - make disabled stars more obvious
    val dimFactor = if (isInTutorial && !isClickable) 0.2f else 1f
    
    
    
    // Use cached colors and simplified glow
    val glowColor = if (isSelected && !isInTutorial) {
        // Only show purple highlight in normal mode
        CosmicPurple.copy(alpha = 0.9f * dimFactor)
    } else {
        // Normal star glow for all other cases
        StarGlowColor.copy(alpha = 0.8f * dimFactor)
    }
    
    // Use cached glow gradient creation
    drawCircle(
        brush = PuzzleDrawCache.createStarGlowBrush(glowColor, position, glowRadius),
        radius = glowRadius,
        center = position
    )
    
    val starColor = if (isSelected && !isInTutorial) {
        // Only show purple color in normal mode
        CosmicPurple.copy(alpha = dimFactor)
    } else {
        // White color for all stars in tutorial mode and non-selected stars
        PuzzleDrawCache.whiteColor.copy(alpha = dimFactor)
    }
    val finalRadius = baseRadius * pulseFactor * (1f + completionFactor * 0.3f)
    
    // Draw border/outline with cached color
    drawCircle(
        color = PuzzleDrawCache.blackOutline,
        radius = finalRadius + 2f,
        center = position
    )
    
    // Draw main star
    drawCircle(
        color = starColor,
        radius = finalRadius,
        center = position
    )
    
    // Optimized completion sparkles with pre-calculated positions
    if (completionFactor > 0f) {
        val sparkleDistance = (starRadiusPx * 1.5f) * completionFactor
        val sparkleRadius = (starRadiusPx * 0.15f) * completionFactor
        val sparkleAlpha = completionFactor * 0.8f
        
        // Use pre-calculated angles instead of computing them each time
        PuzzleDrawCache.sparkleAngles.forEach { angle ->
            val radians = Math.toRadians(angle.toDouble())
            val sparklePos = position + Offset(
                cos(radians).toFloat() * sparkleDistance,
                sin(radians).toFloat() * sparkleDistance
            )
            
            drawCircle(
                color = StarSparkleColor.copy(alpha = sparkleAlpha),
                radius = sparkleRadius,
                center = sparklePos
            )
        }
    }
}
