package de.tonyapps.towerbloxx.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import de.tonyapps.towerbloxx.game.Game
import de.tonyapps.towerbloxx.game.Kind
import de.tonyapps.towerbloxx.game.Roof
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/** Nur fuer die Emulator-Pruefung: dort laeuft GL so langsam, dass das Spiel sonst in Zeitlupe laeuft. */
object DebugFlags {
    @Volatile var simSteps = 1
}

/** Was das HUD je Spieler wissen muss; Bildschirmanteile 0..1 innerhalb des eigenen Ausschnitts. */
data class ViewInfo(val markerY: List<Float>)

/**
 * Zeichnet ein oder zwei Spiele nebeneinander. Laeuft komplett im GL-Thread,
 * auch die Spiellogik wird hier fortgeschrieben.
 */
class GameRenderer(
    private val games: List<Game>,
    @Volatile var night: Boolean,
    private val onFrame: (List<ViewInfo>) -> Unit,
) : GLSurfaceView.Renderer {

    private lateinit var lit: Program
    private lateinit var sprite: Program
    private lateinit var sky: Program
    private var quad = 0

    private lateinit var depth: Program
    private lateinit var shadow: ShadowMap
    private val lightVp = FloatArray(16)
    private val lightView = FloatArray(16)
    private val lightProj = FloatArray(16)
    /** Im Tiefendurchlauf werden nur Positionen gebraucht, keine Farben und Texturen. */
    private var depthPass = false

    /** Je Haustyp und Fassade ein Netz, siehe Game.styleFor. */
    private val blocks = HashMap<Int, Mesh>()
    private val roofs = HashMap<Pair<Kind, Boolean>, List<RoofPart>>()
    private var town = emptyList<TownPart>()
    private var houseTex = 0
    private var cloudTex = 0
    private lateinit var hill: Mesh

    /** Kombo-Kamera je Spiel, 0 = normal, 1 = herangefahren; weich nachgefuehrt. */
    private val comboCam = FloatArray(games.size)
    private val lastTime = FloatArray(games.size)
    private val sun = FloatArray(2)
    private val flares = FloatArray(games.size)
    private var flare = 0f
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private fun meshOf(k: Kind, style: Int) = blocks.getValue(k.ordinal * Game.STYLES + style)
    private lateinit var cube: Mesh
    private lateinit var metalCube: Mesh
    private lateinit var foundation: Mesh
    private lateinit var ground: Mesh

    private val kindTex = IntArray(Kind.entries.size)
    private var miscTex = 0
    private var grassTex = 0
    private val dayTowerTex = IntArray(3)
    private val nightTowerTex = IntArray(3)
    private var spriteTex = 0

    private var spaceK = 0f
    private var width = 1
    private var height = 1
    private var lastNanos = 0L

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val model = FloatArray(16)
    private val tmp = FloatArray(16)
    private val eye = FloatArray(3)
    private val right = FloatArray(3)
    private val up = FloatArray(3)

    /** style: 0 weisses Raster, 1 Glas, 2 warm; top: 0 flach, 1 Antenne, 2 Spitzdach */
    private class Skyscraper(
        val x: Float, val z: Float, val w: Float, val d: Float, val h: Float, val tint: FloatArray,
        val style: Int, val tiers: Int, val top: Int,
    )
    private class Cloud(val x: Float, val y: Float, val z: Float, val size: Float, val cell: Int, val speed: Float)

    private val city = ArrayList<Skyscraper>()
    private val clouds = ArrayList<Cloud>()
    /** x, y, z, Groesse, Zelle, Drehgeschwindigkeit */
    private val space = ArrayList<FloatArray>()

    init {
        val rnd = Random(2024)
        val tints = listOf(
            floatArrayOf(0.72f, 0.8f, 0.88f), floatArrayOf(0.86f, 0.88f, 0.9f), floatArrayOf(0.88f, 0.68f, 0.58f),
            floatArrayOf(0.9f, 0.8f, 0.66f), floatArrayOf(0.66f, 0.76f, 0.86f), floatArrayOf(0.8f, 0.7f, 0.66f),
        )
        // Hochhaeuser stehen weit hinten im Dunst, die Mitte bleibt fuer den Himmel frei
        repeat(46) {
            val z = -78f - rnd.nextFloat() * 70f
            val spread = 22f + -z * 0.9f
            var x = (rnd.nextFloat() - 0.5f) * 2f * spread
            val gap = 2f + -z * 0.05f
            val center = z * 0.354f
            if (abs(x - center) < gap) x += if (x < center) -gap else gap
            val h = 13f + rnd.nextFloat() * rnd.nextFloat() * 34f
            city += Skyscraper(
                x, z, 6f + rnd.nextFloat() * 4f, 6f + rnd.nextFloat() * 4f, h, tints[rnd.nextInt(tints.size)],
                rnd.nextInt(3), 1 + rnd.nextInt(3), rnd.nextInt(2),
            )
        }
        repeat(44) {
            val z = -68f - rnd.nextFloat() * 45f
            val x = (rnd.nextFloat() - 0.5f) * 2f * (20f + -z * 0.9f)
            city += Skyscraper(
                x, z, 5f + rnd.nextFloat() * 4f, 5f + rnd.nextFloat() * 4f, 6f + rnd.nextFloat() * 6f, tints[rnd.nextInt(tints.size)],
                if (rnd.nextFloat() < 0.6f) 2 else 1, 1, 0,
            )
        }
        city.sortBy { it.z }
        var y = 17f
        while (y < 1200f) {
            clouds += Cloud(
                (rnd.nextFloat() - 0.5f) * 44f, y, -14f - rnd.nextFloat() * 30f, 11f + rnd.nextFloat() * 9f,
                rnd.nextInt(4), 0.15f + rnd.nextFloat() * 0.35f,
            )
            y += 4f + rnd.nextFloat() * 7f
        }
        clouds.sortBy { it.z }
        var sy = 170f
        while (sy < 1400f) {
            val r = rnd.nextFloat()
            val cell = when {
                r < 0.12f -> Art.SPRITE_PLANET
                r < 0.2f -> Art.SPRITE_MOON
                r < 0.75f -> Art.SPRITE_ASTEROID
                else -> Art.SPRITE_ASTRONAUT
            }
            val far = cell == Art.SPRITE_PLANET || cell == Art.SPRITE_MOON
            space += floatArrayOf(
                (rnd.nextFloat() - 0.5f) * (if (far) 30f else 16f), sy,
                if (far) -30f - rnd.nextFloat() * 20f else -4f - rnd.nextFloat() * 10f,
                if (far) 7f + rnd.nextFloat() * 6f else 1.2f + rnd.nextFloat() * 1.4f,
                cell.toFloat(), (rnd.nextFloat() - 0.5f) * 1.2f,
            )
            sy += 4f + rnd.nextFloat() * 7f
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        lit = Program(Shaders.LIT_VS, Shaders.LIT_FS)
        sprite = Program(Shaders.SPRITE_VS, Shaders.SPRITE_FS)
        sky = Program(Shaders.SKY_VS, Shaders.SKY_FS)
        depth = Program(Shaders.DEPTH_VS, Shaders.DEPTH_FS)
        shadow = ShadowMap()

        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        quad = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad)
        val corners = floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, corners.size * 4, floatBuffer(corners), GLES30.GL_STATIC_DRAW)

        for (k in Kind.entries) {
            for (st in 0 until Game.STYLES) blocks[k.ordinal * Game.STYLES + st] = block(st)
            roofs[k to false] = Roofs.normal(k)
            roofs[k to true] = Roofs.special(k)
        }
        cube = MeshBuilder().apply { box(-0.5f, 0f, -0.5f, 0.5f, 1f, 0.5f, Uv.FULL) }.build()
        metalCube = MeshBuilder().apply { box(-0.5f, 0f, -0.5f, 0.5f, 1f, 0.5f, Art.UV_METAL) }.build()
        foundation = MeshBuilder().apply {
            box(-1.18f, 0f, -1.18f, 1.18f, Game.BASE_TOP, 1.18f, Art.UV_METAL)
        }.build()
        town = Town.build()
        hill = MeshBuilder().apply {
            lathe(List(9) { val a = (PI / 2 * it / 8).toFloat(); (if (it == 8) 0f else cos(a)) to sin(a) }, 28, Art.UV_METAL)
        }.build()
        ground = MeshBuilder().apply {
            quad(
                floatArrayOf(-300f, 0f, 300f), floatArrayOf(300f, 0f, 300f),
                floatArrayOf(300f, 0f, -300f), floatArrayOf(-300f, 0f, -300f),
                floatArrayOf(0f, 1f, 0f), Uv(0f, 0f, 1f, 1f),
            )
        }.build()

        for (k in Kind.entries) kindTex[k.ordinal] = Tex.upload(Art.blockAtlas(k))
        miscTex = Tex.upload(Art.miscAtlas())
        grassTex = Tex.upload(Art.grass(), repeat = true)
        for (k in 0 until 3) dayTowerTex[k] = Tex.upload(Art.skyscraper(false, k), repeat = true)
        for (k in 0 until 3) nightTowerTex[k] = Tex.upload(Art.skyscraper(true, k), repeat = true)
        houseTex = Tex.upload(Art.houses())
        cloudTex = Tex.upload(Art.clouds())
        spriteTex = Tex.upload(Art.sprites())

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glFrontFace(GLES30.GL_CCW)
        GLES30.glCullFace(GLES30.GL_BACK)
        lastNanos = 0L
    }

    /**
     * Ein Stockwerk: Koerper mit zwei verschiedenen Fassaden, Gesims mit Bruestung,
     * dazu echte Vorspruenge fuer Rahmen, Simse, Eisenbalkone und Blumenkaesten.
     */
    private fun block(style: Int): Mesh = MeshBuilder().apply {
        val st = Art.UV_STONE
        // Vier Seiten: Normale und Richtung "nach rechts", von aussen gesehen
        val sides = listOf(
            floatArrayOf(0f, 0f, 1f, 1f, 0f, 0f),
            floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f),
            floatArrayOf(0f, 0f, -1f, -1f, 0f, 0f),
            floatArrayOf(-1f, 0f, 0f, 0f, 0f, 1f),
        )
        val front = when (style) { Game.STYLE_BALCONY -> 1; else -> style }
        val other = when (style) { 0 -> 1; 1 -> 0; Game.STYLE_LOFT -> 2; Game.STYLE_DOOR -> 1; else -> 1 }
        for ((i, sd) in sides.withIndex()) {
            val fs = if (i % 2 == 0) front else other
            val uv = Art.UV_FACES[fs]
            fun p(a: Float, y: Float) = floatArrayOf(sd[3] * a + sd[0], y, sd[5] * a + sd[2])
            quad(p(-1f, 0.05f), p(1f, 0.05f), p(1f, 0.87f), p(-1f, 0.87f), floatArrayOf(sd[0], 0f, sd[2]), uv)
            for (pr in parts(fs)) protrude(this, sd, uv, pr)
            if (style == Game.STYLE_BALCONY) {
                terrace(this, sd)
                continue
            }
            when (fs) {
                0 -> {
                    balcony(this, sd, Art.BAYS[0])
                    flowers(this, sd, Art.BAYS[2], i)
                }
                1 -> flowers(this, sd, Art.BAYS[if (i == 1) 1 else 0], i + 2)
                Game.STYLE_DOOR -> for (cx in listOf(218f, 806f)) planter(this, sd, cx)
            }
            // Eckquader stehen leicht vor
            if (fs != Game.STYLE_LOFT) for (s in listOf(-1f, 1f)) slab(this, sd, min(s * 1.03f, s * 0.86f), max(s * 1.03f, s * 0.86f), 0.08f, 0.86f, 0f, 0.03f, st)
        }
        // Boden, Sockelleiste, Gesims in zwei Stufen
        box(-1.05f, 0f, -1.05f, 1.05f, 0.08f, 1.05f, st)
        box(-1.06f, 0.84f, -1.06f, 1.06f, 0.9f, 1.06f, st)
        // Bruestung als Rahmen, das Dach liegt etwas tiefer
        box(-1.12f, 0.9f, 0.98f, 1.12f, 1f, 1.12f, st)
        box(-1.12f, 0.9f, -1.12f, 1.12f, 1f, -0.98f, st)
        box(-1.12f, 0.9f, -0.98f, -0.98f, 1f, 0.98f, st)
        box(0.98f, 0.9f, -0.98f, 1.12f, 1f, 0.98f, st)
        flat(-0.98f, -0.98f, 0.98f, 0.98f, 0.93f, Art.UV_TOP)
    }.build()

    /** Quader an einer Fassade: a entlang der Wand, d nach aussen. */
    private fun slab(mb: MeshBuilder, sd: FloatArray, a0: Float, a1: Float, y0: Float, y1: Float, d0: Float, d1: Float, uv: Uv) {
        val xa = sd[3] * a0 + sd[0] * (1f + d0)
        val xb = sd[3] * a1 + sd[0] * (1f + d1)
        val za = sd[5] * a0 + sd[2] * (1f + d0)
        val zb = sd[5] * a1 + sd[2] * (1f + d1)
        mb.box(min(xa, xb), y0, min(za, zb), max(xa, xb), y1, max(za, zb), uv)
    }

    private fun wallA(px: Float) = -1f + 2f * px / 1024f
    private fun wallY(px: Float) = 0.05f + (1f - px / 512f) * 0.82f

    /** Laub entlang einer Linie vor der Wand. */
    private fun foliage(mb: MeshBuilder, sd: FloatArray, a0: Float, a1: Float, y: Float, d: Float, rad: Float, n: Int) {
        for (k in 0 until n) {
            val a = a0 + (a1 - a0) * (k + 0.5f) / n
            val rr = rad * (0.85f + 0.3f * ((k * 7 % 5) / 4f))
            mb.ball(sd[3] * a + sd[0] * (1f + d), y + rr * 0.25f * (k % 2), sd[5] * a + sd[2] * (1f + d), rr, Art.UV_PLANT, 0.85f, 7, 5)
        }
    }

    private fun flowers(mb: MeshBuilder, sd: FloatArray, cx: Float, seed: Int) {
        val a0 = wallA(cx - 88f)
        val a1 = wallA(cx + 88f)
        val y = wallY(Art.WIN_BOTTOM + 14f)
        slab(mb, sd, a0, a1, y - 0.07f, y + 0.03f, 0.03f, 0.17f, Art.UV_TERRA)
        foliage(mb, sd, a0, a1, y + 0.06f, 0.1f, 0.068f, 5 + seed % 2)
    }

    private fun planter(mb: MeshBuilder, sd: FloatArray, cx: Float) {
        slab(mb, sd, wallA(cx - 100f), wallA(cx + 100f), 0.0f, 0.12f, 0.02f, 0.24f, Art.UV_TERRA)
        foliage(mb, sd, wallA(cx - 96f), wallA(cx + 96f), 0.16f, 0.13f, 0.085f, 5)
    }

    /** Kleiner Eisenbalkon vor einer Tuer. */
    private fun balcony(mb: MeshBuilder, sd: FloatArray, cx: Float) {
        val a0 = wallA(cx - 128f)
        val a1 = wallA(cx + 128f)
        slab(mb, sd, a0 - 0.02f, a1 + 0.02f, 0.04f, 0.11f, 0f, 0.34f, Art.UV_STONE)
        railing(mb, sd, a0, a1, 0.11f, 0.38f, 0.3f)
    }

    private fun railing(mb: MeshBuilder, sd: FloatArray, a0: Float, a1: Float, y0: Float, y1: Float, d: Float) {
        val t = 0.022f
        val iron = Art.UV_IRON
        slab(mb, sd, a0, a1, y1, y1 + 0.03f, d - 0.01f, d + 0.03f, iron)
        slab(mb, sd, a0, a1, y0 + 0.03f, y0 + 0.05f, d, d + t, iron)
        for (a in listOf(a0, a1 - t)) {
            slab(mb, sd, a, a + t, y1, y1 + 0.03f, 0f, d, iron)
            val m = (d / 0.09f).toInt()
            for (k in 1..m) slab(mb, sd, a, a + t, y0, y1, d * k / (m + 1), d * k / (m + 1) + t, iron)
        }
        val n = ((a1 - a0) / 0.085f).toInt()
        for (k in 0..n) {
            val a = a0 + (a1 - a0 - t) * k / n
            slab(mb, sd, a, a + t, y0, y1, d, d + t, iron)
        }
    }

    /** Balkonblock: Terrasse ueber die ganze Breite, Pflanzen und Markise. */
    private fun terrace(mb: MeshBuilder, sd: FloatArray) {
        slab(mb, sd, -1.0f, 1.0f, 0.02f, 0.11f, 0f, 0.48f, Art.UV_STONE)
        for (a in listOf(-0.8f, 0f, 0.8f)) slab(mb, sd, a - 0.07f, a + 0.07f, -0.06f, 0.02f, 0f, 0.3f, Art.UV_STONE)
        railing(mb, sd, -0.96f, 0.96f, 0.11f, 0.42f, 0.42f)
        slab(mb, sd, -0.7f, -0.1f, 0.11f, 0.21f, 0.24f, 0.38f, Art.UV_TERRA)
        foliage(mb, sd, -0.7f, -0.1f, 0.26f, 0.31f, 0.085f, 5)
        slab(mb, sd, 0.5f, 0.66f, 0.11f, 0.25f, 0.16f, 0.32f, Art.UV_TERRA)
        foliage(mb, sd, 0.5f, 0.66f, 0.36f, 0.24f, 0.13f, 1)
        slab(mb, sd, -0.88f, 0.88f, 0.8f, 0.84f, 0f, 0.4f, Art.UV_STONE)
        slab(mb, sd, -0.88f, 0.88f, 0.74f, 0.82f, 0.37f, 0.4f, Art.UV_TERRA)
    }

    /** Vorsprung ueber einem Fassadenbereich in Pixeln (x0, y0, x1, y1, Tiefe). */
    private fun protrude(mb: MeshBuilder, sd: FloatArray, face: Uv, r: FloatArray) {
        val a0 = wallA(r[0])
        val a1 = wallA(r[2])
        val y1 = wallY(r[1])
        val y0 = wallY(r[3])
        val d = r[4]
        fun p(a: Float, y: Float, dd: Float) = floatArrayOf(sd[3] * a + sd[0] * (1f + dd), y, sd[5] * a + sd[2] * (1f + dd))
        val n = floatArrayOf(sd[0], sd[1], sd[2])
        val t = floatArrayOf(sd[3], sd[4], sd[5])
        val uv = Uv(
            face.u0 + (face.u1 - face.u0) * r[0] / 1024f, face.v0 + (face.v1 - face.v0) * r[1] / 512f,
            face.u0 + (face.u1 - face.u0) * r[2] / 1024f, face.v0 + (face.v1 - face.v0) * r[3] / 512f,
        )
        val st = if (r.size > 5) Art.UV_IRON else Art.UV_STONE
        mb.quad(p(a0, y0, d), p(a1, y0, d), p(a1, y1, d), p(a0, y1, d), n, uv)
        mb.quad(p(a0, y1, d), p(a1, y1, d), p(a1, y1, 0f), p(a0, y1, 0f), floatArrayOf(0f, 1f, 0f), st)
        mb.quad(p(a0, y0, 0f), p(a1, y0, 0f), p(a1, y0, d), p(a0, y0, d), floatArrayOf(0f, -1f, 0f), st)
        mb.quad(p(a1, y0, d), p(a1, y0, 0f), p(a1, y1, 0f), p(a1, y1, d), t, st)
        mb.quad(p(a0, y0, 0f), p(a0, y0, d), p(a0, y1, d), p(a0, y1, 0f), floatArrayOf(-t[0], -t[1], -t[2]), st)
    }

    /** Vorspruenge passend zu Art.facade; ein sechster Wert steht fuer Eisen statt Stein. */
    private fun parts(style: Int): List<FloatArray> {
        fun win(cx: Float, w: Float, top: Float, bottom: Float) = listOf(
            // Rahmen als vier Leisten, das Glas liegt dadurch tiefer
            floatArrayOf(cx - w / 2 - 22f, top - 26f, cx - w / 2, bottom + 6f, 0.05f),
            floatArrayOf(cx + w / 2, top - 26f, cx + w / 2 + 22f, bottom + 6f, 0.05f),
            floatArrayOf(cx - w / 2 - 28f, top - 36f, cx + w / 2 + 28f, top, 0.075f),
            floatArrayOf(cx - w / 2 - 32f, bottom + 6f, cx + w / 2 + 32f, bottom + 30f, 0.1f),
        )
        val b = Art.BAYS
        return when (style) {
            0 -> win(b[1], Art.WIN_W, Art.WIN_TOP, Art.WIN_BOTTOM) + win(b[2], Art.WIN_W, Art.WIN_TOP, Art.WIN_BOTTOM) + listOf(
                floatArrayOf(b[0] - 97f, 90f, b[0] - 75f, 470f, 0.05f), floatArrayOf(b[0] + 75f, 90f, b[0] + 97f, 470f, 0.05f),
                floatArrayOf(b[0] - 103f, 88f, b[0] + 103f, 124f, 0.075f),
            )
            1 -> b.flatMap { win(it, Art.WIN_W, Art.WIN_TOP, Art.WIN_BOTTOM) }
            2 -> buildList {
                for (k in 0..6) { val x = 60f + 904f * k / 6f; add(floatArrayOf(x - 8f, 50f, x + 8f, 464f, 0.05f, 1f)) }
                for (y in listOf(56f, 176f, 452f)) add(floatArrayOf(52f, y - 7f, 972f, y + 8f, 0.06f, 1f))
            }
            else -> win(218f, 196f, 150f, 400f) + win(806f, 196f, 150f, 400f) + listOf(
                floatArrayOf(391f, 124f, 417f, 470f, 0.06f), floatArrayOf(607f, 124f, 633f, 470f, 0.06f),
                floatArrayOf(322f, 92f, 702f, 176f, 0.3f),
            )
        }
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w
        height = h
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L) 0f else ((now - lastNanos) / 1e9f)
        lastNanos = now
        watchSpeed(dt)
        repeat(DebugFlags.simSteps) { games.forEach { it.update(dt) } }

        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val n = games.size
        val infos = ArrayList<ViewInfo>(n)
        val gap = if (n > 1) 4 else 0
        val vw = (width - gap * (n - 1)) / n
        for ((i, g) in games.withIndex()) {
            val x0 = i * (vw + gap)
            GLES30.glViewport(x0, 0, vw, height)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            GLES30.glScissor(x0, 0, vw, height)
            infos += drawGame(i, g, vw, height)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        }
        onFrame(infos)
    }

    // ------------------------------------------------------------ Szene

    private fun drawGame(index: Int, g: Game, vw: Int, vh: Int): ViewInfo {
        val aspect = vw.toFloat() / vh
        val fov = 50f
        val halfTan = tan(Math.toRadians(fov / 2.0)).toFloat()
        // Schmale Ausschnitte (Party) brauchen mehr Abstand, damit der Kran ins Bild passt
        val step = (g.time - lastTime[index]).coerceIn(0f, 0.5f)
        lastTime[index] = g.time
        val wantCombo = if (g.combo >= 2) min(1f, 0.4f + g.combo * 0.1f) else 0f
        comboCam[index] += (wantCombo - comboCam[index]) * min(1f, step * 1.8f)
        val ck = comboCam[index]
        // Waehrend einer Kombo faehrt die Kamera naeher heran und etwas herum
        val dist = max(11f, 2.35f / (halfTan * aspect)) - ck * 0.7f
        val shakeX = if (g.shake > 0f) sin(g.time * 70f) * g.shake * 0.4f else 0f
        val shakeY = if (g.shake > 0f) cos(g.time * 63f) * g.shake * 0.3f else 0f
        val tx = g.camX + shakeX
        // Im Querformat ist der Ausschnitt flacher: Blick etwas hoeher, damit der Kranblock sichtbar bleibt
        val ty = g.camY + shakeY + if (aspect > 0.8f) 1.7f else 0f
        val ang = 0.34f - ck * 0.26f + ck * 0.05f * sin(g.time * 0.9f)
        eye[0] = tx + dist * sin(ang)
        eye[1] = ty + 2.6f
        eye[2] = dist * cos(ang)
        Matrix.perspectiveM(proj, 0, fov, aspect, 1f, 420f)
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], tx, ty + 0.4f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        // Kamera-Achsen fuer Billboards
        right[0] = view[0]; right[1] = view[4]; right[2] = view[8]
        up[0] = view[1]; up[1] = view[5]; up[2] = view[9]

        val altitude = (g.camY / 160f).coerceIn(0f, 1f)
        // Ab etwa 150 Stockwerken geht es in den Weltraum
        spaceK = smooth((g.camY - 140f) / 110f)
        var skyTop: FloatArray
        var skyBottom: FloatArray
        if (night) {
            skyTop = floatArrayOf(0.02f, 0.03f, 0.1f)
            skyBottom = mixc(floatArrayOf(0.16f, 0.17f, 0.36f), floatArrayOf(0.06f, 0.08f, 0.22f), altitude)
        } else {
            skyTop = mixc(floatArrayOf(0.48f, 0.69f, 0.9f), floatArrayOf(0.26f, 0.5f, 0.84f), altitude)
            skyBottom = mixc(floatArrayOf(1f, 0.92f, 0.8f), floatArrayOf(0.96f, 0.86f, 0.82f), altitude)
        }
        skyTop = mixc(skyTop, floatArrayOf(0.01f, 0.01f, 0.05f), spaceK)
        skyBottom = mixc(skyBottom, floatArrayOf(0.05f, 0.08f, 0.26f), spaceK)
        val fogColor = mixc(skyBottom, skyTop, if (night) 0.25f else 0.18f)
        drawSky(skyTop, skyBottom, g, aspect)
        sun[0] = 0.66f - (ang - 0.34f) * 1.6f
        sun[1] = 0.46f + 0.1f * sin(g.camY * 0.02f)
        // Unten verdeckt die Skyline die Sonne, der Reflex kommt erst mit der Hoehe
        val sunTarget = if (night) 0f else sunVisible(g) * (1f - 0.5f * spaceK) * smooth((g.camY - 18f) / 30f)
        flares[index] += (sunTarget - flares[index]) * min(1f, step * 6f)
        flare = flares[index]
        if (!night) drawSun(aspect)

        // Sonnenstand: schraeg von links vorn. Zuerst das Tiefenbild fuer die Schatten
        val l = norm(floatArrayOf(-0.5f, 0.78f, 0.62f))
        val ext = 13f
        val fy = max(g.camY - 1.5f, 3f)
        Matrix.setLookAtM(lightView, 0, g.camX + l[0] * 40f, fy + l[1] * 40f, l[2] * 40f, g.camX, fy, 0f, 0f, 1f, 0f)
        Matrix.orthoM(lightProj, 0, -ext, ext, -ext, ext, 8f, 80f)
        Matrix.multiplyMM(lightVp, 0, lightProj, 0, lightView, 0)
        // Im Raster der Schattenkarte bleiben, sonst flimmern die Kanten bei Kamerafahrten
        val grid = shadow.size / 2f
        lightVp[12] = kotlin.math.round(lightVp[12] * grid) / grid
        lightVp[13] = kotlin.math.round(lightVp[13] * grid) / grid
        if (shadowsOn) {
            depthPass = true
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            shadow.begin()
            depth.use()
            GLES30.glUniformMatrix4fv(depth.u("uVp"), 1, false, lightVp, 0)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
            GLES30.glPolygonOffset(1.5f, 3f)
            drawSolids(g)
            GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
            shadow.end()
            depthPass = false
            GLES30.glViewport(index * (vw + 4), 0, vw, vh)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        }

        lit.use()
        GLES30.glUniformMatrix4fv(lit.u("uVp"), 1, false, vp, 0)
        GLES30.glUniformMatrix4fv(lit.u("uLightVp"), 1, false, lightVp, 0)
        GLES30.glUniform3f(lit.u("uLightDir"), l[0], l[1], l[2])
        if (night) {
            GLES30.glUniform3f(lit.u("uLightColor"), 0.34f, 0.38f, 0.56f)
            GLES30.glUniform3f(lit.u("uAmbient"), 0.34f, 0.37f, 0.56f)
            GLES30.glUniform1f(lit.u("uGlow"), 1f)
        } else {
            GLES30.glUniform3f(lit.u("uLightColor"), 0.66f, 0.58f, 0.46f)
            GLES30.glUniform3f(lit.u("uAmbient"), 0.55f, 0.56f, 0.62f)
            GLES30.glUniform1f(lit.u("uGlow"), 0.8f)
        }
        GLES30.glUniform3f(lit.u("uFogColor"), fogColor[0], fogColor[1], fogColor[2])
        GLES30.glUniform3f(lit.u("uEye"), eye[0], eye[1], eye[2])
        GLES30.glUniform2f(lit.u("uFog"), 32f, 200f)
        GLES30.glUniform1i(lit.u("uTex"), 0)
        GLES30.glUniform1i(lit.u("uShadow"), 1)
        GLES30.glUniform1f(lit.u("uShadowOn"), if (shadowsOn) 1f else 0f)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadow.tex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        setUnlit(0f)
        uvScale(1f, 1f)
        tint(1f, 1f, 1f)

        drawBackdrop(g)
        drawSolids(g)

        drawSprites(g, fogColor)
        if (flare > 0.01f) drawFlare(aspect)

        // Bildschirmhoehe der Marken fuers HUD
        val marks = g.markers.map { (_, floors) -> screenFrac(g.camX, Game.BASE_TOP + floors * Game.H) }
        return ViewInfo(marks)
    }

    /** Huegel, Skyline und Wiese: weit weg, ohne Schattenwurf. */
    private fun drawBackdrop(g: Game) {
        if (g.camY < 130f) {
            bind(miscTex)
            for (k in 0 until 7) {
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, -150f + k * 42f + g.camX * 0.5f, -3f, -175f - (k * 37 % 40))
                Matrix.scaleM(model, 0, 46f + (k * 13 % 17), 15f + (k * 11 % 9), 26f)
                tint(0.5f, 0.68f, 0.4f)
                drawMesh(hill)
            }
        }
        for (s in city) {
            if (g.camY > s.h + 75f) continue
            val bx = s.x + g.camX * 0.3f
            var y = 0f
            var w = s.w
            var d = s.d
            val shares = when (s.tiers) { 1 -> floatArrayOf(1f); 2 -> floatArrayOf(0.78f, 0.22f); else -> floatArrayOf(0.68f, 0.2f, 0.12f) }
            for (share in shares) {
                val h = s.h * share
                bind(if (night) nightTowerTex[s.style] else dayTowerTex[s.style])
                tint(s.tint[0], s.tint[1], s.tint[2])
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, bx, y, s.z)
                Matrix.scaleM(model, 0, w, h, d)
                uvScale(kotlin.math.round(w / 3f), max(1f, kotlin.math.round(h / 9f)))
                drawMesh(cube)
                y += h
                // Helle Dachkante mit Aufbau
                bind(miscTex)
                uvScale(1f, 1f)
                tint(s.tint[0] * 1.08f, s.tint[1] * 1.06f, s.tint[2] * 1.04f)
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, bx, y - 0.1f, s.z)
                Matrix.scaleM(model, 0, w * 1.06f, 0.7f, d * 1.06f)
                drawMesh(metalCube)
                w *= 0.72f
                d *= 0.72f
            }
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, bx, y, s.z)
            if (s.top == 1) Matrix.scaleM(model, 0, 0.5f, s.h * 0.2f, 0.5f) else Matrix.scaleM(model, 0, w * 0.6f, 1.7f, d * 0.6f)
            drawMesh(metalCube)
        }
        uvScale(1f, 1f)
        tint(1f, 1f, 1f)
        if (g.camY < 150f) {
            bind(grassTex)
            uvScale(60f, 60f)
            Matrix.setIdentityM(model, 0)
            drawMesh(ground)
            uvScale(1f, 1f)
        }
    }

    /** Alles, was Schatten wirft: Wohnviertel, Turm, Dach, Kranblock und Truemmer. */
    private fun drawSolids(g: Game) {
        val viewBottom = g.camY - 10f
        if (g.camY < if (depthPass) 22f else 80f) {
            Matrix.setIdentityM(model, 0)
            for (t in town) {
                if (depthPass && !t.shadow) continue
                bind(if (t.houses) houseTex else miscTex)
                tint(t.r, t.g, t.b)
                drawMesh(t.mesh)
            }
            bind(miscTex)
            tint(0.86f, 0.82f, 0.77f)
            drawMesh(foundation)
            tint(1f, 1f, 1f)
        }

        // Turm
        for (i in g.floors.indices) {
            val y = g.floorY(i)
            if (y < viewBottom - 2f || y > g.camY + 14f) continue
            val f = g.floors[i]
            bind(kindTex[f.kind.ordinal])
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, g.floorX(i), y, 0f)
            Matrix.rotateM(model, 0, Math.toDegrees(g.floorTilt(i).toDouble()).toFloat(), 0f, 0f, 1f)
            if (f.squash > 0f) {
                val s = 1f - 0.12f * f.squash * sin(f.squash * PI.toFloat())
                Matrix.scaleM(model, 0, 1f + (1f - s) * 0.5f, s, 1f + (1f - s) * 0.5f)
            }
            drawMesh(meshOf(f.kind, f.style))
        }

        if (!g.roofY.isNaN() && g.floors.isNotEmpty()) {
            bind(miscTex)
            val kind = g.floors.last().kind
            val tilt = Math.toDegrees(g.floorTilt(g.floors.size - 1).toDouble()).toFloat()
            for (p in roofs[kind to (g.roof == Roof.SPECIAL)].orEmpty()) {
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, g.floorX(g.floors.size - 1), g.roofY, 0f)
                Matrix.rotateM(model, 0, tilt, 0f, 0f, 1f)
                if (p.spin != 0f) {
                    Matrix.translateM(model, 0, p.pivot[0], p.pivot[1], p.pivot[2])
                    Matrix.rotateM(model, 0, (g.time * p.spin) % 360f, 0f, 0f, 1f)
                }
                tint(p.r, p.g, p.b)
                setUnlit(p.unlit)
                drawMesh(p.mesh)
            }
            tint(1f, 1f, 1f)
            setUnlit(0f)
        }

        // Haengender oder fallender Block mit Seilen
        if (g.hasBlock) {
            bind(kindTex[g.blockKind.ordinal])
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, g.bx, g.by, 0f)
            Matrix.rotateM(model, 0, Math.toDegrees(g.brot.toDouble()).toFloat(), 0f, 0f, 1f)
            drawMesh(meshOf(g.blockKind, g.blockStyle))
            if (g.phase != Game.Phase.FALLING) drawRope(g)
        }

        for (d in g.debris) {
            bind(kindTex[d.kind.ordinal])
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, d.x, d.y + 0.5f, 0f)
            Matrix.rotateM(model, 0, Math.toDegrees(d.rot.toDouble()).toFloat(), 0f, 0f, 1f)
            Matrix.translateM(model, 0, 0f, -0.5f, 0f)
            drawMesh(meshOf(d.kind, d.style))
        }
    }


    /** Seil, gelber Block, Haken und vier Tragseile zu den Ecken des Hausblocks. */
    private fun drawRope(g: Game) {
        bind(miscTex)
        val c = cos(g.brot)
        val sn = sin(g.brot)
        fun at(x: Float, y: Float, z: Float) = floatArrayOf(g.bx + c * x - sn * y, g.by + sn * x + c * y, z)
        val apex = at(0f, 1.95f, 0f)
        tint(0.62f, 0.47f, 0.34f)
        for (x in listOf(-0.95f, 0.95f)) for (z in listOf(-0.95f, 0.95f)) segment(at(x, 1.02f, z), apex, 0.05f)
        segment(at(0f, 2.45f, 0f), floatArrayOf(g.pivotX, g.pivotY, 0f), 0.065f)
        tint(0.4f, 0.4f, 0.44f)
        for (x in listOf(-0.95f, 0.95f)) for (z in listOf(-0.95f, 0.95f)) segment(at(x, 0.98f, z), at(x * 0.97f, 1.1f, z * 0.97f), 0.12f)
        segment(at(0f, 1.86f, 0f), at(0f, 2.14f, 0f), 0.11f)
        tint(0.98f, 0.72f, 0.24f)
        segment(at(0f, 2.12f, 0f), at(0f, 2.47f, 0f), 0.36f)
        tint(1f, 1f, 1f)
    }

    /** Vierkantstab zwischen zwei Punkten. */
    private fun segment(a: FloatArray, b: FloatArray, w: Float) {
        val dx = b[0] - a[0]
        val dy = b[1] - a[1]
        val dz = b[2] - a[2]
        // Querachsen senkrecht zur Richtung; die Stabachse ist die y-Achse des Wuerfels
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        val ux = norm(floatArrayOf(dy, -dx, 0f))
        val d = floatArrayOf(dx / len, dy / len, dz / len)
        val uz = floatArrayOf(ux[1] * d[2] - ux[2] * d[1], ux[2] * d[0] - ux[0] * d[2], ux[0] * d[1] - ux[1] * d[0])
        for (k in 0..2) {
            model[k] = ux[k] * w
            model[8 + k] = uz[k] * w
        }
        model[4] = dx; model[5] = dy; model[6] = dz
        model[12] = a[0]; model[13] = a[1]; model[14] = a[2]
        model[3] = 0f; model[7] = 0f; model[11] = 0f; model[15] = 1f
        drawMesh(metalCube)
    }

    private fun drawSprites(g: Game, fogColor: FloatArray) {
        sprite.use()
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glUniformMatrix4fv(sprite.u("uVp"), 1, false, vp, 0)
        GLES30.glUniform3f(sprite.u("uRight"), right[0], right[1], right[2])
        GLES30.glUniform3f(sprite.u("uUp"), up[0], up[1], up[2])
        GLES30.glUniform3f(sprite.u("uFogColor"), fogColor[0], fogColor[1], fogColor[2])
        GLES30.glUniform3f(sprite.u("uEye"), eye[0], eye[1], eye[2])
        GLES30.glUniform2f(sprite.u("uFog"), 24f, 130f)
        GLES30.glUniform1i(sprite.u("uTex"), 0)
        bind(spriteTex)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)

        val top = g.camY + 12f
        val bottom = g.camY - 12f
        val cloudAlpha = (if (night) 0.35f else 1f) * (1f - spaceK)
        bind(cloudTex)
        for (c in clouds) {
            if (c.y < bottom - 5f || c.y > top + 5f) continue
            var x = c.x + (g.time * c.speed) % 60f
            if (x > 30f) x -= 60f
            cloudSprite(c.cell, x + g.camX * 0.4f, c.y, c.z, c.size, cloudAlpha)
        }
        bind(spriteTex)
        // Heissluftballon und Voegel als Leben im Himmel
        val bx = ((g.time * 0.6f) % 70f) - 35f
        spr(Art.SPRITE_BALLOON, bx + g.camX * 0.5f, 34f + sin(g.time * 0.3f) * 1.5f, -18f, 3.2f, 3.2f, 0f, if (night) 0.5f else 1f)
        spr(Art.SPRITE_BALLOON, -bx * 0.8f + g.camX * 0.5f, 120f, -22f, 3.2f, 3.2f, 0f, if (night) 0.5f else 1f)
        if (spaceK > 0f) {
            for (o in space) {
                if (o[1] < bottom - 8f || o[1] > top + 8f) continue
                val drift = sin(g.time * 0.2f + o[1]) * 0.6f
                spr(o[4].toInt(), o[0] + drift + g.camX * 0.6f, o[1], o[2], o[3], o[3], g.time * o[5], spaceK)
            }
        }
        if (!night && g.camY < 50f) for (k in 0 until 3) {
            val t = g.time * 1.6f + k * 1.7f
            val x = ((t * 1.3f) % 40f) - 20f + g.camX
            spr(Art.SPRITE_BIRD, x, 12f + k * 2.5f + sin(t * 3f) * 0.3f, -8f, 0.9f, 0.6f + 0.2f * sin(t * 12f), 0f, 0.9f)
        }

        if (g.camY - 10f < 20f) {
            // Arbeiter und Pylonen auf dem Grundstueck
            spr(Art.SPRITE_WORKER, -2.5f, 0.66f, 3.1f, 1.05f, 1.05f, sin(g.time * 3f) * 0.05f, 1f)
            spr(Art.SPRITE_WORKER + 1, 2.7f, 0.66f, 2.7f, 1.05f, 1.05f, sin(g.time * 2.6f + 1f) * 0.05f, 1f)
            spr(Art.SPRITE_CONE, -1.3f, 0.4f, 3.4f, 0.55f, 0.55f, 0f, 1f)
            spr(Art.SPRITE_CONE, 1.4f, 0.4f, 3.5f, 0.55f, 0.55f, 0f, 1f)
        }
        for (p in g.paras) {
            val sway = sin(g.time * 2.4f + p.z * 3f) * 0.15f
            spr(Art.SPRITE_PARA + p.variant, p.x, p.y, p.z, 1.15f, 1.15f, sway, 1f)
        }
        for (f in g.fx) {
            val k = f.age / f.life
            when (f.type) {
                0 -> spr(Art.SPRITE_PUFF, f.x, f.y, f.z, f.size * (1f + k), f.size * (1f + k), f.rot, (1f - k) * 0.9f)
                1 -> spr(Art.SPRITE_STAR, f.x, f.y, f.z, f.size, f.size, f.rot, if (k < 0.7f) 1f else (1f - k) / 0.3f)
                3, 4, 5, 6 -> {
                    val c = CONFETTI[f.type - 3]
                    // Die Breite aendert sich beim Trudeln
                    val turn = 0.35f + 0.65f * abs(sin(f.rot * 1.7f))
                    spr(Art.SPRITE_CONFETTI, f.x, f.y, f.z, f.size * turn, f.size, f.rot, if (k < 0.7f) 1f else (1f - k) / 0.3f, c[0], c[1], c[2])
                }
                7 -> {
                    spr(Art.SPRITE_GLOW, f.x, f.y, f.z, f.size * (0.6f + k * 0.6f), f.size * (0.6f + k * 0.6f), 0f, (1f - k) * 0.75f, 1f, 0.86f, 0.5f)
                    spr(Art.SPRITE_SPARKLE, f.x, f.y, f.z, f.size * (0.5f + k), f.size * (0.5f + k), 0.5f + k * 0.4f, (1f - k) * 0.5f, 1f, 0.93f, 0.7f)
                }
                else -> spr(Art.SPRITE_SPARKLE, f.x, f.y, f.z, f.size * (0.6f + k), f.size * (0.6f + k), 0f, 1f - k)
            }
        }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    // ------------------------------------------------------------ Sonne und Linsenreflex

    /** 1 = freie Sicht auf die Sonne, 0 = Turm oder Kranblock stehen davor. */
    private fun sunVisible(g: Game): Float {
        var v = 1f
        fun cover(x: Float, y: Float) {
            val p = floatArrayOf(x, y, 0f, 1f)
            val q = FloatArray(4)
            Matrix.multiplyMV(q, 0, vp, 0, p, 0)
            if (q[3] <= 0f) return
            val dx = (q[0] / q[3] - sun[0]) / 0.5f
            val dy = (q[1] / q[3] - sun[1]) / 0.16f
            v = min(v, (sqrt(dx * dx + dy * dy) - 0.6f).coerceIn(0f, 1f))
        }
        if (g.hasBlock) cover(g.bx, g.by + 0.5f)
        for (i in max(0, g.floors.size - 4) until g.floors.size) cover(g.floorX(i), g.floorY(i) + 0.5f)
        return v
    }

    /** Sprites direkt in Bildschirmkoordinaten (-1..1), Licht wird addiert. */
    private fun beginScreen(aspect: Float) {
        sprite.use()
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        GLES30.glUniformMatrix4fv(sprite.u("uVp"), 1, false, identity, 0)
        GLES30.glUniform3f(sprite.u("uRight"), 1f, 0f, 0f)
        GLES30.glUniform3f(sprite.u("uUp"), 0f, aspect, 0f)
        GLES30.glUniform3f(sprite.u("uEye"), 0f, 0f, 0f)
        GLES30.glUniform2f(sprite.u("uFog"), 1000f, 2000f)
        GLES30.glUniform1i(sprite.u("uTex"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        bind(spriteTex)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
    }

    private fun endScreen() {
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawSun(aspect: Float) {
        beginScreen(aspect)
        spr(Art.SPRITE_GLOW, sun[0], sun[1], 0f, 1.5f, 1.5f, 0f, 0.35f, 1f, 0.9f, 0.6f)
        spr(Art.SPRITE_GLOW, sun[0], sun[1], 0f, 0.6f, 0.6f, 0f, 0.9f, 1f, 0.95f, 0.75f)
        endScreen()
    }

    /** Reflexe auf der Linie von der Sonne durch die Bildmitte. */
    private fun drawFlare(aspect: Float) {
        beginScreen(aspect)
        fun ghost(cell: Int, t: Float, size: Float, a: Float, r: Float, g: Float, b: Float) =
            spr(cell, sun[0] * (1f - t), sun[1] * (1f - t), 0f, size, size, 0f, a * flare, r, g, b)
        ghost(Art.SPRITE_GLOW, 0f, 1.1f, 0.22f, 1f, 0.9f, 0.65f)
        ghost(Art.SPRITE_RING, 0f, 0.9f, 0.12f, 1f, 0.8f, 0.5f)
        ghost(Art.SPRITE_DISC, 0.55f, 0.14f, 0.2f, 0.6f, 0.9f, 1f)
        ghost(Art.SPRITE_DISC, 0.8f, 0.26f, 0.11f, 1f, 0.8f, 0.5f)
        ghost(Art.SPRITE_DISC, 1.35f, 0.12f, 0.2f, 0.7f, 1f, 0.7f)
        ghost(Art.SPRITE_RING, 1.6f, 0.4f, 0.14f, 0.6f, 0.75f, 1f)
        ghost(Art.SPRITE_DISC, 1.85f, 0.2f, 0.12f, 1f, 0.6f, 0.8f)
        endScreen()
    }

    private fun spr(cell: Int, x: Float, y: Float, z: Float, w: Float, h: Float, rot: Float, a: Float, r: Float = 1f, g: Float = 1f, b: Float = 1f) {
        if (a <= 0f) return
        val uv = Art.spriteUv(cell)
        GLES30.glUniform4f(sprite.u("uRect"), uv[0], uv[1], uv[2], uv[3])
        GLES30.glUniform3f(sprite.u("uCenter"), x, y, z)
        GLES30.glUniform2f(sprite.u("uSize"), w, h)
        GLES30.glUniform1f(sprite.u("uRot"), rot)
        GLES30.glUniform4f(sprite.u("uTint"), r, g, b, a)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
    }

    private fun cloudSprite(cell: Int, x: Float, y: Float, z: Float, size: Float, a: Float) {
        if (a <= 0f) return
        val u = (cell % 2) * 0.5f
        val v = (cell / 2) * 0.5f
        GLES30.glUniform4f(sprite.u("uRect"), u + 0.002f, v + 0.002f, u + 0.498f, v + 0.498f)
        GLES30.glUniform3f(sprite.u("uCenter"), x, y, z)
        GLES30.glUniform2f(sprite.u("uSize"), size, size)
        GLES30.glUniform1f(sprite.u("uRot"), 0f)
        GLES30.glUniform4f(sprite.u("uTint"), 1f, 1f, 1f, a)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
    }

    private fun drawSky(top: FloatArray, bottom: FloatArray, g: Game, aspect: Float) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        sky.use()
        GLES30.glUniform3f(sky.u("uTop"), top[0], top[1], top[2])
        GLES30.glUniform3f(sky.u("uBottom"), bottom[0], bottom[1], bottom[2])
        GLES30.glUniform1f(sky.u("uStars"), max(if (night) 1f else 0f, spaceK))
        GLES30.glUniform1f(sky.u("uScroll"), g.camY * 0.01f)
        GLES30.glUniform2f(sky.u("uAspect"), aspect, 1f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    // ------------------------------------------------------------ Hilfen

    private fun drawMesh(mesh: Mesh) {
        GLES30.glUniformMatrix4fv((if (depthPass) depth else lit).u("uModel"), 1, false, model, 0)
        mesh.draw()
    }

    private fun bind(tex: Int) {
        if (!depthPass) GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
    }

    private fun tint(r: Float, g: Float, b: Float) {
        if (!depthPass) GLES30.glUniform4f(lit.u("uTint"), r, g, b, 1f)
    }

    private fun uvScale(u: Float, v: Float) {
        if (!depthPass) GLES30.glUniform2f(lit.u("uUvScale"), u, v)
    }

    private fun setUnlit(v: Float) {
        if (!depthPass) GLES30.glUniform1f(lit.u("uUnlit"), v)
    }

    private fun screenFrac(x: Float, y: Float): Float {
        val p = floatArrayOf(x, y, 0f, 1f)
        val r = FloatArray(4)
        Matrix.multiplyMV(r, 0, vp, 0, p, 0)
        if (abs(r[3]) < 1e-5f) return -1f
        val ndcY = r[1] / r[3]
        return (1f - (ndcY * 0.5f + 0.5f))
    }

    private fun mixc(a: FloatArray, b: FloatArray, t: Float) =
        floatArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)

    private fun norm(v: FloatArray): FloatArray {
        val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
    }

    private fun smooth(x: Float): Float {
        val t = min(1f, max(0f, x))
        return t * t * (3f - 2f * t)
    }

    /** Dauern Bilder im Schnitt laenger als 26 ms, entfallen die Schatten bis zum naechsten App-Start. */
    private fun watchSpeed(dt: Float) {
        if (!shadowsOn) return
        frames++
        // Die ersten Bilder enthalten das Laden, Aussetzer ueber 0,5 s zaehlen nicht
        if (frames < 40 || dt > 0.5f) return
        slow += (dt - slow) * 0.02f
        if (frames > 160 && slow > 0.026f) {
            shadowsOn = false
            android.util.Log.i("TowerGl", "Schatten aus: ${(slow * 1000).toInt()} ms je Bild")
        }
    }

    private var frames = 0
    private var slow = 0.016f

    private companion object {
        @Volatile var shadowsOn = true
        val CONFETTI = listOf(
            floatArrayOf(0.95f, 0.42f, 0.36f), floatArrayOf(1f, 0.78f, 0.3f), floatArrayOf(0.4f, 0.72f, 0.9f), floatArrayOf(0.55f, 0.8f, 0.45f),
        )
    }
}
