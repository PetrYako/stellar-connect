package dev.piakovenko.stellarconnect.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.piakovenko.stellarconnect.data.PuzzleRepository
import dev.piakovenko.stellarconnect.managers.ProgressManager
import dev.piakovenko.stellarconnect.managers.GameStateManager
import dev.piakovenko.stellarconnect.managers.SoundManager
import dev.piakovenko.stellarconnect.models.Difficulty
import dev.piakovenko.stellarconnect.models.Puzzle
import dev.piakovenko.stellarconnect.ui.components.GlassmorphismCard
import dev.piakovenko.stellarconnect.ui.components.StarField
import dev.piakovenko.stellarconnect.ui.components.FallingStars
import dev.piakovenko.stellarconnect.ui.theme.*
import dev.piakovenko.stellarconnect.R

@Composable
fun LevelSelectionScreen(
    onPuzzleSelected: (Puzzle) -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val puzzles = PuzzleRepository.getAllPuzzles()
    val groupedByDifficulty = listOf(
        Difficulty.EASY to PuzzleRepository.easyPuzzles,
        Difficulty.MEDIUM to PuzzleRepository.mediumPuzzles,
        Difficulty.HARD to PuzzleRepository.hardPuzzles,
        Difficulty.EXPERT to PuzzleRepository.expertPuzzles
    )
    
    // Force recomposition of unlock states when screen is displayed
    var refreshKey by remember { mutableIntStateOf(0) }
    
    LaunchedEffect(Unit) {
        // Increment refresh key to force recalculation of unlock states
        refreshKey++
    }
    val configuration = LocalConfiguration.current
    
    // Responsive grid columns based on screen width
    val screenWidthDp = configuration.screenWidthDp
    val columns = when {
        screenWidthDp < 500 -> 2  // Small phones: 2 columns
        screenWidthDp < 800 -> 3  // Medium phones/small tablets: 3 columns
        else -> 4             // Large tablets: 4 columns
    }
    
    // Responsive spacing based on screen size
    val horizontalPadding = when {
        screenWidthDp < 350 -> 12.dp  // Very small screens
        screenWidthDp < 500 -> 16.dp  // Small screens
        else -> 20.dp                 // Medium and large screens
    }
    
    val cardSpacing = when {
        screenWidthDp < 350 -> 8.dp   // Very small screens
        screenWidthDp < 500 -> 12.dp  // Small screens  
        else -> 16.dp                 // Medium and large screens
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
        
        // Falling stars animation
        FallingStars(
            intervalSeconds = 8, // New falling star every 8 seconds
            maxStars = 1 // Maximum 1 falling star at once
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPadding)
        ) {
            // Header with back button and title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (screenWidthDp < 350) 16.dp else 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                // Back button
                if (onBack != null) {
                    // Simple debounce to prevent double-tap issues
                    var backEnabled by remember { mutableStateOf(true) }
                    IconButton(onClick = {
                        if (!backEnabled) return@IconButton
                        backEnabled = false
                        SoundManager.playButtonClickSound(context)
                        onBack()
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White
                        )
                    }
                    
                    Spacer(modifier = Modifier.width(8.dp))
                }

                // Title next to back button
                Text(
                    text = stringResource(R.string.levels_button),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                )
            }
            
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(cardSpacing),
                verticalArrangement = Arrangement.spacedBy(cardSpacing),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                // Render sections by difficulty with full-width headers
                groupedByDifficulty.forEach { (difficulty, sectionPuzzles) ->
                    if (sectionPuzzles.isNotEmpty()) {
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            DifficultySectionHeader(
                                title = when (difficulty) {
                                    Difficulty.EASY -> stringResource(R.string.difficulty_easy)
                                    Difficulty.MEDIUM -> stringResource(R.string.difficulty_medium)
                                    Difficulty.HARD -> stringResource(R.string.difficulty_hard)
                                    Difficulty.EXPERT -> stringResource(R.string.difficulty_expert)
                                },
                                horizontalPadding = horizontalPadding
                            )
                        }

                        items(sectionPuzzles) { puzzle ->
                            // Use refreshKey to force recalculation when needed
                            val isUnlocked = remember(puzzle.id, refreshKey) {
                                ProgressManager.isPuzzleUnlocked(puzzle.id)
                            }
                            val progress = remember(puzzle.id, refreshKey) {
                                ProgressManager.getPuzzleProgress(puzzle.id)
                            }
                            val isTutorialCompleted by GameStateManager.isTutorialCompleted.collectAsState()

                            PuzzleCard(
                                puzzle = puzzle,
                                isUnlocked = isUnlocked,
                                starsEarned = progress.starsEarned,
                                screenWidthDp = screenWidthDp,
                                onClick = {
                                    if (isUnlocked) {
                                // If selecting the first puzzle and tutorial not completed, start tutorial
                                val firstId = PuzzleRepository.getAllPuzzles().firstOrNull()?.id
                                if (firstId != null && puzzle.id == firstId && !isTutorialCompleted) {
                                    GameStateManager.startInteractiveTutorial()
                                }
                                        onPuzzleSelected(puzzle)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DifficultySectionHeader(title: String, horizontalPadding: androidx.compose.ui.unit.Dp) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge.copy(
            color = Color.White,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp)
            .padding(horizontal = horizontalPadding)
    )
}

@Composable
private fun PuzzleCard(
    puzzle: Puzzle,
    isUnlocked: Boolean,
    starsEarned: Int,
    screenWidthDp: Int,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    // Responsive sizing based on screen width - adjusted for high DPI screens
    val cardPadding = when {
        screenWidthDp < 350 -> 10.dp  // Very small screens
        screenWidthDp < 500 -> 14.dp  // Small screens (includes 360dp phones)
        else -> 16.dp                 // Medium and large screens
    }
    
    val elementSpacing = when {
        screenWidthDp < 350 -> 4.dp   // Very small screens
        screenWidthDp < 500 -> 6.dp   // Small screens
        else -> 8.dp                  // Medium and large screens
    }
    
    val iconSize = when {
        screenWidthDp < 350 -> 16.dp  // Very small screens
        screenWidthDp < 500 -> 18.dp  // Small screens
        else -> 20.dp                 // Medium and large screens
    }
    
    // Use aspect ratio instead of fixed height for better scaling (original layout)
    GlassmorphismCard(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.2f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = isUnlocked) {
                SoundManager.playButtonClickSound(context)
                onClick()
            },
        opacity = if (isUnlocked) 0.15f else 0.05f
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = cardPadding - 4.dp, // Move content slightly left
                    top = cardPadding / 2,  // Reduced top padding for stars
                    end = cardPadding,
                    bottom = cardPadding
                ),
            verticalArrangement = Arrangement.spacedBy(elementSpacing)
        ) {
            // Top row: Difficulty badge only
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                DifficultyBadge(
                    difficulty = puzzle.difficulty,
                    isUnlocked = isUnlocked,
                    screenWidthDp = screenWidthDp
                )
            }

            // Puzzle name
            Text(
                text = stringResource(puzzle.nameResId),
                style = when {
                    screenWidthDp < 350 -> MaterialTheme.typography.titleSmall
                    screenWidthDp < 500 -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.titleMedium
                }.copy(
                    color = if (isUnlocked) Color.White else Color.White.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                ),
                maxLines = 1, // Keep single line to avoid overlap
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            // Stars or lock under the name
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                if (!isUnlocked) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = stringResource(R.string.cd_locked),
                        tint = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(iconSize)
                    )
                } else {
                    StarRating(stars = starsEarned, iconSize = iconSize)
                }
            }
        }
    }
}

