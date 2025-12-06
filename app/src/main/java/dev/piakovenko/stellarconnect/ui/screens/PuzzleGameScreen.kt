package dev.piakovenko.stellarconnect.ui.screens

import android.app.Activity
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.times
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.piakovenko.stellarconnect.managers.AdManager
import dev.piakovenko.stellarconnect.managers.GameStateManager
import dev.piakovenko.stellarconnect.managers.NetworkManager
import dev.piakovenko.stellarconnect.managers.ProgressManager
import dev.piakovenko.stellarconnect.managers.ReviewManager
import dev.piakovenko.stellarconnect.models.Puzzle
import dev.piakovenko.stellarconnect.ui.components.*
import dev.piakovenko.stellarconnect.ui.components.FallingStars
import dev.piakovenko.stellarconnect.ui.theme.*
import dev.piakovenko.stellarconnect.managers.SoundManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.piakovenko.stellarconnect.R

@Composable
fun PuzzleGameScreen(
    puzzle: Puzzle,
    onBack: () -> Unit,
    onBackToMain: () -> Unit = onBack,
    onNextLevel: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenHeightDp < configuration.screenWidthDp

    val isCompleted by GameStateManager.isCompleted.collectAsState()
    val score by GameStateManager.score.collectAsState()
    val hintsRemaining by GameStateManager.hintsRemaining.collectAsState()
    val hearts by GameStateManager.hearts.collectAsState()
    val levelFailed by GameStateManager.levelFailed.collectAsState()
    val isInTutorialMode by GameStateManager.isInTutorialMode.collectAsState()
    val tutorialStep by GameStateManager.tutorialStep.collectAsState()
    val tutorialHasStartedDragging by GameStateManager.tutorialHasStartedDragging.collectAsState()
    
    var showCompletion by rememberSaveable(puzzle.id) { mutableStateOf(false) }
    var showVisualHints by rememberSaveable(puzzle.id) { mutableStateOf(false) }
    var hasPlayedCompletionSound by rememberSaveable(puzzle.id) { mutableStateOf(false) }
    var completionStars by rememberSaveable(puzzle.id) { mutableStateOf(0) }
    
    // Optimized button state calculations with derivedStateOf
    val isHintButtonEnabled by remember {
        derivedStateOf {
            !levelFailed && (!isInTutorialMode || tutorialStep == 4)
        }
    }
    
    // Optimized resource restoration check for game screen
    LaunchedEffect(context) {
        // Check immediately when entering the game
        GameStateManager.checkAndRestoreResources(context)
        
        // Use timer-based approach with reduced frequency
        while (true) {
            delay(5000) // Check every 5 seconds during gameplay
            GameStateManager.checkAndRestoreResources(context)
        }
    }
    
    LaunchedEffect(puzzle.id) {
        // Only reload puzzle if it's a different puzzle ID
        if (GameStateManager.currentPuzzle.value?.id != puzzle.id) {
            GameStateManager.loadPuzzle(puzzle)
            // Reset hint state when loading a new puzzle
            showVisualHints = false
            showCompletion = false
        }
    }
    
    LaunchedEffect(isCompleted) {
        if (isCompleted) {
            if (!hasPlayedCompletionSound) {
                SoundManager.playSuccessSound(context)
                hasPlayedCompletionSound = true
            }
            delay(700) // Increased delay to enjoy the completion animation
            
            // Save progress
            val finalScore = score
            val finalStars = GameStateManager.getStarRating()
            completionStars = finalStars
            ProgressManager.completePuzzle(puzzle.id, finalScore, finalStars)
            
            // Increment puzzles completed for review tracking
            ReviewManager.incrementPuzzlesCompleted(context)
            
            // Check if we should request a review
            scope.launch {
                (context as? Activity)?.let { activity ->
                    ReviewManager.checkAndRequestReview(activity)
                }
            }
            
            // If in tutorial mode, end tutorial
            if (isInTutorialMode) {
                GameStateManager.endInteractiveTutorial()
            }
            
            // Check if we should show an interstitial ad before showing completion
            scope.launch {
                val shouldShowInterstitial = GameStateManager.checkForInterstitialAdTrigger(puzzle.id, context)
                if (shouldShowInterstitial && AdManager.isInterstitialReady.value) {
                    // Show interstitial ad first, then show completion overlay
                    (context as? Activity)?.let { activity ->
                        AdManager.showInterstitialAd(activity) {
                            // After ad is dismissed, show completion overlay
                            showCompletion = true
                        }
                    } ?: run {
                        // If we can't cast context to Activity, just show completion
                        showCompletion = true
                    }
                } else {
                    // No interstitial ad needed, show completion immediately
                    showCompletion = true
                }
            }
        }
    }
    
    // Tutorial step progression logic
    val playerConnections by GameStateManager.playerConnections.collectAsState()
    
    // Track heart count for tutorial step 2
    val previousHearts = remember { mutableIntStateOf(hearts) }
    // Track connection count for tutorial step 4
    val previousConnectionCount = remember { mutableIntStateOf(0) }
    
    LaunchedEffect(isInTutorialMode, tutorialStep, playerConnections, hearts, showVisualHints) {
        if (isInTutorialMode) {
            when (tutorialStep) {
                1 -> {
                    // Step 1: "Start Drawing" - proceed after user starts dragging or makes first connection
                    if (tutorialHasStartedDragging || playerConnections.isNotEmpty()) {
                        delay(800) // Brief pause before moving on
                        GameStateManager.nextTutorialStep()
                    }
                }
                2 -> {
                    // Step 2: Wrong connection - wait for heart loss
                    if (hearts < previousHearts.intValue) {
                        delay(1500) // Give user time to see the heart loss
                        GameStateManager.nextTutorialStep()
                        previousHearts.intValue = hearts
                    }
                }
                3 -> {
                    // Step 3: Hearts system message - this step has a continue button
                    // Progression handled by button click in TutorialInstructionCard
                }
                4 -> {
                    // Step 4: Hints available - wait for hint use or any new connection
                    if (previousConnectionCount.intValue == 0) {
                        // Initialize the count when we first enter this step
                        previousConnectionCount.intValue = playerConnections.size
                    }
                    
                    if (showVisualHints || playerConnections.size > previousConnectionCount.intValue) {
                        delay(1000) // Give user time to see the hint or connection
                        GameStateManager.nextTutorialStep()
                        previousConnectionCount.intValue = 0 // Reset for future use
                    }
                }
                5 -> {
                    // Step 5: Complete puzzle - handled in isCompleted LaunchedEffect
                }
            }
        }
    }
    
    // Save global resources when leaving the screen
    DisposableEffect(Unit) {
        onDispose {
            GameStateManager.saveGlobalResources(context)
        }
    }
    
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF1E293B),
                        Color(0xFF0F172A)
                    )
                )
            )
    ) {
        // Background star field
        StarField()
        
        // Falling stars animation (subtle during gameplay)
        FallingStars(
            intervalSeconds = 12, // New falling star every 12 seconds (less frequent during gameplay)
            maxStars = 1 // Maximum 1 falling star at once
        )
        
        // Game content
        if (isLandscape) {
            // Landscape layout - horizontal arrangement
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Left side - controls and info (scrollable)
                Column(
                    modifier = Modifier
                        .weight(0.4f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LandscapeGameControls(
                        puzzle = puzzle,
                        onBack = onBack,
                        hearts = hearts,
                        hintsRemaining = hintsRemaining,
                        scope = scope,
                        setShowVisualHints = { showVisualHints = it },
                        levelFailed = levelFailed,
                        isInTutorialMode = isInTutorialMode,
                        tutorialStep = tutorialStep
                    )
                }
                
                // Right side - puzzle canvas
                Box(
                    modifier = Modifier
                        .weight(0.6f)
                        .fillMaxHeight()
                ) {
                    PuzzleCanvas(
                        puzzle = puzzle,
                        showHints = showVisualHints,
                        onCreateConnection = { star1, star2 ->
                            GameStateManager.createConnection(star1, star2)
                        }
                    )
                    
                    // Tutorial touch guides removed - no animations in tutorial
                }
            }
        } else {
            // Portrait layout - vertical arrangement (original)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
            // Header with left-aligned puzzle name to avoid camera notch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left side: Back button and puzzle name
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            SoundManager.playButtonClickSound(context)
                            // If in tutorial mode, end tutorial to restore hearts/hints
                            if (isInTutorialMode) {
                                GameStateManager.endInteractiveTutorial()
                            }
                            onBack() // Navigate immediately
                            // Reset state in parallel
                            scope.launch {
                                GameStateManager.resetPuzzleState()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White
                        )
                    }

                    // Responsive title size for small screens
                    val titleFontSize = if (configuration.screenWidthDp <= 360) 18.sp else 22.sp
                    Text(
                        text = stringResource(puzzle.nameResId),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = titleFontSize
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Hearts display on the right (fixed size)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(GameStateManager.MAX_HEARTS) { index ->
                        Icon(
                            imageVector = if (index < hearts) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = if (index < hearts) Color.Red else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            
            // Description and Stats card OR Tutorial instruction panel
            if (isInTutorialMode) {
                // Tutorial instruction panel in place of stats
                TutorialInstructionCard(
                    step = tutorialStep,
                    onNext = { GameStateManager.nextTutorialStep() },
                    onSkip = { GameStateManager.endInteractiveTutorial() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )
            } else {
                // Puzzle description card
                GlassmorphismCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                    ,
                    contentPadding = 8.dp
                ) {
                    // Puzzle description
                    Text(
                        text = stringResource(puzzle.descriptionResId),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = Color.White.copy(alpha = 0.9f),
                            fontWeight = FontWeight.Medium,
                            fontSize = 18.sp
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                    )
                }
            }
            
            // Puzzle canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                PuzzleCanvas(
                    puzzle = puzzle,
                    showHints = showVisualHints,
                    onCreateConnection = { star1, star2 ->
                        GameStateManager.createConnection(star1, star2)
                    }
                )
                
                // Tutorial touch guides removed - no animations in tutorial
            }
            
            // Action buttons (Hint and Restart)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isAdReady by remember {
                    AdManager.isAdReady
                }.collectAsState()
                val isNetworkConnected by remember {
                    NetworkManager.isConnected
                }.collectAsState()
                
                // Show ad button only when ad is actually ready
                val shouldShowAdButton = isNetworkConnected && isAdReady
                
                if (hintsRemaining > 0) {
                    // Regular hint button when hints are available
                    val shouldHighlight by remember {
                        derivedStateOf {
                            isInTutorialMode && tutorialStep == 4
                        }
                    }
                    
                    if (shouldHighlight) {
                        // Add pulsing highlight effect for tutorial step 4 (hints)
                        val infiniteTransition = rememberInfiniteTransition(label = "hint_highlight")
                        val highlightAlpha by infiniteTransition.animateFloat(
                            initialValue = 0.3f,
                            targetValue = 0.8f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1000, easing = EaseInOutSine),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "highlight_alpha"
                        )
                        
                        Box(
                            modifier = Modifier
                                .widthIn(min = 80.dp, max = 180.dp)
                                .border(
                                    width = 3.dp,
                                    color = Color.Yellow.copy(alpha = highlightAlpha),
                                    shape = RoundedCornerShape(24.dp)
                                )
                                .padding(3.dp)
                        ) {
                            Button(
                                onClick = {
                                    SoundManager.playButtonClickSound(context)
                                    val hintUsed = GameStateManager.useHint()
                                    if (hintUsed) {
                                        showVisualHints = true
                                        scope.launch {
                                            delay(3000) // Show visual hint for 3 seconds
                                            showVisualHints = false
                                            GameStateManager.clearCurrentHint()
                                        }
                                        
                                        // Progress tutorial if on step 4
                                        if (isInTutorialMode && tutorialStep == 4) {
                                            scope.launch {
                                                delay(1000) // Wait a moment to see the hint
                                                GameStateManager.nextTutorialStep()
                                            }
                                        }
                                    }
                                },
                                enabled = !levelFailed,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CosmicPurple,
                                    disabledContainerColor = CosmicPurple.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lightbulb,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                Text(hintsRemaining.toString())
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                SoundManager.playButtonClickSound(context)
                                val hintUsed = GameStateManager.useHint()
                                if (hintUsed) {
                                    showVisualHints = true
                                    scope.launch {
                                        delay(3000) // Show visual hint for 3 seconds
                                        showVisualHints = false
                                        GameStateManager.clearCurrentHint()
                                    }
                                }
                            },
                            enabled = isHintButtonEnabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CosmicPurple,
                                disabledContainerColor = CosmicPurple.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier.widthIn(min = 80.dp, max = 180.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lightbulb,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(hintsRemaining.toString())
                        }
                    }
                } else if (shouldShowAdButton && !levelFailed) {
                    // Watch ad for hint button when no hints available
                    Button(
                        onClick = {
                            SoundManager.playButtonClickSound(context)
                            AdManager.showRewardedAdForHint(
                                activity = context as Activity,
                                onRewardEarned = {
                                    GameStateManager.addHints(1, "ad_reward")
                                    // Track that user watched an ad
                                    ProgressManager.markAdWatched()
                                },
                                onAdFailed = { /* Handle failure silently */ }
                            )
                        },
                        enabled = true,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF4CAF50)
                        ),
                        modifier = Modifier.widthIn(min = 140.dp, max = 180.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(stringResource(R.string.ad_button))
                    }
                } else {
                    // Disabled hint button when no hints and no ad available
                    Button(
                        onClick = { },
                        enabled = false,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CosmicPurple,
                            disabledContainerColor = CosmicPurple.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.widthIn(min = 80.dp, max = 180.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(stringResource(R.string.no_hints_button))
                    }
                }
                
                IconButton(
                    onClick = {
                        SoundManager.playButtonClickSound(context)
                        GameStateManager.loadPuzzle(puzzle)
                        showVisualHints = false
                    },
                    enabled = !levelFailed,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.restart_button),
                        tint = if (levelFailed) Color.White.copy(alpha = 0.3f) else Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            
            }
        }
        
        // No text hint overlay needed - visual hint is enough
        
        // Completion overlay
        if (showCompletion) {
            CompletionOverlay(
                puzzle = puzzle,
                stars = completionStars,
                onBackToMenu = {
                    // Hide overlay immediately to avoid any flash
                    showCompletion = false
                    // Stop UI sounds (keep background music)
                    SoundManager.stopUiSounds()
                    // If in tutorial mode, end tutorial to restore hearts/hints
                    if (isInTutorialMode) {
                        GameStateManager.endInteractiveTutorial()
                    }
                    onBackToMain() // Always return to main screen
                    // Reset state in parallel
                    scope.launch {
                        GameStateManager.resetPuzzleState()
                    }
                },
                onRestart = {
                    // Hide overlay and restart current level
                    showCompletion = false
                    SoundManager.stopUiSounds()
                    hasPlayedCompletionSound = false
                    GameStateManager.loadPuzzle(puzzle)
                    showVisualHints = false
                },
                onNextLevel = { nextPuzzleId ->
                    // Hide overlay immediately to avoid any flash
                    showCompletion = false
                    // Stop UI sounds (keep background music)
                    SoundManager.stopUiSounds()
                    // Reset state before navigating to next
                    GameStateManager.resetPuzzleState()
                    onNextLevel(nextPuzzleId)
                }
            )
        }
        
        // Level failed overlay
        if (levelFailed) {
            LevelFailedOverlay(
                onBackToMenu = {
                    // If in tutorial mode, end tutorial to restore hearts/hints
                    if (isInTutorialMode) {
                        GameStateManager.endInteractiveTutorial()
                    }
                    onBackToMain() // Always return to main screen
                    // Reset state in parallel
                    scope.launch {
                        GameStateManager.resetPuzzleState()
                    }
                },
                onWatchAd = {
                    AdManager.showRewardedAdForHeart(
                        activity = context as Activity,
                        onRewardEarned = { 
                            GameStateManager.addHearts(1, "ad_reward")
                            // Track that user watched an ad
                            ProgressManager.markAdWatched()
                        },
                        onAdFailed = { /* Handle failure silently */ }
                    )
                }
            )
        }
    }
}

