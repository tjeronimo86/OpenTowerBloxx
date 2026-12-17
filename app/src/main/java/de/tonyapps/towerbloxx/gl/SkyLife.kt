package de.tonyapps.towerbloxx.gl

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Zellen im Figuren-Atlas, siehe tools/art/figures.cpp. */
object Fig {
    const val CANOPY = 0 // 0..5
    const val BALLOON = 15 // 15..17
    const val AIRLINER = 18
    const val BIPLANE = 19
    const val HELICOPTER = 20
    const val BLIMP = 21
    const val GULL = 22
    const val SAT_GOLD = 23
    const val SAT_DISH = 24
    const val ROCKET = 25
    const val SHUTTLE = 26
    const val UFO = 27 // 27..28
    const val ASTRONAUT = 29
    const val STATION = 30
    const val MOON = 33
    const val ASTEROID = 34
    const val CONE = 35
    const val COMET = 36
    const val KITE = 37
    const val WEATHER = 38
    const val JET = 39

    fun uv(cell: Int) = grid(cell, 8, 5, 384f)

    // Bewegungsphasen in moves.webp
    const val JUMPER = 0 // 6 Figuren zu 4 Bildern
    const val WALKER = 24 // 3 Figuren zu 6 Bildern
    const val WORKER = 42 // 2 Figuren zu 4 Bildern, das vierte blinzelt
    const val DOG = 50
    const val WINGS = 54

    fun move(cell: Int) = grid(cell, 8, 8, 256f)

    fun planet(cell: Int) = grid(cell, 3, 2, 512f)

    private fun grid(cell: Int, cols: Int, rows: Int, px: Float): FloatArray {
        val e = 1.5f / px
        val c = cell % cols
        val r = cell / cols
        return floatArrayOf((c + e) / cols, (r + e) / rows, (c + 1 - e) / cols, (r + 1 - e) / rows)
    }
}

/** Himmelskoerper auf der Reise; [cell] im Planeten-Atlas, -1 ist der Mond. */
class Planet(val cell: Int, val floor: Float, val size: Float, val side: Float)

object SkyLife {
    /** Ab hier beginnt der Uebergang, [SPACE_FULL] ist tiefer Weltraum. In Stockwerken. */
    const val SPACE_START = 70f
    const val SPACE_FULL = 112f

    /** Nach dem letzten Planeten taucht die Milchstrasse auf. */
    const val GALAXY = 305f

    val PLANETS = listOf(
        Planet(-1, 125f, 17f, 1f), // Mond
        Planet(0, 150f, 18f, -1f), // Mars
        Planet(1, 185f, 27f, 1f), // Jupiter
        Planet(2, 213f, 32f, -1f), // Saturn
        Planet(3, 240f, 24f, 1f), // Uranus
        Planet(4, 264f, 20f, -1f), // Neptun
        Planet(5, 286f, 12f, 1f), // Pluto
    )

    /** Asteroidenguertel zwischen Mars und Jupiter. */
    val BELT = 158f..176f
}

/** Etwas, das gerade durchs Bild zieht. [x] zaehlt ab der Bildmitte. */
class Craft(
    val cell: Int, var x: Float, var y: Float, val z: Float, val size: Float, val vx: Float, val vy: Float,
    val bob: Float, val turn: Float, val phase: Float,
) {
    var age = 0f
    val space get() = cell in SPACE
    private companion object {
        val SPACE = setOf(
            Fig.SAT_GOLD, Fig.SAT_DISH, Fig.ROCKET, Fig.SHUTTLE, Fig.UFO, Fig.UFO + 1, Fig.ASTRONAUT, Fig.STATION, Fig.ASTEROID, Fig.COMET,
        )
    }
}

/**
 * Himmelsregie: Damit das Bauen im Mittelpunkt bleibt, fliegt hoechstens ein schnelles Objekt
 * auf einmal, dazu schwebt hoechstens ein ruhiges. Zwischen zwei Auftritten liegen Pausen.
 */