@Composable
private fun DifficultyBadge(
    difficulty: Difficulty, 
    isUnlocked: Boolean = true,
    screenWidthDp: Int,
    modifier: Modifier = Modifier
) {
    val (text, color) = when (difficulty) {
        Difficulty.EASY -> stringResource(R.string.difficulty_easy) to Color(0xFF4CAF50)
        Difficulty.MEDIUM -> stringResource(R.string.difficulty_medium) to Color(0xFFFFC107)
        Difficulty.HARD -> stringResource(R.string.difficulty_hard) to Color(0xFFFF9800)
        Difficulty.EXPERT -> stringResource(R.string.difficulty_expert) to Color(0xFFF44336)
    }
    
    val alpha = if (isUnlocked) 0.2f else 0.1f
    val textAlpha = if (isUnlocked) 1f else 0.5f
    
    // Responsive text style - improved for high DPI
    val textStyle = when {
        screenWidthDp < 350 -> MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
        screenWidthDp < 500 -> MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp)
        else -> MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
    }
    
    // Responsive padding
    val horizontalPadding = when {
        screenWidthDp < 350 -> 6.dp
        screenWidthDp < 500 -> 8.dp
        else -> 10.dp
    }
    
    val verticalPadding = when {
        screenWidthDp < 350 -> 2.dp
        screenWidthDp < 500 -> 3.dp
        else -> 4.dp
    }
    
    Surface(
        shape = MaterialTheme.shapes.small,
        color = color.copy(alpha = alpha),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = textStyle.copy(
                color = color.copy(alpha = textAlpha),
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            ),
            modifier = Modifier.padding(
                horizontal = horizontalPadding, 
                vertical = verticalPadding
            )
        )
    }
}

@Composable
private fun StarRating(stars: Int, iconSize: androidx.compose.ui.unit.Dp) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(
            when {
                iconSize < 20.dp -> 1.dp  // Very small screens
                iconSize < 22.dp -> 2.dp  // Small screens
                else -> 3.dp              // Medium and large screens
            }
        ),
        verticalAlignment = Alignment.CenterVertically // Align with badge baseline
    ) {
        repeat(3) { index ->
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = if (index < stars) StarGlowColor else Color.White.copy(alpha = 0.2f),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}



