package de.tonyapps.towerbloxx.gl

import de.tonyapps.towerbloxx.game.Kind
import kotlin.math.cos
import kotlin.math.sin

/** Ein Dachteil: Form, Farbe und bei Bedarf eine Drehung um die z-Achse durch [pivot]. */
class RoofPart(
    val mesh: Mesh, val r: Float, val g: Float, val b: Float,
    val spin: Float = 0f, val pivot: FloatArray = floatArrayOf(0f, 0f, 0f), val unlit: Float = 0f,
)

/** Daecher je Haustyp: normale und Spezialdaecher. Alle nutzen den Misc-Atlas und werden eingefaerbt. */
object Roofs {
    private val M = Art.UV_METAL
    private val C = Art.UV_CONCRETE

    private fun mesh(f: MeshBuilder.() -> Unit) = MeshBuilder().apply(f).build()

    private fun base() = RoofPart(mesh { box(-1.15f, -0.02f, -1.15f, 1.15f, 0.1f, 1.15f, C) }, 1f, 0.98f, 0.92f)

    /** Vierseitiges Dach mit gerader Oberkante; Radien als halbe Seitenlaengen. */
    private fun MeshBuilder.hip(bottom: Float, top: Float, y0: Float, y1: Float, uv: Uv) {
        val q = 1.41421f
        lathe(listOf(bottom * q to y0, top * q to y1), 4, uv, smooth = false, turn = (Math.PI / 4).toFloat())
    }

    fun normal(kind: Kind): List<RoofPart> = when (kind) {
        // Blaues Walmdach mit Gauben
        Kind.BLUE -> listOf(
            base(),
            RoofPart(mesh { hip(1.12f, 0.45f, 0.1f, 0.75f, M); box(-0.45f, 0.72f, -0.45f, 0.45f, 0.8f, 0.45f, M) }, 0.25f, 0.45f, 0.75f),
            RoofPart(mesh {
                box(-0.28f, 0.12f, 0.5f, 0.28f, 0.55f, 1.02f, M); box(0.5f, 0.12f, -0.28f, 1.02f, 0.55f, 0.28f, M)
            }, 0.95f, 0.97f, 1f),
            RoofPart(mesh { box(-0.18f, 0.2f, 1.02f, 0.18f, 0.45f, 1.04f, M); box(1.02f, 0.2f, -0.18f, 1.04f, 0.45f, 0.18f, M) }, 0.3f, 0.75f, 1f),
            RoofPart(mesh {
                box(-0.34f, 0.55f, 0.48f, 0.34f, 0.61f, 1.08f, M); box(0.48f, 0.55f, -0.34f, 1.08f, 0.61f, 0.34f, M)
            }, 0.2f, 0.36f, 0.62f),
        )
        // Ziegeldach mit zwei Schornsteinen
        Kind.RED -> listOf(
            base(),
            RoofPart(mesh { hip(1.14f, 0.12f, 0.1f, 1f, Art.UV_ROOF) }, 1f, 1f, 1f),
            RoofPart(mesh { box(0.4f, 0.3f, -0.5f, 0.66f, 1.2f, -0.24f, C); box(-0.66f, 0.3f, -0.5f, -0.4f, 1.1f, -0.24f, C) }, 0.95f, 0.62f, 0.5f),
            RoofPart(mesh { box(0.36f, 1.2f, -0.54f, 0.7f, 1.27f, -0.2f, C); box(-0.7f, 1.1f, -0.54f, -0.36f, 1.17f, -0.2f, C) }, 1f, 0.95f, 0.85f),
        )
        // Flachdach mit Technik und Antenne
        Kind.GREEN -> listOf(
            base(),
            RoofPart(mesh { box(-0.7f, 0.1f, -0.6f, 0.2f, 0.6f, 0.2f, M) }, 0.6f, 0.85f, 0.62f),
            RoofPart(mesh {
                lathe(listOf(0.24f to 0.1f, 0.24f to 0.42f, 0f to 0.42f), 14, M, 0.62f, 0.45f)
                lathe(listOf(0.24f to 0.1f, 0.24f to 0.42f, 0f to 0.42f), 14, M, 0.0f, 0.65f)
            }, 0.85f, 0.88f, 0.92f),
            RoofPart(mesh {
                box(0.6f, 0.1f, -0.64f, 0.66f, 1.5f, -0.58f, M); box(0.43f, 1.1f, -0.63f, 0.83f, 1.14f, -0.59f, M); box(0.5f, 1.3f, -0.63f, 0.76f, 1.34f, -0.59f, M)
            }, 0.9f, 0.35f, 0.3f),
        )
        // Mansarddach mit Goldkante
        Kind.YELLOW -> listOf(
            base(),
            RoofPart(mesh { hip(1.1f, 0.8f, 0.1f, 0.75f, M); hip(0.8f, 0.15f, 0.82f, 1.1f, M) }, 0.5f, 0.3f, 0.36f),
            RoofPart(mesh {
                box(-0.84f, 0.75f, -0.84f, 0.84f, 0.83f, 0.84f, M)
                lathe(listOf(0.05f to 1.05f, 0.14f to 1.2f, 0.05f to 1.34f, 0f to 1.6f), 10, M)
            }, 1f, 0.82f, 0.3f),
        )
    }

