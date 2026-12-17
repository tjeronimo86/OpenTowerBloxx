package de.tonyapps.towerbloxx.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Gebaeudearten; jede hat eigene Fassade. Reihenfolge = Freischaltung im Stadtmodus. */
enum class Kind { BLUE, RED, GREEN, YELLOW }

enum class Mode { QUICK, TIME, CHALLENGE, CITY, PARTY }

data class GameConfig(
    val mode: Mode,
    val kind: Kind = Kind.BLUE,
    /** Leben; 0 = unbegrenzt (Zeitrennen). */
    val lives: Int = 3,
    /** Sekunden; 0 = ohne Zeitlimit. */
    val timeLimit: Float = 0f,
    /** Ziel in Stockwerken; 0 = endlos. */
    val targetFloors: Int = 0,
    /** Grundgeschwindigkeit des Krans (Faktor). */
    val swingSpeed: Float = 1f,
    /** Grundschwanken des Turms, auch bei perfektem Bauen. */
    val wind: Float = 0f,
    /** Am Ziel kommt ein Dach drauf (Stadtmodus). */
    val roofAtEnd: Boolean = false,
    val level: Int = 0,
    val plot: Int = -1,
    /** Wechselnde Gebaeudeart alle 10 Stockwerke. */
    val cycleKinds: Boolean = false,
    val seed: Long = System.nanoTime(),
    /** Vorgebaute Stockwerke, nur fuer die Pruefung im Emulator. */
    val startFloors: Int = 0,
    /** Seitlicher Ausschlag des Krans; ein Block ist 2 breit. */
    val swingWidth: Float = 1.66f,
    /** Alle 10 Stockwerke kommt ein Balkonblock. */
    val balconies: Boolean = true,
    /** Gerade Tuerme bekommen statt des normalen ein Spezialdach. */
    val specialRoof: Boolean = false,
    /** Zeitrennen: Kontrollpunkt mit Zeitbonus alle 10 Stockwerke. */
    val checkpoints: Boolean = false,
    val district: Int = 0,
)

enum class GameEvent { SPAWN, DROP, LAND, PERFECT, MISS, CRASH, RESIDENT, ROOF, OVER, WIN, TICK, CHECKPOINT }

data class GameStats(
    val config: GameConfig,
    val floors: Int,
    val population: Int,
    val perfects: Int,
    val bestCombo: Int,
    val won: Boolean,
    val roof: Roof = Roof.NONE,
    /** Perfekte Balkonbloecke in Folge. */
    val balconyStreak: Int = 0,
    /** Schnellste 10 Stockwerke zwischen zwei Kontrollpunkten in Sekunden; 0 = keine. */
    val bestSegment: Float = 0f,
    val seconds: Float = 0f,
)

enum class Roof { NONE, NORMAL, SPECIAL }

/**
 * Die Spiellogik eines Spielers, ohne Android-Abhaengigkeiten.
 * Einheiten: Ein Stockwerk ist 1 hoch und 2 breit, y zeigt nach oben.
 */
class Game(val config: GameConfig, private val events: (Game, GameEvent) -> Unit = { _, _ -> }) {

    companion object {
        const val W = 2f
        const val H = 1f
        const val BASE_TOP = 0.5f
        const val ROPE = 9f
        const val GRAVITY = 26f
        const val HANG_ABOVE = 3.4f
        /** Trefferzonen als Abweichung von der Turmmitte. */
        const val PERFECT = W * 0.094f
        const val GOOD = W * 0.19f
        const val OKAY = W * 0.31f
        const val MISS_AT = W * 0.5f

        const val COMBO_SECONDS = 6f
        const val SWING_HEIGHT = 0.33f
        const val SWAY_PERIOD = 3.6f
        /** Mehr Ausschlag passt im Hochformat nicht ins Bild. */
        const val SWAY_MAX = 1.6f
        const val BALCONY_BONUS = 50
        private const val CARRY = 0.35f

        /** Hoehe des Schirm-Mittelpunkts ueber dem Dach, wenn die Fuesse aufsetzen. */
        private const val PARA_FEET = 0.46f
        const val PARA_CHEER = 1.25f

        const val STYLE_LOFT = 2
        const val STYLE_DOOR = 3
        const val STYLE_BALCONY = 4
        const val STYLES = 5

        /** Bunt gemischte Haustypen, nie zwei gleiche uebereinander. */
        private val MIX = listOf(
            Kind.BLUE, Kind.RED, Kind.YELLOW, Kind.BLUE, Kind.GREEN, Kind.YELLOW, Kind.RED,
            Kind.BLUE, Kind.YELLOW, Kind.GREEN, Kind.RED,
        )
    }

