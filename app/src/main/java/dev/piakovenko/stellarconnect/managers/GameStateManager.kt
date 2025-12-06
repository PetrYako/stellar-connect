package dev.piakovenko.stellarconnect.managers

import android.content.Context
import android.os.SystemClock
import dev.piakovenko.stellarconnect.models.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

object GameStateManager {
    // Time-based restoration constants
    private const val HEART_RESTORATION_MINUTES = 25L // 30 minutes per heart
    private const val HINT_RESTORATION_MINUTES = 30L // 40 minutes per hint
    const val MAX_HEARTS = 3
    const val MAX_HINTS = 2 // Maximum hints that can be accumulated

    // Scoring constants
    private const val SCORE_CORRECT_CONNECTION = 100 // Points for each correct connection
    private const val SCORE_WRONG_CONNECTION = -50 // Points lost for wrong connections
    private const val SCORE_HINT_PENALTY = -75 // Points lost for using hints

    // Storage keys
    private const val KEY_GAME_RESOURCES = "game_resources"
    private const val KEY_LAST_HEART_LOSS_MONOTONIC = "last_heart_loss_monotonic"
    private const val KEY_LAST_HINT_USE_MONOTONIC = "last_hint_use_monotonic"
    private const val KEY_GLOBAL_HINTS = "global_hints"
    private const val KEY_GLOBAL_HEARTS = "global_hearts"
    private const val KEY_LAST_KNOWN_MONOTONIC = "last_known_monotonic"
    private const val KEY_TUTORIAL_COMPLETED = "tutorial_completed"

    // Device restart detection threshold (minimum monotonic time to consider for restart detection)
    private const val RESTART_DETECTION_THRESHOLD_MS = 30 * 1000L // 30 seconds

    // Global resources (persist across levels)
    private val _globalHints = MutableStateFlow(MAX_HINTS) // Start with 5 hints

    private val _globalHearts = MutableStateFlow(MAX_HEARTS) // Start with 3 hearts (max 3)

    // Time tracking for restoration (monotonic time in milliseconds)
    private var lastHeartLossMonotonic = 0L
    private var lastHintUseMonotonic = 0L

    // Device restart detection
    private var lastKnownMonotonicTime = 0L
    private var deviceWasRestarted = false

    // Timers are always shown now
    private val _showTimers = MutableStateFlow(true)


    // Per-level state
    private val _currentPuzzle = MutableStateFlow<Puzzle?>(null)
    val currentPuzzle: StateFlow<Puzzle?> = _currentPuzzle.asStateFlow()

    private val _playerConnections = MutableStateFlow<Set<StarConnection>>(emptySet())
    val playerConnections: StateFlow<Set<StarConnection>> = _playerConnections.asStateFlow()

    private val _moveCount = MutableStateFlow(0)
    val moveCount: StateFlow<Int> = _moveCount.asStateFlow()

    private val _isCompleted = MutableStateFlow(false)
    val isCompleted: StateFlow<Boolean> = _isCompleted.asStateFlow()

    private val _score = MutableStateFlow(0)
    val score: StateFlow<Int> = _score.asStateFlow()

    // Keep these for backward compatibility but they'll reference global values
    val hintsRemaining: StateFlow<Int> = _globalHints
    val hearts: StateFlow<Int> = _globalHearts

    private val _currentHintConnection = MutableStateFlow<StarConnection?>(null)
    val currentHintConnection: StateFlow<StarConnection?> = _currentHintConnection.asStateFlow()

    private val _shouldShake = MutableStateFlow(false)
    val shouldShake: StateFlow<Boolean> = _shouldShake.asStateFlow()

    private val _levelFailed = MutableStateFlow(false)
    val levelFailed: StateFlow<Boolean> = _levelFailed.asStateFlow()

    private val _wrongConnection = MutableStateFlow<StarConnection?>(null)
    val wrongConnection: StateFlow<StarConnection?> = _wrongConnection.asStateFlow()

    // Snapshot of player's last correct connections right before an error
    private val _lastAttemptConnectionsBeforeError =
        MutableStateFlow<Set<StarConnection>>(emptySet())

    // Per-level tracking for star rating penalties
    private var hintsUsedThisLevel = 0
    private var heartsLostThisLevel = 0

    // No selected star in continuous drag mode

    // Tutorial state
    private val _isTutorialCompleted =
        MutableStateFlow(true) // Default to true, will be loaded from prefs
    val isTutorialCompleted: StateFlow<Boolean> = _isTutorialCompleted.asStateFlow()