    fun special(kind: Kind): List<RoofPart> = when (kind) {
        // Sternwarte: Kuppel mit Fernrohr
        Kind.BLUE -> listOf(
            base(),
            RoofPart(mesh { lathe(listOf(1f to 0.1f, 1f to 0.5f), 28, M) }, 0.95f, 0.97f, 1f),
            RoofPart(mesh { lathe(listOf(1.06f to 0.44f, 1.06f to 0.56f, 0.95f to 0.56f), 28, M) }, 1f, 0.78f, 0.25f),
            RoofPart(mesh { lathe(dome(0.95f, 0.56f, 8), 28, M) }, 0.3f, 0.6f, 0.95f),
            RoofPart(mesh { tube(0.1f, 1.0f, 0.2f, 0.75f, 1.75f, 0.85f, 0.2f, M) }, 0.93f, 0.95f, 0.98f),
            RoofPart(mesh { tube(0.7f, 1.69f, 0.8f, 0.82f, 1.84f, 0.92f, 0.25f, M) }, 1f, 0.78f, 0.25f),
        )
        // Windmuehle mit drehenden Fluegeln
        Kind.RED -> listOf(
            base(),
            RoofPart(mesh { lathe(listOf(0.8f to 0.1f, 0.52f to 1.35f), 8, M, smooth = false) }, 1f, 0.95f, 0.85f),
            RoofPart(mesh { lathe(listOf(0.92f to 0.5f, 0.92f to 0.58f, 0.6f to 0.58f), 8, M, smooth = false) }, 0.62f, 0.4f, 0.26f),
            RoofPart(mesh { lathe(listOf(0.64f to 1.33f, 0.3f to 1.75f, 0f to 1.85f), 16, M) }, 0.85f, 0.28f, 0.2f),
            RoofPart(mesh { tube(0f, 1.45f, 0.3f, 0f, 1.45f, 0.95f, 0.07f, M) }, 0.4f, 0.28f, 0.2f),
            RoofPart(mesh { sails() }, 1f, 1f, 1f, spin = 70f, pivot = floatArrayOf(0f, 1.45f, 0.9f)),
        )
        // Dachgarten mit Glashaus und Baeumen
        Kind.GREEN -> listOf(
            base(),
            RoofPart(mesh { box(-1f, 0.1f, -1f, 1f, 0.16f, 1f, M) }, 0.45f, 0.78f, 0.35f),
            RoofPart(mesh {
                for (t in trees) lathe(listOf(0.05f to 0.16f, 0.05f to 0.4f), 6, M, t[0], t[1])
                box(-0.85f, 0.16f, 0.7f, -0.2f, 0.28f, 0.92f, M)
            }, 0.5f, 0.33f, 0.2f),
            RoofPart(mesh {
                for (t in trees) { val h = t[2]; lathe(listOf(0.02f to 0.34f, 0.26f to 0.44f, 0.29f to 0.4f + h * 0.4f, 0.18f to 0.4f + h * 0.75f, 0f to 0.4f + h), 12, M, t[0], t[1]) }
            }, 0.25f, 0.68f, 0.28f),
            RoofPart(mesh { box(-0.75f, 0.16f, -0.8f, 0.35f, 0.75f, 0.25f, M); lathe(listOf(0.55f * 1.414f to 0.75f, 0f to 1.2f), 4, M, -0.2f, -0.275f, smooth = false, turn = (Math.PI / 4).toFloat()) }, 0.62f, 0.95f, 1f, unlit = 0.35f),
            RoofPart(mesh {
                for (x in listOf(-0.78f, -0.42f, -0.06f, 0.3f)) { box(x, 0.16f, 0.22f, x + 0.07f, 0.78f, 0.29f, M) }
                for (z in listOf(-0.82f, -0.48f, -0.12f)) box(0.32f, 0.16f, z, 0.39f, 0.78f, z + 0.07f, M)
                box(-0.8f, 0.73f, 0.2f, 0.41f, 0.81f, 0.31f, M); box(0.3f, 0.73f, -0.84f, 0.41f, 0.81f, 0.31f, M)
            }, 1f, 1f, 1f),
        )
        // Krone mit Spitzen, Juwelen und rotem Samt
        Kind.YELLOW -> listOf(
            base(),
            RoofPart(mesh { lathe(listOf(0.98f to 0.1f, 1.04f to 0.18f, 0.98f to 0.28f, 1f to 0.62f), 32, M) }, 1f, 0.8f, 0.25f),
            RoofPart(mesh { lathe(listOf(0.96f to 0.6f, 0.9f to 0.95f, 0.6f to 1.2f, 0f to 1.28f), 28, M) }, 0.78f, 0.14f, 0.24f),
            RoofPart(mesh {
                for (k in 0 until 8) {
                    val a = k * Math.PI.toFloat() / 4
                    lathe(listOf(0.22f to 0.6f, 0.07f to 1.25f, 0f to 1.27f), 8, M, 0.95f * sin(a), 0.95f * cos(a))
                }
            }, 1f, 0.84f, 0.32f),
            RoofPart(mesh {
                for (k in 0 until 8) {
                    val a = k * Math.PI.toFloat() / 4
                    ball(0.95f * sin(a), 1.33f, 0.95f * cos(a), 0.11f)
                }
                ball(0f, 1.42f, 0f, 0.2f)
            }, 1f, 0.97f, 0.85f),
            RoofPart(mesh {
                for (k in 0 until 8) {
                    val a = (k + 0.5f) * Math.PI.toFloat() / 4
                    ball(1.0f * sin(a), 0.42f, 1.0f * cos(a), 0.1f)
                }
            }, 0.2f, 0.75f, 0.95f, unlit = 0.3f),
        )
    }

