package de.tonyapps.towerbloxx.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import de.tonyapps.towerbloxx.R
import de.tonyapps.towerbloxx.audio.Audio
import de.tonyapps.towerbloxx.audio.Sfx
import de.tonyapps.towerbloxx.data.Award
import de.tonyapps.towerbloxx.data.Store
import de.tonyapps.towerbloxx.data.tr
import de.tonyapps.towerbloxx.game.Game
import de.tonyapps.towerbloxx.game.GameConfig
import de.tonyapps.towerbloxx.game.GameEvent
import de.tonyapps.towerbloxx.game.GameStats
import de.tonyapps.towerbloxx.game.Kind
import de.tonyapps.towerbloxx.game.Mode
import de.tonyapps.towerbloxx.gl.GameRenderer
import de.tonyapps.towerbloxx.gl.GameSurface
import de.tonyapps.towerbloxx.gl.ViewInfo
import kotlin.math.min
import kotlin.random.Random

/** Was das HUD eines Spielers zeigt; wird aus dem GL-Thread veroeffentlicht. */
data class Hud(
    val floors: Int = 0,
    val population: Int = 0,
    val lives: Int = 3,
    val maxLives: Int = 3,
    val combo: Int = 0,
    val comboTimer: Int = 0,
    val timeLeft: Int = 0,
    val gainSerial: Int = 0,
    val lastGain: Int = 0,
    val perfect: Boolean = false,
    val missSerial: Int = 0,
    val markers: List<Pair<String, Float>> = emptyList(),
    val finished: Boolean = false,
    val target: Int = 0,
    val hint: Boolean = true,
    val kind: Kind = Kind.BLUE,
    val balcony: Boolean = false,
    val bonusSerial: Int = 0,
    val bonus: Float = 0f,
    val checkpoint: Boolean = false,
)

/** Verbindet Spiele, Klang und HUD. */
class GameSession(val configs: List<GameConfig>, autoplay: Boolean = false) {
    private val main = Handler(Looper.getMainLooper())
    private val rnd = Random(1)
    val huds = mutableStateListOf<Hud>().apply { repeat(configs.size) { add(Hud()) } }
    var allFinished by mutableStateOf(false); private set

    val games: List<Game> = configs.mapIndexed { i, c ->
        Game(c) { g, e -> onEvent(i, g, e) }.also { it.autoplay = autoplay }
    }

    private var lastPublish = 0L
    private val last = arrayOfNulls<Hud>(configs.size)

    init {
        games.forEach { it.markers = staticMarkers(it.config) }
    }

    private fun staticMarkers(c: GameConfig): List<Pair<String, Int>> = when (c.mode) {
        Mode.QUICK -> Store.quickScores().take(3).mapIndexed { i, s -> (if (i == 0) tr(R.string.record) else "#${i + 1}") to s.floors }
        Mode.TIME -> Store.timeScores().take(1).map { tr(R.string.record) to it.floors }
        Mode.CHALLENGE -> listOf(tr(R.string.goal) to c.targetFloors)
        Mode.CITY -> buildList {
            add(tr(R.string.roof) to c.targetFloors)
            Store.city(c.district).getOrNull(c.plot)?.let { if (it.kind == c.kind) add(tr(R.string.best) to it.floors) }
        }
        Mode.PARTY -> emptyList()
    }.filter { it.second > 0 }