    class Floor(val off: Float, val kind: Kind, val door: Boolean, val residents: Int, val perfect: Boolean, val style: Int = 0) {
        var squash = 0f
    }

    class Debris(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var rot: Float, val spin: Float, val kind: Kind, val style: Int,
    )

    class Para(var x: Float, var y: Float, var z: Float, val variant: Int, val phase: Float) {
        /** Zeit seit der Landung, -1 = noch in der Luft. */
        var landed = -1f
        /** Platz auf dem Dach relativ zur Turmmitte und Stockwerk der Landung. */
        var spot = 0f
        var floor = 0
    }

    /** Partikel: 0 = Wolke/Staub, 1 = Stern, 2 = Funkeln, 3..6 = Konfetti, 7 = Lichtblitz */
    class Fx(
        var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float,
        val life: Float, val type: Int, val size: Float, var rot: Float, val spin: Float,
    ) {
        var age = 0f
    }

    enum class Phase { LOWERING, HANGING, FALLING, WAIT, ROOFING, OVER, WIN }

    private val rnd = Random(config.seed)

    val floors = ArrayList<Floor>()
    private val cum = ArrayList<Float>()

    var phase = Phase.WAIT; private set
    private var phaseTime = 0f
    private var waitFor = 0.6f
    private var endAfterWait: Phase? = null

    var time = 0f; private set
    var swayAmp = config.wind; private set
    private val swayFreq = (2 * PI / SWAY_PERIOD).toFloat()
    /** Unruhe durch schiefe Bloecke; perfekte Treffer bauen sie ab. */
    private var wobble = 0f

    private var swingT = 0f
    private var swingDir = 1f
    /** Hilfe fuer den Zurueckliegenden im Party-Modus, 0..1. */
    var help = 0f

    // Der aktuelle Block (haengend oder fallend), Unterkante Mitte
    var bx = 0f; private set
    var by = 0f; private set
    var brot = 0f; private set
    private var bvx = 0f
    private var bvy = 0f
    var blockKind = config.kind; private set
    var blockBalcony = false; private set
    var blockStyle = 0; private set
    var pivotX = 0f; private set
    var pivotY = 0f; private set

    var lives = config.lives; private set
    var population = 0; private set
    var perfects = 0; private set
    var combo = 0; private set
    var bestCombo = 0; private set
    var comboTimer = 0f; private set
    var timeLeft = config.timeLimit; private set
    var lastGain = 0; private set
    var gainSerial = 0; private set
    var lastPerfect = false; private set
    var missSerial = 0; private set
    var lastBalcony = false; private set
    var bonusSerial = 0; private set
    var lastBonus = 0f; private set
    var lastBonusCheckpoint = false; private set
    private var balconyRun = 0
    private var bestBalconyRun = 0
    private var segmentStart = -1f
    private var bestSegment = 0f
    var roof = Roof.NONE; private set

    var camX = 0f; private set
    var camY = BASE_TOP + 1.4f; private set
    var shake = 0f; private set

    val debris = ArrayList<Debris>()
    val paras = ArrayList<Para>()
    val fx = ArrayList<Fx>()

    var roofY = Float.NaN; private set
    var autoplay = false
    private var autoTarget = 0f
    var paused = false