class SkyDirector(seed: Int) {
    private val rnd = Random(seed)
    private var flyer: Craft? = null
    private var drifter: Craft? = null
    private val belt = ArrayList<Craft>()
    private var flyerPause = 4f
    private var drifterPause = 0.5f
    private var lastFlyer = -1
    private var lastDrifter = -1
    private var first = true

    /** Alles Sichtbare, hinten zuerst. */
    fun crafts(): List<Craft> = (belt + listOfNotNull(flyer, drifter)).sortedBy { it.z }

    private class Role(val cell: Int, val from: Int, val to: Int)

    private val flyers = listOf(
        Role(Fig.GULL, 0, 34), Role(Fig.HELICOPTER, 10, 58), Role(Fig.BIPLANE, 20, 66), Role(Fig.AIRLINER, 30, 88),
        Role(Fig.JET, 64, 96), Role(Fig.SHUTTLE, 94, 9999), Role(Fig.ROCKET, 96, 9999), Role(Fig.COMET, 108, 9999),
        Role(Fig.UFO, 118, 9999), Role(Fig.UFO + 1, 122, 9999),
    )
    private val drifters = listOf(
        Role(Fig.KITE, 0, 12), Role(Fig.BALLOON, 11, 70), Role(Fig.BALLOON + 1, 11, 70), Role(Fig.BALLOON + 2, 11, 70),
        Role(Fig.BLIMP, 24, 72), Role(Fig.WEATHER, 68, 92), Role(Fig.SAT_GOLD, 92, 9999), Role(Fig.ASTRONAUT, 94, 9999),
        Role(Fig.SAT_DISH, 96, 9999), Role(Fig.STATION, 100, 9999), Role(Fig.ASTEROID, 128, 9999),
    )

    fun update(dt: Float, floors: Int, camY: Float, eyeZ: Float, slope: Float) {
        fun half(z: Float) = (eyeZ - z) * max(slope, 0.2f)
        fun tall(z: Float) = (eyeZ - z) * 0.466f
        fun mid(z: Float) = camY + 2.6f - (eyeZ - z) * 0.2f
        fun gone(c: Craft): Boolean {
            c.age += dt
            c.x += c.vx * dt
            c.y += c.vy * dt
            val out = half(c.z) + c.size * 0.7f
            return c.vx > 0 && c.x > out || c.vx < 0 && c.x < -out || c.y < mid(c.z) - tall(c.z) - c.size || c.y > mid(c.z) + tall(c.z) + c.size * 1.2f
        }
        fun pick(roles: List<Role>, last: Int): Int? {
            val all = roles.filter { floors in it.from..it.to }
            // Nicht zweimal hintereinander dasselbe
            return (all.filter { it.cell != last }.ifEmpty { all }).randomOrNull(rnd)?.cell
        }

        flyer?.let { if (gone(it)) { flyer = null; flyerPause = 6f + rnd.nextFloat() * 6f } }
        drifter?.let { if (gone(it)) { drifter = null; drifterPause = 3f + rnd.nextFloat() * 4f } }
        if (flyer == null) {
            flyerPause -= dt
            if (flyerPause <= 0f) pick(flyers, lastFlyer)?.let { cell -> flyer = makeFlyer(cell, ::half, ::tall, ::mid); lastFlyer = cell }
        }
        if (drifter == null) {
            drifterPause -= dt
            if (drifterPause <= 0f) pick(drifters, lastDrifter)?.let { cell -> drifter = makeDrifter(cell, ::half, ::tall, ::mid); lastDrifter = cell; first = false }
        }
        // Im Asteroidenguertel treiben ein paar Brocken gemeinsam
        belt.removeAll { gone(it) }
        if (floors.toFloat() in SkyLife.BELT && belt.size < 4 && rnd.nextFloat() < dt * 0.6f) {
            val z = -10f - rnd.nextFloat() * 18f
            val dir = if (rnd.nextFloat() < 0.7f) 1f else -1f
            val size = 0.9f + rnd.nextFloat() * 1.6f
            belt += Craft(
                Fig.ASTEROID, -dir * (half(z) + size * 0.6f), mid(z) + tall(z) * (rnd.nextFloat() * 1.1f - 0.2f), z, size,
                dir * (0.5f + rnd.nextFloat() * 0.4f), 0f, 0.2f, dir * 0.4f, rnd.nextFloat() * 6f,
            )
        }
    }

