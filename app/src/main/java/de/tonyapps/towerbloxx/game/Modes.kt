package de.tonyapps.towerbloxx.game

/** Regeln der Spielmodi an einer Stelle. */
object Modes {
    const val TIME_LIMIT = 44f
    val PARTY_HEIGHTS = listOf(15, 30, 50, 100)

    fun quick() = GameConfig(Mode.QUICK, lives = 3, cycleKinds = true)

    fun time() = GameConfig(Mode.TIME, lives = 0, timeLimit = TIME_LIMIT, cycleKinds = true, checkpoints = true)

    /** Wettrennen: Wer zuerst die gewaehlte Hoehe erreicht, gewinnt. */
    fun party(height: Int = 30) = GameConfig(Mode.PARTY, lives = 0, cycleKinds = true, targetFloors = height)

    /** Level 0..14: hoeher, schneller, windiger. */
    fun challenge(level: Int) = GameConfig(
        Mode.CHALLENGE,
        kind = Kind.entries[level % 4],
        lives = 3,
        targetFloors = challengeTarget(level),
        swingSpeed = 1f + level * 0.035f,
        wind = level * 0.035f,
        roofAtEnd = true,
        specialRoof = true,
        level = level,
    )

    fun challengeTarget(level: Int) = 8 + level * 2

    /** Sterne nach Anteil perfekter Bloecke. */
    fun challengeStars(stats: GameStats): Int {
        if (!stats.won) return 0
        val ratio = stats.perfects.toFloat() / stats.floors.coerceAtLeast(1)
        return when {
            ratio >= 0.6f -> 3
            ratio >= 0.3f -> 2
            else -> 1
        }
    }

    // ------------------------------------------------------------ Stadt

    fun cityCap(kind: Kind) = when (kind) {
        Kind.BLUE -> 10
        Kind.RED -> 20
        Kind.GREEN -> 30
        Kind.YELLOW -> 40
    }

    /** Wohnhaeuser haben keine Balkonbloecke; das Spezialdach muss im Bezirk freigeschaltet sein. */
    fun city(kind: Kind, plot: Int, district: Int = 0, specialRoof: Boolean = false) = GameConfig(
        Mode.CITY, kind = kind, lives = 3, targetFloors = cityCap(kind), roofAtEnd = true,
        wind = kind.ordinal * 0.05f, plot = plot, swingWidth = 1.6f + kind.ordinal * 0.08f,
        swingSpeed = 1f + kind.ordinal * 0.03f, balconies = kind != Kind.BLUE,
        specialRoof = specialRoof, district = district,
    )

    // ------------------------------------------------------------ Bezirke

    const val DISTRICTS = 3
    const val GRID = 5

    /** Felder ohne Bauland: Wasser im zweiten, Parks im dritten Bezirk. */
    fun blocked(district: Int): Set<Int> = when (district) {
        1 -> setOf(0, 1, 5, 23, 24)
        2 -> setOf(4, 7, 12, 17, 20, 24)
        else -> emptySet()
    }

    enum class Unlock { RED, GREEN, YELLOW, ROOF_BLUE, ROOF_RED, ROOF_GREEN, ROOF_YELLOW, DISTRICT, COMPLETE }

    data class Milestone(val population: Int, val unlock: Unlock)

    fun milestones(district: Int): List<Milestone> = when (district) {
        0 -> listOf(
            Milestone(120, Unlock.RED),
            Milestone(500, Unlock.GREEN),
            Milestone(1100, Unlock.ROOF_BLUE),
            Milestone(1800, Unlock.YELLOW),
            Milestone(2800, Unlock.ROOF_RED),
            Milestone(4000, Unlock.DISTRICT),
            Milestone(5200, Unlock.ROOF_GREEN),
            Milestone(6500, Unlock.ROOF_YELLOW),
            Milestone(8500, Unlock.COMPLETE),
        )
        1 -> listOf(
            Milestone(200, Unlock.RED),
            Milestone(700, Unlock.GREEN),
            Milestone(1400, Unlock.YELLOW),
            Milestone(2200, Unlock.ROOF_BLUE),
            Milestone(3000, Unlock.ROOF_RED),
            Milestone(4000, Unlock.ROOF_GREEN),
            Milestone(4800, Unlock.DISTRICT),
            Milestone(5800, Unlock.ROOF_YELLOW),
            Milestone(7500, Unlock.COMPLETE),
        )
        else -> listOf(
            Milestone(250, Unlock.RED),
            Milestone(800, Unlock.GREEN),
            Milestone(1600, Unlock.YELLOW),
            Milestone(2300, Unlock.ROOF_BLUE),
            Milestone(3200, Unlock.ROOF_RED),
            Milestone(4200, Unlock.ROOF_GREEN),
            Milestone(5400, Unlock.ROOF_YELLOW),
            Milestone(7000, Unlock.COMPLETE),
        )
    }

    /** Freigeschaltet zaehlt nach der hoechsten je erreichten Einwohnerzahl. */
    fun unlocked(district: Int, best: Int): Set<Unlock> =
        milestones(district).filter { best >= it.population }.map { it.unlock }.toSet()

    fun kindUnlock(kind: Kind): Unlock? = when (kind) {
        Kind.BLUE -> null
        Kind.RED -> Unlock.RED
        Kind.GREEN -> Unlock.GREEN
        Kind.YELLOW -> Unlock.YELLOW
    }

    fun roofUnlock(kind: Kind): Unlock = when (kind) {
        Kind.BLUE -> Unlock.ROOF_BLUE
        Kind.RED -> Unlock.ROOF_RED
        Kind.GREEN -> Unlock.ROOF_GREEN
        Kind.YELLOW -> Unlock.ROOF_YELLOW
    }

    /** Welche Arten auf einem Grundstueck erlaubt sind, haengt von den Nachbarn ab. */
    fun allowed(kind: Kind, neighbours: Set<Kind>): Boolean = when (kind) {
        Kind.BLUE -> true
        Kind.RED -> Kind.BLUE in neighbours
        Kind.GREEN -> Kind.BLUE in neighbours && Kind.RED in neighbours
        Kind.YELLOW -> Kind.BLUE in neighbours && Kind.RED in neighbours && Kind.GREEN in neighbours
    }
}
