package com.oruc.aliencoach

data class CoachModule(
    val id: Int,
    val sector: String,
    val title: String,
    val checklist: List<String>,
    val alienRule: String
)

object AlienCurriculum {
    val modules: List<CoachModule> = listOf(
        CoachModule(
            id = 1,
            sector = "SECTOR 01",
            title = "3-Second Radar Scan",
            checklist = listOf(
                "1. FREEBIE: Is any enemy piece undefended?",
                "2. THREAT: Is anything aiming at my Q/R/B/N/K?",
                "3. CHECKS: Do I have a safe check or capture?"
            ),
            alienRule = "Never fire a quiet move before scanning what the enemy just touched."
        ),
        CoachModule(
            id = 2,
            sector = "SECTOR 02",
            title = "Reactor Shield (f7 / f2)",
            checklist = listOf(
                "• Enemy Queen on h5 + Bishop on c4?",
                "• Block Qxf7# with g6 (kicks Queen).",
                "• If Qf3 repeats threat, block with Nf6."
            ),
            alienRule = "Your f7 (or f2) pawn is only guarded by the King. Never leave it naked."
        ),
        CoachModule(
            id = 3,
            sector = "SECTOR 03",
            title = "Opening Launch (First 5 Moves)",
            checklist = listOf(
                "• Claim the center with e4 or d4.",
                "• Develop Knights before Bishops.",
                "• Castle within 6 moves to bunker the King."
            ),
            alienRule = "Don't move the same scout twice while your fleet is still asleep."
        ),
        CoachModule(
            id = 4,
            sector = "SECTOR 04",
            title = "Airlock Checkmate (Ladder)",
            checklist = listOf(
                "• Cut off a rank with Rook #1 (laser fence).",
                "• Push the King back with Rook #2.",
                "• Never park both Rooks on the same line."
            ),
            alienRule = "Step 1: fence. Step 2: push. Repeat until the back rank seals."
        ),
        CoachModule(
            id = 5,
            sector = "SECTOR 05",
            title = "Post-Game Autopsy",
            checklist = listOf(
                "• Find the FIRST move where you lost a piece.",
                "• Ask: 'Which square did I forget to scan?'",
                "• Play 3 Lichess puzzles on that exact theme."
            ),
            alienRule = "One fixed blunder per game beats 100 random blitz games."
        )
    )
}