    private val _isInTutorialMode = MutableStateFlow(false)
    val isInTutorialMode: StateFlow<Boolean> = _isInTutorialMode.asStateFlow()

    private val _tutorialStep = MutableStateFlow(0)
    val tutorialStep: StateFlow<Int> = _tutorialStep.asStateFlow()

    private val _tutorialHasStartedDragging = MutableStateFlow(false)
    val tutorialHasStartedDragging: StateFlow<Boolean> = _tutorialHasStartedDragging.asStateFlow()

    fun loadPuzzle(puzzle: Puzzle) {
        _currentPuzzle.value = puzzle
        _playerConnections.value = emptySet()
        _moveCount.value = 0
        _isCompleted.value = false
        _score.value = 0
        _currentHintConnection.value = null
        // Don't reset global hearts or hints
        _levelFailed.value = false
        _shouldShake.value = false
        _wrongConnection.value = null
        _lastAttemptConnectionsBeforeError.value = emptySet()
        hintsUsedThisLevel = 0
        heartsLostThisLevel = 0

        // Check if player has no hearts left
        if (_globalHearts.value <= 0) {
            _levelFailed.value = true
        }
    }

    private fun canClickStarInTutorial(star: PuzzleStar): Boolean {
        // If not in tutorial mode, allow all clicks
        if (!_isInTutorialMode.value) return true

        // Determine IDs dynamically from current puzzle
        val sortedIds = _currentPuzzle.value?.stars?.map { it.id }?.sorted() ?: emptyList()
        val firstId = sortedIds.firstOrNull()
        val secondId = sortedIds.getOrNull(1)
        val lastId = sortedIds.lastOrNull()
        val thirdId = sortedIds.getOrNull(2)

        // Check which stars are clickable based on tutorial step
        return when (_tutorialStep.value) {
            0 -> false // Step 0: Welcome message
            1 -> (star.id == firstId || star.id == secondId || star.id == thirdId) // Step 1: allow 1-2-3 so dragging 1→3 shows multi-connection
            2 -> (star.id == firstId || star.id == lastId) // Step 2: Wrong connection demo uses first + last
            3 -> false // Step 3: Hearts system message (disable stars)
            4 -> true // Step 4: All stars for hint demonstration
            5 -> true // Step 5: Complete puzzle - all stars clickable
            6 -> true // Step 6: Tutorial complete
            else -> false // All other steps: no clicks allowed
        }
    }

    // Create a direct connection between two stars (for drag gestures)
    fun createConnection(star1: PuzzleStar, star2: PuzzleStar) {
        // Don't allow interaction if level failed or completed
        if (_levelFailed.value || _isCompleted.value) return

        // Check if both stars can be clicked in tutorial mode
        if (!canClickStarInTutorial(star1) || !canClickStarInTutorial(star2)) return

        // Create connection directly
        val connection = StarConnection(star1.id, star2.id)
        val currentConnections = _playerConnections.value.toMutableSet()
        // Keep a snapshot of current (correct) connections before attempting a new one
        val snapshotBeforeAttempt = currentConnections.toSet()

        if (currentConnections.contains(connection)) {
            currentConnections.remove(connection)
        } else {
            currentConnections.add(connection)
            _moveCount.value++

            // Check if this is a wrong connection
            val puzzle = _currentPuzzle.value
            if (puzzle != null && !puzzle.targetConnections.contains(connection)) {
                // Don't count wrong moves
                _moveCount.value--

                // Show wrong connection temporarily
                _wrongConnection.value = connection

                // Remember what the user had before making the mistake
                _lastAttemptConnectionsBeforeError.value = snapshotBeforeAttempt

                // Do NOT clear progress on error; just reject the wrong segment
                currentConnections.remove(connection)

                // Subtract score for wrong connection (skip in tutorial)
                if (!_isInTutorialMode.value) {
                    _score.value = (_score.value + SCORE_WRONG_CONNECTION).coerceAtLeast(0)
                }

                // Lose a heart from global pool
                if (_globalHearts.value > 0) {
                    _globalHearts.value = _globalHearts.value - 1
                    onHeartLost()
                    heartsLostThisLevel += 1
                }

                // Trigger error feedback
                _shouldShake.value = true

                // Check if level failed (no hearts left)
                if (_globalHearts.value <= 0) {
                    _levelFailed.value = true
                }
            } else if (puzzle != null) {
                // Add score for correct connection
                _score.value += SCORE_CORRECT_CONNECTION
            }
        }

        _playerConnections.value = currentConnections

        checkCompletion()
    }

