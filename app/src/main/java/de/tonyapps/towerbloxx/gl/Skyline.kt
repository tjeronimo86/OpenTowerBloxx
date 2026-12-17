package de.tonyapps.towerbloxx.gl

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Teil des Hintergrunds; [style] ist die Hochhausfassade oder -1 fuer einfarbige Flaechen. */
class SkyPart(val mesh: Mesh, val style: Int, val r: Float, val g: Float, val b: Float)

/**
 * Alles hinter dem Wohnviertel: Fluss mit Bruecke, Hochhaeuser mit Dachaufbauten, Fernsehturm,
 * Huegel mit Tannen und Berge. Nach Material zusammengefasst, damit es trotz der Details schnell bleibt.
 */
object Skyline {
    const val STYLES = 5
    private val M = Art.UV_METAL

    private val TINTS = listOf(
        floatArrayOf(0.74f, 0.83f, 0.92f), floatArrayOf(0.93f, 0.94f, 0.96f), floatArrayOf(0.93f, 0.68f, 0.56f),
        floatArrayOf(0.94f, 0.83f, 0.66f), floatArrayOf(0.6f, 0.75f, 0.9f), floatArrayOf(0.83f, 0.72f, 0.66f),
    )

    /** Mitte des Blickfelds: die Kamera schaut leicht schraeg. */
    private fun lane(z: Float) = z * 0.354f