@Composable
private fun CompletionOverlay(
    puzzle: Puzzle,
    stars: Int,
    onBackToMenu: () -> Unit,
    onRestart: () -> Unit,
    onNextLevel: (Int) -> Unit
) {
    val scale = remember { Animatable(0f) }
    
    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }
    
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenHeightDp < configuration.screenWidthDp
    val isSmallScreen = configuration.screenHeightDp <= 640 || configuration.screenWidthDp <= 360
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center
    ) {
        GlassmorphismCard(
            modifier = Modifier
                .fillMaxWidth(if (isLandscape) 0.5f else 0.9f)
                .scale(scale.value),
            opacity = 0.3f
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(
                        when {
                            isLandscape -> 16.dp
                            isSmallScreen -> 16.dp
                            else -> 32.dp
                        }
                    )
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val completionMessage = when (stars) {
                    3 -> stringResource(R.string.completion_perfect)
                    2 -> stringResource(R.string.completion_great_job)
                    1 -> stringResource(R.string.completion_well_done)
                    else -> stringResource(R.string.completion_puzzle_complete)
                }
                
                Text(
                    text = completionMessage,
                    style = (
                        if (isLandscape || isSmallScreen) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge
                    ).copy(
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    ),
                    textAlign = TextAlign.Center
                )
                
                Spacer(modifier = Modifier.height(
                    when {
                        isLandscape -> 12.dp
                        isSmallScreen -> 16.dp
                        else -> 24.dp
                    }
                ))
                
                // Stars
                Row(
                    horizontalArrangement = Arrangement.spacedBy(
                        when {
                            isLandscape -> 12.dp
                            isSmallScreen -> 12.dp
                            else -> 16.dp
                        }
                    )
                ) {
                    repeat(3) { index ->
                        val earned = index < stars
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = if (earned) StarGlowColor else Color.White.copy(alpha = 0.2f),
                            modifier = Modifier
                                .size(
                                    when {
                                        isLandscape -> 36.dp
                                        isSmallScreen -> 40.dp
                                        else -> 48.dp
                                    }
                                )
                                .scale(if (earned) 1.2f else 1f)
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(
                    when {
                        isLandscape -> 12.dp
                        isSmallScreen -> 16.dp
                        else -> 24.dp
                    }
                ))
                
                
                Spacer(modifier = Modifier.height(
                    when {
                        isLandscape -> 16.dp
                        isSmallScreen -> 16.dp
                        else -> 32.dp
                    }
                ))
                
                // Check if there's a next level
                val nextPuzzle = dev.piakovenko.stellarconnect.data.PuzzleRepository.getPuzzleAfter(puzzle.id)
                
                // Buttons
                if (nextPuzzle != null) {
                    // Show both buttons if next level exists
                    if (isLandscape) {
                        // In landscape mode, use vertical layout for consistency
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Button(
                                onClick = {
                                    // Delegate to parent handler which hides overlay and resets state
                                    onNextLevel(nextPuzzle.id)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CosmicPurple
                                )
                            ) {
                                Text(stringResource(R.string.next_level_button), fontSize = 14.sp)
                            }
                            
                            OutlinedButton(
                                onClick = onRestart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f))
                            ) {
                                Text(stringResource(R.string.restart_button), fontSize = 14.sp)
                            }
                            
                            OutlinedButton(
                                onClick = onBackToMenu,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f))
                            ) {
                                Text(stringResource(R.string.menu_button), fontSize = 14.sp)
                            }
                        }
                    } else {
                        // Portrait mode - vertical arrangement
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Button(
                                onClick = { onNextLevel(nextPuzzle.id) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isSmallScreen) 48.dp else 56.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CosmicPurple
                                )
                            ) {
                                Text(stringResource(R.string.next_level_button))
                            }
                            
                            OutlinedButton(
                                onClick = onRestart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isSmallScreen) 40.dp else 48.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f))
                            ) {
                                Text(stringResource(R.string.restart_button))
                            }
                            
                            OutlinedButton(
                                onClick = onBackToMenu,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isSmallScreen) 40.dp else 48.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f))
                            ) {
                                Text(stringResource(R.string.menu_button))
                            }
                        }
                    }
                } else {
                    // Only show menu button if this is the last level
                    Button(
                        onClick = onBackToMenu,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(
                                when {
                                    isLandscape -> 40.dp
                                    isSmallScreen -> 48.dp
                                    else -> 56.dp
                                }
                            ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CosmicPurple
                        )
                    ) {
                        Text(
                            stringResource(R.string.back_to_menu_button),
                            fontSize = if (isLandscape || isSmallScreen) 14.sp else 16.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelFailedOverlay(
    onBackToMenu: () -> Unit,
    onWatchAd: () -> Unit,
) {
    val scale = remember { Animatable(0f) }
    
    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }
    
    val configuration = LocalConfiguration.current
    val isSmallScreen = configuration.screenHeightDp <= 640 || configuration.screenWidthDp <= 360

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f)),
        contentAlignment = Alignment.Center
    ) {
        GlassmorphismCard(
            modifier = Modifier
                .scale(scale.value)
                .padding(if (isSmallScreen) 20.dp else 32.dp),
            opacity = 0.2f
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isSmallScreen) 12.dp else 16.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(if (isSmallScreen) 16.dp else 24.dp)
            ) {
                // Failed icon
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = Color.Red,
                    modifier = Modifier.size(if (isSmallScreen) 48.dp else 64.dp)
                )
                
                Text(
                    text = stringResource(R.string.level_failed_title),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    ),
                    textAlign = TextAlign.Center
                )
                
                Text(
                    text = stringResource(R.string.level_failed_message),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = Color.White.copy(alpha = 0.8f)
                    ),
                    textAlign = TextAlign.Center
                )
                
                Spacer(modifier = Modifier.height(if (isSmallScreen) 16.dp else 24.dp))
                
                // Monetization options
                val isAdReady by remember {
                    AdManager.isAdReady
                }.collectAsState()
                val isNetworkConnected by remember {
                    NetworkManager.isConnected
                }.collectAsState()
                
                val shouldShowAdButton = isNetworkConnected && isAdReady
                
                Column(
                    verticalArrangement = Arrangement.spacedBy(if (isSmallScreen) 8.dp else 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Watch Ad button (show if conditions are met)
                    if (shouldShowAdButton) {
                        Button(
                            onClick = {
                                onWatchAd()
                            },
                            enabled = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (isSmallScreen) 48.dp else 60.dp)
                                .padding(horizontal = 16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF4CAF50)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayCircle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.watch_ad_for_heart),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                    
                }
                
                Spacer(modifier = Modifier.height(if (isSmallScreen) 12.dp else 16.dp))
                
                // Alternative actions - only Wait button that returns to main screen
                Button(
                    onClick = onBackToMenu,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isSmallScreen) 44.dp else 48.dp)
                        .padding(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CosmicPurple
                    )
                ) {
                    val timeUntilNextHeart = GameStateManager.getTimeUntilNextHeart()
                    val minutes = ((timeUntilNextHeart + 59) / 60).toInt()
                    Text(stringResource(R.string.wait_button, minutes))
                }
            }
        }
    }
}