    // No tap-to-select mode; selection removed

    fun resetPuzzleState() {
        // Clear all puzzle-specific state when going back
        _playerConnections.value = emptySet()
        _moveCount.value = 0
        _isCompleted.value = false
        _currentHintConnection.value = null
        _shouldShake.value = false
        _wrongConnection.value = null
        _lastAttemptConnectionsBeforeError.value = emptySet()
        hintsUsedThisLevel = 0
        heartsLostThisLevel = 0
        // Don't reset level failed as it depends on global hearts
    }

    fun useHint(): Boolean {
        val puzzle = _currentPuzzle.value ?: return false

        // Check if global hints are available
        if (_globalHints.value <= 0) {
            return false
        }

        // Prefer to hint connections the user hadn't reached before their last error
        val lastAttempt = _lastAttemptConnectionsBeforeError.value
        val missingNow = puzzle.targetConnections - _playerConnections.value
        val baseMissing = if (lastAttempt.isNotEmpty()) {
            (puzzle.targetConnections - lastAttempt)
        } else {
            missingNow
        }

        // Prefer connections not yet connected now
        val prioritized = baseMissing.intersect(missingNow)
        val candidates =
            prioritized.ifEmpty { baseMissing.ifEmpty { missingNow } }
        if (candidates.isEmpty()) return false

        // Show one random candidate connection
        val hintConnection = candidates.random()
        _currentHintConnection.value = hintConnection
        _globalHints.value = _globalHints.value - 1
        onHintUsed()

        // Subtract score for using hint (skip in tutorial)
        if (!_isInTutorialMode.value) {
            _score.value = (_score.value + SCORE_HINT_PENALTY).coerceAtLeast(0)
        }
        hintsUsedThisLevel += 1

        return true
    }

    fun clearCurrentHint() {
        _currentHintConnection.value = null
    }


    fun resetShake() {
        _shouldShake.value = false
    }

    fun clearWrongConnection() {
        _wrongConnection.value = null
    }

    private fun checkCompletion() {
        val puzzle = _currentPuzzle.value ?: return

        if (_playerConnections.value == puzzle.targetConnections) {
            _isCompleted.value = true
            calculateScore()
        }
    }

    private fun calculateScore() {
        val puzzle = _currentPuzzle.value ?: return

        // Tutorial mode gets maximum possible score
        if (_isInTutorialMode.value) {
            val maxScore = (puzzle.targetConnections.size * SCORE_CORRECT_CONNECTION + 500) *
                    when (puzzle.difficulty) {
                        Difficulty.EASY -> 1.0
                        Difficulty.MEDIUM -> 1.5
                        Difficulty.HARD -> 2.0
                        Difficulty.EXPERT -> 3.0
                    }
            _score.value = maxScore.toInt()
            return
        }

        // Start with the score accumulated from connections
        var finalScore = _score.value

        // Add completion bonus
        finalScore += 500

        // Difficulty multiplier
        val difficultyMultiplier = when (puzzle.difficulty) {
            Difficulty.EASY -> 1.0
            Difficulty.MEDIUM -> 1.5
            Difficulty.HARD -> 2.0
            Difficulty.EXPERT -> 3.0
        }

        _score.value = (finalScore * difficultyMultiplier).toInt().coerceAtLeast(100)
    }

    fun getStarRating(): Int {
        val puzzle = _currentPuzzle.value ?: return 0
        val score = _score.value

        // Tutorial mode always gets maximum stars regardless of score
        if (_isInTutorialMode.value) {
            return 3
        }

        // Star rating based on score performance
        // Base score per connection is 100, with potential -50 for errors and -75 for hints
        val maxPossibleScore = (puzzle.targetConnections.size * SCORE_CORRECT_CONNECTION + 500) *
                when (puzzle.difficulty) {
                    Difficulty.EASY -> 1.0
                    Difficulty.MEDIUM -> 1.5
                    Difficulty.HARD -> 2.0
                    Difficulty.EXPERT -> 3.0
                }

        val scorePercentage = score.toFloat() / maxPossibleScore.toFloat()

        var baseStars = when {
            scorePercentage >= 0.9f -> 3  // 90%+ of max score: 3 stars
            scorePercentage >= 0.7f -> 2  // 70-89% of max score: 2 stars
            else -> 1  // Below 70%: 1 star
        }

        // Apply caps based on hints/hearts used during this level
        val cap = when {
            hintsUsedThisLevel > 0 && heartsLostThisLevel > 0 -> 1
            hintsUsedThisLevel > 0 || heartsLostThisLevel > 0 -> 2
            else -> 3
        }
        if (baseStars > cap) baseStars = cap
        return baseStars
    }