    fun build(): List<SkyPart> {
        val rnd = Random(2024)
        val bodies = HashMap<Pair<Int, Int>, MeshBuilder>()
        val trims = List(TINTS.size) { MeshBuilder() }
        val iron = MeshBuilder()
        val wood = MeshBuilder()
        val green = MeshBuilder()
        val red = MeshBuilder()
        val white = MeshBuilder()

        fun tower(x: Float, z: Float, w: Float, d: Float, h: Float, style: Int, tint: Int, tiers: Int) {
            val shares = when (tiers) { 1 -> listOf(1f); 2 -> listOf(0.76f, 0.24f); else -> listOf(0.64f, 0.23f, 0.13f) }
            val trim = trims[tint]
            var y = 0f
            var hw = w / 2
            var hd = d / 2
            for (share in shares) {
                val th = h * share
                val uv = Uv(0f, 0f, max(1f, round(hw * 2 / 5f)), max(1f, round(th / 11f)))
                bodies.getOrPut(style to tint) { MeshBuilder() }.box(x - hw, y, z - hd, x + hw, y + th, z + hd, uv)
                // Sockel, Zwischengesimse und Ecklisenen
                val bands = (th / 8f).toInt()
                for (k in 1..bands) {
                    val by = y + th * k / (bands + 1)
                    if (style != 3) trim.box(x - hw - 0.12f, by, z - hd - 0.12f, x + hw + 0.12f, by + 0.28f, z + hd + 0.12f, M)
                }
                if (style == 0 || style == 4) for (sx in listOf(-1f, 1f)) {
                    trim.box(x + sx * hw - 0.3f, y, z + hd - 0.2f, x + sx * hw + 0.3f, y + th + 0.5f, z + hd + 0.25f, M)
                }
                y += th
                trim.box(x - hw - 0.25f, y - 0.2f, z - hd - 0.25f, x + hw + 0.25f, y + 0.2f, z + hd + 0.25f, M)
                trim.box(x - hw - 0.25f, y, z + hd - 0.1f, x + hw + 0.25f, y + 0.6f, z + hd + 0.25f, M)
                trim.box(x - hw - 0.25f, y, z - hd, x - hw + 0.1f, y + 0.6f, z + hd, M)
                trim.box(x + hw - 0.1f, y, z - hd, x + hw + 0.25f, y + 0.6f, z + hd, M)
                if (share != shares.last()) { hw *= 0.74f; hd *= 0.74f }
            }
            // Dach: Technik, Wassertank, Garten, Spitze oder Landeplatz
            when (if (tiers > 1) rnd.nextInt(8) else rnd.nextInt(8).let { if (it == 3) 5 else it }) {
                0 -> { // Wassertank auf Stelzen
                    for (sx in listOf(-0.5f, 0.5f)) for (sz in listOf(-0.5f, 0.5f)) iron.box(x + sx - 0.07f, y, z + sz - 0.07f, x + sx + 0.07f, y + 1.1f, z + sz + 0.07f, M)
                    wood.lathe(listOf(0.85f to y + 1.1f, 0.85f to y + 2.4f), 12, M, x, z)
                    iron.lathe(listOf(0.95f to y + 2.4f, 0f to y + 3.1f), 12, M, x, z)
                }
                1 -> { // Dachgarten
                    green.box(x - hw * 0.8f, y + 0.2f, z - hd * 0.8f, x + hw * 0.8f, y + 0.35f, z + hd * 0.8f, M)
                    for (k in 0..3) green.ball(x + hw * (-0.6f + k * 0.4f), y + 0.95f, z + hd * (0.5f - 0.3f * (k % 2)), 0.7f, M, 0.9f, 8, 5)
                }
                2 -> { // Antenne mit Warnlicht
                    trim.box(x - hw * 0.4f, y, z - hd * 0.4f, x + hw * 0.4f, y + 1.3f, z + hd * 0.4f, M)
                    iron.lathe(listOf(0.22f to y + 1.2f, 0.08f to y + 2f + h * 0.18f, 0f to y + 2.2f + h * 0.18f), 6, M, x, z)
                    red.ball(x, y + 2.3f + h * 0.18f, z, 0.28f, M, 1f, 8, 5)
                }
                3 -> { // Spitzhelm
                    trim.lathe(listOf(hw * 1.2f to y + 0.2f, hw * 0.8f to y + hw * 0.7f, hw * 0.1f to y + hw * 1.6f, 0f to y + hw * 2.6f), 4, M, x, z, smooth = false, turn = (PI / 4).toFloat())
                }
                else -> { // Klimageraete
                    trim.box(x - hw * 0.55f, y, z - hd * 0.3f, x + hw * 0.1f, y + 1.2f, z + hd * 0.4f, M)
                    for (k in 0..1) {
                        iron.box(x + hw * 0.3f, y, z - 0.9f + k * 1.3f, x + hw * 0.3f + 1f, y + 0.7f, z + k * 1.3f, M)
                        white.lathe(listOf(0.18f to y, 0.18f to y + 1.5f, 0f to y + 1.6f), 8, M, x - hw * 0.7f + k * 0.5f, z + hd * 0.6f)
                    }
                }
            }
        }

        // Reihen von vorn nach hinten: erst Stadthaeuser, dann immer schlankere Tuerme
        val rows = listOf(-87f to 9.5f, -98f to 10f, -110f to 10.5f, -124f to 11f, -141f to 12f)
        for ((ri, row) in rows.withIndex()) {
            val (z0, gap) = row
            val spread = 24f + -z0 * 0.75f
            var x = lane(z0) - spread
            while (x < lane(z0) + spread) {
                val z = z0 + (rnd.nextFloat() - 0.5f) * 4f
                val px = x + (rnd.nextFloat() - 0.5f) * 2.5f
                x += gap + rnd.nextFloat() * 2f
                if (ri == 0 && rnd.nextFloat() < 0.15f) continue
                // Um die Blickachse bleibt es niedrig, damit viel Himmel zu sehen ist
                val middle = (abs(px - lane(z)) / 16f).coerceIn(0.35f, 1f)
                val t = rnd.nextFloat()
                val h = when (ri) { 0 -> 6f + t * 5f; 1 -> 9f + t * 9f; 2 -> 12f + t * t * 20f * middle; 3 -> 15f + t * t * 30f * middle; else -> 18f + t * t * 36f * middle }
                val w = if (h > 24f) 5.2f + rnd.nextFloat() * 2f else 6f + rnd.nextFloat() * 2.6f
                val style = when { ri < 2 -> listOf(2, 2, 4, 1)[rnd.nextInt(4)]; h > 24f -> listOf(0, 0, 3, 1)[rnd.nextInt(4)]; else -> rnd.nextInt(STYLES) }
                tower(px, z, w, w * (0.8f + rnd.nextFloat() * 0.3f), h, style, rnd.nextInt(TINTS.size), if (h > 22f) 2 + rnd.nextInt(2) else 1)
            }
        }

        // Fernsehturm links der Mitte
        val tx = lane(-118f) - 12f
        white.lathe(listOf(2.4f to 0f, 1.1f to 10f, 0.75f to 34f), 16, M, tx, -118f)
        white.lathe(listOf(0.8f to 33f, 3.1f to 35.2f, 3.3f to 36.4f, 2.4f to 38f, 0.8f to 39f), 20, M, tx, -118f)
        iron.lathe(listOf(3.22f to 35.4f, 3.36f to 36.2f), 20, M, tx, -118f)
        red.lathe(listOf(0.45f to 39f, 0.3f to 45f, 0f to 51f), 10, M, tx, -118f)
        white.lathe(listOf(0.5f to 41f, 0.45f to 43f), 10, M, tx, -118f)

        // Fluss mit Ufermauer und Bogenbruecke
        val water = MeshBuilder().apply { flat(-190f, -80f, 190f, -65f, 0.07f, M) }
        val bank = MeshBuilder().apply {
            box(-190f, 0f, -65.6f, 190f, 0.5f, -64.8f, M); box(-190f, 0f, -80.6f, 190f, 0.7f, -79.8f, M)
            for (bx in listOf(lane(-72f) + 9f, lane(-72f) - 34f)) {
                box(bx - 1.6f, 1.7f, -81f, bx + 1.6f, 2.1f, -64f, M)
                for (s in listOf(-1.6f, 1.45f)) box(bx + s, 2.1f, -81f, bx + s + 0.15f, 2.6f, -64f, M)
                for (k in 0..3) box(bx - 1.4f, 0f, -79f + k * 4.4f, bx + 1.4f, 1.7f, -78.2f + k * 4.4f, M)
            }
        }

        // Huegel mit Tannen, dahinter blaue Berge
        val hillA = MeshBuilder()
        val hillB = MeshBuilder()
        val mount = MeshBuilder()
        val snow = MeshBuilder()
        val pines = MeshBuilder()
        fun dome(m: MeshBuilder, x: Float, z: Float, r: Float, h: Float) {
            m.lathe(List(10) { val a = (PI / 2 * it / 9).toFloat(); (if (it == 9) 0f else r * cos(a)) to h * sin(a) - 1f }, 30, M, x, z)
        }
        for (k in 0 until 9) {
            val x = -185f + k * 34f + rnd.nextFloat() * 8f
            val z = -176f - rnd.nextFloat() * 14f
            val r = 30f + rnd.nextFloat() * 12f
            val h = 13f + rnd.nextFloat() * 10f
            dome(if (k % 2 == 0) hillA else hillB, x, z, r, h)
            repeat(16) {
                val a = (rnd.nextFloat() - 0.5f) * 2.4f
                val q = 0.15f + rnd.nextFloat() * 0.7f
                val px = x + r * q * sin(a)
                val pz = z + r * q * cos(a)
                val py = h * sqrt(1f - q * q) - 1.4f
                val s = 1.5f + rnd.nextFloat()
                for (j in 0..2) pines.lathe(listOf((1.25f - j * 0.3f) * s to py + (0.4f + j) * s, 0f to py + (2.1f + j) * s), 7, M, px, pz)
            }
        }
        for (k in 0 until 8) {
            val x = -230f + k * 50f + rnd.nextFloat() * 14f
            val h = 34f + rnd.nextFloat() * 20f
            val r = 34f + rnd.nextFloat() * 10f
            mount.lathe(listOf(r to -1f, r * 0.62f to h * 0.42f, r * 0.2f to h * 0.82f, 0f to h), 7, M, x, -245f, smooth = false, turn = k.toFloat())
            snow.lathe(listOf(r * 0.27f to h * 0.77f, r * 0.12f to h * 0.91f, 0f to h + 0.6f), 7, M, x, -245f, smooth = false, turn = k.toFloat())
        }

        val out = ArrayList<SkyPart>()
        out += SkyPart(mount.build(), -1, 0.5f, 0.62f, 0.8f)
        out += SkyPart(snow.build(), -1, 1f, 1f, 1f)
        out += SkyPart(hillA.build(), -1, 0.55f, 0.76f, 0.42f)
        out += SkyPart(hillB.build(), -1, 0.47f, 0.7f, 0.4f)
        out += SkyPart(pines.build(), -1, 0.28f, 0.54f, 0.34f)
        out += SkyPart(water.build(), -1, 0.4f, 0.7f, 0.88f)
        out += SkyPart(bank.build(), -1, 0.86f, 0.8f, 0.73f)
        for ((key, m) in bodies) { val t = TINTS[key.second]; out += SkyPart(m.build(), key.first, t[0], t[1], t[2]) }
        for ((i, m) in trims.withIndex()) { val t = TINTS[i]; out += SkyPart(m.build(), -1, t[0] * 1.07f, t[1] * 1.05f, t[2] * 1.03f) }
        out += SkyPart(iron.build(), -1, 0.45f, 0.47f, 0.54f)
        out += SkyPart(wood.build(), -1, 0.72f, 0.5f, 0.34f)
        out += SkyPart(green.build(), -1, 0.46f, 0.7f, 0.34f)
        out += SkyPart(red.build(), -1, 0.9f, 0.36f, 0.3f)
        out += SkyPart(white.build(), -1, 0.96f, 0.95f, 0.93f)
        return out
    }

