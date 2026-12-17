package de.tonyapps.towerbloxx.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import de.tonyapps.towerbloxx.game.Kind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Alle Texturen werden zur Laufzeit gezeichnet: keine fremden Grafiken, scharf auf jeder Aufloesung.
 * Stil: Cartoon mit weichen Verlaeufen, dunklen Konturen und Glanzlichtern.
 */
object Art {
    // ------------------------------------------------------------ Farben

    fun mix(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        return Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * u).toInt(),
            (Color.red(a) + (Color.red(b) - Color.red(a)) * u).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * u).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * u).toInt(),
        )
    }

    fun alpha(c: Int, a: Float): Int = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))
    private fun light(c: Int, t: Float) = mix(c, Color.WHITE, t)
    private fun dark(c: Int, t: Float) = mix(c, Color.BLACK, t)

    private const val OUTLINE = 0xFF5A463C.toInt()

    class Palette(
        val wall: Int, val wallDark: Int, val trim: Int, val trimDark: Int,
        val frame: Int, val glassTop: Int, val glassBottom: Int, val accent: Int,
    )

    fun palette(kind: Kind) = when (kind) {
        Kind.BLUE -> Palette(
            0xFF4C8FC6.toInt(), 0xFF37709F.toInt(), TRIM, TRIM_DARK,
            FRAME, 0xFF7FA6BE.toInt(), 0xFF3F6079.toInt(), 0xFFD9523F.toInt(),
        )
        Kind.RED -> Palette(
            0xFFE0603F.toInt(), 0xFFB84A30.toInt(), TRIM, TRIM_DARK,
            FRAME, 0xFF7FA6BE.toInt(), 0xFF3F6079.toInt(), 0xFFD9523F.toInt(),
        )
        Kind.GREEN -> Palette(
            0xFF3FA08F.toInt(), 0xFF2E7C70.toInt(), TRIM, TRIM_DARK,
            FRAME, 0xFF7FA6BE.toInt(), 0xFF3F6079.toInt(), 0xFFF0A23C.toInt(),
        )
        Kind.YELLOW -> Palette(
            0xFFF0A540.toInt(), 0xFFCF822A.toInt(), TRIM, TRIM_DARK,
            FRAME, 0xFF7FA6BE.toInt(), 0xFF3F6079.toInt(), 0xFFD9523F.toInt(),
        )
    }

    private const val TRIM = 0xFFEDE3D4.toInt()
    private const val TRIM_DARK = 0xFFC8BBA8.toInt()
    private const val FRAME = 0xFFF1E9DC.toInt()

    /** Sanfte Kante statt dicker Comic-Kontur. */
    private fun soft(w: Float) = stroke(alpha(OUTLINE, 0.32f), w * 0.5f)

    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun fill(color: Int) = paint().apply { this.color = color; style = Paint.Style.FILL }

    private fun stroke(color: Int, w: Float) = paint().apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = w
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private fun vGrad(y0: Float, y1: Float, c0: Int, c1: Int) = paint().apply {
        shader = LinearGradient(0f, y0, 0f, y1, c0, c1, Shader.TileMode.CLAMP)
    }

    private fun hGrad(x0: Float, x1: Float, c0: Int, c1: Int) = paint().apply {
        shader = LinearGradient(x0, 0f, x1, 0f, c0, c1, Shader.TileMode.CLAMP)
    }

    // ------------------------------------------------------------ Gebaeudeatlas

    /**
     * Atlas 1024 x 2560: zwei Wohnfassaden, Glas-Loft, Eingang, darunter Dachflaeche,
     * Gesims, Eisen, Terrakotta und Laub.
     */
    const val ATLAS_W = 1024
    const val ATLAS_H = 2560
    private fun face(i: Int) = Uv.px(0, i * 512, 1024, (i + 1) * 512, ATLAS_W, ATLAS_H)
    val UV_FACES = List(4) { face(it) }
    val UV_TOP = Uv.px(0, 2048, 512, 2560, ATLAS_W, ATLAS_H)
    val UV_STONE = Uv.px(512, 2048, 768, 2560, ATLAS_W, ATLAS_H)
    val UV_IRON = Uv.px(768, 2048, 896, 2304, ATLAS_W, ATLAS_H, 12)
    val UV_TERRA = Uv.px(896, 2048, 1024, 2304, ATLAS_W, ATLAS_H, 12)
    val UV_PLANT = Uv.px(768, 2304, 1024, 2560, ATLAS_W, ATLAS_H, 12)

    /** Mitte der drei Fensterachsen in Pixeln. */
    val BAYS = floatArrayOf(222f, 512f, 802f)
    const val WIN_W = 148f
    const val WIN_TOP = 128f
    const val WIN_BOTTOM = 366f

    fun blockAtlas(kind: Kind): Bitmap {
        val bmp = Bitmap.createBitmap(ATLAS_W, ATLAS_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = palette(kind)
        val rnd = Random(kind.ordinal * 31 + 7)
        for (i in 0..3) {
            c.save(); c.translate(0f, i * 512f); c.clipRect(0, 0, 1024, 512); facade(c, p, kind, rnd, i); c.restore()
        }
        c.save(); c.translate(0f, 2048f); c.clipRect(0, 0, 512, 512); roofDeck(c, p, rnd); c.restore()
        c.save(); c.translate(512f, 2048f); c.clipRect(0, 0, 256, 512); cornice(c, rnd); c.restore()
        c.drawRect(768f, 2048f, 896f, 2304f, vGrad(2048f, 2304f, 0xFF66625F.toInt(), 0xFF4C4947.toInt()))
        c.drawRect(896f, 2048f, 1024f, 2304f, vGrad(2048f, 2304f, 0xFFC0764C.toInt(), 0xFF99562F.toInt()))
        c.save(); c.translate(768f, 2304f); c.clipRect(0, 0, 256, 256)
        c.drawRect(0f, 0f, 256f, 256f, vGrad(0f, 256f, 0xFFA2CF5C.toInt(), 0xFF4F8F38.toInt()))
        repeat(70) {
            c.drawCircle(rnd.nextFloat() * 256f, rnd.nextFloat() * 256f, 6f + rnd.nextFloat() * 10f, fill(alpha(if (rnd.nextBoolean()) 0xFFC7E57E.toInt() else 0xFF3F7F32.toInt(), 0.35f)))
        }
        c.restore()
        return bmp
    }

    /** 0: Balkontuer, Fenster, Blumenfenster. 1: drei Fenster. 2: Glas-Loft. 3: Eingang mit Schaufenstern. */
    private fun facade(c: Canvas, p: Palette, kind: Kind, rnd: Random, style: Int) {
        val w = 1024f
        val h = 512f
        wall(c, p, rnd, bricks = style == 1 && (kind == Kind.RED || kind == Kind.YELLOW))
        // Ecksteine
        for (left in listOf(true, false)) quoins(c, if (left) 0f else w - 74f, left)
        when (style) {
            0 -> {
                balconyDoor(c, p, BAYS[0])
                window(c, BAYS[1], WIN_W, WIN_TOP, WIN_BOTTOM, lit = true, rnd)
                window(c, BAYS[2], WIN_W, WIN_TOP, WIN_BOTTOM, lit = false, rnd)
            }
            1 -> {
                window(c, BAYS[0], WIN_W, WIN_TOP, WIN_BOTTOM, lit = kind == Kind.RED || kind == Kind.GREEN, rnd)
                window(c, BAYS[1], WIN_W, WIN_TOP, WIN_BOTTOM, lit = false, rnd)
                window(c, BAYS[2], WIN_W, WIN_TOP, WIN_BOTTOM, lit = kind == Kind.BLUE || kind == Kind.YELLOW, rnd)
            }
            2 -> loft(c, p, rnd)
            else -> {
                window(c, 218f, 196f, 150f, 400f, lit = false, rnd)
                window(c, 806f, 196f, 150f, 400f, lit = true, rnd)
                entrance(c, p)
            }
        }
        // Gesims oben, Sockel unten, weiche Abschattung an den Raendern
        c.drawRect(0f, 0f, w, 34f, vGrad(0f, 34f, light(TRIM, 0.35f), TRIM))
        c.drawRect(0f, 30f, w, 34f, fill(TRIM_DARK))
        c.drawRect(0f, 34f, w, 84f, vGrad(34f, 84f, alpha(0xFF4A2A1C.toInt(), 0.34f), alpha(0xFF4A2A1C.toInt(), 0f)))
        c.drawRect(0f, 470f, w, h, vGrad(470f, h, TRIM, TRIM_DARK))
        c.drawRect(0f, 466f, w, 470f, fill(alpha(0xFF4A2A1C.toInt(), 0.22f)))
    }

    private fun wall(c: Canvas, p: Palette, rnd: Random, bricks: Boolean) {
        val base = if (bricks) mix(p.wall, 0xFF9C5A40.toInt(), 0.5f) else p.wall
        c.drawRect(0f, 0f, 1024f, 512f, vGrad(0f, 512f, light(base, 0.06f), mix(base, p.wallDark, 0.35f)))
        // Grosse weiche Flecken: gemalter Putz statt glatter Flaeche
        repeat(26) {
            val x = rnd.nextFloat() * 1024f
            val y = rnd.nextFloat() * 512f
            val r = 50f + rnd.nextFloat() * 110f
            val col = if (rnd.nextBoolean()) light(base, 0.25f) else p.wallDark
            c.drawCircle(x, y, r, paint().apply { shader = RadialGradient(x, y, r, alpha(col, 0.16f), alpha(col, 0f), Shader.TileMode.CLAMP) })
        }
        fun brick(x: Float, y: Float) {
            val b = RectF(x + 2f, y + 2f, x + 54f, y + 22f)
            val tone = mix(base, if (rnd.nextBoolean()) p.wallDark else light(base, 0.4f), 0.12f + rnd.nextFloat() * 0.3f)
            c.drawRoundRect(b, 4f, 4f, fill(tone))
            c.drawRect(b.left + 2f, b.bottom - 3f, b.right - 2f, b.bottom, fill(alpha(0xFF4A2A1C.toInt(), 0.16f)))
        }
        if (bricks) {
            var row = 0
            var y = 34f
            while (y < 470f) {
                var x = if (row % 2 == 0) 0f else -28f
                while (x < 1024f) { brick(x, y); x += 56f }
                y += 24f
                row++
            }
        } else {
            // Einzelne Ziegelgruppen schauen aus dem Putz
            for ((gx, gy) in listOf(350f to 240f, 640f to 396f, 654f to 120f, 366f to 420f)) {
                val ox = gx + rnd.nextFloat() * 20f
                brick(ox, gy); brick(ox + 28f, gy + 24f); if (rnd.nextBoolean()) brick(ox - 26f, gy + 24f)
            }
        }
    }

    private fun quoins(c: Canvas, x: Float, left: Boolean) {
        c.drawRect(if (left) x else x - 8f, 34f, if (left) x + 82f else x + 74f, 470f, fill(alpha(0xFF4A2A1C.toInt(), 0.16f)))
        var y = 34f
        var i = 0
        while (y < 470f) {
            val r = RectF(x, y, x + 74f, y + 72.6f)
            c.drawRect(r, vGrad(r.top, r.bottom, light(TRIM, if (i % 2 == 0) 0.25f else 0.1f), mix(TRIM, TRIM_DARK, 0.45f)))
            c.drawRect(r.left, r.bottom - 4f, r.right, r.bottom, fill(alpha(0xFF6A5442.toInt(), 0.3f)))
            y += 72.6f
            i++
        }
    }

    /** Farbe mit leicht reduzierter Deckkraft: der Shader laesst diese Stellen leuchten. */
    private fun glowPaint(y0: Float, y1: Float, c0: Int, c1: Int) = vGrad(y0, y1, alpha(c0, 0.9f), alpha(c1, 0.9f)).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC)
    }

    private fun pane(c: Canvas, r: RectF, lit: Boolean) {
        if (lit) {
            c.drawRect(r, glowPaint(r.top, r.bottom, 0xFFFFE6A6.toInt(), 0xFFF2B45E.toInt()))
            c.drawCircle(r.centerX(), r.top + r.height() * 0.35f, r.width() * 0.4f, paint().apply {
                shader = RadialGradient(r.centerX(), r.top + r.height() * 0.35f, r.width() * 0.4f, alpha(0xFFFFF8DC.toInt(), 0.8f), alpha(0xFFFFF8DC.toInt(), 0f), Shader.TileMode.CLAMP)
            })
        } else {
            c.drawRect(r, vGrad(r.top, r.bottom, 0xFF7CA3BA.toInt(), 0xFF3D5D75.toInt()))
        }
        // Schraeger Glanz
        c.save()
        c.clipRect(r)
        val g = Path().apply {
            moveTo(r.left + r.width() * 0.1f, r.bottom); lineTo(r.left + r.width() * 0.42f, r.bottom)
            lineTo(r.right, r.top + r.height() * 0.1f); lineTo(r.right, r.top); lineTo(r.right - r.width() * 0.25f, r.top); close()
        }
        c.drawPath(g, fill(alpha(Color.WHITE, if (lit) 0.14f else 0.2f)))
        c.drawRect(r.left, r.top, r.right, r.top + 26f, vGrad(r.top, r.top + 26f, alpha(0xFF2A1A20.toInt(), 0.38f), alpha(0xFF2A1A20.toInt(), 0f)))
        c.drawRect(r.left, r.top, r.left + 12f, r.bottom, hGrad(r.left, r.left + 12f, alpha(0xFF2A1A20.toInt(), 0.28f), alpha(0xFF2A1A20.toInt(), 0f)))
        c.restore()
    }

    private fun frameShadow(c: Canvas, r: RectF) {
        for (k in 3 downTo 1) c.drawRoundRect(RectF(r.left + k * 2f, r.top + k * 5f, r.right + k * 5f, r.bottom + k * 5f), 8f, 8f, fill(alpha(0xFF4A2A1C.toInt(), 0.1f)))
    }

    /** Schlankes Fenster mit cremefarbenem Rahmen, Kreuzsprosse und Sims. */
    private fun window(c: Canvas, cx: Float, w: Float, top: Float, bottom: Float, lit: Boolean, rnd: Random) {
        val outer = RectF(cx - w / 2 - 22f, top - 26f, cx + w / 2 + 22f, bottom + 8f)
        frameShadow(c, outer)
        c.drawRoundRect(outer, 5f, 5f, vGrad(outer.top, outer.bottom, light(FRAME, 0.3f), mix(FRAME, TRIM_DARK, 0.4f)))
        val g = RectF(cx - w / 2, top, cx + w / 2, bottom)
        pane(c, g, lit)
        if (rnd.nextFloat() < 0.4f) {
            // Halb zugezogener Vorhang
            val cw = w * 0.24f
            for (l in listOf(g.left, g.right - cw)) c.drawRect(l, g.top, l + cw, g.bottom, vGrad(g.top, g.bottom, 0xFFF7E8D4.toInt(), 0xFFDDBB9A.toInt()))
        }
        val bar = fill(light(FRAME, 0.15f))
        c.drawRect(cx - 5f, top, cx + 5f, bottom, bar)
        val my = top + (bottom - top) * 0.46f
        c.drawRect(g.left, my, g.right, my + 11f, bar)
        c.drawRect(g.left, my + 11f, g.right, my + 17f, fill(alpha(0xFF2A1A20.toInt(), 0.22f)))
        c.drawRect(g, soft(5f))
        // Kopfleiste und Sims
        c.drawRect(outer.left - 6f, outer.top - 10f, outer.right + 6f, outer.top + 8f, vGrad(outer.top - 10f, outer.top + 8f, light(FRAME, 0.5f), TRIM))
        c.drawRect(outer.left - 10f, bottom + 6f, outer.right + 10f, bottom + 30f, vGrad(bottom + 6f, bottom + 30f, light(FRAME, 0.45f), TRIM_DARK))
        c.drawRect(outer.left - 6f, bottom + 30f, outer.right + 6f, bottom + 52f, vGrad(bottom + 30f, bottom + 52f, alpha(0xFF4A2A1C.toInt(), 0.3f), alpha(0xFF4A2A1C.toInt(), 0f)))
    }

    private fun balconyDoor(c: Canvas, p: Palette, cx: Float) {
        val w = 150f
        val outer = RectF(cx - w / 2 - 22f, 100f, cx + w / 2 + 22f, 470f)
        frameShadow(c, outer)
        c.drawRect(outer, vGrad(100f, 470f, light(FRAME, 0.3f), mix(FRAME, TRIM_DARK, 0.4f)))
        c.drawRect(cx - w / 2, 124f, cx + w / 2, 470f, vGrad(124f, 470f, 0xFFAA6C42.toInt(), 0xFF7E4A2A.toInt()))
        pane(c, RectF(cx - w / 2 + 24f, 148f, cx + w / 2 - 24f, 330f), lit = true)
        c.drawRect(cx - 4f, 148f, cx + 4f, 330f, fill(0xFF8A5230.toInt()))
        c.drawRect(cx - w / 2 + 24f, 356f, cx + w / 2 - 24f, 446f, fill(alpha(0xFF3A1E0E.toInt(), 0.25f)))
        c.drawCircle(cx + w / 2 - 14f, 342f, 7f, fill(0xFFF3CF7A.toInt()))
        c.drawRect(outer.left - 6f, 90f, outer.right + 6f, 108f, vGrad(90f, 108f, light(FRAME, 0.5f), TRIM))
    }

    /** Durchgehend verglastes Stockwerk: dunkle Profile, warmes Wohnzimmer dahinter. */
    private fun loft(c: Canvas, p: Palette, rnd: Random) {
        val l = 60f
        val r = 964f
        val t = 60f
        val b = 452f
        c.drawRect(l, t, r, b, glowPaint(t, b, 0xFFFFE2A8.toInt(), 0xFFEFAF62.toInt()))
        fun solid(x0: Float, y0: Float, x1: Float, y1: Float, col: Int, rad: Float = 8f) = c.drawRoundRect(RectF(x0, y0, x1, y1), rad, rad, fill(col))
        // Boden, Teppich, Bilder
        c.drawRect(l, 404f, r, b, vGrad(404f, b, 0xFFC98A52.toInt(), 0xFFA86C3C.toInt()))
        for ((x, col) in listOf(250f to 0xFF7FB0A0.toInt(), 620f to 0xFFE08A62.toInt())) { solid(x, 150f, x + 90f, 220f, 0xFFF6EBD8.toInt(), 3f); solid(x + 10f, 160f, x + 80f, 210f, col, 2f) }
        // Sofa, Tisch, Sessel
        solid(170f, 320f, 400f, 396f, 0xFFD98B5A.toInt(), 22f); solid(160f, 350f, 410f, 420f, 0xFFC77647.toInt(), 18f)
        solid(470f, 372f, 600f, 388f, 0xFF8A5A36.toInt(), 4f); solid(486f, 388f, 496f, 424f, 0xFF8A5A36.toInt(), 0f); solid(574f, 388f, 584f, 424f, 0xFF8A5A36.toInt(), 0f)
        solid(680f, 330f, 800f, 420f, 0xFF6C9AA6.toInt(), 22f)
        // Haengelampen
        for (x in listOf(330f, 535f, 745f)) {
            c.drawLine(x, t, x, 126f, stroke(0xFF6A4A36.toInt(), 4f))
            c.drawCircle(x, 150f, 70f, paint().apply { shader = RadialGradient(x, 150f, 70f, alpha(0xFFFFFBE6.toInt(), 0.9f), alpha(0xFFFFFBE6.toInt(), 0f), Shader.TileMode.CLAMP) })
            c.drawArc(RectF(x - 28f, 118f, x + 28f, 168f), 180f, 180f, true, fill(0xFFE9A24A.toInt()))
        }
        // Zimmerpflanzen
        for (x in listOf(112f, 640f, 900f)) {
            solid(x - 18f, 380f, x + 18f, 424f, 0xFFB86A40.toInt())
            repeat(9) {
                val a = PI * (0.1 + 0.8 * it / 8.0)
                c.drawLine(x, 384f, x + (70 * cos(a)).toFloat(), 384f - (110 * sin(a)).toFloat(), stroke(mix(0xFF4F9440.toInt(), 0xFF8CC657.toInt(), rnd.nextFloat()), 12f))
            }
        }
        // Spiegelung
        for (x in listOf(120f, 520f)) {
            val g = Path().apply { moveTo(x, b); lineTo(x + 120f, b); lineTo(x + 380f, t); lineTo(x + 260f, t); close() }
            c.drawPath(g, fill(alpha(Color.WHITE, 0.16f)))
        }
        c.drawRect(l, t, r, t + 40f, vGrad(t, t + 40f, alpha(0xFF2A1A20.toInt(), 0.35f), alpha(0xFF2A1A20.toInt(), 0f)))
        // Profile
        val iron = fill(0xFF55504D.toInt())
        for (k in 0..6) { val x = l + (r - l) * k / 6f; c.drawRect(x - 8f, t - 10f, x + 8f, b + 12f, iron) }
        for (y in listOf(t - 4f, 176f, b)) c.drawRect(l - 8f, y - 7f, r + 8f, y + 8f, iron)
    }

    private fun entrance(c: Canvas, p: Palette) {
        val cx = 512f
        val w = 190f
        val top = 150f
        val outer = RectF(cx - w / 2 - 26f, top - 26f, cx + w / 2 + 26f, 470f)
        frameShadow(c, outer)
        c.drawRect(outer, vGrad(outer.top, 470f, light(FRAME, 0.3f), TRIM_DARK))
        c.drawRect(cx - w / 2, top, cx + w / 2, 470f, vGrad(top, 470f, 0xFFA3633A.toInt(), 0xFF6E3F22.toInt()))
        pane(c, RectF(cx - w / 2 + 28f, 196f, cx + w / 2 - 28f, 320f), lit = true)
        c.drawRoundRect(RectF(cx - w / 2 + 28f, 346f, cx + w / 2 - 28f, 446f), 6f, 6f, fill(alpha(0xFF3A1E0E.toInt(), 0.28f)))
        c.drawCircle(cx + w / 2 - 15f, 334f, 9f, fill(0xFFF3CF7A.toInt()))
        // Gestreifte Markise, im Modell als Vorsprung
        var i = 0
        var x = cx - 190f
        while (x < cx + 190f) {
            c.drawRect(x, 92f, x + 38f, 176f, vGrad(92f, 176f, if (i % 2 == 0) light(p.accent, 0.12f) else Color.WHITE, if (i % 2 == 0) p.accent else 0xFFE9DCCB.toInt()))
            x += 38f
            i++
        }
        // Laterne
        for (lx in listOf(cx - 150f, cx + 150f)) {
            c.drawRoundRect(RectF(lx - 15f, 244f, lx + 15f, 292f), 5f, 5f, fill(0xFF4C4947.toInt()))
            c.drawRect(RectF(lx - 9f, 252f, lx + 9f, 286f), glowPaint(252f, 286f, 0xFFFFF0BE.toInt(), 0xFFFFD37A.toInt()))
        }
    }

    private fun roofDeck(c: Canvas, p: Palette, rnd: Random) {
        c.drawRect(0f, 0f, 512f, 512f, fill(0xFFB9AFA5.toInt()))
        repeat(60) {
            val x = rnd.nextFloat() * 512f
            val y = rnd.nextFloat() * 512f
            val r = 30f + rnd.nextFloat() * 60f
            val col = if (rnd.nextBoolean()) Color.WHITE else 0xFF7A6C62.toInt()
            c.drawCircle(x, y, r, paint().apply { shader = RadialGradient(x, y, r, alpha(col, 0.12f), alpha(col, 0f), Shader.TileMode.CLAMP) })
        }
        // Weicher Schatten der Bruestung
        for (k in 0 until 12) c.drawRect(k * 4f, k * 4f, 512f - k * 4f, 512f - k * 4f, stroke(alpha(0xFF4A3A30.toInt(), 0.2f * (1f - k / 12f)), 5f))
        // Oberlicht
        val o = RectF(176f, 176f, 336f, 336f)
        c.drawRoundRect(RectF(o.left + 10f, o.top + 12f, o.right + 12f, o.bottom + 14f), 10f, 10f, fill(alpha(0xFF4A3A30.toInt(), 0.25f)))
        c.drawRoundRect(o, 8f, 8f, vGrad(o.top, o.bottom, light(TRIM, 0.4f), TRIM_DARK))
        val g = RectF(o.left + 22f, o.top + 22f, o.right - 22f, o.bottom - 22f)
        c.drawRect(g, paint().apply { shader = LinearGradient(g.left, g.top, g.right, g.bottom, 0xFFA9E3E0.toInt(), 0xFF4E9DAE.toInt(), Shader.TileMode.CLAMP) })
        c.drawRect(254f, g.top, 259f, g.bottom, fill(TRIM))
        c.drawRect(g, soft(6f))
    }

    /** Heller Werkstein fuer Gesimse, Simse und Platten. */
    private fun cornice(c: Canvas, rnd: Random) {
        c.drawRect(0f, 0f, 256f, 512f, vGrad(0f, 512f, light(TRIM, 0.3f), mix(TRIM, TRIM_DARK, 0.55f)))
        repeat(24) {
            val x = rnd.nextFloat() * 256f
            val y = rnd.nextFloat() * 512f
            val r = 24f + rnd.nextFloat() * 50f
            val col = if (rnd.nextBoolean()) Color.WHITE else 0xFF9A8672.toInt()
            c.drawCircle(x, y, r, paint().apply { shader = RadialGradient(x, y, r, alpha(col, 0.14f), alpha(col, 0f), Shader.TileMode.CLAMP) })
        }
    }

    // ------------------------------------------------------------ Sonstiges

    /** 1024 x 1024: Dachziegel, Beton, Metall, Pflaster. */
    val UV_ROOF = Uv.px(0, 0, 512, 512, 1024, 1024)
    val UV_CONCRETE = Uv.px(512, 0, 1024, 512, 1024, 1024)
    val UV_METAL = Uv.px(0, 512, 512, 1024, 1024, 1024)
    val UV_PAVING = Uv.px(512, 512, 1024, 1024, 1024, 1024)

    fun miscAtlas(): Bitmap {
        val bmp = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(99)
        // Dachziegel
        c.drawRect(0f, 0f, 512f, 512f, fill(0xFF9C4630.toInt()))
        var row = 0
        var y = -20f
        while (y < 512f) {
            var x = if (row % 2 == 0) -32f else 0f
            while (x < 512f) {
                val t = RectF(x + 2f, y, x + 62f, y + 60f)
                val col = mix(0xFFDD6A44.toInt(), 0xFFB94F32.toInt(), rnd.nextFloat() * 0.7f)
                c.drawRoundRect(t, 28f, 28f, vGrad(t.top, t.bottom, light(col, 0.15f), dark(col, 0.2f)))
                c.drawRoundRect(t, 28f, 28f, stroke(alpha(0xFF6A2A1A.toInt(), 0.45f), 3f))
                x += 64f
            }
            y += 40f
            row++
        }
        // Beton
        c.drawRect(512f, 0f, 1024f, 512f, fill(0xFFBFC3C8.toInt()))
        repeat(1800) {
            c.drawCircle(512f + rnd.nextFloat() * 512f, rnd.nextFloat() * 512f, 1f + rnd.nextFloat() * 2.5f, fill(alpha(if (rnd.nextBoolean()) Color.BLACK else Color.WHITE, 0.1f)))
        }
        for (k in 0..4) {
            c.drawLine(512f + k * 128f, 0f, 512f + k * 128f, 512f, stroke(alpha(Color.BLACK, 0.18f), 4f))
            c.drawLine(512f, k * 128f, 1024f, k * 128f, stroke(alpha(Color.BLACK, 0.18f), 4f))
        }
        // Metall (wird eingefaerbt)
        c.drawRect(0f, 512f, 512f, 1024f, fill(0xFFE2E5EA.toInt()))
        repeat(160) {
            val x = rnd.nextFloat() * 512f
            c.drawLine(x, 512f, x, 1024f, stroke(alpha(if (rnd.nextBoolean()) Color.BLACK else Color.WHITE, 0.06f), 2f))
        }
        // Pflaster
        c.drawRect(512f, 512f, 1024f, 1024f, fill(0xFF9C968C.toInt()))
        for (r in 0 until 8) for (k in 0 until 8) {
            val off = if (r % 2 == 0) 0f else 32f
            val t = RectF(512f + k * 64f + off + 3f, 512f + r * 64f + 3f, 512f + k * 64f + off + 61f, 512f + r * 64f + 61f)
            c.drawRoundRect(t, 8f, 8f, fill(mix(0xFFE6DCC8.toInt(), 0xFFCFC3AD.toInt(), rnd.nextFloat())))
        }
        return bmp
    }

    /** Wiederholbarer Rasen. */
    fun grass(): Bitmap {
        val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(5)
        c.drawRect(0f, 0f, 512f, 512f, fill(0xFF8FB765.toInt()))
        repeat(2400) {
            val x = rnd.nextFloat() * 512f
            val y = rnd.nextFloat() * 512f
            val col = if (rnd.nextBoolean()) alpha(0xFF6C9A48.toInt(), 0.4f) else alpha(0xFFB2D081.toInt(), 0.4f)
            for (ox in listOf(-512f, 0f, 512f)) for (oy in listOf(-512f, 0f, 512f)) {
                c.drawLine(x + ox, y + oy, x + ox + rnd.nextFloat() * 4f - 2f, y + oy - 6f - rnd.nextFloat() * 6f, stroke(col, 2.5f))
            }
        }
        return bmp
    }

    /** Wiederholbare Hochhausfassade, 4 x 8 Felder. style: 0 senkrechte Rippen, 1 Fensterbaender, 2 Lochfenster. Wird eingefaerbt. */
    fun skyscraper(night: Boolean, style: Int): Bitmap {
        val bmp = Bitmap.createBitmap(512, 1024, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(if (night) 17 + style else 3 + style)
        val wall = if (night) 0xFF2A3152.toInt() else 0xFFF1EAE2.toInt()
        val g0 = if (night) 0xFF36456F.toInt() else 0xFFB4C6D2.toInt()
        val g1 = if (night) 0xFF263258.toInt() else 0xFF8AA3B5.toInt()
        c.drawRect(0f, 0f, 512f, 1024f, fill(wall))
        fun lit(r: RectF) {
            val on = rnd.nextFloat() < if (night) 0.4f else 0.1f
            if (on) c.drawRect(r, glowPaint(r.top, r.bottom, 0xFFFFE3A0.toInt(), 0xFFF2BE6E.toInt())) else c.drawRect(r, vGrad(r.top, r.bottom, g0, g1))
        }
        when (style) {
            0 -> for (k in 0 until 8) {
                val x = k * 64f
                for (row in 0 until 8) lit(RectF(x + 14f, row * 128f + 4f, x + 50f, row * 128f + 122f))
                c.drawRect(x - 6f, 0f, x + 10f, 1024f, hGrad(x - 6f, x + 10f, light(wall, 0.5f), dark(wall, 0.06f)))
            }
            1 -> for (row in 0 until 8) {
                val y = row * 128f
                for (k in 0 until 4) lit(RectF(k * 128f + 2f, y + 24f, k * 128f + 126f, y + 92f))
                c.drawRect(0f, y + 92f, 512f, y + 104f, vGrad(y + 92f, y + 104f, dark(wall, 0.14f), wall))
            }
            else -> for (row in 0 until 8) for (k in 0 until 4) {
                val w = RectF(k * 128f + 34f, row * 128f + 28f, k * 128f + 94f, row * 128f + 106f)
                c.drawRect(w.left - 7f, w.top - 7f, w.right + 7f, w.bottom + 9f, fill(light(wall, 0.55f)))
                lit(w)
                c.drawRect(w.left, w.top, w.right, w.top + 8f, fill(alpha(0xFF3A2A2A.toInt(), 0.2f)))
            }
        }
        return bmp
    }

    // ------------------------------------------------------------ Wohnviertel

    /** 1024 x 2048: acht Hausfassaden zu 512 x 512; die oberen vier mit Erdgeschoss, die unteren nur Wohnetagen. */
    fun houseUv(i: Int) = Uv.px((i % 2) * 512, (i / 2) * 512, (i % 2 + 1) * 512, (i / 2 + 1) * 512, 1024, 2048)

    fun houses(): Bitmap {
        val bmp = Bitmap.createBitmap(1024, 2048, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rnd = Random(21)
        val walls = listOf(0xFFF3DDB8, 0xFFEAE4DA, 0xFFE58A72, 0xFF86B2D2, 0xFFEAE4DA, 0xFFE58A72, 0xFF86B2D2, 0xFFE9C088).map { it.toInt() }
        for (i in 0 until 8) {
            val wall = walls[i]
            c.save()
            c.translate((i % 2) * 512f, (i / 2) * 512f)
            c.clipRect(0, 0, 512, 512)
            c.drawRect(0f, 0f, 512f, 512f, vGrad(0f, 512f, light(wall, 0.12f), dark(wall, 0.1f)))
            val cottage = i == 0
            val rows = if (cottage) 2 else 3
            val cols = if (cottage) 3 else 4
            val rh = 512f / rows
            val cw = 512f / cols
            for (r in 0 until rows) for (k in 0 until cols) {
                val ground = i < 4 && r == rows - 1
                val x = k * cw + cw / 2
                val y = r * rh
                if (ground && k == cols / 2) {
                    c.drawRect(x - cw * 0.3f, y + rh * 0.2f, x + cw * 0.3f, y + rh, fill(light(TRIM, 0.3f)))
                    c.drawRect(x - cw * 0.23f, y + rh * 0.26f, x + cw * 0.23f, y + rh, vGrad(y, y + rh, 0xFFA5653C.toInt(), 0xFF74452A.toInt()))
                } else {
                    val w = cw * if (ground && !cottage) 0.4f else 0.26f
                    val win = RectF(x - w, y + rh * 0.24f, x + w, y + rh * 0.76f)
                    c.drawRect(win.left - 8f, win.top - 8f, win.right + 8f, win.bottom + 12f, fill(light(TRIM, 0.35f)))
                    pane(c, win, rnd.nextFloat() < 0.3f)
                    c.drawRect(x - 3f, win.top, x + 3f, win.bottom, fill(FRAME))
                    c.drawRect(win.left, win.centerY() - 3f, win.right, win.centerY() + 3f, fill(FRAME))
                }
            }
            if (i == 1 || i == 2) {
                // Laden mit Markise
                val y = 512f - rh + 6f
                for (k in 0 until 16) c.drawRect(k * 32f, y, k * 32f + 32f, y + 40f, fill(if (k % 2 == 0) (if (i == 1) 0xFFD9594A else 0xFF4E9C8C).toInt() else 0xFFFFF6EA.toInt()))
                c.drawRect(0f, y + 40f, 512f, y + 56f, vGrad(y + 40f, y + 56f, alpha(0xFF3A2A2A.toInt(), 0.35f), alpha(0xFF3A2A2A.toInt(), 0f)))
            }
            c.drawRect(0f, 0f, 512f, 14f, fill(light(TRIM, 0.2f)))
            c.drawRect(0f, 14f, 512f, 40f, vGrad(14f, 40f, alpha(0xFF3A2A2A.toInt(), 0.25f), alpha(0xFF3A2A2A.toInt(), 0f)))
            c.restore()
        }
        return bmp
    }

    // ------------------------------------------------------------ Sprites

    /** 4 x 4 Zellen zu 256 Pixel. */
    const val SPRITE_PARA = 0 // 0..3
    const val SPRITE_CONFETTI = 4
    const val SPRITE_STAR = 7
    const val SPRITE_PUFF = 8
    const val SPRITE_TREE = 9
    const val SPRITE_PINE = 10
    const val SPRITE_BALLOON = 11
    const val SPRITE_SPARKLE = 12
    const val SPRITE_BIRD = 13
    const val SPRITE_SHADOW = 14
    const val SPRITE_PLANET = 15
    const val SPRITE_ASTEROID = 16
    const val SPRITE_ASTRONAUT = 17
    const val SPRITE_FENCE = 18
    const val SPRITE_WORKER = 19 // 19..20
    const val SPRITE_CONE = 21
    const val SPRITE_POLE = 22
    const val SPRITE_MOON = 23

    const val SPRITE_GLOW = 24
    const val SPRITE_RING = 25
    const val SPRITE_DISC = 26

    private const val ROWS = 7

    fun spriteUv(cell: Int): FloatArray {
        val cx = cell % 4
        val cy = cell / 4
        val e = 2f / 1024f
        val rh = 1f / ROWS
        val ev = 2f / (256f * ROWS)
        return floatArrayOf(cx * 0.25f + e, cy * rh + ev, (cx + 1) * 0.25f - e, (cy + 1) * rh - ev)
    }

    fun sprites(): Bitmap {
        val bmp = Bitmap.createBitmap(1024, 256 * ROWS, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val canopies = listOf(
            0xFFE84A4A.toInt() to 0xFFFFFFFF.toInt(),
            0xFF3D8BFF.toInt() to 0xFFFFE14D.toInt(),
            0xFF4CC46A.toInt() to 0xFFFFFFFF.toInt(),
            0xFFFF8BC2.toInt() to 0xFF8A5CFF.toInt(),
        )
        val shirts = listOf(0xFF2F6FDB.toInt(), 0xFFE8643C.toInt(), 0xFFFFC531.toInt(), 0xFF2EA65A.toInt())
        for (i in 0..3) cell(c, SPRITE_PARA + i) { parachuter(it, canopies[i].first, canopies[i].second, shirts[i], i) }
        cell(c, SPRITE_CONFETTI) { it.drawRoundRect(RectF(70f, 20f, 186f, 236f), 24f, 24f, fill(Color.WHITE)) }
        cell(c, SPRITE_STAR) { star(it) }
        cell(c, SPRITE_PUFF) { puff(it) }
        cell(c, SPRITE_TREE) { tree(it) }
        cell(c, SPRITE_PINE) { pine(it) }
        cell(c, SPRITE_BALLOON) { balloon(it) }
        cell(c, SPRITE_SPARKLE) { sparkle(it) }
        cell(c, SPRITE_BIRD) { bird(it) }
        cell(c, SPRITE_SHADOW) { shadow(it) }
        cell(c, SPRITE_PLANET) { planet(it) }
        cell(c, SPRITE_ASTEROID) { asteroid(it) }
        cell(c, SPRITE_ASTRONAUT) { astronaut(it) }
        cell(c, SPRITE_FENCE) { fence(it) }
        cell(c, SPRITE_WORKER) { worker(it, 0xFFFF8A1C.toInt(), 0xFF2F6FDB.toInt()) }
        cell(c, SPRITE_WORKER + 1) { worker(it, 0xFFFFE14D.toInt(), 0xFFE8643C.toInt()) }
        cell(c, SPRITE_CONE) { cone(it) }
        cell(c, SPRITE_POLE) { pole(it) }
        cell(c, SPRITE_MOON) { moon(it) }
        cell(c, SPRITE_GLOW) { glow(it) }
        cell(c, SPRITE_RING) { ring(it) }
        cell(c, SPRITE_DISC) { it.drawCircle(128f, 128f, 90f, fill(alpha(Color.WHITE, 0.5f))) }
        return bmp
    }

    private fun cell(c: Canvas, i: Int, draw: (Canvas) -> Unit) {
        c.save()
        c.translate((i % 4) * 256f, (i / 4) * 256f)
        c.clipRect(0, 0, 256, 256)
        draw(c)
        c.restore()
    }

    private fun parachuter(c: Canvas, a: Int, b: Int, shirt: Int, seed: Int) {
        val dome = RectF(24f, 18f, 232f, 150f)
        val domePath = Path().apply {
            arcTo(dome, 180f, 180f)
            // Wellenkante unten
            val n = 6
            for (k in n downTo 1) {
                val x0 = 24f + (k) * 208f / n
                val x1 = 24f + (k - 1) * 208f / n
                quadTo((x0 + x1) / 2, 100f, x1, 84f)
            }
            close()
        }
        c.drawPath(domePath, fill(a))
        c.save()
        c.clipPath(domePath)
        for (k in 0 until 6 step 2) {
            val x0 = 24f + k * 208f / 6
            val stripe = Path().apply {
                moveTo(128f, 0f); lineTo(x0, 110f); lineTo(x0 + 208f / 6, 110f); close()
            }
            c.drawPath(stripe, fill(b))
        }
        c.drawRect(0f, 0f, 256f, 160f, vGrad(10f, 100f, alpha(Color.WHITE, 0.35f), alpha(Color.BLACK, 0.12f)))
        c.restore()
        c.drawPath(domePath, soft(5f))
        // Leinen
        val cords = stroke(alpha(0xFF3A3A44.toInt(), 0.85f), 2.5f)
        for (x in listOf(34f, 90f, 166f, 222f)) c.drawLine(x, 86f, 128f, 178f, cords)
        // Figur
        val skin = 0xFFF3C29B.toInt()
        c.drawLine(116f, 186f, 104f, 168f, stroke(skin, 9f))
        c.drawLine(140f, 186f, 152f, 168f, stroke(skin, 9f))
        c.drawLine(120f, 218f, 112f, 246f, stroke(0xFF2C3E66.toInt(), 12f))
        c.drawLine(136f, 218f, 146f, 244f, stroke(0xFF2C3E66.toInt(), 12f))
        c.drawRoundRect(RectF(110f, 182f, 146f, 224f), 12f, 12f, fill(shirt))
        c.drawRoundRect(RectF(110f, 182f, 146f, 224f), 12f, 12f, soft(4f))
        c.drawCircle(128f, 164f, 18f, fill(skin))
        val hair = listOf(0xFF4A2B17.toInt(), 0xFFF2C14E.toInt(), 0xFF1E1E24.toInt(), 0xFFB5482C.toInt())[seed % 4]
        c.drawArc(RectF(110f, 145f, 146f, 175f), 180f, 180f, true, fill(hair))
        c.drawCircle(128f, 164f, 18f, soft(4f))
        c.drawCircle(122f, 166f, 2.5f, fill(OUTLINE))
        c.drawCircle(134f, 166f, 2.5f, fill(OUTLINE))
        c.drawArc(RectF(121f, 168f, 135f, 176f), 0f, 180f, false, soft(2.5f))
    }

    /** 1024 x 1024 mit vier grossen, weichen Wolken. */
    fun clouds(): Bitmap {
        val bmp = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        for (i in 0 until 4) {
            c.save()
            c.translate((i % 2) * 512f, (i / 2) * 512f)
            cloud(c, Random(60 + i))
            c.restore()
        }
        return bmp
    }

    private fun cloud(c: Canvas, rnd: Random) {
        // Ballen: breite Basis, darauf ein bis zwei hohe Kuppen; alles bleibt innerhalb der Zelle
        val peak = 190f + rnd.nextFloat() * 130f
        val blobs = ArrayList<Triple<Float, Float, Float>>()
        for (k in 0..6) {
            val x = 78f + k * 59f
            val t = 1f - kotlin.math.abs(x - peak) / 340f
            val r = 34f + 62f * t.coerceAtLeast(0f) + rnd.nextFloat() * 10f
            blobs += Triple(x, 350f - r * 0.72f, r)
        }
        blobs += Triple(peak, 210f, 92f)
        blobs += Triple(peak + 84f, 244f, 70f)
        blobs += Triple(peak - 86f, 262f, 64f)
        blobs.sortBy { it.second }
        for ((x, y, r) in blobs) {
            // Aussen leicht auslaufend, damit die Wolke flauschig wirkt
            c.drawCircle(x, y, r * 1.1f, paint().apply {
                shader = RadialGradient(x, y, r * 1.1f, intArrayOf(0xFFFBEBDD.toInt(), 0xFFFBEBDD.toInt(), alpha(0xFFFBEBDD.toInt(), 0f)), floatArrayOf(0f, 0.84f, 1f), Shader.TileMode.CLAMP)
            })
        }
        for ((x, y, r) in blobs) {
            c.drawCircle(x, y, r, paint().apply {
                shader = RadialGradient(
                    x - r * 0.25f, y - r * 0.45f, r * 1.25f,
                    intArrayOf(0xFFFFFBF4.toInt(), alpha(0xFFFDF1E4.toInt(), 0.95f), alpha(0xFFE6C9C0.toInt(), 0.55f), alpha(0xFFE0BFBB.toInt(), 0f)),
                    floatArrayOf(0f, 0.5f, 0.82f, 1f), Shader.TileMode.CLAMP,
                )
            })
        }
        // Unterseite leicht rosa, nur auf der Wolke selbst
        c.drawRect(0f, 260f, 512f, 420f, paint().apply {
            shader = LinearGradient(0f, 270f, 0f, 400f, alpha(0xFFD9AFAF.toInt(), 0f), alpha(0xFFD0A6AC.toInt(), 0.6f), Shader.TileMode.CLAMP)
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
        })
    }

    private fun star(c: Canvas) {
        c.drawCircle(128f, 128f, 120f, paint().apply {
            shader = RadialGradient(128f, 128f, 120f, alpha(0xFFFFF3A0.toInt(), 0.55f), alpha(0xFFFFF3A0.toInt(), 0f), Shader.TileMode.CLAMP)
        })
        val path = Path()
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) 92f else 40f
            val a = -PI / 2 + k * PI / 5
            val x = 128f + (r * cos(a)).toFloat()
            val y = 132f + (r * sin(a)).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, vGrad(40f, 220f, 0xFFFFF27A.toInt(), 0xFFFFB000.toInt()))
        c.drawPath(path, stroke(0xFFD97A00.toInt(), 7f))
        c.drawCircle(104f, 104f, 12f, fill(alpha(Color.WHITE, 0.85f)))
    }

    private fun puff(c: Canvas) {
        for ((x, y, r) in listOf(Triple(100f, 140f, 70f), Triple(160f, 130f, 76f), Triple(128f, 100f, 70f))) {
            c.drawCircle(x, y, r, paint().apply {
                shader = RadialGradient(x, y, r, intArrayOf(alpha(Color.WHITE, 0.9f), alpha(0xFFE6E2DA.toInt(), 0.6f), alpha(0xFFE6E2DA.toInt(), 0f)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            })
        }
    }

    private fun tree(c: Canvas) {
        c.drawRoundRect(RectF(112f, 150f, 144f, 250f), 10f, 10f, hGrad(112f, 144f, 0xFF9A6236.toInt(), 0xFF5E3519.toInt()))
        c.drawRoundRect(RectF(112f, 150f, 144f, 250f), 10f, 10f, soft(4f))
        val balls = listOf(Triple(128f, 70f, 62f), Triple(78f, 112f, 54f), Triple(178f, 112f, 54f), Triple(128f, 130f, 58f), Triple(96f, 70f, 40f), Triple(166f, 74f, 42f))
        for ((x, y, r) in balls) c.drawCircle(x, y, r + 2f, fill(0xFF3E7A34.toInt()))
        for ((x, y, r) in balls) c.drawCircle(x, y, r, paint().apply {
            shader = RadialGradient(x - r * 0.35f, y - r * 0.45f, r * 1.4f, 0xFF9BE36A.toInt(), 0xFF2F8A36.toInt(), Shader.TileMode.CLAMP)
        })
    }

    private fun pine(c: Canvas) {
        c.drawRect(116f, 200f, 140f, 252f, fill(0xFF6B3E1F.toInt()))
        for (k in 0..2) {
            val top = 20f + k * 52f
            val w = 70f + k * 30f
            val p = Path().apply { moveTo(128f, top); lineTo(128f + w, top + 110f); lineTo(128f - w, top + 110f); close() }
            c.drawPath(p, vGrad(top, top + 110f, 0xFF5CC46A.toInt(), 0xFF1F6E3A.toInt()))
            c.drawPath(p, soft(5f))
        }
    }

    private fun balloon(c: Canvas) {
        val env = RectF(48f, 10f, 208f, 190f)
        c.drawOval(env, fill(0xFFFF5D5D.toInt()))
        c.save()
        c.clipPath(Path().apply { addOval(env, Path.Direction.CW) })
        val cols = listOf(0xFFFFE14D.toInt(), 0xFF3D8BFF.toInt(), 0xFFFFFFFF.toInt())
        for (k in 0 until 6) {
            val x = 48f + k * 160f / 6
            c.drawOval(RectF(x - 6f, 10f, x + 26f, 190f), fill(cols[k % 3]))
        }
        c.drawOval(env, paint().apply {
            shader = RadialGradient(100f, 60f, 160f, alpha(Color.WHITE, 0.35f), alpha(Color.BLACK, 0.25f), Shader.TileMode.CLAMP)
        })
        c.restore()
        c.drawOval(env, soft(5f))
        c.drawLine(98f, 176f, 112f, 218f, soft(3f))
        c.drawLine(158f, 176f, 144f, 218f, soft(3f))
        c.drawRoundRect(RectF(106f, 214f, 150f, 248f), 6f, 6f, fill(0xFFA0642F.toInt()))
        c.drawRoundRect(RectF(106f, 214f, 150f, 248f), 6f, 6f, soft(4f))
    }

    private fun sparkle(c: Canvas) {
        c.drawCircle(128f, 128f, 110f, paint().apply {
            shader = RadialGradient(128f, 128f, 110f, alpha(Color.WHITE, 0.8f), alpha(0xFFFFF6C0.toInt(), 0f), Shader.TileMode.CLAMP)
        })
        val p = Path().apply {
            moveTo(128f, 10f); quadTo(140f, 116f, 246f, 128f); quadTo(140f, 140f, 128f, 246f)
            quadTo(116f, 140f, 10f, 128f); quadTo(116f, 116f, 128f, 10f); close()
        }
        c.drawPath(p, fill(Color.WHITE))
    }

    private fun bird(c: Canvas) {
        val p = Path().apply {
            moveTo(40f, 120f); quadTo(90f, 80f, 128f, 130f); quadTo(166f, 80f, 216f, 120f)
            quadTo(166f, 100f, 128f, 146f); quadTo(90f, 100f, 40f, 120f); close()
        }
        c.drawPath(p, fill(0xFF3A3F55.toInt()))
    }

    private fun shadow(c: Canvas) {
        c.drawOval(RectF(8f, 70f, 248f, 186f), paint().apply {
            shader = RadialGradient(128f, 128f, 120f, alpha(Color.BLACK, 0.45f), alpha(Color.BLACK, 0f), Shader.TileMode.CLAMP)
        })
    }

    // ------------------------------------------------------------ Weltraum und Baustelle

    private fun planet(c: Canvas) {
        val ring = RectF(10f, 104f, 246f, 160f)
        // hintere Ringhaelfte
        c.save(); c.clipRect(0f, 0f, 256f, 132f)
        c.drawOval(ring, stroke(0xFFFFD27A.toInt(), 12f)); c.restore()
        c.drawCircle(128f, 128f, 76f, paint().apply {
            shader = RadialGradient(98f, 96f, 120f, intArrayOf(0xFFFFE0A8.toInt(), 0xFFF29A4A.toInt(), 0xFF9C4A1E.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })
        c.save(); c.clipPath(Path().apply { addCircle(128f, 128f, 76f, Path.Direction.CW) })
        for (k in 0 until 5) c.drawRect(40f, 82f + k * 22f, 220f, 90f + k * 22f, fill(alpha(0xFF8A3A12.toInt(), 0.25f)))
        c.restore()
        c.drawCircle(128f, 128f, 76f, soft(5f))
        c.save(); c.clipRect(0f, 132f, 256f, 256f)
        c.drawOval(ring, stroke(0xFFFFD27A.toInt(), 12f)); c.restore()
    }

    private fun asteroid(c: Canvas) {
        val rnd = Random(77)
        val p = Path()
        for (k in 0 until 11) {
            val a = k * 2 * PI / 11
            val r = 78f + rnd.nextFloat() * 30f
            val x = 128f + (r * cos(a)).toFloat()
            val y = 128f + (r * sin(a)).toFloat() * 0.8f
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        c.drawPath(p, paint().apply {
            shader = RadialGradient(100f, 100f, 140f, 0xFFE6E2DA.toInt(), 0xFF7E7A74.toInt(), Shader.TileMode.CLAMP)
        })
        for ((x, y, r) in listOf(Triple(100f, 110f, 16f), Triple(160f, 140f, 12f), Triple(120f, 160f, 9f))) {
            c.drawCircle(x, y, r, fill(alpha(Color.BLACK, 0.2f)))
            c.drawCircle(x - 2f, y - 2f, r * 0.7f, fill(alpha(Color.WHITE, 0.15f)))
        }
        c.drawPath(p, soft(5f))
    }

    private fun astronaut(c: Canvas) {
        c.drawRoundRect(RectF(96f, 120f, 160f, 200f), 20f, 20f, fill(0xFFF2F4F8.toInt()))
        c.drawRoundRect(RectF(150f, 130f, 182f, 186f), 10f, 10f, fill(0xFFC9CED6.toInt()))
        c.drawLine(100f, 140f, 66f, 112f, stroke(0xFFF2F4F8.toInt(), 22f))
        c.drawLine(156f, 140f, 196f, 116f, stroke(0xFFF2F4F8.toInt(), 22f))
        c.drawLine(112f, 196f, 100f, 236f, stroke(0xFFF2F4F8.toInt(), 24f))
        c.drawLine(144f, 196f, 158f, 234f, stroke(0xFFF2F4F8.toInt(), 24f))
        c.drawCircle(128f, 92f, 44f, fill(0xFFF2F4F8.toInt()))
        c.drawOval(RectF(100f, 72f, 156f, 112f), paint().apply {
            shader = LinearGradient(100f, 72f, 156f, 112f, 0xFF7FD3FF.toInt(), 0xFF1F3B63.toInt(), Shader.TileMode.CLAMP)
        })
        c.drawCircle(114f, 84f, 7f, fill(alpha(Color.WHITE, 0.8f)))
        c.drawRect(112f, 150f, 144f, 166f, fill(0xFF3D8BFF.toInt()))
        c.drawCircle(128f, 92f, 44f, soft(5f))
        c.drawRoundRect(RectF(96f, 120f, 160f, 200f), 20f, 20f, soft(5f))
    }

    private fun fence(c: Canvas) {
        for (k in 0 until 7) {
            val x = 12f + k * 34f
            val p = Path().apply { moveTo(x, 236f); lineTo(x, 112f); lineTo(x + 14f, 96f); lineTo(x + 28f, 112f); lineTo(x + 28f, 236f); close() }
            c.drawPath(p, vGrad(96f, 236f, 0xFFE0A35C.toInt(), 0xFFB0743A.toInt()))
            c.drawPath(p, stroke(alpha(OUTLINE, 0.7f), 3f))
        }
        c.drawRect(4f, 136f, 252f, 152f, fill(0xFFC98A47.toInt()))
        c.drawRect(4f, 196f, 252f, 212f, fill(0xFFC98A47.toInt()))
        c.drawRect(4f, 136f, 252f, 152f, stroke(alpha(OUTLINE, 0.7f), 3f))
        c.drawRect(4f, 196f, 252f, 212f, stroke(alpha(OUTLINE, 0.7f), 3f))
    }

    private fun worker(c: Canvas, helmet: Int, shirt: Int) {
        val skin = 0xFFF3C29B.toInt()
        c.drawLine(116f, 196f, 108f, 244f, stroke(0xFF2C3E66.toInt(), 18f))
        c.drawLine(140f, 196f, 148f, 244f, stroke(0xFF2C3E66.toInt(), 18f))
        c.drawRoundRect(RectF(96f, 130f, 160f, 204f), 18f, 18f, fill(shirt))
        c.drawRect(96f, 160f, 160f, 172f, fill(0xFFFFE14D.toInt()))
        c.drawRoundRect(RectF(96f, 130f, 160f, 204f), 18f, 18f, soft(4f))
        c.drawLine(100f, 144f, 76f, 120f, stroke(skin, 13f))
        c.drawLine(156f, 144f, 180f, 176f, stroke(skin, 13f))
        c.drawCircle(128f, 104f, 26f, fill(skin))
        c.drawCircle(128f, 104f, 26f, soft(4f))
        c.drawArc(RectF(98f, 70f, 158f, 116f), 180f, 180f, true, fill(helmet))
        c.drawRect(94f, 90f, 162f, 98f, fill(helmet))
        c.drawArc(RectF(98f, 70f, 158f, 116f), 180f, 180f, true, soft(4f))
        c.drawCircle(119f, 108f, 3f, fill(OUTLINE))
        c.drawCircle(137f, 108f, 3f, fill(OUTLINE))
        c.drawArc(RectF(118f, 110f, 138f, 122f), 0f, 180f, false, soft(3f))
    }

    private fun cone(c: Canvas) {
        val p = Path().apply { moveTo(128f, 40f); lineTo(176f, 220f); lineTo(80f, 220f); close() }
        c.drawPath(p, hGrad(80f, 176f, 0xFFFF9A4A.toInt(), 0xFFD8501C.toInt()))
        c.save(); c.clipPath(p)
        c.drawRect(60f, 110f, 200f, 136f, fill(Color.WHITE)); c.drawRect(60f, 166f, 200f, 190f, fill(Color.WHITE))
        c.restore()
        c.drawPath(p, soft(5f))
        c.drawRoundRect(RectF(60f, 214f, 196f, 236f), 6f, 6f, fill(0xFFD8501C.toInt()))
        c.drawRoundRect(RectF(60f, 214f, 196f, 236f), 6f, 6f, soft(4f))
    }

    private fun pole(c: Canvas) {
        c.drawRect(120f, 20f, 136f, 256f, hGrad(120f, 136f, 0xFF9A6236.toInt(), 0xFF5E3519.toInt()))
        c.drawRect(70f, 40f, 186f, 52f, fill(0xFF6B3E1F.toInt()))
        for (x in listOf(78f, 112f, 144f, 178f)) c.drawCircle(x, 36f, 6f, fill(0xFFE6E8EC.toInt()))
        c.drawRect(120f, 20f, 136f, 256f, soft(3f))
    }

    // Bausteine fuer Sonne und Linsenreflex, weiss und spaeter eingefaerbt
    private fun glow(c: Canvas) {
        c.drawCircle(128f, 128f, 124f, paint().apply {
            shader = RadialGradient(
                128f, 128f, 124f,
                intArrayOf(Color.WHITE, alpha(Color.WHITE, 0.85f), alpha(Color.WHITE, 0.22f), alpha(Color.WHITE, 0f)),
                floatArrayOf(0f, 0.2f, 0.45f, 1f), Shader.TileMode.CLAMP,
            )
        })
    }

    private fun ring(c: Canvas) {
        c.drawCircle(128f, 128f, 120f, paint().apply {
            shader = RadialGradient(
                128f, 128f, 120f,
                intArrayOf(alpha(Color.WHITE, 0f), alpha(Color.WHITE, 0f), alpha(Color.WHITE, 0.7f), alpha(Color.WHITE, 0f)),
                floatArrayOf(0f, 0.68f, 0.86f, 1f), Shader.TileMode.CLAMP,
            )
        })
    }

    private fun moon(c: Canvas) {
        c.drawCircle(128f, 128f, 110f, paint().apply {
            shader = RadialGradient(128f, 128f, 110f, alpha(0xFFFFF6D0.toInt(), 0.4f), alpha(0xFFFFF6D0.toInt(), 0f), Shader.TileMode.CLAMP)
        })
        c.drawCircle(128f, 128f, 70f, paint().apply {
            shader = RadialGradient(108f, 104f, 90f, 0xFFFFFBEA.toInt(), 0xFFD9D2B8.toInt(), Shader.TileMode.CLAMP)
        })
        for ((x, y, r) in listOf(Triple(104f, 110f, 14f), Triple(150f, 150f, 10f), Triple(146f, 100f, 7f))) c.drawCircle(x, y, r, fill(alpha(0xFF8A836C.toInt(), 0.35f)))
    }
}
