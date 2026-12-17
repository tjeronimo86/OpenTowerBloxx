package de.tonyapps.towerbloxx.gl

import kotlin.random.Random

/** Ein zusammengefasstes Netz des Wohnviertels mit Textur und Farbe. */
class TownPart(val mesh: Mesh, val houses: Boolean, val r: Float, val g: Float, val b: Float, val shadow: Boolean = true)

/** Strassen, Gehwege, Gaerten, Haeuser und Baeume rund um den Turm. Alles feste Netze, je Material eines. */
object Town {
    private const val PITCH = 14.4f
    private val M = Art.UV_METAL

    private class Parts {
        val houses = MeshBuilder()
        val tiles = MeshBuilder()
        val stone = MeshBuilder()
        val wood = MeshBuilder()
        val iron = MeshBuilder()
        val leafA = MeshBuilder()
        val leafB = MeshBuilder()
        val bark = MeshBuilder()
        val lawn = MeshBuilder()
        val walk = MeshBuilder()
        val road = MeshBuilder()
        val paint = MeshBuilder()
        val path = MeshBuilder()
    }

    fun build(): List<TownPart> {
        val p = Parts()
        val rnd = Random(77)
        p.road.flat(-58f, -66f, 58f, 24f, 0.03f, M)
        for (i in -3..3) for (j in -4..1) block(p, rnd, i, j)
        markings(p)
        plot(p)
        return listOf(
            TownPart(p.road.build(), false, 0.5f, 0.5f, 0.54f, shadow = false),
            TownPart(p.paint.build(), false, 1f, 0.99f, 0.95f, shadow = false),
            TownPart(p.walk.build(), false, 0.84f, 0.8f, 0.76f, shadow = false),
            TownPart(p.lawn.build(), false, 0.56f, 0.74f, 0.36f, shadow = false),
            TownPart(p.path.build(), false, 0.95f, 0.85f, 0.72f, shadow = false),
            TownPart(p.houses.build(), true, 1f, 1f, 1f),
            TownPart(p.tiles.build(), false, 1f, 1f, 1f),
            TownPart(p.stone.build(), false, 0.82f, 0.78f, 0.74f),
            TownPart(p.wood.build(), false, 0.86f, 0.6f, 0.38f),
            TownPart(p.iron.build(), false, 0.36f, 0.36f, 0.4f),
            TownPart(p.bark.build(), false, 0.6f, 0.42f, 0.3f),
            TownPart(p.leafA.build(), false, 0.47f, 0.7f, 0.3f),
            TownPart(p.leafB.build(), false, 0.36f, 0.6f, 0.34f),
        )
    }

    private fun block(p: Parts, rnd: Random, i: Int, j: Int) {
        val cx = i * PITCH
        val cz = j * PITCH
        p.walk.box(cx - 5.5f, 0f, cz - 5.5f, cx + 5.5f, 0.1f, cz + 5.5f, M)
        if (i == 0 && j == 0) return
        p.lawn.box(cx - 4.7f, 0.05f, cz - 4.7f, cx + 4.7f, 0.15f, cz + 4.7f, M)
        // Hinter der Kamera steht nichts im Weg
        if (j == 1) return
        for (sx in listOf(-1, 1)) for (sz in listOf(-1, 1)) {
            val x = cx + sx * 2.5f
            val z = cz + sz * 2.4f
            val r = rnd.nextFloat()
            when {
                j == 0 && r < 0.55f || j == -1 && r < 0.4f -> cottage(p, rnd, x, z)
                r < 0.9f -> flats(p, rnd, x, z, if (j <= -3) 2 else 1)
                else -> repeat(3) { tree(p, rnd, x - 1.4f + it * 1.4f, z + rnd.nextFloat() - 0.5f, 1.5f + rnd.nextFloat() * 0.6f) }
            }
        }
        // Baeume zwischen den Haeusern und am Rand
        for (t in -1..1) {
            tree(p, rnd, cx + t * 4.2f + rnd.nextFloat() * 0.6f, cz + 4.2f, 1.1f + rnd.nextFloat() * 0.7f)
            if (rnd.nextFloat() < 0.7f) tree(p, rnd, cx + rnd.nextFloat() - 0.5f, cz + t * 3.2f, 1.2f + rnd.nextFloat() * 0.8f)
        }
    }