    private fun onEvent(player: Int, g: Game, e: GameEvent) {
        val solo = games.size == 1
        val vol = if (solo) 1f else 0.75f
        when (e) {
            GameEvent.SPAWN -> Audio.play(Sfx.SPAWN, 0.45f * vol)
            GameEvent.DROP -> Audio.play(Sfx.DROP, 0.7f * vol)
            GameEvent.LAND -> {
                // Wettrennen: Wer zuerst oben ist, beendet es fuer den anderen
                if (!solo && g.floors.size >= g.config.targetFloors) games.forEach { if (it !== g) it.halt() }
                Audio.play(Sfx.LAND, vol)
                Audio.buzz(22, 150)
            }
            GameEvent.PERFECT -> {
                Audio.play(Sfx.PERFECT, 0.8f * vol, 1f + 0.06f * min(g.combo - 1, 8))
                Audio.buzzPattern(longArrayOf(0, 18, 50, 18), intArrayOf(0, 200, 0, 120))
            }
            GameEvent.MISS -> {
                Audio.play(Sfx.MISS, 0.8f * vol)
                Audio.buzz(90, 220)
            }
            GameEvent.CRASH -> Audio.play(Sfx.CRASH, 0.6f * vol)
            GameEvent.RESIDENT -> Audio.play(Sfx.RESIDENT, 0.35f * vol, 0.9f + rnd.nextFloat() * 0.3f)
            GameEvent.ROOF -> Audio.play(Sfx.PERFECT, 0.9f, 0.8f)
            GameEvent.OVER -> Audio.play(if (g.config.mode == Mode.CITY && g.floors.isNotEmpty()) Sfx.OVER else Sfx.OVER)
            GameEvent.WIN -> Audio.play(Sfx.WIN)
            GameEvent.CHECKPOINT -> Audio.play(Sfx.WIN, 0.5f * vol, 1.3f)
            GameEvent.TICK -> Audio.play(Sfx.TICK, 0.6f)
        }
        if (player == 0 && e == GameEvent.OVER && games.size == 1) Audio.ambience(false)
    }

    fun tap(player: Int) = games.getOrNull(player)?.tap()

    fun setPaused(p: Boolean) = games.forEach { it.paused = p }

    /** Aufruf je Bild aus dem GL-Thread. */
    fun onFrame(infos: List<ViewInfo>) {
        // Im Party-Modus sieht jeder die Hoehe des anderen
        if (games.size == 2) {
            for (i in 0..1) {
                val other = games[1 - i].floors.size
                games[i].markers = listOf(
                    tr(R.string.goal) to games[i].config.targetFloors, tr(R.string.player, 2 - i) to other,
                ).filter { it.second > 0 }
                // Wer zurueckliegt, bekommt einen etwas ruhigeren und tieferen Kran
                games[i].help = ((other - games[i].floors.size) / 8f).coerceIn(0f, 1f)
            }
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastPublish < 33) return
        lastPublish = now
        val list = games.mapIndexed { i, g ->
            val ys = infos.getOrNull(i)?.markerY.orEmpty()
            Hud(
                floors = g.floors.size,
                population = g.population,
                lives = g.lives,
                maxLives = g.config.lives,
                combo = g.combo,
                comboTimer = (g.comboTimer * 100).toInt(),
                timeLeft = kotlin.math.ceil(g.timeLeft).toInt(),
                gainSerial = g.gainSerial,
                lastGain = g.lastGain,
                perfect = g.lastPerfect,
                missSerial = g.missSerial,
                markers = g.markers.mapIndexedNotNull { k, m ->
                    val y = ys.getOrNull(k) ?: return@mapIndexedNotNull null
                    if (y in 0.04f..0.96f) m.first to ((y * 500).toInt() / 500f) else null
                },
                finished = g.finished,
                target = g.config.targetFloors,
                hint = g.floors.isEmpty() && g.missSerial == 0 && g.phase != Game.Phase.FALLING,
                kind = g.blockKind,
                balcony = g.lastBalcony,
                bonusSerial = g.bonusSerial,
                bonus = g.lastBonus,
                checkpoint = g.lastBonusCheckpoint,
            )
        }
        val changed = list.indices.any { list[it] != last[it] }
        if (!changed) return
        list.forEachIndexed { i, h -> last[i] = h }
        val done = games.all { it.finished }
        main.post {
            list.forEachIndexed { i, h -> if (i < huds.size) huds[i] = h }
            allFinished = done
        }
    }

    fun stats(): List<GameStats> = games.map { it.stats() }
}

