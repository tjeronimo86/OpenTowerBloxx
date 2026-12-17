package de.tonyapps.towerbloxx.gl

import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Zellen im Figuren-Atlas, siehe tools/art/figures.cpp. */
object Fig {
    const val PARA = 0 // 0..5
    const val WORKER = 6 // 6..7
    const val WALKER = 8 // je zwei Schritte: 8..13
    const val DOG = 14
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
    const val RINGS = 31
    const val PLANET = 32
    const val MOON = 33
    const val ASTEROID = 34
    const val CONE = 35
    const val COMET = 36
    const val KITE = 37
    const val WEATHER = 38
    const val JET = 39

    fun uv(cell: Int): FloatArray {
        val e = 1.5f / 384f
        val c = cell % 8
        val r = cell / 8
        return floatArrayOf((c + e) / 8f, (r + e) / 5f, (c + 1 - e) / 8f, (r + 1 - e) / 5f)
    }
}

/**
 * Was in welcher Hoehe fliegt. [y] ist die Hoehe in Stockwerken, [speed] in Einheiten je Sekunde
 * (negativ = nach links), [climb] laesst Raketen steigen, [turn] dreht Trudelndes.
 */
class Flyer(
    val cell: Int, val y: Float, val z: Float, val size: Float, val speed: Float, val phase: Float,
    val bob: Float = 0.3f, val turn: Float = 0f, val climb: Float = 0f, val space: Boolean = false,
)

object SkyLife {
    /** Ab hier beginnt der Uebergang, [SPACE_FULL] ist tiefer Weltraum. In Stockwerken. */
    const val SPACE_START = 70f
    const val SPACE_FULL = 112f

    fun flyers(): List<Flyer> {
        val rnd = Random(11)
        val out = ArrayList<Flyer>()
        fun f() = rnd.nextFloat()
        fun side() = if (rnd.nextBoolean()) 1f else -1f
        // Dicht ueber den Daechern: Moewen und Drachen
        for (k in 0 until 7) out += Flyer(Fig.GULL, 7f + k * 4.2f, -7f - f() * 10f, 1.1f + f() * 0.5f, side() * (1.2f + f()), f() * 40f, 0.5f)
        out += Flyer(Fig.KITE, 9f, -15f, 2.4f, 0.12f, 3f, 0.9f)
        out += Flyer(Fig.KITE, 15f, -20f, 2.2f, -0.1f, 9f, 1.1f)
        // Heissluftballons ab etwa 12 Stockwerken
        var y = 13f
        var i = 0
        while (y < 78f) {
            out += Flyer(Fig.BALLOON + i % 3, y, -10f - f() * 20f, 3.6f + f() * 1.6f, side() * (0.18f + f() * 0.25f), f() * 40f, 0.5f)
            y += 5f + f() * 3f
            i++
        }
        for (h in listOf(19f, 42f, 60f)) out += Flyer(Fig.HELICOPTER, h, -13f - f() * 5f, 2.9f, side() * 1.8f, f() * 40f, 0.35f)
        for (h in listOf(27f, 51f, 73f)) out += Flyer(Fig.BLIMP, h, -26f, 8.5f, side() * 0.5f, f() * 40f, 0.4f)
        // Flugzeuge ab etwa 30 Stockwerken
        for (h in listOf(31f, 46f, 57f)) out += Flyer(Fig.BIPLANE, h, -12f - f() * 5f, 3.2f, side() * 2.1f, f() * 40f, 0.5f)
        for (h in listOf(37f, 49f, 61f, 70f, 79f, 88f)) out += Flyer(Fig.AIRLINER, h, -22f - f() * 10f, 7.5f, side() * 2.4f, f() * 40f, 0.1f)
        // Stratosphaere
        for (h in listOf(76f, 86f, 95f)) out += Flyer(Fig.JET, h, -16f, 3.8f, side() * 5f, f() * 40f, 0.1f)
        for (h in listOf(74f, 83f, 92f, 101f)) out += Flyer(Fig.WEATHER, h, -10f - f() * 8f, 3f, side() * 0.2f, f() * 40f, 0.5f)

        // Erdnaher Weltraum: Satelliten, Station, Raumfaehre, Astronauten
        y = 96f
        val near = listOf(Fig.SAT_GOLD, Fig.ASTRONAUT, Fig.SHUTTLE, Fig.SAT_DISH, Fig.STATION, Fig.ASTRONAUT, Fig.SAT_GOLD, Fig.ROCKET)
        i = 0
        while (y < 170f) {
            out += orbit(near[i % near.size], y, rnd)
            y += 4.5f + f() * 2f
            i++
        }
        // Ab etwa 125 Stockwerken UFOs, dazu Asteroiden, Kometen und immer wieder Technik
        y = 124f
        i = 0
        while (y < 1500f) {
            out += orbit(if (i % 3 == 2) Fig.UFO + 1 else Fig.UFO, y, rnd)
            out += orbit(Fig.ASTEROID, y + 4f, rnd)
            out += orbit(Fig.ASTEROID, y + 9f, rnd)
            if (i % 2 == 0) out += orbit(Fig.COMET, y + 7f, rnd)
            if (y > 170f) out += orbit(near[i % near.size], y + 12f, rnd)
            y += 15f + f() * 5f
            i++
        }
        // Ferne Himmelskoerper
        y = 118f
        val bodies = listOf(Fig.MOON, Fig.RINGS, Fig.PLANET)
        i = 0
        while (y < 1500f) {
            out += Flyer(bodies[i % 3], y, -62f, if (i % 3 == 1) 24f else 14f + f() * 5f, side() * 0.12f, f() * 60f, 0f, 0f, 0f, true)
            y += 30f + f() * 12f
            i++
        }
        return out.sortedBy { it.z }
    }