    private fun cottage(p: Parts, rnd: Random, x: Float, z: Float) {
        val w = 1.35f + rnd.nextFloat() * 0.3f
        val d = 1.2f
        val h = 1.7f + rnd.nextFloat() * 0.4f
        val top = h + 1.15f
        val y0 = 0.14f
        val uv = Art.houseUv(0)
        p.houses.box(x - w, y0, z - d, x + w, h, z + d, uv)
        // Giebel links und rechts, Dachflaechen mit Ueberstand nach vorn und hinten
        val wallUv = floatArrayOf(uv.u0 + 0.004f, uv.v0 + 0.02f)
        for (s in listOf(-1f, 1f)) {
            val a = floatArrayOf(x + s * w, h, z + s * d)
            val b = floatArrayOf(x + s * w, h, z - s * d)
            p.houses.tri(a, b, floatArrayOf(x + s * w, top - 0.12f, z), wallUv, wallUv, wallUv)
        }
        val o = 0.22f
        val low = h - 0.2f
        val t = Art.UV_ROOF
        for (s in listOf(1f, -1f)) {
            val n = norm(0f, d + o, s * (top - low))
            val e0 = floatArrayOf(x - s * (w + o), low, z + s * (d + o))
            val e1 = floatArrayOf(x + s * (w + o), low, z + s * (d + o))
            val r1 = floatArrayOf(x + s * (w + o), top, z)
            val r0 = floatArrayOf(x - s * (w + o), top, z)
            p.tiles.quad(e0, e1, r1, r0, n, t)
            fun down(v: FloatArray) = floatArrayOf(v[0], v[1] - 0.1f, v[2])
            p.tiles.quad(down(e1), down(e0), down(r0), down(r1), floatArrayOf(-n[0], -n[1], -n[2]), t)
            p.stone.quad(down(e0), down(e1), e1, e0, floatArrayOf(0f, 0f, s), M)
            p.stone.quad(down(e1), down(r1), r1, e1, floatArrayOf(s, 0f, 0f), M)
            p.stone.quad(down(r0), down(e0), e0, r0, floatArrayOf(-s, 0f, 0f), M)
        }
        p.stone.box(x + w * 0.4f, h + 0.3f, z - 0.6f, x + w * 0.4f + 0.34f, top + 0.3f, z - 0.26f, M)
        p.leafA.ball(x - w - 0.2f, 0.35f, z + d + 0.2f, 0.34f, M, 0.8f, 8, 5)
        p.leafB.ball(x + w + 0.1f, 0.32f, z + d + 0.3f, 0.3f, M, 0.8f, 8, 5)
    }

    private fun flats(p: Parts, rnd: Random, x: Float, z: Float, levels: Int) {
        val w = 1.45f + rnd.nextFloat() * 0.35f
        val d = 1.45f + rnd.nextFloat() * 0.25f
        val type = rnd.nextInt(3)
        val lower = 2.9f + rnd.nextFloat() * 0.7f
        p.houses.box(x - w, 0.12f, z - d, x + w, lower, z + d, Art.houseUv(1 + type))
        var h = lower
        if (levels > 1) {
            val up = Art.houseUv(4 + if (rnd.nextFloat() < 0.3f) 3 else type)
            repeat(rnd.nextInt(levels + 1).coerceAtMost(1)) {
                p.houses.box(x - w, h, z - d, x + w, h + 2.7f, z + d, up)
                h += 2.7f
            }
        }
        parapet(p.stone, x, z, w, d, h)
        p.stone.box(x - 0.5f, h, z - 0.6f, x + 0.3f, h + 0.5f, z + 0.2f, M)
        if (rnd.nextBoolean()) p.iron.lathe(listOf(0.07f to h, 0.07f to h + 0.8f, 0f to h + 0.8f), 6, M, x + 0.8f, z + 0.3f)
    }

    private fun parapet(m: MeshBuilder, x: Float, z: Float, w: Float, d: Float, h: Float) {
        m.box(x - w - 0.08f, h - 0.06f, z - d - 0.08f, x + w + 0.08f, h + 0.06f, z + d + 0.08f, M)
        m.box(x - w - 0.08f, h, z + d - 0.1f, x + w + 0.08f, h + 0.24f, z + d + 0.08f, M)
        m.box(x - w - 0.08f, h, z - d - 0.08f, x + w + 0.08f, h + 0.24f, z - d + 0.1f, M)
        m.box(x - w - 0.08f, h, z - d, x - w + 0.1f, h + 0.24f, z + d, M)
        m.box(x + w - 0.1f, h, z - d, x + w + 0.08f, h + 0.24f, z + d, M)
    }

    private fun tree(p: Parts, rnd: Random, x: Float, z: Float, s: Float) {
        p.bark.lathe(listOf(0.1f * s to 0.1f, 0.07f * s to 0.8f * s), 7, M, x, z)
        val leaf = if (rnd.nextFloat() < 0.6f) p.leafA else p.leafB
        if (rnd.nextFloat() < 0.16f) {
            for (k in 0..2) p.leafB.lathe(listOf((0.62f - k * 0.15f) * s to (0.5f + k * 0.48f) * s, 0f to (1.35f + k * 0.45f) * s), 9, M, x, z)
            return
        }
        leaf.ball(x, 1.2f * s, z, 0.56f * s, M, 0.9f)
        for (k in 0 until 4) {
            val a = k * 1.571f + rnd.nextFloat()
            leaf.ball(x + 0.34f * s * kotlin.math.sin(a), (0.98f + rnd.nextFloat() * 0.35f) * s, z + 0.34f * s * kotlin.math.cos(a), (0.32f + rnd.nextFloat() * 0.1f) * s, M, 0.9f, 8, 5)
        }
    }