@Composable
fun GameScreen(
    configs: List<GameConfig>,
    autoplay: Boolean = false,
    onFinish: (List<GameStats>) -> Unit,
    onQuit: () -> Unit,
    onRestart: () -> Unit,
) {
    val context = LocalContext.current
    val night = LocalNight.current
    val session = remember(configs) { GameSession(configs, autoplay) }
    var paused by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var surface by remember { mutableStateOf<GameSurface?>(null) }

    DisposableEffect(lifecycle, surface) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> {
                    surface?.onPause()
                    Audio.ambience(false)
                    if (!session.allFinished) paused = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    surface?.onResume()
                    Audio.ambience(true)
                }
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    // Party wie im Original im Querformat: beide Spieler nebeneinander
    DisposableEffect(configs.size) {
        val activity = context as? android.app.Activity
        if (configs.size > 1) activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            if (configs.size > 1) activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    DisposableEffect(Unit) {
        Audio.ambience(true)
        onDispose {
            Audio.ambience(false)
            surface?.onPause()
        }
    }
    LaunchedEffect(paused) { surface?.queueEvent { session.setPaused(paused) } }
    LaunchedEffect(session.allFinished) {
        if (session.allFinished) {
            kotlinx.coroutines.delay(1400)
            onFinish(session.stats())
        }
    }
    BackHandler { paused = !paused }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                val renderer = GameRenderer(session.games, night, art = { id ->
                    val o = android.graphics.BitmapFactory.Options().apply { inScaled = false }
                    android.graphics.BitmapFactory.decodeResource(ctx.resources, id, o)
                }) { session.onFrame(it) }
                GameSurface(ctx, renderer, configs.size) { session.tap(it) }.also { surface = it }
            },
            modifier = Modifier.fillMaxSize(),
        )
        Row(Modifier.fillMaxSize()) {
            session.huds.forEachIndexed { i, hud ->
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    PlayerHud(hud, session.configs[i], if (configs.size > 1) i + 1 else 0)
                }
                if (i < session.huds.size - 1) Box(Modifier.width(4.dp).fillMaxHeight().background(Color.Black))
            }
        }
        if (configs.size > 1) PartyGauge(session.huds.map { it.floors }, configs.first().targetFloors, Modifier.align(Alignment.Center))
        // Pause-Knopf
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Box(
            Modifier
                .align(if (configs.size > 1) Alignment.TopCenter else Alignment.TopEnd)
                .padding(top = top + 8.dp, end = if (configs.size > 1) 0.dp else 12.dp)
                .size(48.dp)
                .glass(RoundedCornerShape(15.dp))
                .clickable { Audio.play(Sfx.TAP); paused = true },
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(6.dp, 18.dp).background(Palette.Ink, RoundedCornerShape(2.dp)))
                Box(Modifier.size(6.dp, 18.dp).background(Palette.Ink, RoundedCornerShape(2.dp)))
            }
        }
        AnimatedVisibility(paused, enter = fadeIn(), exit = fadeOut()) {
            PauseMenu(
                onResume = { paused = false },
                onRestart = { Award.evaluate(session.stats()); onRestart() },
                onQuit = { Award.evaluate(session.stats()); onQuit() },
            )
        }
    }
}

@Composable
private fun PauseMenu(onResume: () -> Unit, onRestart: () -> Unit, onQuit: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 340.dp)
                .padding(24.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(panelColor())
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OutlinedTitle(tr(R.string.paused), 40.sp)
            Spacer(Modifier.height(18.dp))
            ChunkyButton(tr(R.string.resume), Palette.Green, onClick = onResume)
            Spacer(Modifier.height(6.dp))
            ChunkyButton(tr(R.string.restart), Palette.Blue, onClick = onRestart)
            Spacer(Modifier.height(6.dp))
            ChunkyButton(tr(R.string.quit_to_menu), Palette.Red, onClick = onQuit)
        }
    }
}