    /** Riesenrad, Mitte im Ursprung, dreht sich um die z-Achse. */
    fun wheel(): List<SkyPart> {
        val ring = MeshBuilder()
        val cabins = List(3) { MeshBuilder() }
        val r = 7f
        val n = 12
        for (k in 0 until n) {
            val a = (2 * PI * k / n).toFloat()
            val b = (2 * PI * (k + 1) / n).toFloat()
            for (z in listOf(-0.6f, 0.6f)) {
                bar(ring, r * cos(a), r * sin(a), r * cos(b), r * sin(b), z, 0.16f)
                bar(ring, 0f, 0f, r * cos(a), r * sin(a), z, 0.07f)
            }
            cabins[k % 3].ball(r * cos(a), r * sin(a), 0f, 0.95f, M, 0.9f, 10, 6)
        }
        ring.ball(0f, 0f, 0f, 0.8f, M)
        return listOf(
            SkyPart(ring.build(), -1, 0.96f, 0.95f, 0.94f), SkyPart(cabins[0].build(), -1, 0.93f, 0.42f, 0.36f),
            SkyPart(cabins[1].build(), -1, 1f, 0.78f, 0.32f), SkyPart(cabins[2].build(), -1, 0.36f, 0.66f, 0.86f),
        )
    }

    fun wheelStand(): Mesh = MeshBuilder().apply {
        for (z in listOf(-1.1f, 1.1f)) { bar(this, -3.6f, -9f, 0f, 0f, z, 0.22f); bar(this, 3.6f, -9f, 0f, 0f, z, 0.22f) }
        box(-4.6f, -9f, -2f, 4.6f, -8.4f, 2f, M)
    }.build()