    /** Hoehenmarken fuers HUD (Text, Stockwerk); vom Aufrufer gesetzt. */
    var markers: List<Pair<String, Int>> = emptyList()

    private var lastTick = -1

    val finished get() = phase == Phase.OVER || phase == Phase.WIN
    val won get() = phase == Phase.WIN
    val topSurface get() = BASE_TOP + floors.size * H
    val hasBlock get() = phase == Phase.LOWERING || phase == Phase.HANGING || phase == Phase.FALLING

    init {
        repeat(config.startFloors) { n ->
            floors += Floor(0f, kindFor(n), door = n == 0, residents = 0, perfect = true, style = styleFor(n))
            cum += 0f
        }
        perfects = config.startFloors
        camY = topSurface + 1.4f
    }

    fun stats() = GameStats(config, floors.size, population, perfects, bestCombo, won, roof, bestBalconyRun, bestSegment, time)

    // ---------------------------------------------------------------- Turm

    private fun swayFactor(h: Float): Float {
        val n = max(floors.size, 1).toFloat()
        return (h / n).coerceIn(0f, 1f).pow(1.6f)
    }

    fun sway(h: Float, t: Float = time): Float = swayAmp * sin(swayFreq * t) * swayFactor(h)

    /** Mitte von Stockwerk i (0 = unten). */
    fun floorX(i: Int, t: Float = time): Float = cum[i] + sway(i + 1f, t)

    /** Neigung von Stockwerk i in Radiant (gegen den Uhrzeigersinn positiv). */
    fun floorTilt(i: Int, t: Float = time): Float {
        val n = max(floors.size, 1).toFloat()
        val r = ((i + 1f) / n).coerceIn(0f, 1f)
        val slope = swayAmp * sin(swayFreq * t) * 1.6f * r.pow(0.6f) / n
        return -atan(slope)
    }

    fun floorY(i: Int): Float = BASE_TOP + i * H

    private fun topX(t: Float = time): Float = if (floors.isEmpty()) 0f else floorX(floors.size - 1, t)
    private fun topRest(): Float = if (cum.isEmpty()) 0f else cum.last()

    fun kindFor(n: Int): Kind =
        if (config.cycleKinds) MIX[n % MIX.size] else config.kind

    /** Fassade eines Stockwerks: Eingang, Balkonblock, Glas-Loft oder eine von zwei Wohnfassaden. */
    fun styleFor(n: Int): Int = when {
        n == 0 -> STYLE_DOOR
        balconyAt(n) -> STYLE_BALCONY
        n % 9 == 3 -> STYLE_LOFT
        else -> (n + n / 4) % 2
    }

    fun balconyAt(n: Int): Boolean = config.balconies && n % 10 == 5

    /** Der Turm schwankt mit Hoehe, Schieflage und Unruhe; eine Kombo beruhigt ihn. */
    private fun swayTarget(): Float {
        val raw = config.wind + floors.size * 0.0128f + abs(topRest()) * 0.16f + wobble
        val calm = if (combo >= 2) 0.65f else 1f
        return SWAY_MAX * (1f - exp(-raw / SWAY_MAX)) * calm
    }

    // ---------------------------------------------------------------- Ablauf

    fun tap() {
        if (paused) return
        if (phase == Phase.HANGING || (phase == Phase.LOWERING && phaseTime > 0.2f)) drop()
    }

    private fun drop() {
        // Nur ein Teil des Schwungs bleibt: der Block soll gut vorhersehbar fallen
        bvx = swingVx() * CARRY
        bvy = swingVy() * CARRY
        setPhase(Phase.FALLING)
        events(this, GameEvent.DROP)
    }

    // Der Kran faehrt eine Ellipse und wird mit der Hoehe nur wenig schneller
    private fun swingOmega(): Float {
        val period = 3f - 0.2f * min(floors.size / 300f, 1f)
        return (2 * PI).toFloat() / period * config.swingSpeed * (1f - 0.12f * help)
    }