    private fun markings(p: Parts) {
        val y = 0.05f
        for (j in -4..1) {
            val z = j * PITCH + PITCH / 2
            var x = -50f
            while (x < 50f) {
                // Mittelstreifen nicht auf den Kreuzungen
                val rel = ((x + 0.6f + PITCH / 2) % PITCH + PITCH) % PITCH
                if (rel > 2.4f && rel < PITCH - 2.4f) p.paint.flat(x, z - 0.05f, x + 0.9f, z + 0.05f, y, M)
                x += 1.8f
            }
        }
        for (i in -3..2) {
            val x = i * PITCH + PITCH / 2
            var z = -62f
            while (z < 20f) {
                val rel = ((z + 0.6f + PITCH / 2) % PITCH + PITCH) % PITCH
                if (rel > 2.4f && rel < PITCH - 2.4f) p.paint.flat(x - 0.05f, z, x + 0.05f, z + 0.9f, y, M)
                z += 1.8f
            }
        }
        // Zebrastreifen an den vier Ecken des Grundstuecks
        for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) for (k in 0 until 6) {
            val o = 5.75f + k * 0.5f
            p.paint.flat(sx * 4.7f - 0.6f, sz * (o + 0.14f) - 0.13f, sx * 4.7f + 0.6f, sz * (o + 0.14f) + 0.13f, y, M)
            p.paint.flat(sx * (o + 0.14f) - 0.13f, sz * 4.7f - 0.6f, sx * (o + 0.14f) + 0.13f, sz * 4.7f + 0.6f, y, M)
        }
    }

    /** Das eigene Grundstueck: Rasen, Weg, Zaun, Beete, Laternen und Eckbaeume. */
    private fun plot(p: Parts) {
        val rnd = Random(5)
        val e = 4.3f
        p.lawn.box(-e, 0.05f, -e, e, 0.16f, e, M)
        p.path.box(-0.62f, 0.05f, 1.2f, 0.62f, 0.18f, 5.5f, M)
        // Stufen zur Tuer
        p.stone.box(-0.6f, 0.1f, 1.2f, 0.6f, 0.3f, 1.95f, M)
        p.stone.box(-0.6f, 0.1f, 1.2f, 0.6f, 0.42f, 1.65f, M)
        fun fence(x0: Float, z0: Float, x1: Float, z1: Float) {
            val alongX = x0 != x1
            val len = if (alongX) x1 - x0 else z1 - z0
            val n = (len / 0.24f).toInt()
            for (k in 0..n) {
                val x = if (alongX) x0 + len * k / n else x0
                val z = if (alongX) z0 else z0 + len * k / n
                val hw = if (alongX) 0.075f else 0.025f
                val hd = if (alongX) 0.025f else 0.075f
                p.wood.box(x - hw, 0.14f, z - hd, x + hw, 0.68f, z + hd, M)
                p.wood.lathe(listOf(0.1f to 0.68f, 0f to 0.78f), 4, M, x, z, smooth = false)
            }
            for (y in listOf(0.28f, 0.52f)) {
                if (alongX) p.wood.box(x0, y, z0 - 0.06f, x1, y + 0.07f, z0 - 0.02f, M) else p.wood.box(x0 - 0.06f, y, z0, x0 - 0.02f, y + 0.07f, z1, M)
            }
        }
        val f = e - 0.1f
        fence(-f, -f, f, -f)
        fence(-f, -f, -f, f)
        fence(f, -f, f, f)
        fence(-f, f, -0.8f, f)
        fence(0.8f, f, f, f)
        tree(p, rnd, -3.1f, 1.5f, 1.35f)
        tree(p, rnd, 3.2f, -2.6f, 1.6f)
        tree(p, rnd, -3.2f, -3f, 1.5f)
        for ((x, z, s) in listOf(Triple(-1.9f, 1.9f, 0.4f), Triple(1.9f, 1.8f, 0.46f), Triple(2.4f, 1.3f, 0.34f), Triple(3.5f, 3.4f, 0.4f), Triple(-3.5f, 3.5f, 0.36f), Triple(2.1f, -1.2f, 0.45f))) {
            (if (rnd.nextBoolean()) p.leafA else p.leafB).ball(x, 0.14f + s * 0.6f, z, s, M, 0.8f)
        }
        for (x in listOf(-5.1f, 5.1f)) for (z in listOf(-5.1f, 5.1f)) lamp(p, x, z)
        for (i in listOf(-1, 1)) lamp(p, i * 9.3f, -9.3f)
    }

    private fun lamp(p: Parts, x: Float, z: Float) {
        p.iron.lathe(listOf(0.1f to 0.1f, 0.05f to 0.3f, 0.035f to 1.9f, 0.12f to 1.95f, 0.16f to 2.2f, 0.02f to 2.36f, 0f to 2.45f), 8, M, x, z)
    }

    private fun norm(x: Float, y: Float, z: Float): FloatArray {
        val l = kotlin.math.sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / l, y / l, z / l)
    }
}
