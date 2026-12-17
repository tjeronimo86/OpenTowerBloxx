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
        val water = MeshBuilder()
        val red = MeshBuilder()
        val teal = MeshBuilder()
        val yellow = MeshBuilder()
        val white = MeshBuilder()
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
            TownPart(p.water.build(), false, 0.38f, 0.72f, 0.88f, shadow = false),
            TownPart(p.red.build(), false, 0.9f, 0.38f, 0.32f),
            TownPart(p.teal.build(), false, 0.3f, 0.66f, 0.62f),
            TownPart(p.yellow.build(), false, 1f, 0.76f, 0.26f),
            TownPart(p.white.build(), false, 0.98f, 0.96f, 0.93f),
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
        furniture(p, rnd, cx, cz)
        if (i == -1 && j == -2) return park(p, rnd, cx, cz)
        if (i == -1 && j == -3) church(p, cx - 0.5f, cz - 1.5f)
        if (i == 0 && j == -2) site(p, cx - 2.4f, cz + 1.8f)
        for (sx in listOf(-1, 1)) for (sz in listOf(-1, 1)) {
            if (i == -1 && j == -3 && sz == -1 || i == 0 && j == -2 && sx == -1 && sz == 1) continue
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
        // Gesimse zwischen den Stockwerken und eine Markise ueber dem Laden
        for (k in 1..2) p.stone.box(x - w - 0.04f, lower * k / 3f, z - d - 0.04f, x + w + 0.04f, lower * k / 3f + 0.06f, z + d + 0.04f, M)
        if (h > lower) p.stone.box(x - w - 0.07f, lower - 0.05f, z - d - 0.07f, x + w + 0.07f, lower + 0.1f, z + d + 0.07f, M)
        if (type < 2) {
            val aw = if (type == 0) p.red else p.teal
            val y = lower / 3f
            aw.quad(
                floatArrayOf(x - w, y - 0.28f, z + d + 0.5f), floatArrayOf(x + w, y - 0.28f, z + d + 0.5f),
                floatArrayOf(x + w, y, z + d), floatArrayOf(x - w, y, z + d), norm(0f, 0.87f, 0.48f), M,
            )
            aw.box(x - w, y - 0.36f, z + d + 0.47f, x + w, y - 0.27f, z + d + 0.5f, M)
            p.white.box(x - w, y - 0.4f, z + d + 0.47f, x + w, y - 0.36f, z + d + 0.51f, M)
        }
        when (rnd.nextInt(4)) {
            0 -> { // Dachterrasse
                p.lawn.box(x + 0.1f, h, z - d + 0.3f, x + w - 0.2f, h + 0.1f, z + d - 0.2f, M)
                for (k in 0..2) p.leafA.ball(x + 0.35f + k * 0.35f, h + 0.26f, z + d - 0.4f - 0.3f * (k % 2), 0.22f, M, 0.9f, 8, 5)
            }
            1 -> { // Wassertank
                for (sx in listOf(-0.2f, 0.2f)) for (sz in listOf(-0.2f, 0.2f)) p.iron.box(x + 0.8f + sx - 0.03f, h, z + sz - 0.03f, x + 0.8f + sx + 0.03f, h + 0.45f, z + sz + 0.03f, M)
                p.wood.lathe(listOf(0.36f to h + 0.45f, 0.36f to h + 1f), 12, M, x + 0.8f, z)
                p.iron.lathe(listOf(0.41f to h + 1f, 0f to h + 1.3f), 12, M, x + 0.8f, z)
            }
            2 -> for (k in 0..1) { // Klimageraete
                p.white.box(x + 0.4f, h, z - 0.7f + k * 0.7f, x + 0.9f, h + 0.3f, z - 0.25f + k * 0.7f, M)
                p.iron.lathe(listOf(0.16f to h + 0.3f, 0.16f to h + 0.34f, 0f to h + 0.34f), 10, M, x + 0.65f, z - 0.47f + k * 0.7f)
            }
        }
        parapet(p.stone, x, z, w, d, h)
        p.stone.box(x - 0.5f, h, z - 0.6f, x + 0.3f, h + 0.5f, z + 0.2f, M)
        if (rnd.nextBoolean()) p.iron.lathe(listOf(0.07f to h, 0.07f to h + 0.8f, 0f to h + 0.8f), 6, M, x + 0.8f, z + 0.3f)
    }

    /** Laternen, Blumenbeete, Baenke und Hydranten am Gehweg. */
    private fun furniture(p: Parts, rnd: Random, cx: Float, cz: Float) {
        for (s in listOf(-1f, 1f)) lamp(p, cx + s * 5.1f, cz + 5.1f)
        val bx = cx + rnd.nextFloat() * 2f - 1f
        p.wood.box(bx - 0.45f, 0.34f, cz + 4.95f, bx + 0.45f, 0.4f, cz + 5.2f, M)
        p.wood.box(bx - 0.45f, 0.45f, cz + 4.93f, bx + 0.45f, 0.68f, cz + 4.97f, M)
        for (s in listOf(-0.36f, 0.32f)) p.iron.box(bx + s, 0.1f, cz + 4.95f, bx + s + 0.04f, 0.5f, cz + 5.18f, M)
        p.red.lathe(listOf(0.09f to 0.1f, 0.08f to 0.36f, 0.1f to 0.38f, 0f to 0.48f), 8, M, cx + 2.6f, cz + 5.2f)
        repeat(9) {
            val m = listOf(p.red, p.yellow, p.white)[it % 3]
            m.ball(cx - 3.6f + it * 0.2f, 0.28f, cz + 4.45f + (it % 2) * 0.14f, 0.09f, M, 1f, 6, 4)
            p.leafB.ball(cx - 3.6f + it * 0.2f, 0.19f, cz + 4.5f, 0.13f, M, 0.8f, 6, 4)
        }
    }

    private fun park(p: Parts, rnd: Random, cx: Float, cz: Float) {
        // Teich mit Steinrand, Weg und Pavillon
        fun disc(m: MeshBuilder, x: Float, z: Float, r: Float, y: Float, sq: Float) {
            for (k in 0 until 24) {
                val a = (2 * Math.PI * k / 24).toFloat()
                val b = (2 * Math.PI * (k + 1) / 24).toFloat()
                val uv = floatArrayOf(M.u0, M.v0)
                fun q(t: Float) = floatArrayOf(x + r * kotlin.math.sin(t), y, z + r * sq * kotlin.math.cos(t))
                m.tri(floatArrayOf(x, y, z), q(a), q(b), uv, uv, uv)
            }
        }
        disc(p.walk, cx + 0.6f, cz + 1f, 2.75f, 0.17f, 0.66f)
        disc(p.water, cx + 0.6f, cz + 1f, 2.45f, 0.19f, 0.64f)
        p.path.box(cx - 4.6f, 0.1f, cz - 1.9f, cx + 4.6f, 0.17f, cz - 1.3f, M)
        val x = cx - 2.6f
        val z = cz - 3f
        p.stone.lathe(listOf(1.1f to 0.15f, 1.1f to 0.3f, 0f to 0.3f), 8, M, x, z, smooth = false)
        for (k in 0 until 8) { val a = k * 0.785f + 0.39f; p.white.lathe(listOf(0.06f to 0.3f, 0.06f to 1.4f), 6, M, x + 0.92f * kotlin.math.sin(a), z + 0.92f * kotlin.math.cos(a)) }
        p.red.lathe(listOf(1.3f to 1.36f, 0.5f to 1.85f, 0f to 2.3f), 8, M, x, z, smooth = false)
        for (t in listOf(-4f to 3.6f, -3.4f to 0.6f, 3.9f to 3.4f, 4f to -0.6f, 0.4f to -3.4f, 2.4f to -3.2f, 4f to -3.9f, -4.2f to -1f)) tree(p, rnd, cx + t.first, cz + t.second, 1.3f + rnd.nextFloat() * 0.6f)
        for (k in 0..3) p.white.ball(cx - 0.6f + k * 0.7f, 0.3f, cz + 0.6f + (k % 2) * 0.7f, 0.11f, M, 0.8f, 8, 5)
    }

    private fun church(p: Parts, x: Float, z: Float) {
        p.white.box(x - 1.1f, 0.14f, z - 1.6f, x + 1.1f, 2f, z + 1.4f, M)
        p.white.box(x - 0.6f, 0.14f, z + 1.4f, x + 0.6f, 4.2f, z + 2.5f, M)
        p.stone.box(x - 0.68f, 4.2f, z + 1.32f, x + 0.68f, 4.35f, z + 2.58f, M)
        p.teal.lathe(listOf(0.92f to 4.35f, 0f to 7f), 4, M, x, z + 1.95f, smooth = false, turn = (Math.PI / 4).toFloat())
        p.yellow.ball(x, 7.05f, z + 1.95f, 0.12f, M)
        val uv = floatArrayOf(M.u0, M.v0)
        for (s in listOf(-1f, 1f)) {
            val a = floatArrayOf(x + s * 1.3f, 1.85f, z + 1.45f); val b = floatArrayOf(x + s * 1.3f, 1.85f, z - 1.7f)
            val c = floatArrayOf(x, 3.2f, z - 1.7f); val d = floatArrayOf(x, 3.2f, z + 1.45f)
            val n = norm(s * 1.35f, 1.3f, 0f)
            if (s > 0) p.teal.quad(a, b, c, d, n, M) else p.teal.quad(b, a, d, c, n, M)
        }
        p.white.tri(floatArrayOf(x - 1.1f, 2f, z + 1.4f), floatArrayOf(x + 1.1f, 2f, z + 1.4f), floatArrayOf(x, 3.1f, z + 1.4f), uv, uv, uv)
        p.wood.box(x - 0.24f, 0.14f, z + 2.5f, x + 0.24f, 1f, z + 2.53f, M)
        p.iron.box(x - 0.18f, 3.1f, z + 2.5f, x + 0.18f, 3.7f, z + 2.53f, M)
        for (k in 0..2) for (s in listOf(-1.12f, 1.1f)) p.iron.box(x + s, 0.8f, z - 1.1f + k * 0.8f, x + s + 0.02f, 1.5f, z - 0.8f + k * 0.8f, M)
    }

    /** Baustelle mit Rohbau und gelbem Turmkran. */
    private fun site(p: Parts, x: Float, z: Float) {
        for (f in 0..2) {
            p.stone.box(x - 1.3f, 0.15f + f * 1.1f, z - 1.2f, x + 1.3f, 0.3f + f * 1.1f, z + 1.2f, M)
            for (sx in listOf(-1.15f, 0f, 1.05f)) for (sz in listOf(-1.05f, 0.95f)) p.stone.box(x + sx, 0.3f + f * 1.1f, z + sz, x + sx + 0.14f, 1.25f + f * 1.1f, z + sz + 0.14f, M)
        }
        val cx = x - 1.9f
        val h = 9.5f
        val m = p.yellow
        for (sx in listOf(-0.2f, 0.14f)) for (sz in listOf(-0.2f, 0.14f)) m.box(cx + sx, 0.1f, z + sz, cx + sx + 0.06f, h, z + sz + 0.06f, M)
        var y = 0.6f
        while (y < h) { m.box(cx - 0.2f, y, z - 0.2f, cx + 0.2f, y + 0.05f, z + 0.2f, M); y += 0.6f }
        for (dy in listOf(0f, 0.4f)) m.box(cx - 2f, h + dy, z - 0.14f, cx + 5.5f, h + dy + 0.06f, z - 0.08f, M)
        m.box(cx - 2f, h, z + 0.08f, cx + 5.5f, h + 0.06f, z + 0.14f, M)
        var bx = cx - 2f
        while (bx < cx + 5.5f) { m.box(bx, h, z - 0.12f, bx + 0.05f, h + 0.42f, z + 0.12f, M); bx += 0.5f }
        m.box(cx - 0.12f, h, z - 0.12f, cx + 0.12f, h + 1.5f, z + 0.12f, M)
        p.white.box(cx + 0.25f, h - 0.7f, z - 0.25f, cx + 0.75f, h - 0.02f, z + 0.25f, M)
        p.stone.box(cx - 2f, h - 0.7f, z - 0.25f, cx - 1.2f, h, z + 0.25f, M)
        p.iron.box(cx + 4f, h - 3.4f, z - 0.02f, cx + 4.04f, h, z + 0.02f, M)
        p.red.box(cx + 3.6f, h - 3.8f, z - 0.2f, cx + 4.4f, h - 3.4f, z + 0.2f, M)
        for (k in 0..4) p.red.box(x - 1.4f + k * 0.65f, 0.3f, z + 1.75f, x - 1.0f + k * 0.65f, 0.55f, z + 1.8f, M)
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
    }

    private fun lamp(p: Parts, x: Float, z: Float) {
        p.iron.lathe(listOf(0.1f to 0.1f, 0.05f to 0.3f, 0.035f to 1.9f, 0.12f to 1.95f, 0.16f to 2.2f, 0.02f to 2.36f, 0f to 2.45f), 8, M, x, z)
    }

    private fun norm(x: Float, y: Float, z: Float): FloatArray {
        val l = kotlin.math.sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / l, y / l, z / l)
    }
}
