package dev.piakovenko.stellarconnect

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.piakovenko.stellarconnect.data.PuzzleRepository
import dev.piakovenko.stellarconnect.managers.AdManager
import dev.piakovenko.stellarconnect.managers.GameStateManager
import dev.piakovenko.stellarconnect.managers.ManagerInitializer
import dev.piakovenko.stellarconnect.managers.NetworkManager
import dev.piakovenko.stellarconnect.managers.ProgressManager
import dev.piakovenko.stellarconnect.managers.SoundManager
import dev.piakovenko.stellarconnect.ui.components.StarField
import dev.piakovenko.stellarconnect.ui.screens.LevelSelectionScreen
import dev.piakovenko.stellarconnect.ui.screens.MainScreen
import dev.piakovenko.stellarconnect.ui.screens.PuzzleGameScreen
import dev.piakovenko.stellarconnect.ui.theme.StoriesInTheSkyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(updateBaseContextLocale(newBase))
    }

    private fun updateBaseContextLocale(context: Context): Context {
        // Get saved language preference
        val prefs = context.getSharedPreferences("language_prefs", MODE_PRIVATE)
        val savedLanguage = prefs.getString("selected_language", null)

        return if (savedLanguage != null) {
            val locale = Locale(savedLanguage)
            val config = Configuration(context.resources.configuration)
            config.setLocale(locale)
            Locale.setDefault(locale)
            context.createConfigurationContext(config)
        } else {
            context
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Install custom splash screen before calling super.onCreate()
        val splashScreen = installSplashScreen()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keep splash screen longer if needed (optional)
        splashScreen.setKeepOnScreenCondition {
            // Keep splash screen until critical managers are initialized
            !ManagerInitializer.initializationState.value.criticalManagersReady
        }

        // Initialize all managers asynchronously
        lifecycleScope.launch {
            try {
                ManagerInitializer.initializeManagers(this@MainActivity)
            } catch (_: Exception) {
            }
        }

        // Make fullscreen
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val windowInsetsController = WindowInsetsControllerCompat(window, window.decorView)
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        windowInsetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            StoriesInTheSkyTheme {
                val navController = rememberNavController()
                val initializationState by ManagerInitializer.initializationState.collectAsState()

                // Only show content after critical managers are initialized
                if (initializationState.criticalManagersReady) {
                    NavHost(
                        navController = navController,
                        startDestination = "main"
                    ) {
                        composable("main") {
                            MainScreen(
                                onPlayContinue = {
                                    // First-time: start tutorial on the first puzzle (L-shape by ordering)
                                    if (!GameStateManager.isTutorialCompleted.value) {
                                        GameStateManager.startInteractiveTutorial()
                                        val firstId =
                                            PuzzleRepository.getAllPuzzles().firstOrNull()?.id ?: 1
                                        navController.navigate("puzzle_game/$firstId")
                                    } else if (GameStateManager.isInTutorialMode.value) {
                                        // If tutorial already active for any reason, continue it
                                        val firstId =
                                            PuzzleRepository.getAllPuzzles().firstOrNull()?.id ?: 1
                                        navController.navigate("puzzle_game/$firstId")
                                    } else {
                                        // Navigate to next uncompleted level or first level
                                        val allPuzzles = PuzzleRepository.getAllPuzzles()
                                        var nextLevelId = allPuzzles.firstOrNull()?.id ?: 1

                                        // Find the first uncompleted level
                                        for (puzzle in allPuzzles) {
                                            if (!ProgressManager.isPuzzleCompleted(puzzle.id) && ProgressManager.isPuzzleUnlocked(
                                                    puzzle.id
                                                )
                                            ) {
                                                nextLevelId = puzzle.id
                                                break
                                            }
                                        }

                                        navController.navigate("puzzle_game/$nextLevelId")
                                    }
                                },
                                onLevels = {
                                    navController.navigate("level_selection")
                                }
                            )
                        }

                        composable("level_selection") {
                            LevelSelectionScreen(
                                onPuzzleSelected = { puzzle ->
                                    navController.navigate("puzzle_game/${puzzle.id}")
                                },
                                onBack = {
                                    // Make back from level selection idempotent to avoid double-pop blank screen
                                    navController.navigate("main") {
                                        popUpTo("main") { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }

                        composable("puzzle_game/{puzzleId}") { backStackEntry ->
                            val puzzleId =
                                backStackEntry.arguments?.getString("puzzleId")?.toIntOrNull() ?: 1
                            val puzzle =
                                PuzzleRepository.getPuzzleById(
                                    puzzleId
                                )

                            puzzle?.let {
                                PuzzleGameScreen(
                                    puzzle = it,
                                    onBack = {
                                        navController.popBackStack()
                                    },
                                    onBackToMain = {
                                        // Always return to main screen from overlays like "Wait"
                                        navController.navigate("main") {
                                            popUpTo("main") { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    },
                                    onNextLevel = { nextPuzzleId ->
                                        navController.navigate("puzzle_game/$nextPuzzleId") {
                                            popUpTo("puzzle_game/{puzzleId}") { inclusive = true }
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    // Show enhanced loading screen while initializing
                    LoadingScreen()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // No automatic sync on resume - only update resources based on monotonic time
        if (ManagerInitializer.initializationState.value.isInitialized) {
            GameStateManager.checkAndRestoreResources(this)
        }
        // Ensure background music is playing (if not muted), even on first launch
        SoundManager.startBackgroundMusic(this)

    }

    override fun onPause() {
        super.onPause()
        // Save game state when app goes to background
        if (ManagerInitializer.initializationState.value.isInitialized) {
            GameStateManager.saveGlobalResources(this)
            // Stop background music while app is not in foreground
            SoundManager.stopBackgroundMusic()
        }
    }

    override fun onStop() {
        super.onStop()
        // Save game state in case the process gets killed
        if (ManagerInitializer.initializationState.value.isInitialized) {
            GameStateManager.saveGlobalResources(this)
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        // Save game state immediately (no network calls)
        if (ManagerInitializer.initializationState.value.isInitialized) {
            GameStateManager.saveGlobalResources(this)
        }

        // Release resources when activity is destroyed
        SoundManager.release()

        // Cleanup network and ad managers
        if (ManagerInitializer.initializationState.value.isInitialized) {
            try {
                NetworkManager.cleanup()
                AdManager.cleanup()
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
private fun LoadingScreen() {
    var dotCount by remember { mutableIntStateOf(0) }

    // Animate loading text with dots
    LaunchedEffect(Unit) {
        while (true) {
            dotCount++
            delay(200) // Update every 200ms for smooth animation
        }
    }

    Box(
        modifier = Modifier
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
        // Background star field for consistency with main UI
        StarField()

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // App title
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            )

            // Loading indicator
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                color = Color(0xFF8B5CF6), // Purple color matching theme
                strokeWidth = 4.dp
            )
        }
    }
}