    private fun orbit(cell: Int, y: Float, rnd: Random): Flyer {
        val s = if (rnd.nextBoolean()) 1f else -1f
        val z = -8f - rnd.nextFloat() * 14f
        val ph = rnd.nextFloat() * 60f
        return when (cell) {
            Fig.ROCKET -> Flyer(cell, y, z, 4f, 0.15f * s, ph, 0f, 0f, 1.8f, true)
            Fig.SHUTTLE -> Flyer(cell, y, z - 4f, 5f, 1.3f * s, ph, 0.2f, 0f, 0f, true)
            Fig.UFO, Fig.UFO + 1 -> Flyer(cell, y, z, 3.4f, 1.1f * s, ph, 1.1f, 0f, 0f, true)
            Fig.ASTRONAUT -> Flyer(cell, y, max(z, -14f), 2.3f, 0.22f * s, ph, 0.5f, 0.16f * s, 0f, true)
            Fig.STATION -> Flyer(cell, y, z - 6f, 7.5f, 0.3f * s, ph, 0.3f, 0f, 0f, true)
            Fig.ASTEROID -> Flyer(cell, y, z, 1.2f + rnd.nextFloat() * 1.8f, 0.5f * s, ph, 0.3f, 0.5f * s, 0f, true)
            Fig.COMET -> Flyer(cell, y, -28f, 6f, 5f, ph, 0f, 0f, -2.6f, true)
            else -> Flyer(cell, y, z, 3.6f, 0.45f * s, ph, 0.3f, 0.05f * s, 0f, true)
        }
    }

    /** Waagerechte Lage; laeuft auf einer Bahn, die etwas breiter als das Bild ist. */
    fun x(f: Flyer, time: Float, half: Float): Float {
        val r = half + f.size * 0.6f
        val t = (time * f.speed + f.phase) % (2 * r)
        return (if (t < 0) t + 2 * r else t) - r
    }

    fun y(f: Flyer, time: Float): Float {
        val c = if (f.climb != 0f) { val t = (time * f.climb + f.phase) % 36f; (if (t < 0) t + 36f else t) - 18f } else 0f
        return f.y + c + sin(time * 0.6f + f.phase) * f.bob
    }
}