    private fun swingVx() = config.swingWidth * cos(swingT) * swingDir * swingOmega()
    private fun swingVy() = -SWING_HEIGHT * sin(swingT) * swingOmega()

    private fun setPhase(p: Phase) {
        phase = p
        phaseTime = 0f
    }

    /** Je hoeher der Turm, desto hoeher haengt der Block: bis zu ein Stockwerk mehr Fallhoehe. */
    private fun hangBottom(): Float {
        val n = floors.size
        val extra = if (n <= 100) n / 200f else min(0.5f + (n - 100) / 300f, 1f)
        return topSurface + HANG_ABOVE + extra - 0.8f * help
    }

    private fun updateHanging(dt: Float) {
        swingT += dt * swingOmega()
        pivotX = camX
        pivotY = hangBottom() + H + ROPE
        var lift = 0f
        if (phase == Phase.LOWERING) {
            val k = (phaseTime / 0.45f).coerceIn(0f, 1f)
            lift = 6f * (1 - k) * (1 - k)
            if (k >= 1f) setPhase(Phase.HANGING)
        }
        bx = pivotX + config.swingWidth * sin(swingT) * swingDir
        by = hangBottom() + SWING_HEIGHT * cos(swingT) + lift
        brot = atan2(bx - pivotX, max(pivotY - by - H, 1f))
    }

    fun update(dtIn: Float) {
        if (paused) return
        val dt = min(dtIn, 1f / 30f)
        time += dt
        phaseTime += dt

        // Kamera folgt dem Turm
        val wantY = max(topSurface + 1.4f, BASE_TOP + 1.4f)
        camY += (wantY - camY) * min(1f, dt * 3f)
        camX += (topRest() - camX) * min(1f, dt * 2f)
        shake = max(0f, shake - dt * 1.2f)
        swayAmp += (swayTarget() - swayAmp) * min(1f, dt * 1.5f)

        if (comboTimer > 0f) {
            comboTimer = max(0f, comboTimer - dt / COMBO_SECONDS)
            if (comboTimer == 0f) combo = 0
        }

        // Die Uhr laeuft erst, wenn der erste Block steht
        if (config.timeLimit > 0f && !finished && floors.isNotEmpty()) {
            timeLeft = max(0f, timeLeft - dt)
            val sec = timeLeft.toInt()
            if (timeLeft < 10f && sec != lastTick) {
                lastTick = sec
                events(this, GameEvent.TICK)
            }
            if (timeLeft <= 0f && phase != Phase.FALLING) {
                setPhase(Phase.OVER)
                events(this, GameEvent.OVER)
            }
        }

        when (phase) {
            Phase.WAIT -> if (phaseTime >= waitFor) {
                val end = endAfterWait
                if (end != null) {
                    endAfterWait = null
                    setPhase(end)
                    events(this, if (end == Phase.WIN) GameEvent.WIN else GameEvent.OVER)
                } else {
                    spawn()
                }
            }
            Phase.LOWERING, Phase.HANGING -> {
                updateHanging(dt)
                if (autoplay && phase == Phase.HANGING && phaseTime > 0.25f) {
                    val dx = predictLandingDx()
                    if (dx != null && abs(dx - autoTarget) < 0.1f) drop()
                }
            }
            Phase.FALLING -> {
                bvy -= GRAVITY * dt
                bx += bvx * dt
                by += bvy * dt
                brot *= exp(-7f * dt)
                if (by <= topSurface) land()
            }
            Phase.ROOFING -> {
                val k = (phaseTime / 0.55f).coerceIn(0f, 1f)
                roofY = topSurface + 5f * (1 - k * k)
                if (k >= 1f) {
                    roofY = topSurface
                    events(this, GameEvent.ROOF)
                    burst(topX(), topSurface + 0.5f, 14)
                    endAfterWait = Phase.WIN
                    waitFor = 2.2f
                    setPhase(Phase.WAIT)
                }
            }
            Phase.OVER, Phase.WIN -> {}
        }

        floors.forEach { if (it.squash > 0f) it.squash = max(0f, it.squash - dt * 4f) }
        updateDebris(dt)
        updateParas(dt)
        updateFx(dt)
    }

