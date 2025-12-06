package dev.piakovenko.stellarconnect.models

import androidx.compose.ui.geometry.Offset

data class Puzzle(
    val id: Int,
    val name: String,
    val description: String,
    val nameResId: Int,
    val descriptionResId: Int,
    val difficulty: Difficulty,
    val stars: List<PuzzleStar>,
    val targetConnections: Set<StarConnection>,
    // Optional manual override for ordering within a difficulty tier.
    // When set, this value takes precedence over computed logic complexity.
    val logicComplexityOverride: Int? = null
)

data class PuzzleStar(
    val id: Int,
    val position: Offset,
    val isFixed: Boolean = true
)

data class StarConnection(
    val startId: Int,
    val endId: Int
) {
    override fun equals(other: Any?): Boolean {
        if (other !is StarConnection) return false
        return (startId == other.startId && endId == other.endId) ||
               (startId == other.endId && endId == other.startId)
    }
    
    override fun hashCode(): Int {
        return minOf(startId, endId) * 31 + maxOf(startId, endId)
    }
}

enum class Difficulty {
    EASY,
    MEDIUM,
    HARD,
    EXPERT
}

data class PuzzleProgress(
    val puzzleId: Int,
    val isCompleted: Boolean = false,
    val bestScore: Int = 0,
    val starsEarned: Int = 0,
    val timeTaken: Long = 0L
)