    // Store context for saving resources
    private lateinit var appContext: Context

    // Throttle and deduplicate preference writes
    private var lastSavedHearts = Int.MIN_VALUE
    private var lastSavedHints = Int.MIN_VALUE
    private var lastSavedLastHeartLoss = Long.MIN_VALUE
    private var lastSavedLastHintUse = Long.MIN_VALUE
    private var lastSavedLastKnownMonotonic = Long.MIN_VALUE
    private var lastSavedTutorialCompleted = false
    private var lastPrefsWriteElapsed = 0L
    private const val PREFS_WRITE_MIN_INTERVAL_MS = 60_000L

    fun saveGlobalResources(context: Context) {
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val heartsVal = _globalHearts.value
        val hintsVal = _globalHints.value
        val tHeart = lastHeartLossMonotonic
        val tHint = lastHintUseMonotonic
        val tKnown = lastKnownMonotonicTime
        val tutorialCompleted = _isTutorialCompleted.value

        val criticalChanged =
            (heartsVal != lastSavedHearts) ||
            (hintsVal != lastSavedHints) ||
            (tHeart != lastSavedLastHeartLoss) ||
            (tHint != lastSavedLastHintUse) ||
            (tutorialCompleted != lastSavedTutorialCompleted)

        val timeExceeded = nowElapsed - lastPrefsWriteElapsed >= PREFS_WRITE_MIN_INTERVAL_MS

        // Always persist if critical changed, otherwise throttle writes for monotonic tracking
        if (!criticalChanged && !timeExceeded && tKnown == lastSavedLastKnownMonotonic) {
            return
        }

        val prefs = context.getSharedPreferences(KEY_GAME_RESOURCES, Context.MODE_PRIVATE)
        prefs.edit {
            putInt(KEY_GLOBAL_HINTS, hintsVal)
            putInt(KEY_GLOBAL_HEARTS, heartsVal)
            putLong(KEY_LAST_HEART_LOSS_MONOTONIC, tHeart)
            putLong(KEY_LAST_HINT_USE_MONOTONIC, tHint)
            putLong(KEY_LAST_KNOWN_MONOTONIC, tKnown)
            putBoolean(KEY_TUTORIAL_COMPLETED, tutorialCompleted)
        }

        // Update snapshot
        lastSavedHearts = heartsVal
        lastSavedHints = hintsVal
        lastSavedLastHeartLoss = tHeart
        lastSavedLastHintUse = tHint
        lastSavedLastKnownMonotonic = tKnown
        lastSavedTutorialCompleted = tutorialCompleted
        lastPrefsWriteElapsed = nowElapsed
    }