    /** Windradfluegel um den Ursprung. */
    fun blades(): Mesh = MeshBuilder().apply {
        for (k in 0 until 3) { val a = (2 * PI * k / 3).toFloat(); bar(this, 0f, 0f, 6f * cos(a), 6f * sin(a), 0f, 0.2f) }
        ball(0f, 0f, 0.1f, 0.45f, M)
    }.build()

    /** Flacher Stab in der xy-Ebene. */
    private fun bar(m: MeshBuilder, x0: Float, y0: Float, x1: Float, y1: Float, z: Float, w: Float) {
        val dx = x1 - x0
        val dy = y1 - y0
        val l = sqrt(dx * dx + dy * dy)
        val nx = -dy / l * w
        val ny = dx / l * w
        fun p(x: Float, y: Float, dz: Float) = floatArrayOf(x, y, z + dz)
        val f = floatArrayOf(0f, 0f, 1f)
        m.quad(p(x0 - nx, y0 - ny, w), p(x1 - nx, y1 - ny, w), p(x1 + nx, y1 + ny, w), p(x0 + nx, y0 + ny, w), f, M)
        m.quad(p(x1 - nx, y1 - ny, -w), p(x0 - nx, y0 - ny, -w), p(x0 + nx, y0 + ny, -w), p(x1 + nx, y1 + ny, -w), floatArrayOf(0f, 0f, -1f), M)
        m.quad(p(x0 + nx, y0 + ny, w), p(x1 + nx, y1 + ny, w), p(x1 + nx, y1 + ny, -w), p(x0 + nx, y0 + ny, -w), floatArrayOf(nx / w, ny / w, 0f), M)
        m.quad(p(x0 - nx, y0 - ny, -w), p(x1 - nx, y1 - ny, -w), p(x1 - nx, y1 - ny, w), p(x0 - nx, y0 - ny, w), floatArrayOf(-nx / w, -ny / w, 0f), M)
    }