@Composable
private fun PlayerHud(hud: Hud, config: GameConfig, player: Int) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val narrow = player > 0
    // Im Querformat liegt die Navigationsleiste rechts ueber dem zweiten Spieler
    val side = if (player == 2) WindowInsets.navigationBars.asPaddingValues().calculateEndPadding(LayoutDirection.Ltr) else 0.dp
    BoxWithConstraints(Modifier.fillMaxSize().padding(end = side)) {
        val h = maxHeight
        // Hoehenmarken: gestrichelte Linie mit Beschriftung rechts
        Canvas(Modifier.fillMaxSize()) {
            for ((_, y) in hud.markers) {
                drawLine(
                    Color.White.copy(alpha = 0.75f), Offset(size.width * 0.08f, y * size.height), Offset(size.width * 0.8f, y * size.height),
                    strokeWidth = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(26f, 18f)),
                )
            }
        }
        // Namensschild wie im Original: weisse Plakette rechts an der Linie
        for ((label, y) in hud.markers) {
            Text(
                label, color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Black,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(y = h * y - 13.dp)
                    .padding(end = 8.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.White.copy(alpha = 0.9f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }

        // Oben: Kombo-Leiste, darunter Leben, Kombo, Zeit und Spielername
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(
                top = top + 8.dp, start = if (player == 2) 42.dp else 12.dp, end = if (player == 1) 42.dp else if (player == 2) 12.dp else 70.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (player > 0) {
                    Text(
                        tr(R.string.player, player), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(playerColor(player).copy(alpha = 0.85f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                ComboBar(hud.comboTimer / 100f, narrow, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (hud.maxLives > 0) {
                    Row(Modifier.glass(RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (k in 0 until hud.maxLives) Heart(k < hud.lives)
                    }
                    Spacer(Modifier.width(10.dp))
                }
                if (hud.combo >= 2) {
                    Column(Modifier.glass(RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 3.dp)) {
                        Text(tr(R.string.combo_label), color = Palette.Ink.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 13.sp)
                        Text("×${hud.combo}", color = Palette.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black, lineHeight = 19.sp)
                    }
                }
            }
        }
        if (config.timeLimit > 0f) {
            Column(Modifier.align(Alignment.TopCenter).padding(top = top + 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val warn = hud.timeLeft <= 10
                Text(
                    "${hud.timeLeft / 60}:${(hud.timeLeft % 60).toString().padStart(2, '0')}",
                    color = if (warn) Color(0xFFD8402F) else Palette.Ink, fontSize = 28.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.glass(RoundedCornerShape(16.dp)).padding(horizontal = 18.dp, vertical = 3.dp),
                )
                BonusPopup(hud)
            }
        }

        // Unten: Einwohner links, Hoehe rechts
        val nf = remember { java.text.NumberFormat.getIntegerInstance() }
        val floorsText = if (hud.target > 0) "${hud.floors} / ${hud.target}" else "${hud.floors}"
        InfoCard(
            tr(R.string.hud_residents), nf.format(hud.population), narrow, { person(it) },
            Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = bottom + 10.dp),
        )
        InfoCard(
            tr(R.string.hud_floors), floorsText, narrow, { tower(it) },
            Modifier.align(Alignment.BottomEnd).padding(end = if (narrow) 40.dp else 10.dp, bottom = bottom + 10.dp),
            progress = if (hud.target > 0) hud.floors.toFloat() / hud.target else 0f,
            accent = if (player > 0) playerColor(player) else Color(0xFF4FA3E3),
        )

        GainPopup(hud, Modifier.align(Alignment.Center).offset(y = if (narrow) h * 0.06f else h * 0.0f))
        PerfectBanner(hud, narrow, Modifier.align(Alignment.Center).offset(y = if (narrow) h * 0.16f else h * 0.1f))

        if (hud.hint) {
            Text(
                tr(R.string.tap_to_drop), color = Color.White, fontSize = if (narrow) 13.sp else 16.sp, fontWeight = FontWeight.Bold,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 6f)),
                modifier = Modifier.align(Alignment.Center).offset(y = h * 0.18f).padding(horizontal = 16.dp),
            )
        }
    }
}

/** Milchglas-Flaeche fuer alle HUD-Teile. */
@Composable
private fun Modifier.glass(shape: androidx.compose.ui.graphics.Shape): Modifier = this
    .shadow(6.dp, shape, ambientColor = Color(0x553A4A66), spotColor = Color(0x663A4A66))
    .clip(shape)
    .background(Brush.verticalGradient(listOf(Color(0xE6F4F8FC), Color(0xC8D6E4F2))))
    .border(1.5.dp, Color.White.copy(alpha = 0.85f), shape)

private fun playerColor(player: Int) = if (player == 1) Color(0xFF3F8FD8) else Color(0xFFE5763A)

@Composable
private fun InfoCard(
    label: String, value: String, narrow: Boolean, icon: (androidx.compose.ui.graphics.drawscope.DrawScope) -> Unit,
    modifier: Modifier, progress: Float = 0f, accent: Color = Color.Transparent,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.glass(shape)) {
        if (progress > 0f) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(accent.copy(alpha = 0.4f), size = Size(size.width * progress.coerceIn(0f, 1f), size.height))
            }
        }
        Row(Modifier.padding(horizontal = if (narrow) 10.dp else 13.dp, vertical = if (narrow) 4.dp else 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(if (narrow) 18.dp else 24.dp)) { icon(this) }
            Spacer(Modifier.width(if (narrow) 7.dp else 10.dp))
            Column {
                Text(label, color = Palette.Ink.copy(alpha = 0.7f), fontSize = if (narrow) 10.sp else 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp)
                Text(value, color = Palette.Ink, fontSize = if (narrow) 16.sp else 21.sp, fontWeight = FontWeight.Black, lineHeight = if (narrow) 18.sp else 24.sp)
            }
        }
    }
}

private val IconInk = Color(0xFF50647E)

private fun person(d: androidx.compose.ui.graphics.drawscope.DrawScope) {
    val w = d.size.width
    d.drawCircle(IconInk, w * 0.22f, Offset(w / 2, w * 0.27f))
    d.drawArc(IconInk, 180f, 180f, true, Offset(w * 0.08f, w * 0.55f), Size(w * 0.84f, w * 0.84f))
}

private fun tower(d: androidx.compose.ui.graphics.drawscope.DrawScope) {
    val w = d.size.width
    val r = androidx.compose.ui.geometry.CornerRadius(w * 0.04f)
    d.drawRect(IconInk, Offset(w * 0.46f, 0f), Size(w * 0.08f, w * 0.2f))
    d.drawRoundRect(IconInk, Offset(w * 0.22f, w * 0.16f), Size(w * 0.56f, w * 0.84f), r)
    for (row in 0..2) for (k in 0..1) d.drawRect(Color.White, Offset(w * (0.33f + k * 0.2f), w * (0.27f + row * 0.21f)), Size(w * 0.13f, w * 0.12f))
}

@Composable
private fun ComboBar(fill: Float, small: Boolean, modifier: Modifier) {
    Row(modifier.height(if (small) 34.dp else 48.dp).glass(RoundedCornerShape(16.dp)).padding(start = 7.dp, end = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        StarIcon(true, Modifier.size(if (small) 24.dp else 34.dp))
        Spacer(Modifier.width(4.dp))
        Canvas(Modifier.weight(1f).height(if (small) 14.dp else 20.dp)) {
            val r = size.height / 2
            val corner = androidx.compose.ui.geometry.CornerRadius(r)
            drawRoundRect(Color(0xFF8C9BB0), cornerRadius = corner)
            drawRoundRect(Color(0x33203050), size = Size(size.width, size.height * 0.35f), cornerRadius = corner)
            val k = fill.coerceIn(0f, 1f)
            if (k > 0.02f) {
                val w = (size.width * k).coerceAtLeast(size.height)
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Color(0xFF39C08A), Color(0xFFA6D84E), Color(0xFFFFD24A)), endX = size.width),
                    size = Size(w, size.height), cornerRadius = corner,
                )
                drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(r * 0.5f, size.height * 0.14f), Size(w - r, size.height * 0.24f), corner)
                drawCircle(Brush.radialGradient(listOf(Color.White, Color(0x00FFF3B0)), Offset(w - r, r), r * 1.5f), r * 1.5f, Offset(w - r, r))
            }
            drawRoundRect(Color.White.copy(alpha = 0.9f), cornerRadius = corner, style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
        }
    }
}