    private fun restoreResourcesFromMonotonicTime(currentMonotonicTime: Long) {
        // Check if monotonic timers are valid (not from before a restart)
        // If current time is less than stored time, or difference is unreasonably large, skip restoration
        val maxReasonableTime = 7L * 24 * 60 * 60 * 1000 // 7 days in milliseconds

        // Restore hearts based on elapsed monotonic time
        if (_globalHearts.value < MAX_HEARTS && lastHeartLossMonotonic > 0L) {
            val timeSinceHeartLoss = currentMonotonicTime - lastHeartLossMonotonic

            // Skip restoration if time calculation is invalid (negative or too large)
            if (timeSinceHeartLoss < 0 || timeSinceHeartLoss > maxReasonableTime) {
                // Clear invalid timers
                lastHeartLossMonotonic = 0L
                lastHintUseMonotonic = 0L

                return
            }
            val heartRestorationIntervalMs = HEART_RESTORATION_MINUTES * 60 * 1000
            val heartsToRestore = (timeSinceHeartLoss / heartRestorationIntervalMs).toInt()

            if (heartsToRestore > 0) {
                val newHearts = (_globalHearts.value + heartsToRestore).coerceAtMost(MAX_HEARTS)
                _globalHearts.value = newHearts

                if (newHearts >= MAX_HEARTS) {
                    lastHeartLossMonotonic = 0L
                } else {
                    lastHeartLossMonotonic += heartsToRestore * heartRestorationIntervalMs
                }
            }
        }

        // Restore hints based on elapsed monotonic time
        if (_globalHints.value < MAX_HINTS && lastHintUseMonotonic > 0L) {
            val timeSinceHintUse = currentMonotonicTime - lastHintUseMonotonic

            // Skip restoration if time calculation is invalid (negative or too large)
            if (timeSinceHintUse < 0 || timeSinceHintUse > maxReasonableTime) {
                // Already handled in heart timer check above
                return
            }
            val hintRestorationIntervalMs = HINT_RESTORATION_MINUTES * 60 * 1000
            val hintsToRestore = (timeSinceHintUse / hintRestorationIntervalMs).toInt()

            if (hintsToRestore > 0) {
                val newHints = (_globalHints.value + hintsToRestore).coerceAtMost(MAX_HINTS)
                _globalHints.value = newHints

                if (newHints >= MAX_HINTS) {
                    lastHintUseMonotonic = 0L
                } else {
                    lastHintUseMonotonic += hintsToRestore * hintRestorationIntervalMs
                }
            }
        }

        // Clear level failed state if hearts were restored
        if (_globalHearts.value > 0 && _levelFailed.value) {
            _levelFailed.value = false
        }
    }


    // Check and restore individual resources based on their timers (for live UI updates)
    fun checkAndRestoreResources(context: Context) {
        val currentMonotonicTime = SystemClock.elapsedRealtime()
        restoreResourcesFromMonotonicTime(currentMonotonicTime)

        // Update last known monotonic time
        lastKnownMonotonicTime = currentMonotonicTime
        saveGlobalResources(context)
    }

    // Get remaining time until next heart restoration (in seconds)
    fun getTimeUntilNextHeart(): Long {
        if (_globalHearts.value >= MAX_HEARTS) return 0
        if (lastHeartLossMonotonic == 0L) return 0

        val currentMonotonicTime = SystemClock.elapsedRealtime()
        val timeSinceLastHeart = currentMonotonicTime - lastHeartLossMonotonic
        val heartRestorationIntervalMs = HEART_RESTORATION_MINUTES * 60 * 1000

        val nextHeartTime =
            ((timeSinceLastHeart / heartRestorationIntervalMs).toInt() + 1) * heartRestorationIntervalMs
        val timeUntilNext = nextHeartTime - timeSinceLastHeart

        return (timeUntilNext / 1000).coerceAtLeast(0)
    }

    // Get remaining time until next hint restoration (in seconds)
    fun getTimeUntilNextHint(): Long {
        if (_globalHints.value >= MAX_HINTS) return 0
        if (lastHintUseMonotonic == 0L) return 0

        val currentMonotonicTime = SystemClock.elapsedRealtime()
        val timeSinceLastHint = currentMonotonicTime - lastHintUseMonotonic
        val hintRestorationIntervalMs = HINT_RESTORATION_MINUTES * 60 * 1000

        val nextHintTime =
            ((timeSinceLastHint / hintRestorationIntervalMs).toInt() + 1) * hintRestorationIntervalMs
        val timeUntilNext = nextHintTime - timeSinceLastHint

        return (timeUntilNext / 1000).coerceAtLeast(0)
    }

    // Call this when a heart is lost
    private fun onHeartLost() {
        if (_globalHearts.value < MAX_HEARTS && lastHeartLossMonotonic == 0L) {
            // Start the timer only if one isn't already running
            lastHeartLossMonotonic = SystemClock.elapsedRealtime()

            // Save immediately to persist the timestamp
            if (::appContext.isInitialized) {
                saveGlobalResources(appContext)
            }
        }
    }

    // Call this when a hint is used  
    private fun onHintUsed() {
        if (_globalHints.value < MAX_HINTS && lastHintUseMonotonic == 0L) {
            lastHintUseMonotonic = SystemClock.elapsedRealtime()

            // Save immediately to persist the timestamp
            if (::appContext.isInitialized) {
                saveGlobalResources(appContext)
            }
        }
    }

