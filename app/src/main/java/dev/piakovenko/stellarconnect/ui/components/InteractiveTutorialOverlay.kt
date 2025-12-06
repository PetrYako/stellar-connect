package dev.piakovenko.stellarconnect.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.times
import dev.piakovenko.stellarconnect.models.PuzzleStar
import dev.piakovenko.stellarconnect.models.StarConnection
import dev.piakovenko.stellarconnect.ui.theme.CosmicPurple
import dev.piakovenko.stellarconnect.R

@Composable
private fun StarTouchGuide(
    star: PuzzleStar,
    endStar: PuzzleStar? = null,
    canvasWidth: androidx.compose.ui.unit.Dp,
    canvasHeight: androidx.compose.ui.unit.Dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "touch_guide")
    
    // Remove pulsing highlight - use static values
    val highlightScale = 1f
    val highlightAlpha = 0f // Set to 0 to hide the highlight completely
    
    // Touch animation (finger tap simulation)
    val touchScale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = EaseInOutBack),
            repeatMode = RepeatMode.Reverse
        ),
        label = "touch_scale"
    )
    
    val touchAlpha by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "touch_alpha"
    )
    
    // Calculate actual screen position based on canvas size
    // Need to offset by half the touch guide size to center it on the star
    val screenX = (star.position.x * canvasWidth) - 40.dp // 40dp is half of 80dp touch guide size
    val screenY = (star.position.y * canvasHeight) - 40.dp
    
    val endScreenX = endStar?.let { (it.position.x * canvasWidth) - 40.dp }
    val endScreenY = endStar?.let { (it.position.y * canvasHeight) - 40.dp }
    
    // Animation for drawing line (if endStar is provided)
    val drawProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "draw_progress"
    )
    
    Box(
        modifier = Modifier
            .offset(x = screenX, y = screenY)
            .size(80.dp),
        contentAlignment = Alignment.Center
    ) {
        // Pulsing highlight circle around star - REMOVED
        // Box(
        //     modifier = Modifier
        //         .size(80.dp)
        //         .scale(highlightScale)
        //         .clip(CircleShape)
        //         .background(Color.White.copy(alpha = highlightAlpha))
        //         .border(
        //             width = 2.dp,
        //             color = Color.White.copy(alpha = highlightAlpha * 0.8f),
        //             shape = CircleShape
        //         )
        // )
        
        // Touch indicator (simulated finger)
        Box(
            modifier = Modifier
                .size(32.dp)
                .scale(touchScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = touchAlpha),
                            Color.White.copy(alpha = touchAlpha * 0.3f),
                            Color.Transparent
                        ),
                        radius = 50f
                    )
                )
                .border(
                    width = 3.dp,
                    color = Color.White.copy(alpha = touchAlpha),
                    shape = CircleShape
                )
        ) {
            // Inner touch point
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = touchAlpha))
            )
        }
        
        // Draw animated line if endStar is provided
        if (endStar != null && endScreenX != null && endScreenY != null) {
            val currentX = screenX + 40.dp + (endScreenX - screenX - 40.dp) * drawProgress
            val currentY = screenY + 40.dp + (endScreenY - screenY - 40.dp) * drawProgress
            
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(x = 0.dp, y = 0.dp)
            ) {
                drawLine(
                    color = Color.White.copy(alpha = 0.8f),
                    start = androidx.compose.ui.geometry.Offset(
                        (screenX + 40.dp).toPx(),
                        (screenY + 40.dp).toPx()
                    ),
                    end = androidx.compose.ui.geometry.Offset(
                        currentX.toPx(),
                        currentY.toPx()
                    ),
                    strokeWidth = 6.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(20f, 10f),
                        phase = drawProgress * 30f
                    )
                )
            }
            
            // Show touch indicator at current position
            Box(
                modifier = Modifier
                    .offset(x = currentX - 16.dp, y = currentY - 16.dp)
                    .size(32.dp)
                    .scale(touchScale)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = touchAlpha * 0.8f),
                                Color.White.copy(alpha = touchAlpha * 0.3f),
                                Color.Transparent
                            ),
                            radius = 50f
                        )
                    )
            )
        }
    }
}