@Composable
private fun Heart(full: Boolean) {
    Canvas(Modifier.size(22.dp, 20.dp)) {
        val w = size.width
        val hh = size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w / 2, hh * 0.95f)
            cubicTo(-w * 0.15f, hh * 0.45f, w * 0.15f, -hh * 0.15f, w / 2, hh * 0.28f)
            cubicTo(w * 0.85f, -hh * 0.15f, w * 1.15f, hh * 0.45f, w / 2, hh * 0.95f)
            close()
        }
        if (full) {
            drawPath(path, Brush.verticalGradient(listOf(Color(0xFFFF8A8A), Color(0xFFE02F45))))
            drawCircle(Color.White.copy(alpha = 0.7f), w * 0.09f, Offset(w * 0.3f, hh * 0.32f))
        } else {
            drawPath(path, Color(0xFFCAD2DE))
        }
        drawPath(path, if (full) Color(0xFFB3243A) else Color(0xFF93A1B5), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
    }
}

fun kindColor(kind: Kind) = when (kind) {
    Kind.BLUE -> Color(0xFF4C8FC6)
    Kind.RED -> Color(0xFFE0603F)
    Kind.GREEN -> Color(0xFF3FA08F)
    Kind.YELLOW -> Color(0xFFF0A540)
}

@Composable
private fun GainPopup(hud: Hud, modifier: Modifier) {
    val anim = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(0) }
    LaunchedEffect(hud.gainSerial) {
        if (hud.gainSerial == 0) return@LaunchedEffect
        shown = hud.lastGain
        anim.snapTo(1f)
        anim.animateTo(0f, tween(1400))
    }
    if (anim.value > 0f) {
        Box(modifier.offset(y = (-24).dp * (1f - anim.value))) {
            Column(Modifier.scale(0.8f + 0.2f * anim.value), horizontalAlignment = Alignment.CenterHorizontally) {
                OutlinedTitle("+$shown", 30.sp, fill = Brush.verticalGradient(listOf(Color.White, Color(0xFFFFF0D0))), outline = Gold, outlineWidth = 5.dp)
                OutlinedTitle(tr(R.string.hud_residents), 13.sp, fill = Brush.verticalGradient(listOf(Color.White, Color.White)), outline = Gold, outlineWidth = 3.dp)
            }
        }
    }
}