    // Monetization methods for adding resources
    fun addHearts(count: Int, source: String = "unknown") {
        val newHearts = (_globalHearts.value + count).coerceAtMost(MAX_HEARTS)
        val oldHearts = _globalHearts.value
        _globalHearts.value = newHearts

        // Clear level failed state if hearts were restored
        if (newHearts > 0 && _levelFailed.value) {
            _levelFailed.value = false
        }

        // Reset or restart heart timer based on source and current state
        if (newHearts >= MAX_HEARTS) {
            // At max hearts - clear timer completely
            lastHeartLossMonotonic = 0L
        } else if (source == "ad_reward" && lastHeartLossMonotonic > 0L) {
            // From ad reward and not at max - restart timer from now
            lastHeartLossMonotonic = SystemClock.elapsedRealtime()
        }

        // Save immediately
        if (::appContext.isInitialized) {
            saveGlobalResources(appContext)
        }
    }

    fun addHints(count: Int, source: String = "unknown") {
        val newHints = (_globalHints.value + count).coerceAtMost(MAX_HINTS)
        val oldHints = _globalHints.value
        _globalHints.value = newHints

        // Reset or restart hint timer based on source and current state
        if (newHints >= MAX_HINTS) {
            // At max hints - clear timer completely
            lastHintUseMonotonic = 0L
        } else if (source == "ad_reward" && lastHintUseMonotonic > 0L) {
            // From ad reward and not at max - restart timer from now
            lastHintUseMonotonic = SystemClock.elapsedRealtime()
        }

        // Save immediately
        if (::appContext.isInitialized) {
            saveGlobalResources(appContext)
        }
    }

    // Tutorial methods
    fun completeTutorial() {
        _isTutorialCompleted.value = true

        // Save immediately
        if (::appContext.isInitialized) {
            saveGlobalResources(appContext)
        }
    }

    fun startInteractiveTutorial() {
        _isInTutorialMode.value = true
        _tutorialStep.value = 0
        _tutorialHasStartedDragging.value = false // Reset dragging state
    }

    fun nextTutorialStep() {
        _tutorialStep.value = _tutorialStep.value + 1
        _tutorialHasStartedDragging.value = false // Reset dragging state for new step
        _wrongConnection.value = null // Clear any wrong connection display
    }

    fun markTutorialDragStarted() {
        if (_isInTutorialMode.value) {
            _tutorialHasStartedDragging.value = true
        }
    }

    fun endInteractiveTutorial() {
        _isInTutorialMode.value = false
        _tutorialStep.value = 0

        // Reset hearts and hints to full for fresh start after tutorial
        _globalHearts.value = MAX_HEARTS
        _globalHints.value = MAX_HINTS

        completeTutorial()
    }

    // Check if user should see an interstitial ad after completing a puzzle
    suspend fun checkForInterstitialAdTrigger(puzzleId: Int, context: Context): Boolean =
        withContext(Dispatchers.IO) {
            val puzzle = dev.piakovenko.stellarconnect.data.PuzzleRepository.getPuzzleById(puzzleId)
                ?: return@withContext false

            // Don't show ads in tutorial mode
            if (_isInTutorialMode.value) return@withContext false

            // Global cadence: evaluate every 6th completed puzzle as a separate block
            run {
                val allPuzzles = dev.piakovenko.stellarconnect.data.PuzzleRepository.getAllPuzzles()
                val completedCount = allPuzzles.count { ProgressManager.isPuzzleCompleted(it.id) }
                if (completedCount > 0 && completedCount % 6 == 0) {
                    val concludedBlockIndex = (completedCount - 1) / 6
                    // If rewarded was seen during this block -> no interstitial and clear state
                    if (ProgressManager.hasSeenRewardedInBlock(concludedBlockIndex)) {
                        ProgressManager.clearRewardedSeenState()
                        return@withContext false
                    }
                    // No rewarded during this block -> show interstitial
                    return@withContext true
                }
            }

            when (puzzle.difficulty) {
                Difficulty.EASY -> {
                    checkEasyDifficultyMilestone()
                }

                Difficulty.MEDIUM -> {
                    checkMediumDifficultyMilestone()
                }

                Difficulty.HARD -> {
                    checkHardDifficultyMilestone()
                }

                Difficulty.EXPERT -> {
                    checkExpertDifficultyMilestone()
                }
            }
        }

    // Note: 6-puzzle cadence logic handled inline in checkForInterstitialAdTrigger

