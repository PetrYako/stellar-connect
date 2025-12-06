package dev.piakovenko.stellarconnect.data

import androidx.compose.ui.geometry.Offset
import dev.piakovenko.stellarconnect.R
import dev.piakovenko.stellarconnect.models.*

object PuzzleRepository {

    // Compute an ordering that aims to reflect logical complexity,
    // not just size. Higher score means later in the order.
    private fun complexityScore(p: Puzzle): Int {
        // Allow manual override for fine‑tuning specific puzzles.
        p.logicComplexityOverride?.let { return it }

        val connections = p.targetConnections.toList()
        val nodesUsed: Set<Int> = buildSet {
            connections.forEach { c ->
                add(c.startId)
                add(c.endId)
            }
        }

        // Degree map for branching/leaves metrics
        val degree = mutableMapOf<Int, Int>().apply {
            nodesUsed.forEach { this[it] = 0 }
        }
        connections.forEach { c ->
            degree[c.startId] = (degree[c.startId] ?: 0) + 1
            degree[c.endId] = (degree[c.endId] ?: 0) + 1
        }

        val edgeCount = connections.size
        val nodeCount = nodesUsed.size

        // Components count on the subgraph actually used by target connections
        val components = connectedComponentsCount(nodesUsed, connections)

        // Cycle rank (cyclomatic number) for undirected graphs
        val cycleRank = (edgeCount - nodeCount + components).coerceAtLeast(0)

        // Branching: degrees above 2 add combinatorial choices
        val branchingOver = degree.values.sumOf { (it - 2).coerceAtLeast(0) }

        // Leaves (degree==1) reduce ambiguity slightly
        val leafCount = degree.values.count { it == 1 }

        // Geometric crossings increase visual/logic complexity
        val crossings = countCrossings(p)

        // Small tiebreaker to maintain a gentle ramp if all else equal
        val starCount = p.stars.size

        // Weighted sum tuned for intuitive progression.
        // Intentionally simple and integer‑only for stable ordering.
        var score = 0
        score += edgeCount * 12
        score += cycleRank * 15
        score += branchingOver * 5
        score += crossings * 10
        score += (components - 1) * 8  // disconnected subgraphs are generally trickier
        score += (degree.values.count { it >= 3 }) * 2 // hubs
        score -= leafCount // many leaves make it a bit easier
        score += starCount // light nudge for otherwise ties
        return score
    }

    private fun connectedComponentsCount(nodes: Set<Int>, edges: List<StarConnection>): Int {
        val adj = mutableMapOf<Int, MutableSet<Int>>().apply {
            nodes.forEach { put(it, mutableSetOf()) }
        }
        edges.forEach { e ->
            adj[e.startId]?.add(e.endId)
            adj[e.endId]?.add(e.startId)
        }
        val visited = mutableSetOf<Int>()
        var count = 0
        for (n in nodes) {
            if (n !in visited) {
                count++
                val stack = ArrayDeque<Int>()
                stack.add(n)
                visited.add(n)
                while (stack.isNotEmpty()) {
                    val cur = stack.removeLast()
                    adj[cur]?.forEach { nb ->
                        if (nb !in visited) {
                            visited.add(nb)
                            stack.add(nb)
                        }
                    }
                }
            }
        }
        return count
    }

    private fun countCrossings(p: Puzzle): Int {
        val starPos = p.stars.associate { it.id to it.position }
        val edges = p.targetConnections.toList()
        var crosses = 0
        for (i in 0 until edges.size) {
            val a = edges[i]
            val a1 = starPos[a.startId] ?: continue
            val a2 = starPos[a.endId] ?: continue
            for (j in i + 1 until edges.size) {
                val b = edges[j]
                // Skip if they share an endpoint; that is not a crossing.
                if (a.startId == b.startId || a.startId == b.endId || a.endId == b.startId || a.endId == b.endId) continue
                val b1 = starPos[b.startId] ?: continue
                val b2 = starPos[b.endId] ?: continue
                if (segmentsIntersect(a1, a2, b1, b2)) crosses++
            }
        }
        return crosses
    }

    private fun segmentsIntersect(a: Offset, b: Offset, c: Offset, d: Offset): Boolean {
        // General segment intersection with tolerance; excludes touching at endpoints by caller.
        val o1 = orientation(a, b, c)
        val o2 = orientation(a, b, d)
        val o3 = orientation(c, d, a)
        val o4 = orientation(c, d, b)

        // Proper intersection
        if (o1 * o2 < 0 && o3 * o4 < 0) return true

        // Handle collinear overlap as intersection (rare in handcrafted puzzles)
        if (o1 == 0 && onSegment(a, c, b)) return true
        if (o2 == 0 && onSegment(a, d, b)) return true
        if (o3 == 0 && onSegment(c, a, d)) return true
        if (o4 == 0 && onSegment(c, b, d)) return true
        return false
    }

    // Returns sign of cross product (orientation): -1, 0, 1
    private fun orientation(p: Offset, q: Offset, r: Offset): Int {
        val v = (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        val eps = 1e-6f
        return when {
            v > eps -> 1
            v < -eps -> -1
            else -> 0
        }
    }

    private fun onSegment(p: Offset, q: Offset, r: Offset): Boolean {
        return q.x >= minOf(p.x, r.x) - 1e-6f && q.x <= maxOf(p.x, r.x) + 1e-6f &&
                q.y >= minOf(p.y, r.y) - 1e-6f && q.y <= maxOf(p.y, r.y) + 1e-6f
    }

    private fun difficultyOrder(d: Difficulty): Int = when (d) {
        Difficulty.EASY -> 0
        Difficulty.MEDIUM -> 1
        Difficulty.HARD -> 2
        Difficulty.EXPERT -> 3
    }

    fun getAllPuzzles(): List<Puzzle> = puzzles
        .groupBy { it.difficulty }
        .toList()
        .sortedBy { (diff, _) -> difficultyOrder(diff) }
        .flatMap { (_, list) -> list.sortedBy { complexityScore(it) } }

    fun getPuzzleById(id: Int): Puzzle? = puzzles.find { it.id == id }

    // Direct convenience accessors
    fun getNextPuzzle(currentId: Int): Puzzle? {
        val ordered = getAllPuzzles()
        val idx = ordered.indexOfFirst { it.id == currentId }
        if (idx == -1) return null
        return ordered.getOrNull(idx + 1)
    }

    fun getPreviousPuzzle(currentId: Int): Puzzle? {
        val ordered = getAllPuzzles()
        val idx = ordered.indexOfFirst { it.id == currentId }
        if (idx <= 0) return null
        return ordered.getOrNull(idx - 1)
    }

    // Aliases matching alternative naming
    fun getPuzzleAfter(currentId: Int): Puzzle? = getNextPuzzle(currentId)
    fun getPuzzleBefore(currentId: Int): Puzzle? = getPreviousPuzzle(currentId)

    // Readable groupings (computed from ordered list)
    val easyPuzzles: List<Puzzle> get() = getAllPuzzles().filter { it.difficulty == Difficulty.EASY }
    val mediumPuzzles: List<Puzzle> get() = getAllPuzzles().filter { it.difficulty == Difficulty.MEDIUM }
    val hardPuzzles: List<Puzzle> get() = getAllPuzzles().filter { it.difficulty == Difficulty.HARD }
    val expertPuzzles: List<Puzzle> get() = getAllPuzzles().filter { it.difficulty == Difficulty.EXPERT }

    // Define raw puzzles; IDs do not need to be sequential.
    // Progression order is computed (by difficulty tier and estimated complexity).
    private val puzzles = listOf(
        // Easy Puzzles
        Puzzle(
            id = 1,
            name = "Square",
            description = "Create a perfect square",
            nameResId = R.string.puzzle_square,
            descriptionResId = R.string.puzzle_square_description,
            difficulty = Difficulty.EASY,
            stars = listOf(
                PuzzleStar(1, Offset(0.15f, 0.15f)),
                PuzzleStar(2, Offset(0.85f, 0.15f)),
                PuzzleStar(3, Offset(0.85f, 0.85f)),
                PuzzleStar(4, Offset(0.15f, 0.85f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 1)
            )
        ),


        Puzzle(
            id = 2,
            name = "Diamond",
            description = "Form a diamond shape",
            nameResId = R.string.puzzle_diamond,
            descriptionResId = R.string.puzzle_diamond_description,
            difficulty = Difficulty.EASY,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.1f)),
                PuzzleStar(2, Offset(0.1f, 0.5f)),
                PuzzleStar(3, Offset(0.9f, 0.5f)),
                PuzzleStar(4, Offset(0.5f, 0.9f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(1, 3),
                StarConnection(2, 4),
                StarConnection(3, 4)
            )
        ),

        Puzzle(
            id = 3,
            name = "Cross",
            description = "Form a cross shape",
            nameResId = R.string.puzzle_cross,
            descriptionResId = R.string.puzzle_cross_description,
            difficulty = Difficulty.EASY,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.2f)),
                PuzzleStar(2, Offset(0.5f, 0.5f)),
                PuzzleStar(3, Offset(0.5f, 0.8f)),
                PuzzleStar(4, Offset(0.2f, 0.5f)),
                PuzzleStar(5, Offset(0.8f, 0.5f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(4, 2),
                StarConnection(2, 5)
            )
        ),

        Puzzle(
            id = 4,
            name = "Arrow",
            description = "Create an arrow pointing up",
            nameResId = R.string.puzzle_arrow,
            descriptionResId = R.string.puzzle_arrow_description,
            difficulty = Difficulty.EASY,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.2f)),
                PuzzleStar(2, Offset(0.3f, 0.4f)),
                PuzzleStar(3, Offset(0.7f, 0.4f)),
                PuzzleStar(4, Offset(0.5f, 0.8f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(1, 3),
                StarConnection(1, 4)
            )
        ),