    private fun spawn() {
        blockKind = kindFor(floors.size)
        blockBalcony = balconyAt(floors.size)
        blockStyle = styleFor(floors.size)
        swingT = rnd.nextFloat() * (2 * PI).toFloat()
        swingDir = if (rnd.nextBoolean()) 1f else -1f
        // Der Computer trifft meistens perfekt, manchmal bewusst daneben: zeigt Schwanken und Fehlwuerfe
        val r = rnd.nextFloat()
        autoTarget = when {
            r < 0.7f -> 0f
            r < 0.97f -> (if (rnd.nextBoolean()) 1f else -1f) * (0.22f + rnd.nextFloat() * 0.35f)
            else -> 1.4f
        }
        setPhase(Phase.LOWERING)
        updateHanging(0f)
        events(this, GameEvent.SPAWN)
    }

    private fun land() {
        val tx = topX()
        val dx = bx - tx
        val a = abs(dx)
        if (a >= MISS_AT) miss(dx) else place(dx, tx)
    }

    private fun place(dx: Float, tx: Float) {
        val perfect = a(dx) < PERFECT
        val n = floors.size
        if (perfect) {
            perfects++
            combo = if (comboTimer > 0f) combo + 1 else 1
            comboTimer = 1f
            bestCombo = max(bestCombo, combo)
            wobble *= 0.7f
        } else {
            combo = 0
            comboTimer = 0f
            wobble = min(1.2f, wobble + a(dx) * 0.35f)
        }
        val balcony = blockBalcony
        if (balcony) {
            balconyRun = if (perfect) balconyRun + 1 else 0
            bestBalconyRun = max(bestBalconyRun, balconyRun)
        }
        val gain = when {
            perfect -> min(10 + 5 * combo, 60) + if (balcony) BALCONY_BONUS else 0
            a(dx) < GOOD -> 8
            a(dx) < OKAY -> 5
            else -> 3
        }
        // Das erste Stockwerk sitzt immer mittig auf dem Fundament
        val off = if (perfect || n == 0) 0f else dx
        val floor = Floor(off, blockKind, door = n == 0, residents = gain, perfect = perfect, style = blockStyle)
        floor.squash = 1f
        floors += floor
        cum += (if (cum.isEmpty()) 0f else cum.last()) + off
        population += gain
        lastGain = gain
        lastPerfect = perfect
        lastBalcony = balcony
        gainSerial++
        shake = if (perfect) 0.08f else 0.16f

        val y = topSurface - H
        val cx = if (perfect) tx else bx
        puffs(cx, y, 6)
        if (perfect) {
            burst(cx, y + 0.6f, 5 + min(combo, 6))
            confetti(cx, y + 0.9f, 14 + min(combo, 6) * 3)
            fx += Fx(cx, y + 0.6f, 1.3f, 0f, 0f, 0.7f, 7, 4.6f, 0f, 0f)
        }
        spawnParas(min(1 + gain / 10, 5))

        events(this, GameEvent.LAND)
        if (perfect) events(this, GameEvent.PERFECT)
        if (config.checkpoints) timeBonus(perfect)
        // Im Party-Modus kann der Aufrufer das Spiel beim Landen beenden
        if (finished) return

        val target = config.targetFloors
        when {
            target > 0 && floors.size >= target && config.roofAtEnd -> {
                roof = if (config.specialRoof && perfects * 5 >= floors.size * 2) Roof.SPECIAL else Roof.NORMAL
                if (roof == Roof.SPECIAL) population += population / 4
                setPhase(Phase.ROOFING)
            }
            target > 0 && floors.size >= target -> {
                endAfterWait = Phase.WIN
                waitFor = 1.2f
                setPhase(Phase.WAIT)
            }
            else -> {
                waitFor = 0.35f
                setPhase(Phase.WAIT)
            }
        }
    }