    private suspend fun checkEasyDifficultyMilestone(): Boolean = withContext(Dispatchers.IO) {
        val milestone = "easy_completed"

        // Check if we already showed interstitial for this milestone
        if (ProgressManager.wasInterstitialShownForMilestone(milestone)) {
            return@withContext false
        }

        // Check if all easy levels are completed
        if (ProgressManager.isDifficultyTierCompleted(Difficulty.EASY)) {
            // Check if user hasn't watched any ads ever
            if (!ProgressManager.hasWatchedAdEver()) {
                ProgressManager.markInterstitialShownForMilestone(milestone)
                return@withContext true
            }
        }

        return@withContext false
    }

    private suspend fun checkMediumDifficultyMilestone(): Boolean = withContext(Dispatchers.IO) {
        val milestone = "medium_completed"

        // Check if we already showed interstitial for this milestone
        if (ProgressManager.wasInterstitialShownForMilestone(milestone)) {
            return@withContext false
        }

        // Check if all medium levels are completed
        if (ProgressManager.isDifficultyTierCompleted(Difficulty.MEDIUM)) {
            // Check if user hasn't watched any ads ever
            if (!ProgressManager.hasWatchedAdEver()) {
                ProgressManager.markInterstitialShownForMilestone(milestone)
                return@withContext true
            }
        }

        return@withContext false
    }

    private suspend fun checkHardDifficultyMilestone(): Boolean = withContext(Dispatchers.IO) {
        val milestone = "hard_10_completed"

        // Check if we already showed interstitial for this milestone
        if (ProgressManager.wasInterstitialShownForMilestone(milestone)) {
            return@withContext false
        }

        // Check if 10 hard levels are completed
        val completedCount = ProgressManager.getCompletedCountForDifficulty(Difficulty.HARD)
        if (completedCount >= 10) {
            // Check if user hasn't watched any ads ever
            if (!ProgressManager.hasWatchedAdEver()) {
                ProgressManager.markInterstitialShownForMilestone(milestone)
                return@withContext true
            }
        }

        return@withContext false
    }

    private suspend fun checkExpertDifficultyMilestone(): Boolean = withContext(Dispatchers.IO) {
        val milestone = "expert_10_completed"

        // Check if we already showed interstitial for this milestone
        if (ProgressManager.wasInterstitialShownForMilestone(milestone)) {
            return@withContext false
        }

        // Check if 10 expert levels are completed
        val completedCount = ProgressManager.getCompletedCountForDifficulty(Difficulty.EXPERT)
        if (completedCount >= 8) {
            // Check if user hasn't watched any ads ever
            if (!ProgressManager.hasWatchedAdEver()) {
                ProgressManager.markInterstitialShownForMilestone(milestone)
                return@withContext true
            }
        }

        return@withContext false
    }

    suspend fun initializeAsync(context: Context) = withContext(Dispatchers.IO) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(KEY_GAME_RESOURCES, Context.MODE_PRIVATE)
        val currentMonotonicTime = SystemClock.elapsedRealtime()

        // Load saved values
        _globalHints.value = prefs.getInt(KEY_GLOBAL_HINTS, MAX_HINTS)
        _globalHearts.value = prefs.getInt(KEY_GLOBAL_HEARTS, MAX_HEARTS)
        _isTutorialCompleted.value = prefs.getBoolean(KEY_TUTORIAL_COMPLETED, false)

        // Load time tracking data
        lastHeartLossMonotonic = prefs.getLong(KEY_LAST_HEART_LOSS_MONOTONIC, 0L)
        lastHintUseMonotonic = prefs.getLong(KEY_LAST_HINT_USE_MONOTONIC, 0L)
        lastKnownMonotonicTime = prefs.getLong(KEY_LAST_KNOWN_MONOTONIC, 0L)

        // Detect device restart
        deviceWasRestarted = lastKnownMonotonicTime > RESTART_DETECTION_THRESHOLD_MS &&
                currentMonotonicTime < lastKnownMonotonicTime

        if (deviceWasRestarted) {
            // If resources are missing, set timer to start from beginning (max time)
            if (_globalHearts.value < MAX_HEARTS) {
                lastHeartLossMonotonic = currentMonotonicTime
            }

            if (_globalHints.value < MAX_HINTS) {
                lastHintUseMonotonic = currentMonotonicTime
            }
        } else {
            // Normal startup - restore resources based on monotonic time
            restoreResourcesFromMonotonicTime(currentMonotonicTime)
        }

        // Always show timers
        _showTimers.value = true

        // Save the current state
        saveGlobalResources(context)
    }

}