        Puzzle(
            id = 5,
            name = "L-Shape",
            description = "Form an L shape",
            nameResId = R.string.puzzle_lshape,
            descriptionResId = R.string.puzzle_lshape_description,
            difficulty = Difficulty.EASY,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.2f)),
                PuzzleStar(2, Offset(0.3f, 0.5f)),
                PuzzleStar(3, Offset(0.3f, 0.8f)),
                PuzzleStar(4, Offset(0.6f, 0.8f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4)
            )
        ),

        Puzzle(
            id = 6,
            name = "Bridge",
            description = "Build a bridge across the gap",
            nameResId = R.string.puzzle_bridge,
            descriptionResId = R.string.puzzle_bridge_description,
            difficulty = Difficulty.EASY,
            stars = listOf(
                PuzzleStar(1, Offset(0.1f, 0.8f)),
                PuzzleStar(2, Offset(0.25f, 0.5f)),
                PuzzleStar(3, Offset(0.5f, 0.3f)),
                PuzzleStar(4, Offset(0.75f, 0.5f)),
                PuzzleStar(5, Offset(0.9f, 0.8f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(1, 5)
            )
        ),

        // Medium Puzzles


        Puzzle(
            id = 7,
            name = "Butterfly",
            description = "Form a butterfly shape",
            nameResId = R.string.puzzle_butterfly,
            descriptionResId = R.string.puzzle_butterfly_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)),
                PuzzleStar(2, Offset(0.3f, 0.3f)),
                PuzzleStar(3, Offset(0.2f, 0.5f)),
                PuzzleStar(4, Offset(0.3f, 0.7f)),
                PuzzleStar(5, Offset(0.7f, 0.3f)),
                PuzzleStar(6, Offset(0.8f, 0.5f)),
                PuzzleStar(7, Offset(0.7f, 0.7f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 1),
                StarConnection(1, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 1)
            )
        ),

        Puzzle(
            id = 8,
            name = "Fish",
            description = "Create a simple fish",
            nameResId = R.string.puzzle_fish,
            descriptionResId = R.string.puzzle_fish_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.5f)),
                PuzzleStar(2, Offset(0.4f, 0.3f)),
                PuzzleStar(3, Offset(0.6f, 0.5f)),
                PuzzleStar(4, Offset(0.4f, 0.7f)),
                PuzzleStar(5, Offset(0.8f, 0.3f)),
                PuzzleStar(6, Offset(0.8f, 0.7f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 1),
                StarConnection(3, 5),
                StarConnection(3, 6)
            )
        ),

        Puzzle(
            id = 9,
            name = "Boat",
            description = "Create a sailboat",
            nameResId = R.string.puzzle_boat,
            descriptionResId = R.string.puzzle_boat_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.7f)),
                PuzzleStar(2, Offset(0.8f, 0.7f)),
                PuzzleStar(3, Offset(0.7f, 0.8f)),
                PuzzleStar(4, Offset(0.3f, 0.8f)),
                PuzzleStar(5, Offset(0.5f, 0.6f)),
                PuzzleStar(6, Offset(0.5f, 0.2f)),
                PuzzleStar(7, Offset(0.7f, 0.4f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 1),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 5),
                StarConnection(5, 2)
            )
        ),


        Puzzle(
            id = 10,
            name = "House",
            description = "Draw a simple house",
            nameResId = R.string.puzzle_house,
            descriptionResId = R.string.puzzle_house_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.15f, 0.85f)),
                PuzzleStar(2, Offset(0.85f, 0.85f)),
                PuzzleStar(3, Offset(0.85f, 0.45f)),
                PuzzleStar(4, Offset(0.5f, 0.1f)),
                PuzzleStar(5, Offset(0.15f, 0.45f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 1),
                StarConnection(1, 5),
                StarConnection(2, 3)
            )
        ),
        Puzzle(
            id = 11,
            name = "Hourglass",
            description = "Create an hourglass shape",
            nameResId = R.string.puzzle_hourglass,
            descriptionResId = R.string.puzzle_hourglass_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.2f)),
                PuzzleStar(2, Offset(0.5f, 0.2f)),
                PuzzleStar(3, Offset(0.8f, 0.2f)),
                PuzzleStar(4, Offset(0.5f, 0.5f)),
                PuzzleStar(5, Offset(0.2f, 0.8f)),
                PuzzleStar(6, Offset(0.5f, 0.8f)),
                PuzzleStar(7, Offset(0.8f, 0.8f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(1, 4),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(4, 7),
                StarConnection(5, 6),
                StarConnection(6, 7)
            )
        ),
        Puzzle(
            id = 12,
            name = "Music Note",
            description = "Draw a musical note",
            nameResId = R.string.puzzle_music_note,
            descriptionResId = R.string.puzzle_music_note_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.7f, 0.2f)),
                PuzzleStar(2, Offset(0.7f, 0.4f)),
                PuzzleStar(3, Offset(0.7f, 0.6f)),
                PuzzleStar(4, Offset(0.5f, 0.7f)),
                PuzzleStar(5, Offset(0.3f, 0.65f)),
                PuzzleStar(6, Offset(0.25f, 0.5f)),
                PuzzleStar(7, Offset(0.35f, 0.35f)),
                PuzzleStar(8, Offset(0.55f, 0.3f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 1)
            )
        ),
        Puzzle(
            id = 13,
            name = "Key",
            description = "Form an ancient key",
            nameResId = R.string.puzzle_key,
            descriptionResId = R.string.puzzle_key_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.2f)),
                PuzzleStar(2, Offset(0.5f, 0.15f)),
                PuzzleStar(3, Offset(0.7f, 0.2f)),
                PuzzleStar(4, Offset(0.75f, 0.35f)),
                PuzzleStar(5, Offset(0.7f, 0.5f)),
                PuzzleStar(6, Offset(0.5f, 0.55f)),
                PuzzleStar(7, Offset(0.3f, 0.5f)),
                PuzzleStar(8, Offset(0.25f, 0.35f)),
                PuzzleStar(9, Offset(0.5f, 0.7f)),
                PuzzleStar(10, Offset(0.5f, 0.85f)),
                PuzzleStar(11, Offset(0.6f, 0.8f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 1),
                StarConnection(6, 9),
                StarConnection(9, 10),
                StarConnection(10, 11)
            )
        ),
        Puzzle(
            id = 14,
            name = "Anchor",
            description = "Drop an anchor",
            nameResId = R.string.puzzle_anchor,
            descriptionResId = R.string.puzzle_anchor_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.2f)),
                PuzzleStar(2, Offset(0.5f, 0.35f)),
                PuzzleStar(3, Offset(0.5f, 0.5f)),
                PuzzleStar(4, Offset(0.3f, 0.4f)),
                PuzzleStar(5, Offset(0.7f, 0.4f)),
                PuzzleStar(6, Offset(0.5f, 0.65f)),
                PuzzleStar(7, Offset(0.3f, 0.75f)),
                PuzzleStar(8, Offset(0.2f, 0.65f)),
                PuzzleStar(9, Offset(0.7f, 0.75f)),
                PuzzleStar(10, Offset(0.8f, 0.65f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(3, 5),
                StarConnection(3, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(6, 9),
                StarConnection(9, 10)
            )
        ),
        Puzzle(
            id = 15,
            name = "Crescent Moon",
            description = "Shape a crescent moon",
            nameResId = R.string.puzzle_crescent_moon,
            descriptionResId = R.string.puzzle_crescent_moon_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.1f)),
                PuzzleStar(2, Offset(0.65f, 0.2f)),
                PuzzleStar(3, Offset(0.75f, 0.35f)),
                PuzzleStar(4, Offset(0.75f, 0.5f)),
                PuzzleStar(5, Offset(0.7f, 0.65f)),
                PuzzleStar(6, Offset(0.6f, 0.8f)),
                PuzzleStar(7, Offset(0.45f, 0.85f)),
                PuzzleStar(8, Offset(0.3f, 0.75f)),
                PuzzleStar(9, Offset(0.25f, 0.6f)),
                PuzzleStar(10, Offset(0.25f, 0.4f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10)
            )
        ),

        // Hard Puzzles
        Puzzle(
            id = 16,
            name = "Star",
            description = "Create a 5-pointed star",
            nameResId = R.string.puzzle_star,
            descriptionResId = R.string.puzzle_star_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.05f)),
                PuzzleStar(2, Offset(0.85f, 0.4f)),
                PuzzleStar(3, Offset(0.75f, 0.85f)),
                PuzzleStar(4, Offset(0.25f, 0.85f)),
                PuzzleStar(5, Offset(0.15f, 0.4f))
            ),
            targetConnections = setOf(
                StarConnection(1, 3),
                StarConnection(3, 5),
                StarConnection(5, 2),
                StarConnection(2, 4),
                StarConnection(4, 1)
            )
        ),

        Puzzle(
            id = 17,
            name = "Big Dipper",
            description = "Create the Big Dipper constellation",
            nameResId = R.string.puzzle_big_dipper,
            descriptionResId = R.string.puzzle_big_dipper_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.3f)),
                PuzzleStar(2, Offset(0.35f, 0.4f)),
                PuzzleStar(3, Offset(0.5f, 0.35f)),
                PuzzleStar(4, Offset(0.65f, 0.25f)),
                PuzzleStar(5, Offset(0.7f, 0.5f)),
                PuzzleStar(6, Offset(0.85f, 0.55f)),
                PuzzleStar(7, Offset(0.8f, 0.7f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(5, 7)
            )
        ),

        Puzzle(
            id = 18,
            name = "Little Dipper",
            description = "Form the Little Dipper",
            nameResId = R.string.puzzle_little_dipper,
            descriptionResId = R.string.puzzle_little_dipper_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.2f)),
                PuzzleStar(2, Offset(0.6f, 0.35f)),
                PuzzleStar(3, Offset(0.7f, 0.4f)),
                PuzzleStar(4, Offset(0.75f, 0.55f)),
                PuzzleStar(5, Offset(0.55f, 0.6f)),
                PuzzleStar(6, Offset(0.4f, 0.5f)),
                PuzzleStar(7, Offset(0.45f, 0.35f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 2)
            )
        ),


        Puzzle(
            id = 19,
            name = "Leo",
            description = "Create Leo the Lion",
            nameResId = R.string.puzzle_leo,
            descriptionResId = R.string.puzzle_leo_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.5f)),
                PuzzleStar(2, Offset(0.3f, 0.3f)),
                PuzzleStar(3, Offset(0.5f, 0.2f)),
                PuzzleStar(4, Offset(0.7f, 0.3f)),
                PuzzleStar(5, Offset(0.8f, 0.5f)),
                PuzzleStar(6, Offset(0.7f, 0.6f)),
                PuzzleStar(7, Offset(0.5f, 0.65f)),
                PuzzleStar(8, Offset(0.3f, 0.6f)),
                PuzzleStar(9, Offset(0.4f, 0.8f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 1),
                StarConnection(7, 9)
            )
        ),

        Puzzle(
            id = 20,
            name = "Sagittarius",
            description = "Form the Archer",
            nameResId = R.string.puzzle_sagittarius,
            descriptionResId = R.string.puzzle_sagittarius_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.7f)),
                PuzzleStar(2, Offset(0.4f, 0.5f)),
                PuzzleStar(3, Offset(0.5f, 0.4f)),
                PuzzleStar(4, Offset(0.6f, 0.5f)),
                PuzzleStar(5, Offset(0.7f, 0.7f)),
                PuzzleStar(6, Offset(0.5f, 0.6f)),
                PuzzleStar(7, Offset(0.3f, 0.3f)),
                PuzzleStar(8, Offset(0.7f, 0.3f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(2, 6),
                StarConnection(6, 4),
                StarConnection(3, 7),
                StarConnection(3, 8)
            )
        ),


        Puzzle(
            id = 21,
            name = "Spider Web",
            description = "Weave a spider's web",
            nameResId = R.string.puzzle_spider_web,
            descriptionResId = R.string.puzzle_spider_web_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)),
                PuzzleStar(2, Offset(0.5f, 0.3f)),
                PuzzleStar(3, Offset(0.65f, 0.4f)),
                PuzzleStar(4, Offset(0.65f, 0.6f)),
                PuzzleStar(5, Offset(0.5f, 0.7f)),
                PuzzleStar(6, Offset(0.35f, 0.6f)),
                PuzzleStar(7, Offset(0.35f, 0.4f)),
                PuzzleStar(8, Offset(0.5f, 0.1f)),
                PuzzleStar(9, Offset(0.8f, 0.5f)),
                PuzzleStar(10, Offset(0.5f, 0.9f)),
                PuzzleStar(11, Offset(0.2f, 0.5f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(1, 3),
                StarConnection(1, 4),
                StarConnection(1, 5),
                StarConnection(1, 6),
                StarConnection(1, 7),
                StarConnection(2, 8),
                StarConnection(3, 9),
                StarConnection(4, 9),
                StarConnection(5, 10),
                StarConnection(6, 11),
                StarConnection(7, 11)
            )
        ),

        Puzzle(
            id = 22,
            name = "Celtic Knot",
            description = "Form a Celtic knot",
            nameResId = R.string.puzzle_celtic_knot,
            descriptionResId = R.string.puzzle_celtic_knot_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.2f)),
                PuzzleStar(2, Offset(0.7f, 0.3f)),
                PuzzleStar(3, Offset(0.8f, 0.5f)),
                PuzzleStar(4, Offset(0.7f, 0.7f)),
                PuzzleStar(5, Offset(0.5f, 0.8f)),
                PuzzleStar(6, Offset(0.3f, 0.7f)),
                PuzzleStar(7, Offset(0.2f, 0.5f)),
                PuzzleStar(8, Offset(0.3f, 0.3f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 1),
                StarConnection(2, 6),
                StarConnection(4, 8)
            )
        ),


        Puzzle(
            id = 23,
            name = "Spiral Galaxy",
            description = "Create a spiral galaxy",
            nameResId = R.string.puzzle_spiral_galaxy,
            descriptionResId = R.string.puzzle_spiral_galaxy_description,
            difficulty = Difficulty.MEDIUM,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)),
                PuzzleStar(2, Offset(0.6f, 0.5f)),
                PuzzleStar(3, Offset(0.65f, 0.6f)),
                PuzzleStar(4, Offset(0.6f, 0.7f)),
                PuzzleStar(5, Offset(0.45f, 0.75f)),
                PuzzleStar(6, Offset(0.3f, 0.7f)),
                PuzzleStar(7, Offset(0.25f, 0.55f)),
                PuzzleStar(8, Offset(0.3f, 0.4f)),
                PuzzleStar(9, Offset(0.45f, 0.35f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 2)
            )
        ),

        Puzzle(
            id = 24,
            name = "Crystal",
            description = "Form a crystal structure",
            nameResId = R.string.puzzle_crystal,
            descriptionResId = R.string.puzzle_crystal_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.1f)),
                PuzzleStar(2, Offset(0.7f, 0.3f)),
                PuzzleStar(3, Offset(0.7f, 0.5f)),
                PuzzleStar(4, Offset(0.5f, 0.7f)),
                PuzzleStar(5, Offset(0.3f, 0.5f)),
                PuzzleStar(6, Offset(0.3f, 0.3f)),
                PuzzleStar(7, Offset(0.5f, 0.4f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 1),
                StarConnection(1, 7),
                StarConnection(3, 7),
                StarConnection(5, 7)
            )
        ),


        Puzzle(
            id = 25,
            name = "Compass Rose",
            description = "Draw a compass rose",
            nameResId = R.string.puzzle_compass_rose,
            descriptionResId = R.string.puzzle_compass_rose_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)),
                PuzzleStar(2, Offset(0.5f, 0.1f)),
                PuzzleStar(3, Offset(0.8f, 0.2f)),
                PuzzleStar(4, Offset(0.9f, 0.5f)),
                PuzzleStar(5, Offset(0.8f, 0.8f)),
                PuzzleStar(6, Offset(0.5f, 0.9f)),
                PuzzleStar(7, Offset(0.2f, 0.8f)),
                PuzzleStar(8, Offset(0.1f, 0.5f)),
                PuzzleStar(9, Offset(0.2f, 0.2f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(1, 3),
                StarConnection(1, 4),
                StarConnection(1, 5),
                StarConnection(1, 6),
                StarConnection(1, 7),
                StarConnection(1, 8),
                StarConnection(1, 9),
                StarConnection(2, 4),
                StarConnection(4, 6),
                StarConnection(6, 8),
                StarConnection(8, 2)
            )
        ),

        Puzzle(
            id = 26,
            name = "Phoenix",
            description = "Rise of the Phoenix",
            nameResId = R.string.puzzle_phoenix,
            descriptionResId = R.string.puzzle_phoenix_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.3f)),  // Head
                PuzzleStar(2, Offset(0.5f, 0.45f)), // Body
                PuzzleStar(3, Offset(0.2f, 0.35f)), // Left wing top
                PuzzleStar(4, Offset(0.1f, 0.5f)),  // Left wing mid
                PuzzleStar(5, Offset(0.15f, 0.65f)), // Left wing bottom
                PuzzleStar(6, Offset(0.8f, 0.35f)), // Right wing top
                PuzzleStar(7, Offset(0.9f, 0.5f)),  // Right wing mid
                PuzzleStar(8, Offset(0.85f, 0.65f)), // Right wing bottom
                PuzzleStar(9, Offset(0.5f, 0.6f)),  // Lower body
                PuzzleStar(10, Offset(0.4f, 0.75f)), // Left tail
                PuzzleStar(11, Offset(0.5f, 0.8f)), // Center tail
                PuzzleStar(12, Offset(0.6f, 0.75f)), // Right tail
                PuzzleStar(13, Offset(0.45f, 0.15f)), // Left plume
                PuzzleStar(14, Offset(0.55f, 0.15f))  // Right plume
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(1, 13),
                StarConnection(1, 14),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(2, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(2, 9),
                StarConnection(9, 10),
                StarConnection(9, 11),
                StarConnection(9, 12),
                StarConnection(5, 10),
                StarConnection(8, 12)
            )
        ),

        Puzzle(
            id = 27,
            name = "Dragon Head",
            description = "Awaken the dragon",
            nameResId = R.string.puzzle_dragon_head,
            descriptionResId = R.string.puzzle_dragon_head_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.5f)),   // Snout tip
                PuzzleStar(2, Offset(0.35f, 0.45f)), // Upper jaw
                PuzzleStar(3, Offset(0.35f, 0.55f)), // Lower jaw
                PuzzleStar(4, Offset(0.5f, 0.5f)),   // Head center
                PuzzleStar(5, Offset(0.45f, 0.35f)), // Eye
                PuzzleStar(6, Offset(0.6f, 0.3f)),   // Upper horn
                PuzzleStar(7, Offset(0.7f, 0.25f)),  // Upper horn tip
                PuzzleStar(8, Offset(0.65f, 0.45f)), // Back horn
                PuzzleStar(9, Offset(0.75f, 0.4f)),  // Back horn tip
                PuzzleStar(10, Offset(0.7f, 0.6f)),  // Neck top
                PuzzleStar(11, Offset(0.65f, 0.7f)), // Neck bottom
                PuzzleStar(12, Offset(0.25f, 0.6f)), // Fang
                PuzzleStar(13, Offset(0.55f, 0.15f)) // Crown spike
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(1, 3),
                StarConnection(2, 4),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(4, 8),
                StarConnection(8, 9),
                StarConnection(4, 10),
                StarConnection(10, 11),
                StarConnection(3, 12),
                StarConnection(6, 13)
            )
        ),

        Puzzle(
            id = 28,
            name = "Maze Pattern",
            description = "Navigate the labyrinth",
            nameResId = R.string.puzzle_maze_pattern,
            descriptionResId = R.string.puzzle_maze_pattern_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.2f)),
                PuzzleStar(2, Offset(0.4f, 0.2f)),
                PuzzleStar(3, Offset(0.6f, 0.2f)),
                PuzzleStar(4, Offset(0.8f, 0.2f)),
                PuzzleStar(5, Offset(0.8f, 0.4f)),
                PuzzleStar(6, Offset(0.6f, 0.4f)),
                PuzzleStar(7, Offset(0.4f, 0.4f)),
                PuzzleStar(8, Offset(0.4f, 0.6f)),
                PuzzleStar(9, Offset(0.6f, 0.6f)),
                PuzzleStar(10, Offset(0.8f, 0.6f)),
                PuzzleStar(11, Offset(0.8f, 0.8f)),
                PuzzleStar(12, Offset(0.6f, 0.8f)),
                PuzzleStar(13, Offset(0.4f, 0.8f)),
                PuzzleStar(14, Offset(0.2f, 0.8f)),
                PuzzleStar(15, Offset(0.2f, 0.6f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(10, 11),
                StarConnection(11, 12),
                StarConnection(12, 13),
                StarConnection(13, 14),
                StarConnection(14, 15)
            )
        ),

        Puzzle(
            id = 29,
            name = "Constellation Map",
            description = "Chart the stars",
            nameResId = R.string.puzzle_constellation_map,
            descriptionResId = R.string.puzzle_constellation_map_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.2f)),
                PuzzleStar(2, Offset(0.5f, 0.15f)),
                PuzzleStar(3, Offset(0.7f, 0.25f)),
                PuzzleStar(4, Offset(0.2f, 0.4f)),
                PuzzleStar(5, Offset(0.4f, 0.35f)),
                PuzzleStar(6, Offset(0.6f, 0.45f)),
                PuzzleStar(7, Offset(0.8f, 0.4f)),
                PuzzleStar(8, Offset(0.3f, 0.6f)),
                PuzzleStar(9, Offset(0.5f, 0.55f)),
                PuzzleStar(10, Offset(0.7f, 0.65f)),
                PuzzleStar(11, Offset(0.25f, 0.8f)),
                PuzzleStar(12, Offset(0.45f, 0.75f)),
                PuzzleStar(13, Offset(0.65f, 0.85f)),
                PuzzleStar(14, Offset(0.85f, 0.8f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(1, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(3, 7),
                StarConnection(5, 9),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(8, 11),
                StarConnection(11, 12),
                StarConnection(12, 13),
                StarConnection(10, 14),
                StarConnection(6, 10)
            )
        ),

        Puzzle(
            id = 30,
            name = "Yin Yang",
            description = "Balance the forces",
            nameResId = R.string.puzzle_yin_yang,
            descriptionResId = R.string.puzzle_yin_yang_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.1f)),   // Top
                PuzzleStar(2, Offset(0.7f, 0.2f)),   // Upper right
                PuzzleStar(3, Offset(0.8f, 0.35f)),  // Right curve
                PuzzleStar(4, Offset(0.8f, 0.5f)),   // Right center
                PuzzleStar(5, Offset(0.7f, 0.65f)),  // Lower right
                PuzzleStar(6, Offset(0.5f, 0.75f)),  // Bottom curve
                PuzzleStar(7, Offset(0.3f, 0.65f)),  // Lower left
                PuzzleStar(8, Offset(0.2f, 0.5f)),   // Left center
                PuzzleStar(9, Offset(0.2f, 0.35f)),  // Left curve
                PuzzleStar(10, Offset(0.3f, 0.2f)),  // Upper left
                PuzzleStar(11, Offset(0.5f, 0.3f)),  // Upper dot center
                PuzzleStar(12, Offset(0.5f, 0.6f)),  // Lower dot center
                PuzzleStar(13, Offset(0.5f, 0.5f)),  // Absolute center
                PuzzleStar(14, Offset(0.5f, 0.9f))   // Bottom
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(10, 1),
                StarConnection(6, 12),
                StarConnection(12, 13),
                StarConnection(13, 11),
                StarConnection(11, 1),
                StarConnection(6, 14),
                StarConnection(14, 8)
            )
        ),

        // Expert Puzzles
        Puzzle(
            id = 31,
            name = "Orion",
            description = "Recreate Orion's belt and shoulders",
            nameResId = R.string.puzzle_orion,
            descriptionResId = R.string.puzzle_orion_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.15f)),  // Left shoulder
                PuzzleStar(2, Offset(0.8f, 0.15f)),  // Right shoulder
                PuzzleStar(3, Offset(0.35f, 0.5f)),  // Belt left
                PuzzleStar(4, Offset(0.5f, 0.5f)),   // Belt center
                PuzzleStar(5, Offset(0.65f, 0.5f)),  // Belt right
                PuzzleStar(6, Offset(0.25f, 0.9f)),  // Left foot
                PuzzleStar(7, Offset(0.75f, 0.9f))   // Right foot
            ),
            targetConnections = setOf(
                StarConnection(1, 3),
                StarConnection(2, 5),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(3, 6),
                StarConnection(5, 7)
            )
        ),


        Puzzle(
            id = 32,
            name = "Cygnus",
            description = "Create the Swan constellation",
            nameResId = R.string.puzzle_cygnus,
            descriptionResId = R.string.puzzle_cygnus_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.3f)),
                PuzzleStar(2, Offset(0.5f, 0.5f)),
                PuzzleStar(3, Offset(0.5f, 0.7f)),
                PuzzleStar(4, Offset(0.3f, 0.5f)),
                PuzzleStar(5, Offset(0.7f, 0.5f)),
                PuzzleStar(6, Offset(0.2f, 0.6f)),
                PuzzleStar(7, Offset(0.8f, 0.6f)),
                PuzzleStar(8, Offset(0.5f, 0.9f)),
                PuzzleStar(9, Offset(0.4f, 0.2f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(2, 4),
                StarConnection(2, 5),
                StarConnection(4, 6),
                StarConnection(5, 7),
                StarConnection(3, 8),
                StarConnection(1, 9)
            )
        ),

        Puzzle(
            id = 33,
            name = "Pegasus",
            description = "Draw the Winged Horse",
            nameResId = R.string.puzzle_pegasus,
            descriptionResId = R.string.puzzle_pegasus_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.3f)),
                PuzzleStar(2, Offset(0.7f, 0.3f)),
                PuzzleStar(3, Offset(0.7f, 0.7f)),
                PuzzleStar(4, Offset(0.3f, 0.7f)),
                PuzzleStar(5, Offset(0.1f, 0.5f)),
                PuzzleStar(6, Offset(0.2f, 0.2f)),
                PuzzleStar(7, Offset(0.9f, 0.5f)),
                PuzzleStar(8, Offset(0.8f, 0.8f)),
                PuzzleStar(9, Offset(0.5f, 0.9f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 1),
                StarConnection(1, 5),
                StarConnection(1, 6),
                StarConnection(2, 7),
                StarConnection(3, 8),
                StarConnection(4, 9)
            )
        ),

        Puzzle(
            id = 34,
            name = "Draco",
            description = "Form the Dragon constellation",
            nameResId = R.string.puzzle_draco,
            descriptionResId = R.string.puzzle_draco_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.7f, 0.2f)),
                PuzzleStar(2, Offset(0.8f, 0.3f)),
                PuzzleStar(3, Offset(0.85f, 0.45f)),
                PuzzleStar(4, Offset(0.8f, 0.6f)),
                PuzzleStar(5, Offset(0.65f, 0.7f)),
                PuzzleStar(6, Offset(0.5f, 0.75f)),
                PuzzleStar(7, Offset(0.35f, 0.7f)),
                PuzzleStar(8, Offset(0.25f, 0.6f)),
                PuzzleStar(9, Offset(0.2f, 0.45f)),
                PuzzleStar(10, Offset(0.25f, 0.3f)),
                PuzzleStar(11, Offset(0.35f, 0.25f)),
                PuzzleStar(12, Offset(0.5f, 0.3f)),
                PuzzleStar(13, Offset(0.6f, 0.35f)),
                PuzzleStar(14, Offset(0.55f, 0.45f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(10, 11),
                StarConnection(11, 12),
                StarConnection(12, 13),
                StarConnection(13, 14),
                StarConnection(14, 5)
            )
        ),

        Puzzle(
            id = 35,
            name = "Andromeda",
            description = "Create the Princess constellation",
            nameResId = R.string.puzzle_andromeda,
            descriptionResId = R.string.puzzle_andromeda_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.7f)),
                PuzzleStar(2, Offset(0.35f, 0.6f)),
                PuzzleStar(3, Offset(0.5f, 0.5f)),
                PuzzleStar(4, Offset(0.65f, 0.4f)),
                PuzzleStar(5, Offset(0.4f, 0.4f)),
                PuzzleStar(6, Offset(0.45f, 0.25f)),
                PuzzleStar(7, Offset(0.8f, 0.3f)),
                PuzzleStar(8, Offset(0.85f, 0.5f)),
                PuzzleStar(9, Offset(0.7f, 0.6f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(3, 5),
                StarConnection(5, 6),
                StarConnection(4, 7),
                StarConnection(4, 8),
                StarConnection(4, 9)
            )
        ),

        Puzzle(
            id = 36,
            name = "Perseus",
            description = "Draw the Hero constellation",
            nameResId = R.string.puzzle_perseus,
            descriptionResId = R.string.puzzle_perseus_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.2f)),
                PuzzleStar(2, Offset(0.4f, 0.35f)),
                PuzzleStar(3, Offset(0.5f, 0.5f)),
                PuzzleStar(4, Offset(0.45f, 0.65f)),
                PuzzleStar(5, Offset(0.35f, 0.8f)),
                PuzzleStar(6, Offset(0.6f, 0.45f)),
                PuzzleStar(7, Offset(0.7f, 0.6f)),
                PuzzleStar(8, Offset(0.65f, 0.75f)),
                PuzzleStar(9, Offset(0.55f, 0.3f)),
                PuzzleStar(10, Offset(0.75f, 0.35f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(3, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(2, 9),
                StarConnection(9, 10)
            )
        ),

        Puzzle(
            id = 37,
            name = "Gemini",
            description = "Create the Twins constellation",
            nameResId = R.string.puzzle_gemini,
            descriptionResId = R.string.puzzle_gemini_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.2f)),
                PuzzleStar(2, Offset(0.35f, 0.35f)),
                PuzzleStar(3, Offset(0.4f, 0.5f)),
                PuzzleStar(4, Offset(0.3f, 0.65f)),
                PuzzleStar(5, Offset(0.25f, 0.8f)),
                PuzzleStar(6, Offset(0.6f, 0.2f)),
                PuzzleStar(7, Offset(0.65f, 0.35f)),
                PuzzleStar(8, Offset(0.7f, 0.5f)),
                PuzzleStar(9, Offset(0.65f, 0.65f)),
                PuzzleStar(10, Offset(0.7f, 0.8f)),
                PuzzleStar(11, Offset(0.5f, 0.6f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(3, 11),
                StarConnection(11, 8)
            )
        ),

        Puzzle(
            id = 38,
            name = "Taurus",
            description = "Form the Bull constellation",
            nameResId = R.string.puzzle_taurus,
            descriptionResId = R.string.puzzle_taurus_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)),
                PuzzleStar(2, Offset(0.3f, 0.3f)),
                PuzzleStar(3, Offset(0.2f, 0.2f)),
                PuzzleStar(4, Offset(0.7f, 0.3f)),
                PuzzleStar(5, Offset(0.8f, 0.2f)),
                PuzzleStar(6, Offset(0.45f, 0.65f)),
                PuzzleStar(7, Offset(0.35f, 0.7f)),
                PuzzleStar(8, Offset(0.25f, 0.75f)),
                PuzzleStar(9, Offset(0.55f, 0.65f)),
                PuzzleStar(10, Offset(0.65f, 0.7f)),
                PuzzleStar(11, Offset(0.75f, 0.75f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(1, 4),
                StarConnection(4, 5),
                StarConnection(1, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(1, 9),
                StarConnection(9, 10),
                StarConnection(10, 11)
            )
        ),

        Puzzle(
            id = 39,
            name = "Virgo",
            description = "Draw the Maiden constellation",
            nameResId = R.string.puzzle_virgo,
            descriptionResId = R.string.puzzle_virgo_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.4f)),
                PuzzleStar(2, Offset(0.4f, 0.5f)),
                PuzzleStar(3, Offset(0.3f, 0.6f)),
                PuzzleStar(4, Offset(0.35f, 0.75f)),
                PuzzleStar(5, Offset(0.6f, 0.5f)),
                PuzzleStar(6, Offset(0.7f, 0.6f)),
                PuzzleStar(7, Offset(0.65f, 0.75f)),
                PuzzleStar(8, Offset(0.5f, 0.2f)),
                PuzzleStar(9, Offset(0.3f, 0.3f)),
                PuzzleStar(10, Offset(0.7f, 0.3f)),
                PuzzleStar(11, Offset(0.75f, 0.45f)),
                PuzzleStar(12, Offset(0.8f, 0.85f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(1, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(1, 8),
                StarConnection(8, 9),
                StarConnection(8, 10),
                StarConnection(10, 11),
                StarConnection(7, 12)
            )
        ),

        Puzzle(
            id = 40,
            name = "Double Helix",
            description = "Create a DNA double helix",
            nameResId = R.string.puzzle_double_helix,
            descriptionResId = R.string.puzzle_double_helix_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.1f)),
                PuzzleStar(2, Offset(0.7f, 0.1f)),
                PuzzleStar(3, Offset(0.4f, 0.25f)),
                PuzzleStar(4, Offset(0.6f, 0.25f)),
                PuzzleStar(5, Offset(0.5f, 0.4f)),
                PuzzleStar(6, Offset(0.6f, 0.55f)),
                PuzzleStar(7, Offset(0.4f, 0.55f)),
                PuzzleStar(8, Offset(0.7f, 0.7f)),
                PuzzleStar(9, Offset(0.3f, 0.7f)),
                PuzzleStar(10, Offset(0.6f, 0.85f)),
                PuzzleStar(11, Offset(0.4f, 0.85f))
            ),
            targetConnections = setOf(
                StarConnection(1, 3),
                StarConnection(2, 4),
                StarConnection(3, 5),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(5, 7),
                StarConnection(6, 8),
                StarConnection(7, 9),
                StarConnection(8, 10),
                StarConnection(9, 11),
                StarConnection(1, 2),
                StarConnection(8, 9),
                StarConnection(10, 11)
            )
        ),

        Puzzle(
            id = 41,
            name = "Fractal Tree",
            description = "Draw a fractal tree pattern",
            nameResId = R.string.puzzle_fractal_tree,
            descriptionResId = R.string.puzzle_fractal_tree_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.9f)),
                PuzzleStar(2, Offset(0.5f, 0.7f)),
                PuzzleStar(3, Offset(0.4f, 0.5f)),
                PuzzleStar(4, Offset(0.6f, 0.5f)),
                PuzzleStar(5, Offset(0.3f, 0.3f)),
                PuzzleStar(6, Offset(0.45f, 0.3f)),
                PuzzleStar(7, Offset(0.55f, 0.3f)),
                PuzzleStar(8, Offset(0.7f, 0.3f)),
                PuzzleStar(9, Offset(0.25f, 0.15f)),
                PuzzleStar(10, Offset(0.35f, 0.15f)),
                PuzzleStar(11, Offset(0.65f, 0.15f)),
                PuzzleStar(12, Offset(0.75f, 0.15f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(2, 4),
                StarConnection(3, 5),
                StarConnection(3, 6),
                StarConnection(4, 7),
                StarConnection(4, 8),
                StarConnection(5, 9),
                StarConnection(5, 10),
                StarConnection(8, 11),
                StarConnection(8, 12)
            )
        ),

        Puzzle(
            id = 42,
            name = "Möbius Strip",
            description = "Form a Möbius strip",
            nameResId = R.string.puzzle_mobius_strip,
            descriptionResId = R.string.puzzle_mobius_strip_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.2f)),
                PuzzleStar(2, Offset(0.5f, 0.15f)),
                PuzzleStar(3, Offset(0.7f, 0.2f)),
                PuzzleStar(4, Offset(0.8f, 0.35f)),
                PuzzleStar(5, Offset(0.8f, 0.5f)),
                PuzzleStar(6, Offset(0.7f, 0.65f)),
                PuzzleStar(7, Offset(0.5f, 0.7f)),
                PuzzleStar(8, Offset(0.3f, 0.65f)),
                PuzzleStar(9, Offset(0.2f, 0.5f)),
                PuzzleStar(10, Offset(0.2f, 0.35f)),
                PuzzleStar(11, Offset(0.5f, 0.4f)),
                PuzzleStar(12, Offset(0.5f, 0.45f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(10, 1),
                StarConnection(3, 11),
                StarConnection(11, 8),
                StarConnection(6, 12),
                StarConnection(12, 1)
            )
        ),

        Puzzle(
            id = 43,
            name = "Hypercube",
            description = "Create a 4D hypercube projection",
            nameResId = R.string.puzzle_hypercube,
            descriptionResId = R.string.puzzle_hypercube_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.3f, 0.3f)),
                PuzzleStar(2, Offset(0.7f, 0.3f)),
                PuzzleStar(3, Offset(0.7f, 0.7f)),
                PuzzleStar(4, Offset(0.3f, 0.7f)),
                PuzzleStar(5, Offset(0.4f, 0.4f)),
                PuzzleStar(6, Offset(0.6f, 0.4f)),
                PuzzleStar(7, Offset(0.6f, 0.6f)),
                PuzzleStar(8, Offset(0.4f, 0.6f)),
                PuzzleStar(9, Offset(0.2f, 0.2f)),
                PuzzleStar(10, Offset(0.8f, 0.2f)),
                PuzzleStar(11, Offset(0.8f, 0.8f)),
                PuzzleStar(12, Offset(0.2f, 0.8f)),
                PuzzleStar(13, Offset(0.35f, 0.35f)),
                PuzzleStar(14, Offset(0.65f, 0.35f)),
                PuzzleStar(15, Offset(0.65f, 0.65f)),
                PuzzleStar(16, Offset(0.35f, 0.65f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 1),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 5),
                StarConnection(1, 5),
                StarConnection(2, 6),
                StarConnection(3, 7),
                StarConnection(4, 8),
                StarConnection(9, 10),
                StarConnection(10, 11),
                StarConnection(11, 12),
                StarConnection(12, 9),
                StarConnection(9, 13),
                StarConnection(10, 14),
                StarConnection(11, 15),
                StarConnection(12, 16),
                StarConnection(13, 14),
                StarConnection(14, 15),
                StarConnection(15, 16),
                StarConnection(16, 13)
            )
        ),

        Puzzle(
            id = 44,
            name = "Grand Finale",
            description = "The ultimate constellation challenge",
            nameResId = R.string.puzzle_grand_finale,
            descriptionResId = R.string.puzzle_grand_finale_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.1f)),
                PuzzleStar(2, Offset(0.3f, 0.2f)),
                PuzzleStar(3, Offset(0.7f, 0.2f)),
                PuzzleStar(4, Offset(0.2f, 0.4f)),
                PuzzleStar(5, Offset(0.8f, 0.4f)),
                PuzzleStar(6, Offset(0.3f, 0.6f)),
                PuzzleStar(7, Offset(0.7f, 0.6f)),
                PuzzleStar(8, Offset(0.5f, 0.7f)),
                PuzzleStar(9, Offset(0.4f, 0.85f)),
                PuzzleStar(10, Offset(0.6f, 0.85f)),
                PuzzleStar(11, Offset(0.5f, 0.4f)),
                PuzzleStar(12, Offset(0.15f, 0.7f)),
                PuzzleStar(13, Offset(0.85f, 0.7f)),
                PuzzleStar(14, Offset(0.5f, 0.95f)),
                PuzzleStar(15, Offset(0.1f, 0.15f)),
                PuzzleStar(16, Offset(0.9f, 0.15f)),
                PuzzleStar(17, Offset(0.1f, 0.85f)),
                PuzzleStar(18, Offset(0.9f, 0.85f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(1, 3),
                StarConnection(2, 4),
                StarConnection(3, 5),
                StarConnection(4, 6),
                StarConnection(5, 7),
                StarConnection(6, 8),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(8, 10),
                StarConnection(9, 10),
                StarConnection(1, 11),
                StarConnection(11, 8),
                StarConnection(6, 12),
                StarConnection(7, 13),
                StarConnection(9, 14),
                StarConnection(10, 14),
                StarConnection(2, 15),
                StarConnection(3, 16),
                StarConnection(12, 17),
                StarConnection(13, 18),
                StarConnection(4, 11),
                StarConnection(5, 11),
                StarConnection(6, 11),
                StarConnection(7, 11)
            )
        ),

        // Added Hard puzzles to balance counts
        Puzzle(
            id = 45,
            name = "Hexagon",
            description = "Form a hexagon",
            nameResId = R.string.puzzle_hexagon,
            descriptionResId = R.string.puzzle_hexagon_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.15f)),
                PuzzleStar(2, Offset(0.75f, 0.3f)),
                PuzzleStar(3, Offset(0.75f, 0.6f)),
                PuzzleStar(4, Offset(0.5f, 0.75f)),
                PuzzleStar(5, Offset(0.25f, 0.6f)),
                PuzzleStar(6, Offset(0.25f, 0.3f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 1),
                StarConnection(1, 4),
                StarConnection(2, 5),
                StarConnection(3, 6)
            )
        ),

        Puzzle(
            id = 46,
            name = "Octagon",
            description = "Create an eight-sided shape",
            nameResId = R.string.puzzle_octagon,
            descriptionResId = R.string.puzzle_octagon_description,
            difficulty = Difficulty.HARD,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.15f)),
                PuzzleStar(2, Offset(0.68f, 0.22f)),
                PuzzleStar(3, Offset(0.8f, 0.38f)),
                PuzzleStar(4, Offset(0.8f, 0.6f)),
                PuzzleStar(5, Offset(0.68f, 0.76f)),
                PuzzleStar(6, Offset(0.5f, 0.85f)),
                PuzzleStar(7, Offset(0.32f, 0.76f)),
                PuzzleStar(8, Offset(0.2f, 0.6f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 1),
                StarConnection(1, 5),
                StarConnection(2, 6),
                StarConnection(3, 7),
                StarConnection(4, 8)
            )
        ),

        // Added Expert puzzles to reach 22 total
        Puzzle(
            id = 47,
            name = "Supernova",
            description = "Unravel a radiant starburst",
            nameResId = R.string.puzzle_supernova,
            descriptionResId = R.string.puzzle_supernova_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)), // center
                PuzzleStar(2, Offset(0.5f, 0.12f)),
                PuzzleStar(3, Offset(0.72f, 0.2f)),
                PuzzleStar(4, Offset(0.85f, 0.4f)),
                PuzzleStar(5, Offset(0.85f, 0.6f)),
                PuzzleStar(6, Offset(0.72f, 0.8f)),
                PuzzleStar(7, Offset(0.5f, 0.88f)),
                PuzzleStar(8, Offset(0.28f, 0.8f)),
                PuzzleStar(9, Offset(0.15f, 0.6f)),
                PuzzleStar(10, Offset(0.15f, 0.4f)),
                PuzzleStar(11, Offset(0.28f, 0.2f))
            ),
            targetConnections = setOf(
                // ring
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(10, 11),
                StarConnection(11, 2),
                // spokes
                StarConnection(1, 2),
                StarConnection(1, 3),
                StarConnection(1, 4),
                StarConnection(1, 5),
                StarConnection(1, 6),
                StarConnection(1, 7),
                StarConnection(1, 8),
                StarConnection(1, 9),
                StarConnection(1, 10),
                StarConnection(1, 11)
            )
        ),

        Puzzle(
            id = 48,
            name = "Nebula",
            description = "Weave through a cloudy formation",
            nameResId = R.string.puzzle_nebula,
            descriptionResId = R.string.puzzle_nebula_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.2f)),
                PuzzleStar(2, Offset(0.35f, 0.25f)),
                PuzzleStar(3, Offset(0.5f, 0.2f)),
                PuzzleStar(4, Offset(0.65f, 0.25f)),
                PuzzleStar(5, Offset(0.8f, 0.3f)),
                PuzzleStar(6, Offset(0.75f, 0.5f)),
                PuzzleStar(7, Offset(0.6f, 0.55f)),
                PuzzleStar(8, Offset(0.45f, 0.5f)),
                PuzzleStar(9, Offset(0.3f, 0.55f)),
                PuzzleStar(10, Offset(0.25f, 0.75f)),
                PuzzleStar(11, Offset(0.45f, 0.8f)),
                PuzzleStar(12, Offset(0.65f, 0.75f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(10, 11),
                StarConnection(11, 12),
                // cross-links
                StarConnection(2, 9),
                StarConnection(3, 8),
                StarConnection(4, 7),
                StarConnection(5, 6)
            )
        ),

        Puzzle(
            id = 49,
            name = "Pulsar",
            description = "A rhythmic stellar pattern",
            nameResId = R.string.puzzle_pulsar,
            descriptionResId = R.string.puzzle_pulsar_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.15f)),
                PuzzleStar(2, Offset(0.65f, 0.25f)),
                PuzzleStar(3, Offset(0.8f, 0.35f)),
                PuzzleStar(4, Offset(0.7f, 0.5f)),
                PuzzleStar(5, Offset(0.55f, 0.6f)),
                PuzzleStar(6, Offset(0.5f, 0.8f)),
                PuzzleStar(7, Offset(0.45f, 0.6f)),
                PuzzleStar(8, Offset(0.3f, 0.5f)),
                PuzzleStar(9, Offset(0.2f, 0.35f)),
                PuzzleStar(10, Offset(0.35f, 0.25f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 9),
                StarConnection(9, 10),
                StarConnection(10, 1), // loop
                StarConnection(1, 5),
                StarConnection(6, 10) // diagonals
            )
        ),

        Puzzle(
            id = 50,
            name = "Quasar",
            description = "Intense beams crossing the void",
            nameResId = R.string.puzzle_quasar,
            descriptionResId = R.string.puzzle_quasar_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.15f, 0.2f)),
                PuzzleStar(2, Offset(0.2f, 0.5f)),
                PuzzleStar(3, Offset(0.15f, 0.8f)),
                PuzzleStar(4, Offset(0.85f, 0.2f)),
                PuzzleStar(5, Offset(0.8f, 0.5f)),
                PuzzleStar(6, Offset(0.85f, 0.8f)),
                PuzzleStar(7, Offset(0.5f, 0.35f)),
                PuzzleStar(8, Offset(0.5f, 0.65f))
            ),
            targetConnections = setOf(
                // two beams
                StarConnection(1, 2), StarConnection(2, 3),
                StarConnection(4, 5), StarConnection(5, 6),
                // cross links
                StarConnection(1, 4), StarConnection(2, 5), StarConnection(3, 6),
                StarConnection(7, 8), StarConnection(2, 7), StarConnection(5, 8)
            )
        ),

        Puzzle(
            id = 51,
            name = "Black Hole",
            description = "Bend paths around gravity",
            nameResId = R.string.puzzle_black_hole,
            descriptionResId = R.string.puzzle_black_hole_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)),
                PuzzleStar(2, Offset(0.65f, 0.5f)),
                PuzzleStar(3, Offset(0.8f, 0.5f)),
                PuzzleStar(4, Offset(0.35f, 0.5f)),
                PuzzleStar(5, Offset(0.2f, 0.5f)),
                PuzzleStar(6, Offset(0.5f, 0.3f)),
                PuzzleStar(7, Offset(0.5f, 0.2f)),
                PuzzleStar(8, Offset(0.5f, 0.7f)),
                PuzzleStar(9, Offset(0.5f, 0.8f))
            ),
            targetConnections = setOf(
                // orbit ring
                StarConnection(4, 1), StarConnection(1, 2), StarConnection(2, 3),
                StarConnection(3, 8), StarConnection(8, 5), StarConnection(5, 4),
                // radial pulls
                StarConnection(6, 1), StarConnection(7, 6), StarConnection(9, 8)
            )
        ),

        Puzzle(
            id = 52,
            name = "Event Horizon",
            description = "Skirt the edge of oblivion",
            nameResId = R.string.puzzle_event_horizon,
            descriptionResId = R.string.puzzle_event_horizon_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.2f)),
                PuzzleStar(2, Offset(0.8f, 0.2f)),
                PuzzleStar(3, Offset(0.8f, 0.8f)),
                PuzzleStar(4, Offset(0.2f, 0.8f)),
                PuzzleStar(5, Offset(0.5f, 0.5f)),
                PuzzleStar(6, Offset(0.35f, 0.5f)),
                PuzzleStar(7, Offset(0.65f, 0.5f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 1),
                StarConnection(1, 5),
                StarConnection(2, 5),
                StarConnection(3, 5),
                StarConnection(4, 5),
                StarConnection(6, 7)
            )
        ),

        Puzzle(
            id = 53,
            name = "Wormhole",
            description = "Connect distant points in space",
            nameResId = R.string.puzzle_wormhole,
            descriptionResId = R.string.puzzle_wormhole_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.3f)),
                PuzzleStar(2, Offset(0.3f, 0.4f)),
                PuzzleStar(3, Offset(0.4f, 0.5f)),
                PuzzleStar(4, Offset(0.5f, 0.6f)),
                PuzzleStar(5, Offset(0.6f, 0.5f)),
                PuzzleStar(6, Offset(0.7f, 0.4f)),
                PuzzleStar(7, Offset(0.8f, 0.3f)),
                PuzzleStar(8, Offset(0.5f, 0.3f)),
                PuzzleStar(9, Offset(0.5f, 0.7f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(1, 8),
                StarConnection(7, 8),
                StarConnection(4, 9)
            )
        ),

        Puzzle(
            id = 54,
            name = "Dark Matter",
            description = "Trace the unseen structure",
            nameResId = R.string.puzzle_dark_matter,
            descriptionResId = R.string.puzzle_dark_matter_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.2f, 0.2f)),
                PuzzleStar(2, Offset(0.4f, 0.25f)),
                PuzzleStar(3, Offset(0.6f, 0.25f)),
                PuzzleStar(4, Offset(0.8f, 0.2f)),
                PuzzleStar(5, Offset(0.2f, 0.8f)),
                PuzzleStar(6, Offset(0.4f, 0.75f)),
                PuzzleStar(7, Offset(0.6f, 0.75f)),
                PuzzleStar(8, Offset(0.8f, 0.8f)),
                PuzzleStar(9, Offset(0.5f, 0.5f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(1, 5),
                StarConnection(2, 6),
                StarConnection(3, 7),
                StarConnection(4, 8),
                StarConnection(2, 9),
                StarConnection(7, 9)
            )
        ),

        Puzzle(
            id = 55,
            name = "Exoplanet",
            description = "Orbiting paths and transits",
            nameResId = R.string.puzzle_exoplanet,
            descriptionResId = R.string.puzzle_exoplanet_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.5f)),
                PuzzleStar(2, Offset(0.7f, 0.5f)),
                PuzzleStar(3, Offset(0.85f, 0.5f)),
                PuzzleStar(4, Offset(0.3f, 0.5f)),
                PuzzleStar(5, Offset(0.15f, 0.5f)),
                PuzzleStar(6, Offset(0.5f, 0.25f)),
                PuzzleStar(7, Offset(0.5f, 0.15f)),
                PuzzleStar(8, Offset(0.5f, 0.75f)),
                PuzzleStar(9, Offset(0.5f, 0.85f)),
                PuzzleStar(10, Offset(0.65f, 0.35f)),
                PuzzleStar(11, Offset(0.35f, 0.35f))
            ),
            targetConnections = setOf(
                StarConnection(4, 1), StarConnection(1, 2), StarConnection(2, 3),
                StarConnection(4, 5), StarConnection(1, 6), StarConnection(6, 7),
                StarConnection(8, 9), StarConnection(1, 8),
                StarConnection(10, 2), StarConnection(10, 6),
                StarConnection(11, 4), StarConnection(11, 6)
            )
        ),

        Puzzle(
            id = 56,
            name = "Red Giant",
            description = "A massive stellar envelope",
            nameResId = R.string.puzzle_red_giant,
            descriptionResId = R.string.puzzle_red_giant_description,
            difficulty = Difficulty.EXPERT,
            stars = listOf(
                PuzzleStar(1, Offset(0.5f, 0.15f)),
                PuzzleStar(2, Offset(0.7f, 0.25f)),
                PuzzleStar(3, Offset(0.85f, 0.45f)),
                PuzzleStar(4, Offset(0.75f, 0.7f)),
                PuzzleStar(5, Offset(0.5f, 0.85f)),
                PuzzleStar(6, Offset(0.25f, 0.7f)),
                PuzzleStar(7, Offset(0.15f, 0.45f)),
                PuzzleStar(8, Offset(0.3f, 0.25f)),
                PuzzleStar(9, Offset(0.5f, 0.5f))
            ),
            targetConnections = setOf(
                StarConnection(1, 2),
                StarConnection(2, 3),
                StarConnection(3, 4),
                StarConnection(4, 5),
                StarConnection(5, 6),
                StarConnection(6, 7),
                StarConnection(7, 8),
                StarConnection(8, 1),
                StarConnection(1, 9),
                StarConnection(3, 9),
                StarConnection(5, 9),
                StarConnection(7, 9)
            )
        )
    )
}