    /** +1 s je perfektem Block; alle 10 Stockwerke ein Bonus, der mit der Hoehe kleiner wird. */
    private fun timeBonus(perfect: Boolean) {
        val n = floors.size
        var bonus = if (perfect) 1f else 0f
        lastBonusCheckpoint = n % 10 == 0
        if (n == 1) segmentStart = time
        if (lastBonusCheckpoint) {
            bonus += max(0f, 15f - 0.6f * (n / 10 + 1))
            val seg = time - segmentStart
            if (n > 10 && (bestSegment == 0f || seg < bestSegment)) bestSegment = seg
            segmentStart = time
            events(this, GameEvent.CHECKPOINT)
        }
        if (bonus > 0f) {
            timeLeft += bonus
            lastBonus = bonus
            bonusSerial++
        }
    }

    /** Beendet das Spiel sofort, etwa wenn im Wettrennen der andere am Ziel ist. */
    fun halt() {
        if (!finished) setPhase(Phase.OVER)
    }

    private fun a(x: Float) = abs(x)

    private fun miss(dx: Float) {
        val dir = if (dx == 0f) 1f else sign(dx)
        debris += Debris(bx, by, bvx + dir * 1.6f, max(bvy, -2f), brot, dir * -3.2f, blockKind, blockStyle)
        combo = 0
        comboTimer = 0f
        missSerial++
        shake = 0.2f
        puffs(bx - dir * 1f, topSurface, 4)
        events(this, GameEvent.MISS)
        if (config.lives > 0) {
            lives--
            if (lives <= 0) {
                endAfterWait = Phase.OVER
                waitFor = 1.6f
                setPhase(Phase.WAIT)
                return
            }
        }
        waitFor = 0.9f
        setPhase(Phase.WAIT)
    }

    /** Wo landet der Block, wenn er jetzt faellt? Abweichung zur Turmmitte, oder null. */
    fun predictLandingDx(): Float? {
        if (phase != Phase.HANGING) return null
        var x = bx
        var y = by
        val vx = swingVx() * CARRY
        var vy = swingVy() * CARRY
        val step = 1f / 240f
        var t = 0f
        while (y > topSurface && t < 3f) {
            vy -= GRAVITY * step
            x += vx * step
            y += vy * step
            t += step
        }
        return x - topX(time + t)
    }

    // ---------------------------------------------------------------- Effekte

    private fun updateDebris(dt: Float) {
        val it = debris.iterator()
        while (it.hasNext()) {
            val d = it.next()
            d.vy -= GRAVITY * dt
            d.x += d.vx * dt
            d.y += d.vy * dt
            d.rot += d.spin * dt
            if (d.y < camY - 14f) {
                it.remove()
                events(this, GameEvent.CRASH)
            }
        }
    }

    private fun spawnParas(count: Int) {
        repeat(count) {
            paras += Para(
                x = camX + (rnd.nextFloat() - 0.5f) * 7f,
                y = camY + 6.5f + rnd.nextFloat() * 3f,
                z = 0.8f + rnd.nextFloat() * 1.6f,
                variant = rnd.nextInt(6),
                phase = rnd.nextFloat() * 6f,
            )
        }
    }