    private val trees = listOf(
        floatArrayOf(0.7f, 0.7f, 0.8f), floatArrayOf(0.75f, -0.15f, 0.65f), floatArrayOf(0.2f, 0.72f, 0.55f), floatArrayOf(0.72f, -0.75f, 0.9f),
    )

    private fun dome(r: Float, y: Float, n: Int) = List(n + 1) {
        val a = (Math.PI / 2 * it / n).toFloat()
        (if (it == n) 0f else r * cos(a)) to y + r * sin(a)
    }

    private fun MeshBuilder.ball(x: Float, y: Float, z: Float, r: Float) =
        lathe(List(7) { val a = (Math.PI * it / 6 - Math.PI / 2).toFloat(); (if (it == 0 || it == 6) 0f else r * cos(a)) to y + r * sin(a) }, 10, M, x, z)

    /** Vierkantrohr zwischen zwei Punkten, [w] halbe Dicke. */
    private fun MeshBuilder.tube(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, w: Float, uv: Uv) {
        val d = unit(floatArrayOf(x1 - x0, y1 - y0, z1 - z0))
        val help = if (kotlin.math.abs(d[1]) < 0.9f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
        val s = unit(cross(help, d))
        val u = cross(d, s)
        val n = 10
        fun ring(x: Float, y: Float, z: Float, k: Int): FloatArray {
            val a = (2 * Math.PI * k / n).toFloat()
            val c = cos(a) * w; val e = sin(a) * w
            return floatArrayOf(x + s[0] * c + u[0] * e, y + s[1] * c + u[1] * e, z + s[2] * c + u[2] * e)
        }
        for (k in 0 until n) {
            val a = (2 * Math.PI * (k + 0.5) / n).toFloat()
            val nn = floatArrayOf(s[0] * cos(a) + u[0] * sin(a), s[1] * cos(a) + u[1] * sin(a), s[2] * cos(a) + u[2] * sin(a))
            quad(ring(x0, y0, z0, k), ring(x0, y0, z0, k + 1), ring(x1, y1, z1, k + 1), ring(x1, y1, z1, k), nn, uv)
            tri(floatArrayOf(x1, y1, z1), ring(x1, y1, z1, k), ring(x1, y1, z1, k + 1), floatArrayOf(uv.u0, uv.v0), floatArrayOf(uv.u1, uv.v0), floatArrayOf(uv.u0, uv.v1))
        }
    }

    /** Vier Gitterfluegel um den Ursprung. */
    private fun MeshBuilder.sails() {
        for (k in 0 until 4) {
            val a = k * Math.PI.toFloat() / 2 + 0.3f
            val c = cos(a); val s = sin(a)
            fun p(x: Float, y: Float, z: Float) = floatArrayOf(x * c - y * s, x * s + y * c, z)
            fun slab(x0: Float, y0: Float, x1: Float, y1: Float, z: Float) {
                quad(p(x0, y0, z), p(x1, y0, z), p(x1, y1, z), p(x0, y1, z), floatArrayOf(0f, 0f, 1f), M)
                quad(p(x1, y0, z - 0.04f), p(x0, y0, z - 0.04f), p(x0, y1, z - 0.04f), p(x1, y1, z - 0.04f), floatArrayOf(0f, 0f, -1f), M)
            }
            slab(-0.035f, 0f, 0.035f, 1.15f, 0.05f)
            slab(0.3f, 0.3f, 0.34f, 1.15f, 0.05f)
            for (j in 0..5) { val y = 0.3f + j * 0.162f; slab(0.03f, y, 0.34f, y + 0.04f, 0.05f) }
        }
    }

    private fun cross(a: FloatArray, b: FloatArray) =
        floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

    private fun unit(v: FloatArray): FloatArray {
        val l = kotlin.math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
    }
}
