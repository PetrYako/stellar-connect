package dev.piakovenko.stellarconnect.managers

import android.content.Context
import android.content.SharedPreferences
import dev.piakovenko.stellarconnect.models.PuzzleProgress
import dev.piakovenko.stellarconnect.models.Puzzle
import dev.piakovenko.stellarconnect.data.PuzzleRepository
import androidx.core.content.edit
import dev.piakovenko.stellarconnect.models.Difficulty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ProgressManager {
    private const val PREFS_NAME = "puzzle_progress"
    private const val KEY_COMPLETED_PUZZLES = "completed_puzzles"
    private const val KEY_PUZZLE_SCORES = "puzzle_scores"
    private const val KEY_PUZZLE_STARS = "puzzle_stars"
    private const val KEY_AD_WATCHED_EVER = "ad_watched_ever"
    private const val KEY_REWARDED_AD_WATCHED_EVER = "rewarded_ad_watched_ever"
    private const val KEY_INTERSTITIAL_SHOWN_MILESTONES = "interstitial_shown_milestones"
    private const val KEY_REWARDED_SEEN_BLOCK_INDEX = "rewarded_seen_block_index"
    
    private var sharedPrefs: SharedPreferences? = null

    suspend fun initializeAsync(context: Context) = withContext(Dispatchers.IO) {
        sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    
    fun isPuzzleUnlocked(puzzleId: Int): Boolean {
        val ordered = PuzzleRepository.getAllPuzzles()
        // Find current puzzle index in computed order
        val currentIndex = ordered.indexOfFirst { it.id == puzzleId }
        if (currentIndex == -1) return false
        // First puzzle in order is always unlocked
        if (currentIndex == 0) return true
        // Unlocked if previous puzzle in order is completed
        val previousPuzzle = ordered[currentIndex - 1]
        return isPuzzleCompleted(previousPuzzle.id)
    }
    
    fun isPuzzleCompleted(puzzleId: Int): Boolean {
        val completedPuzzles = getCompletedPuzzles()
        return completedPuzzles.contains(puzzleId)
    }
    
    fun completePuzzle(puzzleId: Int, score: Int, stars: Int) {
        val prefs = sharedPrefs ?: return
        
        val completedPuzzles = getCompletedPuzzles().toMutableSet()
        completedPuzzles.add(puzzleId)
        
        val scores = getPuzzleScores().toMutableMap()
        val currentScore = scores[puzzleId] ?: 0
        if (score > currentScore) {
            scores[puzzleId] = score
        }
        
        val puzzleStars = getPuzzleStars().toMutableMap()
        val currentStars = puzzleStars[puzzleId] ?: 0
        if (stars > currentStars) {
            puzzleStars[puzzleId] = stars
        }
        
        prefs.edit {
            putStringSet(KEY_COMPLETED_PUZZLES, completedPuzzles.map { it.toString() }.toSet())
                .putString(
                    KEY_PUZZLE_SCORES,
                    scores.entries.joinToString(",") { "${it.key}:${it.value}" })
                .putString(
                    KEY_PUZZLE_STARS,
                    puzzleStars.entries.joinToString(",") { "${it.key}:${it.value}" })
        }
    }
    
    fun getPuzzleProgress(puzzleId: Int): PuzzleProgress {
        val isCompleted = isPuzzleCompleted(puzzleId)
        val score = getPuzzleScores()[puzzleId] ?: 0
        val stars = getPuzzleStars()[puzzleId] ?: 0
        
        return PuzzleProgress(
            puzzleId = puzzleId,
            isCompleted = isCompleted,
            bestScore = score,
            starsEarned = stars
        )
    }
    
    private fun getCompletedPuzzles(): Set<Int> {
        val prefs = sharedPrefs ?: return emptySet()
        val completedStrings = prefs.getStringSet(KEY_COMPLETED_PUZZLES, emptySet()) ?: emptySet()
        return completedStrings.mapNotNull { it.toIntOrNull() }.toSet()
    }
    
    private fun getPuzzleScores(): Map<Int, Int> {
        val prefs = sharedPrefs ?: return emptyMap()
        val scoresString = prefs.getString(KEY_PUZZLE_SCORES, "") ?: ""
        if (scoresString.isEmpty()) return emptyMap()
        
        return scoresString.split(",").mapNotNull { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val puzzleId = parts[0].toIntOrNull()
                val score = parts[1].toIntOrNull()
                if (puzzleId != null && score != null) {
                    puzzleId to score
                } else null
            } else null
        }.toMap()
    }
    
    private fun getPuzzleStars(): Map<Int, Int> {
        val prefs = sharedPrefs ?: return emptyMap()
        val starsString = prefs.getString(KEY_PUZZLE_STARS, "") ?: ""
        if (starsString.isEmpty()) return emptyMap()
        
        return starsString.split(",").mapNotNull { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val puzzleId = parts[0].toIntOrNull()
                val stars = parts[1].toIntOrNull()
                if (puzzleId != null && stars != null) {
                    puzzleId to stars
                } else null
            } else null
        }.toMap()
    }
    
    // Track when a user watches an ad anywhere in the app
    fun markAdWatched() {
        val prefs = sharedPrefs ?: return
        prefs.edit {
            putBoolean(KEY_AD_WATCHED_EVER, true)
        }
    }
    
    // Check if user has ever watched an ad
    fun hasWatchedAdEver(): Boolean {
        val prefs = sharedPrefs ?: return false
        return prefs.getBoolean(KEY_AD_WATCHED_EVER, false)
    }

    // Track when a user sees a rewarded ad unit
    fun markRewardedAdWatched() {
        val prefs = sharedPrefs ?: return
        prefs.edit {
            putBoolean(KEY_REWARDED_AD_WATCHED_EVER, true)
            // Also mark generic ad watched for broader gating
            putBoolean(KEY_AD_WATCHED_EVER, true)
        }
    }

    // Check if user has ever seen a rewarded ad unit
    fun hasWatchedRewardedAdEver(): Boolean {
        val prefs = sharedPrefs ?: return false
        return prefs.getBoolean(KEY_REWARDED_AD_WATCHED_EVER, false)
    }

    // Compute total unique completed puzzles
    fun getTotalCompletedCount(): Int {
        return getCompletedPuzzles().size
    }

    // Mark that a rewarded ad was seen in the current 6-puzzle block
    fun markRewardedAdWatchedInCurrentBlock() {
        val prefs = sharedPrefs ?: return
        val totalCompleted = getTotalCompletedCount()
        val currentBlockIndex = totalCompleted / 6 // 0-based: 0 for 0..5, 1 for 6..11, etc.
        prefs.edit {
            putInt(KEY_REWARDED_SEEN_BLOCK_INDEX, currentBlockIndex)
        }
    }

    // Check if a rewarded ad was seen in a specific 6-puzzle block (0-based)
    fun hasSeenRewardedInBlock(blockIndex: Int): Boolean {
        val prefs = sharedPrefs ?: return false
        val stored = prefs.getInt(KEY_REWARDED_SEEN_BLOCK_INDEX, -1)
        return stored == blockIndex
    }

    // Clear the tracked rewarded-in-block state (used when a block concludes)
    fun clearRewardedSeenState() {
        val prefs = sharedPrefs ?: return
        prefs.edit { putInt(KEY_REWARDED_SEEN_BLOCK_INDEX, -1) }
    }
    
    // Mark that interstitial was shown for a milestone to prevent showing again
    fun markInterstitialShownForMilestone(milestone: String) {
        val prefs = sharedPrefs ?: return
        val shownMilestones = getInterstitialShownMilestones().toMutableSet()
        shownMilestones.add(milestone)
        
        prefs.edit {
            putStringSet(KEY_INTERSTITIAL_SHOWN_MILESTONES, shownMilestones)
        }
    }
    
    // Check if interstitial was already shown for a milestone
    fun wasInterstitialShownForMilestone(milestone: String): Boolean {
        return getInterstitialShownMilestones().contains(milestone)
    }
    
    // Get all milestones where interstitial was shown
    private fun getInterstitialShownMilestones(): Set<String> {
        val prefs = sharedPrefs ?: return emptySet()
        return prefs.getStringSet(KEY_INTERSTITIAL_SHOWN_MILESTONES, emptySet()) ?: emptySet()
    }
    
    // Check if difficulty tier is completed
    fun isDifficultyTierCompleted(difficulty: Difficulty): Boolean {
        val puzzles = PuzzleRepository.getAllPuzzles().filter { it.difficulty == difficulty }
        val completedPuzzles = getCompletedPuzzles()
        
        // All puzzles in this difficulty must be completed
        return puzzles.all { puzzle -> completedPuzzles.contains(puzzle.id) }
    }
    
    // Get completed puzzle count for a difficulty
    fun getCompletedCountForDifficulty(difficulty: Difficulty): Int {
        val puzzles = PuzzleRepository.getAllPuzzles().filter { it.difficulty == difficulty }
        val completedPuzzles = getCompletedPuzzles()
        
        return puzzles.count { puzzle -> completedPuzzles.contains(puzzle.id) }
    }
}