@Composable
fun InteractiveTutorialTouchGuides(
    currentStep: Int,
    puzzleStars: List<PuzzleStar>
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        when (currentStep) {
            1 -> {
                // Just highlight the first star to tap/drag from
                puzzleStars.firstOrNull()?.let { star ->
                    StarTouchGuide(
                        star = star,
                        canvasWidth = this@BoxWithConstraints.maxWidth,
                        canvasHeight = this@BoxWithConstraints.maxHeight
                    )
                }
            }
            2 -> {
                // Show drag animation from first to third star to illustrate multi-connection
                val firstStar = puzzleStars.firstOrNull()
                val thirdStar = puzzleStars.getOrNull(2)
                if (firstStar != null && thirdStar != null) {
                    StarTouchGuide(
                        star = firstStar,
                        endStar = thirdStar,
                        canvasWidth = this@BoxWithConstraints.maxWidth,
                        canvasHeight = this@BoxWithConstraints.maxHeight
                    )
                }
            }
            3 -> {
                // Show drag animation for wrong connection using first and last stars
                val firstStar = puzzleStars.firstOrNull()
                val lastStar = puzzleStars.lastOrNull()
                if (firstStar != null && lastStar != null && firstStar != lastStar) {
                    StarTouchGuide(
                        star = firstStar,
                        endStar = lastStar,
                        canvasWidth = this@BoxWithConstraints.maxWidth,
                        canvasHeight = this@BoxWithConstraints.maxHeight
                    )
                }
            }
        }
    }
}

@Composable
fun TutorialInstructionCard(
    step: Int,
    onNext: () -> Unit,
    onSkip: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val isSmallScreen = configuration.screenHeightDp <= 640 || configuration.screenWidthDp <= 360
    val (title, instruction, showNextButton) = when (step) {
        0 -> Triple(
            stringResource(R.string.tutorial_welcome_title),
            stringResource(R.string.tutorial_welcome_message),
            true
        )
        1 -> Triple(
            stringResource(R.string.tutorial_select_star_title),
            stringResource(R.string.tutorial_select_star_message),
            false
        )
        2 -> Triple(
            stringResource(R.string.tutorial_wrong_connection_title),
            stringResource(R.string.tutorial_wrong_connection_message),
            false
        )
        3 -> Triple(
            stringResource(R.string.tutorial_hearts_system_title),
            stringResource(R.string.tutorial_hearts_system_message),
            true
        )
        4 -> Triple(
            stringResource(R.string.tutorial_hints_available_title),
            stringResource(R.string.tutorial_hints_available_message),
            false
        )
        5 -> Triple(
            stringResource(R.string.tutorial_complete_puzzle_title),
            stringResource(R.string.tutorial_complete_puzzle_message),
            false
        )
        else -> Triple(
            stringResource(R.string.tutorial_complete_title),
            stringResource(R.string.tutorial_complete_message),
            true
        )
    }
    
    GlassmorphismCard(
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    when {
                        isSmallScreen -> 8.dp
                        else -> 16.dp
                    }
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isSmallScreen) 14.sp else 18.sp
                )
            )
            
            Spacer(modifier = Modifier.height(if (isSmallScreen) 4.dp else 8.dp))
            
            Text(
                text = instruction,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = if (isSmallScreen) 12.sp else 14.sp
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            
            Spacer(modifier = Modifier.height(if (isSmallScreen) 6.dp else 12.dp))
            
            // Step progress only (no hearts/hints display)
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (isSmallScreen) 2.dp else 4.dp),
                modifier = Modifier.padding(vertical = if (isSmallScreen) 4.dp else 8.dp)
            ) {
                repeat(7) { index ->
                    Box(
                        modifier = Modifier
                            .size(if (isSmallScreen) 5.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (index <= step) Color.White else Color.White.copy(alpha = 0.3f)
                            )
                    )
                }
            }
            
            if (showNextButton) {
                Spacer(modifier = Modifier.height(if (isSmallScreen) 4.dp else 8.dp))
                Button(
                    onClick = onNext,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CosmicPurple
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isSmallScreen) 36.dp else 48.dp)
                ) {
                    Text(
                        text = if (step == 6) stringResource(R.string.start_playing) else stringResource(R.string.continue_button),
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isSmallScreen) 13.sp else 14.sp
                    )
                }
            }
            
            // Skip tutorial button - always visible except on final step
            if (step < 7) {
                Spacer(modifier = Modifier.height(
                    if (showNextButton) (if (isSmallScreen) 2.dp else 4.dp) else (if (isSmallScreen) 6.dp else 12.dp)
                ))
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.skip_tutorial),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = if (isSmallScreen) 12.sp else 14.sp
                    )
                }
            }
        }
    }
}