    /** Auto, Nase nach +x: Karosserie und dunkle Teile (Scheiben, Raeder). */
    fun car(): Pair<Mesh, Mesh> {
        val body = MeshBuilder().apply {
            box(-0.72f, 0.14f, -0.32f, 0.72f, 0.38f, 0.32f, M)
            box(-0.66f, 0.36f, -0.29f, 0.64f, 0.44f, 0.29f, M)
            box(-0.4f, 0.68f, -0.25f, 0.2f, 0.74f, 0.25f, M)
            for (x in listOf(-0.42f, -0.1f, 0.2f)) for (z in listOf(-0.27f, 0.23f)) box(x - 0.03f, 0.42f, z, x + 0.03f, 0.7f, z + 0.04f, M)
        }
        val dark = MeshBuilder().apply {
            box(-0.43f, 0.42f, -0.245f, 0.24f, 0.69f, 0.245f, M)
            for (x in listOf(-0.44f, 0.44f)) for (z in listOf(-0.3f, 0.3f)) ball(x, 0.15f, z, 0.155f, M, 1f, 10, 6)
        }
        return body.build() to dark.build()
    }

    fun boat(): Pair<Mesh, Mesh> {
        val hull = MeshBuilder().apply {
            box(-1.2f, 0f, -0.45f, 0.9f, 0.5f, 0.45f, M)
            quad(floatArrayOf(0.9f, 0f, 0.45f), floatArrayOf(1.8f, 0.5f, 0f), floatArrayOf(1.8f, 0.5f, 0f), floatArrayOf(0.9f, 0.5f, 0.45f), floatArrayOf(0.45f, 0f, 0.9f), M)
            quad(floatArrayOf(1.8f, 0.5f, 0f), floatArrayOf(0.9f, 0f, -0.45f), floatArrayOf(0.9f, 0.5f, -0.45f), floatArrayOf(1.8f, 0.5f, 0f), floatArrayOf(0.45f, 0f, -0.9f), M)
        }
        val sail = MeshBuilder().apply {
            box(-0.04f, 0.5f, -0.04f, 0.04f, 3.4f, 0.04f, M)
            val uv = floatArrayOf(M.u0, M.v0)
            for (s in listOf(1f, -1f)) {
                val a = floatArrayOf(-0.1f, 0.8f, 0.02f * s); val b = floatArrayOf(-1.3f, 0.8f, 0.02f * s); val c = floatArrayOf(-0.1f, 3.3f, 0.02f * s)
                if (s > 0) tri(b, a, c, uv, uv, uv) else tri(a, b, c, uv, uv, uv)
                val d = floatArrayOf(0.1f, 0.8f, 0.02f * s); val e = floatArrayOf(1.2f, 0.8f, 0.02f * s); val f = floatArrayOf(0.1f, 2.8f, 0.02f * s)
                if (s > 0) tri(d, e, f, uv, uv, uv) else tri(e, d, f, uv, uv, uv)
            }
        }
        return hull.build() to sail.build()
    }
}
