package dev.piakovenko.stellarconnect.ui.screens

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.piakovenko.stellarconnect.BuildConfig
import dev.piakovenko.stellarconnect.R
import dev.piakovenko.stellarconnect.managers.AdManager
import dev.piakovenko.stellarconnect.managers.GameStateManager
import dev.piakovenko.stellarconnect.managers.LanguageManager
import dev.piakovenko.stellarconnect.managers.NetworkManager
import dev.piakovenko.stellarconnect.managers.ProgressManager
import dev.piakovenko.stellarconnect.managers.SoundManager
import dev.piakovenko.stellarconnect.ui.components.GlassmorphismCard
import dev.piakovenko.stellarconnect.ui.components.LanguageSelector
import dev.piakovenko.stellarconnect.ui.components.StarField
import dev.piakovenko.stellarconnect.ui.components.FallingStars
import dev.piakovenko.stellarconnect.ui.theme.CosmicPurple
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

// Data class for responsive layout values to reduce recompositions
private data class ResponsiveLayout(
    val titleFontSize: androidx.compose.ui.unit.TextUnit,
    val subtitleFontSize: androidx.compose.ui.unit.TextUnit,
    val buttonHeight: androidx.compose.ui.unit.Dp,
    val iconSize: androidx.compose.ui.unit.Dp,
    val titleSpacing: androidx.compose.ui.unit.Dp,
    val resourceSpacing: androidx.compose.ui.unit.Dp,
    val buttonSpacing: androidx.compose.ui.unit.Dp,
    val bottomSpacing: androidx.compose.ui.unit.Dp
)