    private fun makeFlyer(cell: Int, half: (Float) -> Float, tall: (Float) -> Float, mid: (Float) -> Float): Craft {
        val dir = if (rnd.nextBoolean()) 1f else -1f
        val (z, size, speed) = when (cell) {
            Fig.GULL -> Triple(-9f, 1.5f, 1.7f)
            Fig.HELICOPTER -> Triple(-15f, 2.9f, 1.8f)
            Fig.BIPLANE -> Triple(-14f, 3.2f, 2f)
            Fig.AIRLINER -> Triple(-27f, 7.5f, 2.4f)
            Fig.JET -> Triple(-18f, 3.8f, 4.5f)
            Fig.SHUTTLE -> Triple(-18f, 5f, 1.5f)
            Fig.COMET -> Triple(-28f, 6f, 5f)
            Fig.ROCKET -> Triple(-15f, 4f, 0.25f)
            else -> Triple(-13f, 3.4f, 1.4f)
        }
        val h = half(z)
        val y = mid(z) + tall(z) * (0.05f + rnd.nextFloat() * 0.45f)
        val p = rnd.nextFloat() * 6f
        return when (cell) {
            // Raketen steigen neben dem Turm auf, Kometen stuerzen schraeg durchs Bild
            Fig.ROCKET -> Craft(cell, dir * h * (0.4f + rnd.nextFloat() * 0.35f), mid(z) - tall(z) - size * 0.9f, z, size, dir * speed * 0.5f, 2.6f, 0f, 0f, p)
            Fig.COMET -> Craft(cell, -(h + size * 0.6f), mid(z) + tall(z) * 0.75f, z, size, speed, -2.6f, 0f, 0f, p)
            else -> Craft(cell, -dir * (h + size * 0.6f), y, z, size, dir * speed, 0f, if (cell >= Fig.UFO) 0.9f else 0.25f, 0f, p)
        }
    }

    private fun makeDrifter(cell: Int, half: (Float) -> Float, tall: (Float) -> Float, mid: (Float) -> Float): Craft {
        val dir = if (rnd.nextBoolean()) 1f else -1f
        val (z, size, speed) = when (cell) {
            Fig.KITE -> Triple(-14f, 2.4f, 0.16f)
            Fig.BLIMP -> Triple(-26f, 8f, 0.7f)
            Fig.WEATHER -> Triple(-13f, 3f, 0.4f)
            Fig.STATION -> Triple(-20f, 7.5f, 0.5f)
            Fig.ASTRONAUT -> Triple(-11f, 2.3f, 0.4f)
            Fig.ASTEROID -> Triple(-14f, 2.4f, 0.5f)
            Fig.SAT_GOLD, Fig.SAT_DISH -> Triple(-15f, 3.6f, 0.5f)
            else -> Triple(-13f - rnd.nextFloat() * 10f, 4.2f, 0.45f)
        }
        val h = half(z)
        // Nur der allererste steht schon im Bild, alle anderen kommen vom Rand
        val x = if (first || cell == Fig.KITE) -dir * h * 0.6f else -dir * (h + size * 0.6f)
        val turn = when (cell) { Fig.ASTRONAUT -> 0.1f * dir; Fig.ASTEROID -> 0.35f * dir; Fig.SAT_GOLD, Fig.SAT_DISH -> 0.04f * dir; else -> 0f }
        return Craft(cell, x, mid(z) + tall(z) * (0.1f + rnd.nextFloat() * 0.5f), z, size, dir * speed, 0f, 0.4f, turn, rnd.nextFloat() * 6f)
    }

    companion object {
        fun lift(c: Craft, time: Float) = c.y + sin(time * 0.7f + c.phase) * c.bob

        /** Weiches Einblenden, falls etwas mitten im Bild beginnt. */
        fun fade(c: Craft) = (c.age / 0.8f).coerceIn(0f, 1f).let { if (abs(c.vx) < 0.01f) 1f else it }
    }
}