/** Zeitbonus unter der Uhr. */
@Composable
private fun BonusPopup(hud: Hud) {
    val anim = remember { Animatable(0f) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(hud.bonusSerial) {
        if (hud.bonusSerial == 0) return@LaunchedEffect
        val sec = java.text.DecimalFormat("0.#").format(hud.bonus)
        text = if (hud.checkpoint) tr(R.string.checkpoint) + "\n" + tr(R.string.plus_seconds, sec) else tr(R.string.plus_seconds, sec)
        anim.snapTo(1f)
        anim.animateTo(0f, tween(if (hud.checkpoint) 2200 else 1100))
    }
    if (anim.value > 0f) {
        OutlinedTitle(
            text, if (hud.checkpoint) 24.sp else 20.sp, modifier = Modifier.scale(0.85f + 0.15f * anim.value),
            fill = Brush.verticalGradient(listOf(Color(0xFFE6FFFB), Color(0xFF49D6C0))), outlineWidth = 5.dp,
        )
    }
}

@Composable
private fun PerfectBanner(hud: Hud, narrow: Boolean, modifier: Modifier) {
    val anim = remember { Animatable(0f) }
    var text by remember { mutableStateOf("") }
    var good by remember { mutableStateOf(true) }
    LaunchedEffect(hud.gainSerial) {
        if (hud.gainSerial == 0 || !hud.perfect) return@LaunchedEffect
        val word = tr(if (hud.balcony) R.string.perfect_balcony else R.string.perfect)
        text = if (hud.combo >= 2) word + "\n" + tr(R.string.combo, hud.combo) else word
        good = true
        anim.snapTo(0.01f)
        anim.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        kotlinx.coroutines.delay(500)
        anim.animateTo(0f, tween(250))
    }
    LaunchedEffect(hud.missSerial) {
        if (hud.missSerial == 0) return@LaunchedEffect
        text = tr(R.string.miss)
        good = false
        anim.snapTo(0.01f)
        anim.animateTo(1f, spring(dampingRatio = 0.5f))
        kotlinx.coroutines.delay(450)
        anim.animateTo(0f, tween(250))
    }
    if (anim.value > 0f) {
        Box(modifier.scale(anim.value), contentAlignment = Alignment.Center) {
            if (good) {
                Canvas(Modifier.size(if (narrow) 220.dp else 320.dp)) {
                    // Strahlen hinter dem Schriftzug
                    val c = Offset(size.width / 2, size.height / 2)
                    for (k in 0 until 14) {
                        val a = k * 2 * Math.PI / 14 + 0.2
                        val half = 0.07
                        val len = size.width * if (k % 2 == 0) 0.5f else 0.38f
                        val ray = androidx.compose.ui.graphics.Path().apply {
                            moveTo(c.x, c.y)
                            lineTo(c.x + (len * kotlin.math.cos(a - half)).toFloat(), c.y + (len * kotlin.math.sin(a - half)).toFloat())
                            lineTo(c.x + (len * kotlin.math.cos(a + half)).toFloat(), c.y + (len * kotlin.math.sin(a + half)).toFloat())
                            close()
                        }
                        drawPath(ray, Brush.radialGradient(listOf(Color(0xCCFFF3B8), Color(0x00FFE58A)), c, len))
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                text.split("\n").forEachIndexed { i, line -> ArcTitle(line, if (i > 0) 24.sp else if (line.length > 10) 28.sp else if (narrow) 34.sp else 46.sp, good) }
            }
        }
    }
}

private val Gold = Color(0xFFA3611B)

/** Goldener Schriftzug auf einem flachen Bogen, jeder Buchstabe leicht gedreht. */
@Composable
private fun ArcTitle(text: String, size: androidx.compose.ui.unit.TextUnit, good: Boolean) {
    val mid = (text.length - 1) / 2f
    Row(verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { i, ch ->
            val t = if (mid == 0f) 0f else (i - mid) / mid
            Box(Modifier.graphicsLayer { rotationZ = t * 9f; translationY = t * t * size.toPx() * 0.28f }) {
                OutlinedTitle(
                    ch.toString(), size, outline = if (good) Gold else Color(0xFF8E2418), outlineWidth = 7.dp,
                    fill = if (good) Brush.verticalGradient(listOf(Color(0xFFFFF6B8), Color(0xFFFFD34A), Color(0xFFF6A91E)))
                    else Brush.verticalGradient(listOf(Color(0xFFFFD0C4), Color(0xFFE85A4A))),
                )
            }
        }
    }
}

/** Hoehenvergleich in der Mitte des geteilten Bildschirms. */
@Composable
private fun PartyGauge(floors: List<Int>, target: Int, modifier: Modifier) {
    val max = target.coerceAtLeast(1)
    val colors = listOf(playerColor(1), playerColor(2))
    BoxWithConstraints(modifier.fillMaxHeight(0.62f).width(56.dp)) {
        val barH = maxHeight
        Box(
            Modifier
                .align(Alignment.Center)
                .width(14.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(7.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFFFD24A), Color(0xFFF2A33C), Color(0xFF5AB0E8), Color(0xFF3F8FD8))))
                .border(2.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(7.dp)),
        )
        floors.forEachIndexed { i, f ->
            val frac = (f.toFloat() / max).coerceIn(0f, 1f)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(x = if (i == 0) (-14).dp else 14.dp, y = -(barH - 26.dp) * frac)
                    .size(30.dp, 26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors[i % 2])
                    .border(2.dp, Color.White, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("$f", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}