@Composable
fun MainScreen(
    onPlayContinue: () -> Unit,
    onLevels: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenHeightDp < configuration.screenWidthDp
    rememberCoroutineScope()
    
    // Observe global resources
    val hearts by GameStateManager.hearts.collectAsState()
    val hints by GameStateManager.hintsRemaining.collectAsState()
    val isTutorialCompleted by GameStateManager.isTutorialCompleted.collectAsState()
    
    // Observe language changes to ensure UI refreshes with correct locale
    val currentLanguage by LanguageManager.currentLanguage.collectAsState()

    // Volume and vibration state from SoundManager
    var isMuted by remember { mutableStateOf(SoundManager.isMuted()) }
    var isVibrationDisabled by remember { mutableStateOf(SoundManager.isVibrationDisabled()) }

    // Optimized resource restoration check - use timer instead of infinite loop
    LaunchedEffect(context) {
        // Check immediately
        GameStateManager.checkAndRestoreResources(context)
        
        // Then check periodically with a timer-based approach
        while (isActive) {
            delay(5000) // Check every 5 seconds instead of every second
            if (isActive) {
                GameStateManager.checkAndRestoreResources(context)
            }
        }
    }
    
    // Optimized progress check with derivedStateOf
    val hasProgress by remember {
        derivedStateOf {
            // Check if any puzzle beyond the first is unlocked
            ProgressManager.isPuzzleCompleted(1)
        }
    }
    
    // Cleanup when leaving the screen
    DisposableEffect(Unit) {
        onDispose {
            // Save any pending state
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
        
        // Falling stars animation
        FallingStars(
            intervalSeconds = 6, // New falling star every 6 seconds
            maxStars = 2 // Maximum 2 falling stars at once
        )

        // Show main content after initialization
        // Force recomposition when language changes by using key
        androidx.compose.runtime.key(currentLanguage) {
            if (isLandscape) {
                LandscapeMainLayout(
                    hearts = hearts,
                    hints = hints,
                    isMuted = isMuted,
                    isVibrationDisabled = isVibrationDisabled,
                    onVolumeToggle = {
                        isMuted = !isMuted
                        SoundManager.setMuted(isMuted, context)
                    },
                    onVibrationToggle = {
                        isVibrationDisabled = !isVibrationDisabled
                        SoundManager.setVibrationDisabled(isVibrationDisabled, context)
                    },
                    hasProgress = hasProgress,
                    isTutorialCompleted = isTutorialCompleted,
                    onPlayContinue = onPlayContinue,
                    onLevels = onLevels
                )
            } else {
                PortraitMainLayout(
                    hearts = hearts,
                    hints = hints,
                    isMuted = isMuted,
                    isVibrationDisabled = isVibrationDisabled,
                    onVolumeToggle = {
                        isMuted = !isMuted
                        SoundManager.setMuted(isMuted, context)
                    },
                    onVibrationToggle = {
                        isVibrationDisabled = !isVibrationDisabled
                        SoundManager.setVibrationDisabled(isVibrationDisabled, context)
                    },
                    hasProgress = hasProgress,
                    isTutorialCompleted = isTutorialCompleted,
                    onPlayContinue = onPlayContinue,
                    onLevels = onLevels
                )
            }
        }
    }
}

@Composable
private fun PortraitMainLayout(
    hearts: Int,
    hints: Int,
    isMuted: Boolean,
    isVibrationDisabled: Boolean,
    onVolumeToggle: () -> Unit,
    onVibrationToggle: () -> Unit,
    hasProgress: Boolean,
    isTutorialCompleted: Boolean,
    onPlayContinue: () -> Unit,
    onLevels: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    
    // Optimized responsive sizing with derivedStateOf
    val responsiveLayout by remember {
        derivedStateOf {
            val screenHeight = configuration.screenHeightDp.dp
            val isSmallScreen = screenHeight < 700.dp
            
            ResponsiveLayout(
                titleFontSize = if (isSmallScreen) 26.sp else 32.sp,
                subtitleFontSize = if (isSmallScreen) 14.sp else 16.sp,
                buttonHeight = if (isSmallScreen) 52.dp else 64.dp,
                iconSize = if (isSmallScreen) 20.dp else 24.dp,
                titleSpacing = if (isSmallScreen) 32.dp else 40.dp,
                resourceSpacing = if (isSmallScreen) 16.dp else 24.dp,
                buttonSpacing = if (isSmallScreen) 12.dp else 16.dp,
                bottomSpacing = if (isSmallScreen) 16.dp else 32.dp
            )
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top bar with language selector on left and controls on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Language selector on the left
            LanguageSelector()
            
            // Controls on the right
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = {
                    SoundManager.playButtonClickSound(context)
                    onVibrationToggle()
                }) {
                    Icon(
                        imageVector = Icons.Default.Vibration,
                        contentDescription = if (isVibrationDisabled) stringResource(R.string.cd_enable_vibration) else stringResource(R.string.cd_disable_vibration),
                        tint = if (isVibrationDisabled) Color.White.copy(alpha = 0.5f) else Color.White,
                        modifier = Modifier.size(responsiveLayout.iconSize)
                    )
                }
                IconButton(onClick = {
                    SoundManager.playButtonClickSound(context)
                    onVolumeToggle()
                }) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (isMuted) stringResource(R.string.cd_unmute) else stringResource(R.string.cd_mute),
                        tint = Color.White,
                        modifier = Modifier.size(responsiveLayout.iconSize)
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(responsiveLayout.titleSpacing))
        
        // App Title
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = responsiveLayout.titleFontSize,
                letterSpacing = if (responsiveLayout.titleFontSize == 26.sp) 1.sp else 1.5.sp
            ),
            textAlign = TextAlign.Center
        )
        
        Text(
            text = stringResource(R.string.main_subtitle),
            style = MaterialTheme.typography.bodyLarge.copy(
                color = Color.White.copy(alpha = 0.8f),
                fontSize = responsiveLayout.subtitleFontSize
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )
        
        Spacer(modifier = Modifier.height(responsiveLayout.resourceSpacing))
        
        // Resources Card
        ResourcesCard(
            hearts = hearts, 
            hints = hints
        )
        
        Spacer(modifier = Modifier.weight(1f))
        
        // Action Buttons
        Column(
            verticalArrangement = Arrangement.spacedBy(responsiveLayout.buttonSpacing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Play/Continue Button
            Button(
                onClick = {
                    SoundManager.playButtonClickSound(context)
                    if (!isTutorialCompleted) {
                        GameStateManager.startInteractiveTutorial()
                        onPlayContinue()
                    } else {
                        onPlayContinue()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(responsiveLayout.buttonHeight),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CosmicPurple
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (responsiveLayout.titleFontSize == 26.sp) 8.dp else 12.dp)
                ) {
                    Icon(
                        imageVector = if (hasProgress) Icons.Default.PlayArrow else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(responsiveLayout.iconSize)
                    )
                    Text(
                        text = if (hasProgress) stringResource(R.string.continue_button) else stringResource(R.string.play_button),
                        style = (if (responsiveLayout.titleFontSize == 26.sp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
            
            // Levels Button
            OutlinedButton(
                onClick = {
                    SoundManager.playButtonClickSound(context)
                    onLevels()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(responsiveLayout.buttonHeight),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Color.White
                ),
                border = ButtonDefaults.outlinedButtonBorder.copy(
                    width = 2.dp
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (responsiveLayout.titleFontSize == 26.sp) 8.dp else 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.GridView,
                        contentDescription = null,
                        modifier = Modifier.size(responsiveLayout.iconSize)
                    )
                    Text(
                        text = stringResource(R.string.levels_button),
                        style = (if (responsiveLayout.titleFontSize == 26.sp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            // Debug Reset quick action moved to header icon
        }
        
        Spacer(modifier = Modifier.height(responsiveLayout.bottomSpacing))
    }
}

@Composable
private fun LandscapeMainLayout(
    hearts: Int,
    hints: Int,
    isMuted: Boolean,
    isVibrationDisabled: Boolean,
    onVolumeToggle: () -> Unit,
    onVibrationToggle: () -> Unit,
    hasProgress: Boolean,
    isTutorialCompleted: Boolean,
    onPlayContinue: () -> Unit,
    onLevels: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    
    // Optimized responsive sizing for landscape with derivedStateOf
    val responsiveLayout by remember {
        derivedStateOf {
            val screenHeight = configuration.screenHeightDp.dp
            val isSmallScreen = screenHeight < 500.dp // Different threshold for landscape
            
            ResponsiveLayout(
                titleFontSize = if (isSmallScreen) 24.sp else 28.sp,
                subtitleFontSize = if (isSmallScreen) 12.sp else 14.sp,
                buttonHeight = if (isSmallScreen) 48.dp else 56.dp,
                iconSize = if (isSmallScreen) 18.dp else 20.dp,
                titleSpacing = if (isSmallScreen) 16.dp else 24.dp,
                resourceSpacing = if (isSmallScreen) 16.dp else 32.dp,
                buttonSpacing = if (isSmallScreen) 8.dp else 12.dp,
                bottomSpacing = 24.dp
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        // Left side - Title and description
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = responsiveLayout.titleFontSize,
                    letterSpacing = if (responsiveLayout.titleFontSize == 24.sp) 0.5.sp else 1.sp
                ),
                textAlign = TextAlign.Center
            )
            
            Text(
                text = stringResource(R.string.main_subtitle),
                style = MaterialTheme.typography.bodyLarge.copy(
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = responsiveLayout.subtitleFontSize
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        
        // Right side - Controls and buttons (scrollable)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with language selector on left and controls on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Language selector on the left
                LanguageSelector()
                
                // Controls on the right
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { 
                        SoundManager.playButtonClickSound(context)
                        onVibrationToggle()
                    }) {
                        Icon(
                            imageVector = Icons.Default.Vibration,
                            contentDescription = if (isVibrationDisabled) stringResource(R.string.cd_enable_vibration) else stringResource(R.string.cd_disable_vibration),
                            tint = if (isVibrationDisabled) Color.White.copy(alpha = 0.5f) else Color.White,
                            modifier = Modifier.size(responsiveLayout.iconSize)
                        )
                    }
                    IconButton(onClick = {
                        SoundManager.playButtonClickSound(context)
                        onVolumeToggle()
                    }) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isMuted) stringResource(R.string.cd_unmute) else stringResource(R.string.cd_mute),
                            tint = Color.White,
                            modifier = Modifier.size(responsiveLayout.iconSize)
                        )
                    }
                }
            }
            
            // Top spacing for content
            Spacer(modifier = Modifier.height(responsiveLayout.titleSpacing))
            
            // Resources Card
            ResourcesCard(
                hearts = hearts, 
                hints = hints
            )
            
            Spacer(modifier = Modifier.height(responsiveLayout.resourceSpacing))
            
            // Action Buttons
            Column(
                verticalArrangement = Arrangement.spacedBy(responsiveLayout.buttonSpacing),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Play/Continue Button
                Button(
                    onClick = {
                        if (!isTutorialCompleted) {
                            GameStateManager.startInteractiveTutorial()
                            onPlayContinue()
                        } else {
                            onPlayContinue()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(responsiveLayout.buttonHeight),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CosmicPurple
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (responsiveLayout.titleFontSize == 24.sp) 6.dp else 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(responsiveLayout.iconSize)
                        )
                        Text(
                            text = if (hasProgress) stringResource(R.string.continue_button) else stringResource(R.string.play_button),
                            style = (if (responsiveLayout.titleFontSize == 24.sp) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium).copy(
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
                
                // Levels Button
                OutlinedButton(
                    onClick = {
                        SoundManager.playButtonClickSound(context)
                        onLevels()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(responsiveLayout.buttonHeight),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    ),
                    border = ButtonDefaults.outlinedButtonBorder.copy(
                        width = 2.dp
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (responsiveLayout.titleFontSize == 24.sp) 6.dp else 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GridView,
                            contentDescription = null,
                            modifier = Modifier.size(responsiveLayout.iconSize)
                        )
                        Text(
                            text = stringResource(R.string.levels_button),
                            style = (if (responsiveLayout.titleFontSize == 24.sp) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium).copy(
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

            }
            
            // Bottom padding for scroll content
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ResourcesCard(
    hearts: Int,
    hints: Int,
) {
    val context = LocalContext.current
    
    // Use remember with keys to preserve state during language changes
    val isAdReady by remember {
        AdManager.isAdReady
    }.collectAsState()

    val isNetworkConnected by remember {
        NetworkManager.isConnected  
    }.collectAsState()
    
    // Optimized resource filling check with derivedStateOf
    val canFillAnyResource by remember {
        derivedStateOf {
            hearts < GameStateManager.MAX_HEARTS || hints < GameStateManager.MAX_HINTS
        }
    }
    
    // Show ad button only when ad is actually ready
    val shouldShowAdButton by remember {
        derivedStateOf {
            isNetworkConnected && canFillAnyResource && isAdReady
        }
    }
    
    GlassmorphismCard(
        modifier = Modifier.fillMaxWidth(),
        opacity = 0.15f
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Resources display
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                ResourceItem(
                    icon = Icons.Default.Favorite,
                    value = hearts,
                    maxValue = GameStateManager.MAX_HEARTS,
                    tint = Color.Red,
                    getTimeUntilNext = { GameStateManager.getTimeUntilNextHeart() }
                )
                
                ResourceItem(
                    icon = Icons.Default.Lightbulb,
                    value = hints,
                    maxValue = GameStateManager.MAX_HINTS,
                    tint = Color(0xFFFFC107), // Yellow color
                    getTimeUntilNext = { GameStateManager.getTimeUntilNextHint() }
                )
            }
            
            // Single Watch Ad button (show if conditions are met)
            if (shouldShowAdButton) {
                Button(
                    onClick = {
                        SoundManager.playButtonClickSound(context)
                        if (isAdReady) {
                            // Prioritize hearts first, then hints
                            if (hearts < GameStateManager.MAX_HEARTS) {
                                AdManager.showRewardedAdForHeart(
                                    context as Activity,
                                    onRewardEarned = { 
                                        GameStateManager.addHearts(1, "ad_reward")
                                        // Track that user watched an ad
                                        ProgressManager.markAdWatched()
                                    },
                                    onAdFailed = { /* Handle failure */ }
                                )
                            } else if (hints < GameStateManager.MAX_HINTS) {
                                AdManager.showRewardedAdForHint(
                                    context as Activity,
                                    onRewardEarned = { 
                                        GameStateManager.addHints(1, "ad_reward")
                                        // Track that user watched an ad
                                        ProgressManager.markAdWatched()
                                    },
                                    onAdFailed = { /* Handle failure */ }
                                )
                            }
                        }
                    },
                    enabled = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF4CAF50) // Green
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = stringResource(R.string.cd_watch_ad),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ad_button),
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ResourceItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: Int,
    maxValue: Int,
    tint: Color,
    getTimeUntilNext: () -> Long
) {
    var timeUntilNext by remember { mutableLongStateOf(0L) }
    
    // Optimized timer updates - only update when value changes or every 1 seconds
    LaunchedEffect(value) {
        timeUntilNext = getTimeUntilNext()
        
        while (true) {
            delay(1000) // Update every 1 seconds instead of every second
            timeUntilNext = getTimeUntilNext()
        }
    }
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.widthIn(min = 100.dp)
    ) {
        // Icon at the top
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        
        // Amount text
        Text(
            text = "$value/$maxValue",
            style = MaterialTheme.typography.titleLarge.copy(
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        )
        
        // Show restoration timer if not at max
        if (timeUntilNext > 0) {
            val minutes = timeUntilNext / 60
            val seconds = timeUntilNext % 60
            Text(
                text = String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds),
                style = MaterialTheme.typography.bodySmall.copy(
                    color = Color.White.copy(alpha = 0.7f)
                ),
                textAlign = TextAlign.Center
            )
        }
    }
}