@Composable
private fun LandscapeGameControls(
    puzzle: Puzzle,
    onBack: () -> Unit,
    hearts: Int,
    hintsRemaining: Int,
    scope: CoroutineScope,
    setShowVisualHints: (Boolean) -> Unit,
    levelFailed: Boolean,
    isInTutorialMode: Boolean,
    tutorialStep: Int
) {
    LocalContext.current
    // Header with back button and hearts
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = {
            // If in tutorial mode, end tutorial to restore hearts/hints
            if (isInTutorialMode) {
                GameStateManager.endInteractiveTutorial()
            }
            onBack() // Navigate immediately
            // Reset state in parallel
            scope.launch {
                GameStateManager.resetPuzzleState()
            }
        }) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = Color.White
            )
        }
        
        // Hearts display
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            repeat(GameStateManager.MAX_HEARTS) { index ->
                Icon(
                    imageVector = if (index < hearts) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = null,
                    tint = if (index < hearts) Color.Red else Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
    
    // Puzzle name
    Text(
        text = stringResource(puzzle.nameResId),
        style = MaterialTheme.typography.headlineMedium.copy(
            color = Color.White,
            fontWeight = FontWeight.Bold
        ),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    
    // Tutorial instruction panel OR Description and Compact stats
    if (isInTutorialMode) {
        // Tutorial instruction panel replaces stats card
        TutorialInstructionCard(
            step = tutorialStep,
            onNext = { GameStateManager.nextTutorialStep() },
            onSkip = { GameStateManager.endInteractiveTutorial() },
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        // Puzzle description card
        GlassmorphismCard(
            modifier = Modifier.fillMaxWidth(),
            opacity = 0.15f,
            contentPadding = 8.dp
        ) {
            // Puzzle description
            Text(
                text = stringResource(puzzle.descriptionResId),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = Color.White.copy(alpha = 0.9f),
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
            )
        }
    }
    
    // Action buttons - more compact
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val isAdReady by remember {
            AdManager.isAdReady
        }.collectAsState()
        val isNetworkConnected by remember {
            NetworkManager.isConnected
        }.collectAsState()
        val context = LocalContext.current
        
        val shouldShowAdButton = isNetworkConnected && isAdReady
        
        if (hintsRemaining > 0) {
            // Regular hint button when hints are available
            val shouldHighlight = isInTutorialMode && tutorialStep == 4
            
            if (shouldHighlight) {
                // Add pulsing highlight effect for tutorial step 4
                val infiniteTransition = rememberInfiniteTransition(label = "hint_highlight")
                val highlightAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.3f,
                    targetValue = 0.8f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1000, easing = EaseInOutSine),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "highlight_alpha"
                )
                
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 3.dp,
                            color = Color.Yellow.copy(alpha = highlightAlpha),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .padding(3.dp)
                ) {
                    Button(
                        onClick = {
                            SoundManager.playButtonClickSound(context)
                            val hintUsed = GameStateManager.useHint()
                            if (hintUsed) {
                                setShowVisualHints(true)
                                scope.launch {
                                    delay(3000)
                                    setShowVisualHints(false)
                                    GameStateManager.clearCurrentHint()
                                }
                                // Progress tutorial if on step 4
                                if (isInTutorialMode && tutorialStep == 4) {
                                    scope.launch {
                                        delay(1000) // Wait a moment to see the hint
                                        GameStateManager.nextTutorialStep()
                                    }
                                }
                            }
                        },
                        enabled = !levelFailed,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CosmicPurple,
                            disabledContainerColor = CosmicPurple.copy(alpha = 0.3f)
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lightbulb,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(hintsRemaining.toString(), fontSize = 12.sp)
                        }
                    }
                }
            } else {
                Button(
                    onClick = {
                        SoundManager.playButtonClickSound(context)
                        val hintUsed = GameStateManager.useHint()
                        if (hintUsed) {
                            setShowVisualHints(true)
                            scope.launch {
                                delay(3000)
                                setShowVisualHints(false)
                                GameStateManager.clearCurrentHint()
                            }
                        }
                    },
                    enabled = !levelFailed && (!isInTutorialMode || tutorialStep == 4),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CosmicPurple,
                        disabledContainerColor = CosmicPurple.copy(alpha = 0.3f)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(hintsRemaining.toString(), fontSize = 12.sp)
                    }
                }
            }
        } else if (shouldShowAdButton && !levelFailed) {
            // Watch ad for hint button when no hints available
            Button(
                onClick = {
                    SoundManager.playButtonClickSound(context)
                    AdManager.showRewardedAdForHint(
                        activity = context as Activity,
                        onRewardEarned = {
                            GameStateManager.addHints(1, "ad_reward")
                            // Track that user watched an ad
                            ProgressManager.markAdWatched()
                        },
                        onAdFailed = { /* Handle failure silently */ }
                    )
                },
                enabled = true,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF4CAF50)
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lightbulb,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(stringResource(R.string.ad_button), fontSize = 10.sp)
                }
            }
        } else {
            // Disabled hint button when no hints and no ad available
            Button(
                onClick = { },
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CosmicPurple,
                    disabledContainerColor = CosmicPurple.copy(alpha = 0.3f)
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lightbulb,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(stringResource(R.string.no_hints_button), fontSize = 12.sp)
                }
            }
        }
        
        // Restart button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            IconButton(
                onClick = {
                    SoundManager.playButtonClickSound(context)
                    GameStateManager.loadPuzzle(puzzle)
                    setShowVisualHints(false)
                },
                enabled = !levelFailed,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.restart_button),
                    tint = if (levelFailed) Color.White.copy(alpha = 0.3f) else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