    private fun updateParas(dt: Float) {
        val tx = topX()
        val ty = topSurface + PARA_FEET
        val it = paras.iterator()
        while (it.hasNext()) {
            val p = it.next()
            if (p.landed >= 0f) {
                // Auf dem Dach kurz jubeln, dann ins Haus; ein neuer Block beendet das sofort
                p.landed += dt
                p.x = tx + p.spot
                p.y = ty
                if (p.landed > PARA_CHEER || p.floor != floors.size) {
                    it.remove()
                    if (p.floor == floors.size) fx += Fx(p.x, ty, p.z, 0f, 0.6f, 0.5f, 2, 0.8f, 0f, 0f)
                }
                continue
            }
            val dist = p.y - ty
            // Kurz vor dem Dach wird gebremst
            p.y -= dt * if (dist < 1.2f) 1.3f else 1.9f
            val pull = min(1f, dt * (if (dist < 3f) 2.5f else 0.6f))
            val goal = tx + sin(p.phase * 7f) * 0.6f
            p.x += (goal - p.x) * pull + sin(time * 1.7f + p.phase) * dt * 0.35f
            if (dist < 3f) p.z += ((0.1f + (p.phase % 1f) * 0.6f) - p.z) * pull
            if (dist <= 0f && floors.isNotEmpty() && abs(p.x - tx) < 0.95f) {
                p.landed = 0f
                p.spot = p.x - tx
                p.floor = floors.size
                events(this, GameEvent.RESIDENT)
                puff(p.x, topSurface, p.z)
            } else if (dist <= -1.5f || p.y < camY - 10f) {
                it.remove()
                if (p.y >= camY - 10f) events(this, GameEvent.RESIDENT)
            }
        }
    }

    private fun puff(x: Float, y: Float, z: Float) {
        for (s in listOf(-1f, 1f)) fx += Fx(x + s * 0.12f, y + 0.02f, z + 0.1f, s * 0.5f, 0.12f, 0.45f, 0, 0.3f, 0f, 0f)
    }

    private fun puffs(x: Float, y: Float, count: Int) {
        repeat(count) { i ->
            val side = if (i % 2 == 0) -1f else 1f
            fx += Fx(
                x + side * (1.05f + rnd.nextFloat() * 0.2f), y + rnd.nextFloat() * 0.2f, 1.1f - rnd.nextFloat() * 2.2f,
                side * (0.6f + rnd.nextFloat() * 0.8f), 0.3f + rnd.nextFloat() * 0.4f,
                0.7f + rnd.nextFloat() * 0.3f, 0, 0.7f + rnd.nextFloat() * 0.4f, rnd.nextFloat() * 6f, rnd.nextFloat() - 0.5f,
            )
        }
    }

    private fun burst(x: Float, y: Float, count: Int) {
        repeat(count) {
            val ang = rnd.nextFloat() * 2 * PI.toFloat()
            val sp = 2f + rnd.nextFloat() * 2.5f
            fx += Fx(
                x, y, 1.4f, cos(ang) * sp, sin(ang) * sp * 0.8f + 1.2f,
                0.8f + rnd.nextFloat() * 0.4f, 1, 0.45f + rnd.nextFloat() * 0.3f, ang, (rnd.nextFloat() - 0.5f) * 8f,
            )
        }
    }

    private fun confetti(x: Float, y: Float, count: Int) {
        repeat(count) {
            val ang = rnd.nextFloat() * PI.toFloat()
            val sp = 2f + rnd.nextFloat() * 3.5f
            fx += Fx(
                x + (rnd.nextFloat() - 0.5f) * 1.6f, y, 1.3f, cos(ang) * sp, sin(ang) * sp + 0.8f,
                1.1f + rnd.nextFloat() * 0.7f, 3 + rnd.nextInt(4), 0.14f + rnd.nextFloat() * 0.1f, ang * 2f, (rnd.nextFloat() - 0.5f) * 14f,
            )
        }
    }

    private fun updateFx(dt: Float) {
        val it = fx.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.age += dt
            if (f.age >= f.life) {
                it.remove()
                continue
            }
            f.x += f.vx * dt
            f.y += f.vy * dt
            f.rot += f.spin * dt
            if (f.type == 1 || f.type in 3..6) f.vy -= (if (f.type == 1) 4f else 5.5f) * dt else { f.vx *= exp(-2f * dt); f.vy *= exp(-1f * dt) }
        }
    }
}
