package de.tonyapps.towerbloxx.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import de.tonyapps.towerbloxx.R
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
    private val art: (Int) -> android.graphics.Bitmap,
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
    private var figureTex = 0
    private var earthTex = 0
    private var movesTex = 0
    private var planetTex = 0
    private var galaxyTex = 0
    private var skyline = emptyList<SkyPart>()
    private var wheel = emptyList<SkyPart>()
    private lateinit var wheelStand: Mesh
    private lateinit var blades: Mesh
    private lateinit var car: Pair<Mesh, Mesh>
    private lateinit var boat: Pair<Mesh, Mesh>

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
    private val dayTowerTex = IntArray(Skyline.STYLES)
    private val nightTowerTex = IntArray(Skyline.STYLES)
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

    private class Cloud(val x: Float, val y: Float, val z: Float, val size: Float, val cell: Int, val speed: Float)

    /** Auto auf einer Strasse: [alongX] faehrt quer, sonst in die Tiefe. */
    private class Car(val alongX: Boolean, val lane: Float, val speed: Float, val phase: Float, val color: Int, val bus: Boolean)

    private val clouds = ArrayList<Cloud>()
    private val cars = ArrayList<Car>()
    private val directors = List(games.size) { SkyDirector((System.nanoTime() + it * 977L).toInt()) }
    private var current = 0
    private val skyTime = FloatArray(games.size)

    init {
        val rnd = Random(2024)
        var y = 17f
        while (y < 112f) {
            val z = -14f - rnd.nextFloat() * 30f
            clouds += Cloud((rnd.nextFloat() - 0.5f) * 44f, y, z, 11f + rnd.nextFloat() * 10f, rnd.nextInt(4), 0.08f + rnd.nextFloat() * 0.18f)
            // Zwischen Stadt und Weltraum liegt eine dichte Wolkendecke
            y += if (y in 60f..88f) 1.5f + rnd.nextFloat() * 1.8f else 4.2f + rnd.nextFloat() * 6f
        }
        clouds.sortBy { it.z }
        for (j in -3..0) for (dir in listOf(-1f, 1f)) if (j == 0 || dir > 0) repeat(1) {
            cars += Car(true, j * 14.4f - 7.2f + 14.4f + dir * 0.8f, dir * (1.5f + rnd.nextFloat() * 0.9f), it * 58f + rnd.nextFloat() * 40f, rnd.nextInt(CARS.size), rnd.nextFloat() < 0.15f)
        }
        for (i in -2..1) for (dir in listOf(-1f, 1f)) if ((i + (if (dir > 0) 1 else 0)) % 2 == 0) {
            cars += Car(false, i * 14.4f + 7.2f + dir * 0.8f, -dir * (1.5f + rnd.nextFloat() * 0.9f), rnd.nextFloat() * 80f, rnd.nextInt(CARS.size), false)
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
        skyline = Skyline.build()
        wheel = Skyline.wheel()
        wheelStand = Skyline.wheelStand()
        blades = Skyline.blades()
        car = Skyline.car()
        boat = Skyline.boat()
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
        for (k in 0 until Skyline.STYLES) dayTowerTex[k] = Tex.upload(Art.skyscraper(false, k), repeat = true)
        for (k in 0 until Skyline.STYLES) nightTowerTex[k] = Tex.upload(Art.skyscraper(true, k), repeat = true)
        houseTex = Tex.upload(Art.houses())
        cloudTex = Tex.upload(art(R.drawable.puffs))
        figureTex = Tex.upload(art(R.drawable.figures))
        earthTex = Tex.upload(art(R.drawable.earth))
        movesTex = Tex.upload(art(R.drawable.moves))
        planetTex = Tex.upload(art(R.drawable.planets))
        galaxyTex = Tex.upload(art(R.drawable.galaxy))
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
        current = index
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

        val altitude = smooth(g.camY / 80f)
        // Ueber der Wolkendecke geht es in den Weltraum
        spaceK = smooth((g.camY - SkyLife.SPACE_START) / (SkyLife.SPACE_FULL - SkyLife.SPACE_START))
        var skyTop: FloatArray
        var skyBottom: FloatArray
        if (night) {
            skyTop = floatArrayOf(0.02f, 0.03f, 0.1f)
            skyBottom = mixc(floatArrayOf(0.16f, 0.17f, 0.36f), floatArrayOf(0.06f, 0.08f, 0.22f), altitude)
        } else {
            skyTop = mixc(floatArrayOf(0.48f, 0.69f, 0.9f), floatArrayOf(0.2f, 0.42f, 0.82f), altitude)
            skyBottom = mixc(floatArrayOf(1f, 0.92f, 0.8f), floatArrayOf(1f, 0.82f, 0.76f), altitude)
        }
        skyTop = mixc(skyTop, floatArrayOf(0.03f, 0.03f, 0.13f), spaceK)
        skyBottom = mixc(skyBottom, floatArrayOf(0.13f, 0.09f, 0.3f), spaceK)
        val fogColor = mixc(skyBottom, skyTop, if (night) 0.25f else 0.18f)
        // Ferne Haeuser verblassen ins Blaeuliche statt ins Beige, so bleiben ihre Farben klar
        val haze = if (night) fogColor else mixc(fogColor, floatArrayOf(0.78f, 0.86f, 0.96f), 0.55f * (1f - spaceK))
        drawSky(skyTop, skyBottom, g, aspect)
        sun[0] = 0.66f - (ang - 0.34f) * 1.6f
        sun[1] = 0.46f + 0.1f * sin(g.camY * 0.02f)
        // Unten verdeckt die Skyline die Sonne, der Reflex kommt erst mit der Hoehe
        val sunTarget = if (night) 0f else sunVisible(g) * (1f - 0.5f * spaceK) * smooth((g.camY - 18f) / 30f) * (1f - smooth((g.camY - 130f) / 90f))
        flares[index] += (sunTarget - flares[index]) * min(1f, step * 6f)
        flare = flares[index]
        if (!night) drawSun(aspect, 1f - smooth((g.camY - 130f) / 170f))
        if (spaceK > 0.9f) drawGalaxy(g, aspect)
        if (g.camY > 78f) drawEarth(g, aspect)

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
        GLES30.glUniform3f(lit.u("uFogColor"), haze[0], haze[1], haze[2])
        GLES30.glUniform3f(lit.u("uEye"), eye[0], eye[1], eye[2])
        GLES30.glUniform2f(lit.u("uFog"), 42f, 260f - 170f * spaceK)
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

        drawSprites(g, fogColor, halfTan * aspect)
        if (flare > 0.01f) drawFlare(aspect)

        // Bildschirmhoehe der Marken fuers HUD
        val marks = g.markers.map { (_, floors) -> screenFrac(g.camX, Game.BASE_TOP + floors * Game.H) }
        return ViewInfo(marks)
    }

    /** Huegel, Skyline und Wiese: weit weg, ohne Schattenwurf. */
    private fun drawBackdrop(g: Game) {
        if (g.camY > 96f) return
        // Die Ferne zieht etwas mit, wenn der Turm zur Seite waechst
        val px = g.camX * 0.3f
        fun place(x: Float, y: Float, z: Float) {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, x + px, y, z)
        }
        place(0f, 0f, 0f)
        for (p in skyline) {
            bind(if (p.style < 0) miscTex else if (night) nightTowerTex[p.style] else dayTowerTex[p.style])
            tint(p.r, p.g, p.b)
            drawMesh(p.mesh)
        }
        bind(miscTex)
        // Riesenrad am Flussufer
        val wx = -88f * 0.354f + 9f
        tint(0.5f, 0.56f, 0.66f)
        place(wx, 9.2f, -83f)
        drawMesh(wheelStand)
        for (p in wheel) {
            place(wx, 9.2f, -83f)
            Matrix.rotateM(model, 0, (g.time * 5f) % 360f, 0f, 0f, 1f)
            tint(p.r, p.g, p.b)
            drawMesh(p.mesh)
        }
        // Windraeder auf den Huegeln
        tint(0.97f, 0.97f, 0.96f)
        for (k in 0 until 6) {
            val x = -112f + k * 22f
            val z = -160f - (k * 7 % 11)
            val top = 24f + (k * 5 % 7)
            place(x, 0f, z)
            Matrix.scaleM(model, 0, 0.7f, top, 0.7f)
            drawMesh(metalCube)
            place(x, top, z + 0.8f)
            Matrix.rotateM(model, 0, (g.time * 45f + k * 50f) % 360f, 0f, 0f, 1f)
            drawMesh(blades)
        }
        // Segelboote
        for (k in 0 until 4) {
            val dir = if (k % 2 == 0) 1f else -1f
            val x = ((g.time * 0.5f + k * 23f) % 90f - 45f) * dir - 25f
            for (part in 0..1) {
                place(x, 0.05f + sin(g.time + k) * 0.05f, -68f - k * 2.8f)
                Matrix.scaleM(model, 0, 1.2f * dir, 1.2f, 1.2f * dir)
                if (part == 0) tint(if (k % 2 == 0) 0.9f else 0.3f, 0.4f, if (k % 2 == 0) 0.34f else 0.7f) else tint(1f, 0.98f, 0.94f)
                drawMesh(if (part == 0) boat.first else boat.second)
            }
        }
        tint(1f, 1f, 1f)
        bind(grassTex)
        uvScale(60f, 60f)
        Matrix.setIdentityM(model, 0)
        drawMesh(ground)
        uvScale(1f, 1f)
    }

    private fun drawCars(g: Game) {
        for (c in cars) {
            val span = if (c.alongX) 116f else 84f
            var t = (g.time * c.speed + c.phase) % span
            if (t < 0) t += span
            val x = if (c.alongX) t - 58f else c.lane
            val z = if (c.alongX) c.lane else t - 64f
            // Im Schattenbild zaehlt nur die Umgebung des Turms
            if (depthPass && (abs(x) > 15f || abs(z) > 15f)) continue
            for (part in 0..1) {
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, x, 0.04f, z)
                val angle = if (c.alongX) (if (c.speed > 0) 0f else 180f) else if (c.speed > 0) -90f else 90f
                Matrix.rotateM(model, 0, angle, 0f, 1f, 0f)
                if (c.bus) Matrix.scaleM(model, 0, 1.9f, 1.7f, 1.3f) else Matrix.scaleM(model, 0, 1.15f, 1.1f, 1.15f)
                val col = CARS[c.color]
                if (part == 0) tint(col[0], col[1], col[2]) else tint(0.24f, 0.29f, 0.36f)
                drawMesh(if (part == 0) car.first else car.second)
            }
        }
        tint(1f, 1f, 1f)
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
            if (g.camY < 55f) drawCars(g)
            Matrix.setIdentityM(model, 0)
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

    private fun drawSprites(g: Game, fogColor: FloatArray, slope: Float) {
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
        GLES30.glUniform2f(sprite.u("uFog"), 30f, 150f)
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
        fun cloudLayer(z0: Float, z1: Float) {
            bind(cloudTex)
            for (c in clouds) {
                if (c.z < z0 || c.z >= z1 || c.y < bottom - 12f || c.y > top + 5f) continue
                var x = c.x + (g.time * c.speed) % 60f
                if (x > 30f) x -= 60f
                cloudSprite(c.cell, x + c.z * 0.354f + g.camX * 0.4f, c.y, c.z, c.size, cloudAlpha)
            }
        }
        directors[current].update((g.time - skyTime[current]).coerceIn(0f, 0.1f), g.floors.size, g.camY, eye[2], slope)
        skyTime[current] = g.time
        drawPlanets(g, slope)
        cloudLayer(-100f, -26f)
        drawFlyers(g, slope, -100f, -18f)
        cloudLayer(-26f, 0f)
        drawFlyers(g, slope, -18f, 0f)
        if (g.camY < 24f) drawPeople(g)
        drawJumpers(g)
        // Wolken ganz vorn rahmen das Bild unten ein
        if (!night && slope < 0.35f) {
            bind(cloudTex)
            val z = 2.5f
            val half = (eye[2] - z) * slope
            for (k in 0 until 9) {
                val y = 27f + k * 8f
                if (y < g.camY - 9f || y > g.camY + 9f) continue
                val side = if (k % 2 == 0) -1f else 1f
                cloudSprite(k % 4, g.camX + z * 0.354f + side * (half + 1.35f + 0.2f * sin(g.time * 0.3f + k)), y, z, 4.4f, 0.95f * cloudAlpha)
            }
        }
        bind(spriteTex)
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

    /** Passanten, Hund und Bauarbeiter rund um das Grundstueck. */
    private fun drawPeople(g: Game) {
        val t = g.time
        val c = if (night) 0.62f else 1f
        val blue = if (night) 0.85f else 1f
        bind(movesTex)
        for (k in 0 until 5) {
            val dir = if (k % 2 == 0) 1f else -1f
            val speed = 0.42f + (k % 3) * 0.07f
            val way = t * speed + k * 6.1f
            val x = ((way % 22f) - 11f) * dir
            val z = when (k % 4) { 0 -> -5f; 1 -> -9.2f; 2 -> 5f; else -> -9.5f }
            // Strassen werden nicht zu Fuss ueberquert: am Rand umblenden
            val a = ((5.6f - abs(x)) / 0.8f).coerceIn(0f, 1f)
            if (a <= 0f) continue
            // Das Bild folgt der zurueckgelegten Strecke, so rutschen die Fuesse nicht
            val cycle = way / 0.56f
            val step = ((cycle % 1f) * 6f).toInt().coerceIn(0, 5)
            val size = 0.88f
            val bounce = 0.018f * abs(cos(cycle * 2f * PI.toFloat()))
            move(Fig.WALKER + (k % 3) * 6 + step, x, 0.1f + size * 0.417f + bounce, z, size * dir, size, 0f, a, c, c, blue)
            if (k == 2 || k == 1) {
                val trot = ((way / 0.22f % 1f) * 4f).toInt().coerceIn(0, 3)
                move(Fig.DOG + trot, x + dir * 0.6f, 0.265f, z, 0.4f * dir, 0.4f, 0f, a, c, c, blue)
            }
        }
        for (k in 0..1) {
            // Hin und her ueber drei Bilder, dazwischen ein Blinzeln
            val beat = ((t * (if (k == 0) 5.5f else 3.2f)).toInt() % 4).let { if (it == 3) 1 else it }
            val frame = if ((t + k * 1.3f) % 3.6f < 0.13f) 3 else beat
            val breathe = 1f + 0.012f * sin(t * 2.4f + k)
            val h = 1.06f * breathe
            move(Fig.WORKER + k * 4 + frame, if (k == 0) -2.4f else 2.6f, 0.14f + h * 0.417f, if (k == 0) 3.1f else 2.8f, if (k == 0) 1.06f else -1.06f, h, 0f, 1f, c, c, blue)
        }
        bind(figureTex)
        fig(Fig.CONE, -1.35f, 0.32f, 3.5f, 0.42f, 0.42f, 0f, 1f, c, c, blue)
        fig(Fig.CONE, 1.4f, 0.32f, 3.6f, 0.42f, 0.42f, 0f, 1f, c, c, blue)
    }

    /**
     * Neue Einwohner: Schirm und Figur pendeln um den Schirmscheitel, die Figur schwingt leicht nach.
     * Nach der Landung faellt der Schirm zusammen, die Figur huepft vor Freude und geht ins Haus.
     */
    private fun drawJumpers(g: Game) {
        val full = 1.6f
        val person = 0.92f
        for (p in g.paras) {
            val px = p.x
            val py = p.y + 0.25f
            val frame = ((g.time * 4.5f + p.phase * 3f).toInt() % 4)
            if (p.landed < 0f) {
                val swing = sin(g.time * 1.9f + p.phase) * 0.17f
                val lag = sin(g.time * 1.9f + p.phase - 0.55f) * 0.24f
                val top = py + 0.62f
                val breathe = 1f + 0.025f * sin(g.time * 3.1f + p.phase)
                bind(figureTex)
                fig(Fig.CANOPY + p.variant, px + 0.62f * sin(swing), top - 0.62f * cos(swing), p.z, full * breathe, full * (2f - breathe), swing, 1f)
                bind(movesTex)
                move(Fig.JUMPER + p.variant * 4 + frame, px + 1.02f * sin(swing) + 0.06f * sin(lag), top - 1.02f * cos(swing), p.z + 0.01f, person, person, lag, 1f)
            } else {
                val t = p.landed
                val feet = py - 0.4f - person * 0.417f
                val fold = (t / 0.55f).coerceIn(0f, 1f)
                if (fold < 1f) {
                    bind(figureTex)
                    fig(Fig.CANOPY + p.variant, px + fold * 0.55f, py - fold * 0.75f, p.z - 0.02f, full * (1f + fold * 0.15f), full * (1f - 0.75f * fold), -fold * 0.5f, 1f - fold * fold)
                }
                // In die Knie beim Aufsetzen, dann zwei Freudenspruenge
                val squash = if (t < 0.18f) 1f - 0.22f * sin(t / 0.18f * PI.toFloat()) else 1f
                val hop = if (t > 0.18f) abs(sin((t - 0.18f) / 0.4f * PI.toFloat())) else 0f
                val leave = smooth((t - (Game.PARA_CHEER - 0.25f)) / 0.25f)
                val h = person * squash * (1f + 0.07f * hop) * (1f - leave)
                val w = person * (2f - squash) * (1f - 0.05f * hop) * (1f - leave)
                bind(movesTex)
                move(Fig.JUMPER + p.variant * 4 + (if (hop > 0.5f) 1 else 0), px, feet + 0.24f * hop * (1f - leave) + h * 0.417f, p.z, w, h, 0f, 1f)
            }
        }
    }

    /** Mond und Planeten ziehen nacheinander langsam vorbei, immer neben dem Turm. */
    private fun drawPlanets(g: Game, slope: Float) {
        if (spaceK < 0.5f) return
        val z = -62f
        val depth = eye[2] - z
        val half = depth * min(slope, 0.5f)
        for (p in SkyLife.PLANETS) {
            val rel = (p.floor - g.camY) / 15f
            if (abs(rel) > 2.1f) continue
            val size = p.size * if (slope > 0.35f) 0.85f else 1f
            val x = p.side * half * 0.5f + z * 0.354f + g.camX * 0.6f
            val y = g.camY + 2.6f - depth * 0.2f + depth * 0.466f * (0.18f + rel * 0.72f)
            if (p.cell < 0) { bind(figureTex); fig(Fig.MOON, x, y, z, size, size, 0f, spaceK) }
            else { bind(planetTex); rect(Fig.planet(p.cell), x, y, z, size, size, sin(g.time * 0.05f) * 0.06f, spaceK, 1f, 1f, 1f) }
        }
    }

    /** Was die Himmelsregie gerade auftreten laesst, siehe SkyDirector. */
    private fun drawFlyers(g: Game, slope: Float, z0: Float, z1: Float) {
        for (f in directors[current].crafts()) {
            if (f.z < z0 || f.z >= z1) continue
            val a = SkyDirector.fade(f) * if (f.space) smooth((spaceK - 0.45f) / 0.35f) else 1f - smooth((spaceK - 0.55f) / 0.35f)
            if (a <= 0f) continue
            val y = SkyDirector.lift(f, g.time)
            val x = f.x + f.z * 0.354f + g.camX * 0.6f
            val right = f.vx >= 0f
            // Nachts liegen Ballons und Flugzeuge im Dunkeln
            val c = if (night && !f.space) 0.6f else 1f
            val blue = if (night && !f.space) 0.82f else 1f
            val isUfo = f.cell == Fig.UFO || f.cell == Fig.UFO + 1
            if (isUfo || f.cell == Fig.AIRLINER || f.cell == Fig.JET) {
                bind(spriteTex)
                if (isUfo) {
                    val pulse = 0.4f + 0.2f * sin(g.time * 4f + f.phase)
                    if (f.cell == Fig.UFO) spr(Art.SPRITE_GLOW, x, y - f.size * 0.5f, f.z, f.size * 0.62f, f.size * 1.5f, 0f, pulse * a, 0.55f, 1f, 0.5f)
                    else spr(Art.SPRITE_GLOW, x, y - f.size * 0.5f, f.z, f.size * 0.62f, f.size * 1.5f, 0f, pulse * a, 1f, 0.5f, 0.85f)
                } else {
                    // Kondensstreifen
                    val l = f.size * 2.6f
                    spr(Art.SPRITE_GLOW, x - (if (right) 1f else -1f) * (f.size * 0.42f + l * 0.4f), y, f.z, l, f.size * 0.13f, 0f, 0.65f * a)
                }
            }
            if (f.cell == Fig.GULL) {
                // Ein paar Fluegelschlaege, dann Gleiten
                val flap = if (sin(g.time * 0.9f + f.phase) > -0.1f) ((g.time * 9f).toInt() % 4) else 2
                bind(movesTex)
                move(Fig.WINGS + flap, x, y, f.z, if (right) f.size else -f.size, f.size, sin(g.time * 1.4f + f.phase) * 0.08f, a, c, c, blue)
                continue
            }
            bind(figureTex)
            val tilt = when {
                f.turn != 0f -> g.time * f.turn + f.phase
                isUfo -> sin(g.time * 1.3f + f.phase) * 0.14f
                f.cell in Fig.BALLOON..Fig.BALLOON + 2 || f.cell == Fig.KITE || f.cell == Fig.WEATHER -> sin(g.time * 0.8f + f.phase) * 0.05f
                else -> 0f
            }
            // Symmetrisches wird nicht gespiegelt, sonst springt die Beleuchtung
            val flip = !right && f.cell in FLIPPED
            fig(f.cell, x, y, f.z, if (flip) -f.size else f.size, f.size, tilt, a, c, c, blue)
        }
    }

    private fun move(cell: Int, x: Float, y: Float, z: Float, w: Float, h: Float, rot: Float, a: Float, r: Float = 1f, g: Float = 1f, b: Float = 1f) =
        rect(Fig.move(cell), x, y, z, w, h, rot, a, r, g, b)

    private fun fig(cell: Int, x: Float, y: Float, z: Float, w: Float, h: Float, rot: Float, a: Float, r: Float = 1f, g: Float = 1f, b: Float = 1f) =
        rect(Fig.uv(cell), x, y, z, w, h, rot, a, r, g, b)

    /** Die Erde steigt hinter der Wolkendecke auf und wird mit der Hoehe kleiner. */
    private fun drawEarth(g: Game, aspect: Float) {
        val a = smooth((g.camY - 80f) / 18f)
        // Auf der Reise nach draussen schrumpft die Erde zum Punkt
        val k = smooth((g.camY - 92f) / 68f)
        val out = 1f - smooth((g.camY - 158f) / 14f)
        if (out <= 0f) return
        beginScreen(aspect)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        bind(earthTex)
        val size = (5.2f + (0.42f - 5.2f) * k) * if (aspect > 0.8f) 0.6f else 1f
        val top = -0.42f + 0.22f * k
        val uv = floatArrayOf(0f, 0f, 1f, 1f)
        rect(uv, -0.1f - 0.6f * k, top - size * 0.45f * aspect, 0f, size, size, g.time * 0.004f, a * out, 1f, 1f, 1f)
        endScreen()
    }

    /** Die Milchstrasse: schraeg gesehene Spirale, die sich langsam dreht. */
    private fun drawGalaxy(g: Game, aspect: Float) {
        val a = smooth((g.camY - SkyLife.GALAXY + 12f) / 26f)
        if (a <= 0f) return
        beginScreen(aspect)
        bind(galaxyTex)
        // Gekippte Achsen: erst dreht sich die Scheibe, dann wird sie gestaucht und geneigt
        val tilt = 0.42f
        GLES30.glUniform3f(sprite.u("uRight"), cos(tilt), sin(tilt) * aspect, 0f)
        GLES30.glUniform3f(sprite.u("uUp"), -sin(tilt), cos(tilt) * aspect, 0f)
        val size = (3.1f - 0.5f * smooth((g.camY - SkyLife.GALAXY) / 120f)) * if (aspect > 0.8f) 0.75f else 1f
        rect(floatArrayOf(0f, 0f, 1f, 1f), 0.05f, 0.2f, 0f, size, size * 0.6f, g.time * 0.018f, a, 1.1f, 1.05f, 1.1f)
        endScreen()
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

    /** [near] 1 = wie von der Erde aus; weiter draussen wird sie zum Stern unter vielen. */
    private fun drawSun(aspect: Float, near: Float) {
        val s = 0.12f + 0.88f * near
        val a = 0.25f + 0.75f * near
        beginScreen(aspect)
        spr(Art.SPRITE_GLOW, sun[0], sun[1], 0f, 1.5f * s, 1.5f * s, 0f, 0.35f * a, 1f, 0.9f, 0.6f)
        spr(Art.SPRITE_GLOW, sun[0], sun[1], 0f, 0.6f * s, 0.6f * s, 0f, 0.9f * a, 1f, 0.95f, 0.75f)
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
        rect(Art.spriteUv(cell), x, y, z, w, h, rot, a, r, g, b)
    }

    private fun rect(uv: FloatArray, x: Float, y: Float, z: Float, w: Float, h: Float, rot: Float, a: Float, r: Float, g: Float, b: Float) {
        if (a <= 0f) return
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
        GLES30.glUniform1f(sky.u("uSpace"), spaceK)
        GLES30.glUniform1f(sky.u("uTime"), g.time)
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
        val FLIPPED = setOf(Fig.AIRLINER, Fig.BIPLANE, Fig.HELICOPTER, Fig.BLIMP, Fig.SHUTTLE, Fig.JET)
        val CARS = listOf(
            floatArrayOf(0.92f, 0.36f, 0.3f), floatArrayOf(0.98f, 0.76f, 0.26f), floatArrayOf(0.32f, 0.6f, 0.86f),
            floatArrayOf(0.96f, 0.95f, 0.93f), floatArrayOf(0.36f, 0.68f, 0.58f), floatArrayOf(0.95f, 0.56f, 0.3f),
        )
        val CONFETTI = listOf(
            floatArrayOf(0.95f, 0.42f, 0.36f), floatArrayOf(1f, 0.78f, 0.3f), floatArrayOf(0.4f, 0.72f, 0.9f), floatArrayOf(0.55f, 0.8f, 0.45f),
        )
    }
}
