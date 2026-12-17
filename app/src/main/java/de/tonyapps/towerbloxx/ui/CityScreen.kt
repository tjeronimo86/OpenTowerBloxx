package de.tonyapps.towerbloxx.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.tonyapps.towerbloxx.R
import de.tonyapps.towerbloxx.audio.Audio
import de.tonyapps.towerbloxx.audio.Sfx
import de.tonyapps.towerbloxx.data.Plot
import de.tonyapps.towerbloxx.data.Store
import de.tonyapps.towerbloxx.data.tr
import de.tonyapps.towerbloxx.game.Kind
import de.tonyapps.towerbloxx.game.Modes
import de.tonyapps.towerbloxx.game.Roof
import java.text.NumberFormat
import kotlin.math.roundToInt

private const val N = Store.CITY

fun neighbours(plots: Array<Plot?>, index: Int): Set<Kind> {
    val r = index / N
    val c = index % N
    return listOf(r - 1 to c, r + 1 to c, r to c - 1, r to c + 1)
        .filter { (a, b) -> a in 0 until N && b in 0 until N }
        .mapNotNull { (a, b) -> plots[a * N + b]?.kind }
        .toSet()
}

fun kindName(k: Kind) = tr(
    when (k) {
        Kind.BLUE -> R.string.kind_blue
        Kind.RED -> R.string.kind_red
        Kind.GREEN -> R.string.kind_green
        Kind.YELLOW -> R.string.kind_yellow
    },
)

private fun kindNeed(k: Kind) = when (k) {
    Kind.BLUE -> ""
    Kind.RED -> tr(R.string.need_red)
    Kind.GREEN -> tr(R.string.need_green)
    Kind.YELLOW -> tr(R.string.need_yellow)
}

fun roofName(k: Kind) = tr(
    when (k) {
        Kind.BLUE -> R.string.roof_blue
        Kind.RED -> R.string.roof_red
        Kind.GREEN -> R.string.roof_green
        Kind.YELLOW -> R.string.roof_yellow
    },
)

fun districtName(d: Int) = tr(listOf(R.string.district_0, R.string.district_1, R.string.district_2)[d])

fun unlockName(u: Modes.Unlock): String = when (u) {
    Modes.Unlock.RED -> kindName(Kind.RED)
    Modes.Unlock.GREEN -> kindName(Kind.GREEN)
    Modes.Unlock.YELLOW -> kindName(Kind.YELLOW)
    Modes.Unlock.ROOF_BLUE -> tr(R.string.special_roof, roofName(Kind.BLUE))
    Modes.Unlock.ROOF_RED -> tr(R.string.special_roof, roofName(Kind.RED))
    Modes.Unlock.ROOF_GREEN -> tr(R.string.special_roof, roofName(Kind.GREEN))
    Modes.Unlock.ROOF_YELLOW -> tr(R.string.special_roof, roofName(Kind.YELLOW))
    Modes.Unlock.DISTRICT -> tr(R.string.next_district)
    Modes.Unlock.COMPLETE -> tr(R.string.district_complete)
}

@Composable
fun CityScreen(start: Int, onBack: () -> Unit, onBuild: (Kind, Int, Int) -> Unit) {
    var district by remember { mutableIntStateOf(start) }
    var plots by remember(district) { mutableStateOf(Store.city(district)) }
    val unlocked = remember(district, plots) { Store.unlocks(district) }
    val blocked = Modes.blocked(district)
    fun can(k: Kind, nb: Set<Kind>) = Modes.allowed(k, nb) && Modes.kindUnlock(k).let { it == null || it in unlocked }
    var selected by remember(district) { mutableIntStateOf(-1) }
    var choice by remember { mutableStateOf(Kind.BLUE) }
    var confirmReset by remember { mutableStateOf(false) }
    val nf = NumberFormat.getIntegerInstance()
    val night = LocalNight.current

    Page(tr(R.string.city_title), onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            DistrictTabs(district) { district = it; confirmReset = false }
            Spacer(Modifier.height(8.dp))
            OutlinedTitle(
                tr(R.string.city_population, nf.format(plots.filterNotNull().sumOf { it.population })), 22.sp,
                Modifier.fillMaxWidth(),
                fill = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White, Color(0xFFD7F0FF))),
                outlineWidth = 5.dp,
            )
            MilestoneBar(district, plots)
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(330.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (night) Color(0x66000000) else Color(0x33FFFFFF)),
            ) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(330.dp)
                        .pointerInput(plots, district) {
                            detectTapGestures { p ->
                                val geo = Geo(size.width.toFloat(), size.height.toFloat())
                                val idx = geo.hit(p)
                                if (idx >= 0 && idx !in blocked) {
                                    Audio.play(Sfx.TAP)
                                    selected = idx
                                    val nb = neighbours(plots, idx)
                                    choice = Kind.entries.lastOrNull { can(it, nb) } ?: Kind.BLUE
                                    plots[idx]?.let { if (can(it.kind, nb)) choice = it.kind }
                                }
                            }
                        },
                ) {
                    val geo = Geo(size.width, size.height)
                    val order = (0 until N * N).sortedBy { (it / N) + (it % N) }
                    for (i in order) {
                        val center = geo.center(i)
                        if (i in blocked) {
                            scenery(this, center, geo.tw, geo.th, district, night)
                            continue
                        }
                        tile(this, center, geo.tw, geo.th, i == selected, night)
                        plots[i]?.let { building(this, center, geo.tw, geo.th, it) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (selected < 0) {
                Card { Text(tr(R.string.city_rules), color = textColor(), fontSize = 15.sp) }
            } else {
                val plot = plots[selected]
                val nb = neighbours(plots, selected)
                Card {
                    Text(
                        plot?.let { "${kindName(it.kind)} · ${it.floors} · ${tr(R.string.city_population, nf.format(it.population))}" } ?: tr(R.string.plot_empty),
                        color = textColor(), fontWeight = FontWeight.Black, fontSize = 17.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(tr(R.string.choose_building), color = subColor(), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    for (k in Kind.entries) {
                        val ok = can(k, nb)
                        val open = Modes.kindUnlock(k).let { it == null || it in unlocked }
                        KindRow(k, ok, k == choice, open, Modes.roofUnlock(k) in unlocked) { if (ok) choice = k }
                    }
                    if (plot != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(tr(R.string.city_better), color = subColor(), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    ChunkyButton(
                        if (plot == null) tr(R.string.build) else tr(R.string.rebuild), Palette.Green,
                        enabled = can(choice, nb),
                    ) { onBuild(choice, selected, district) }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (!confirmReset) {
                ChunkyButton(tr(R.string.reset_city), Color(0xFF8A94A6)) { confirmReset = true }
            } else {
                Card {
                    Text(tr(R.string.reset_city_confirm), color = textColor())
                    Spacer(Modifier.height(8.dp))
                    Row {
                        ChunkyButton(tr(R.string.cancel), Color(0xFF8A94A6), Modifier.weight(1f)) { confirmReset = false }
                        Spacer(Modifier.width(10.dp))
                        ChunkyButton(tr(R.string.confirm), Palette.Red, Modifier.weight(1f)) {
                            Store.resetCity(district)
                            plots = Store.city(district)
                            selected = -1
                            confirmReset = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KindRow(k: Kind, ok: Boolean, chosen: Boolean, open: Boolean, special: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (chosen) kindColor(k).copy(alpha = 0.3f) else Color.Transparent)
            .border(2.dp, if (chosen) kindColor(k) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(enabled = ok) { Audio.play(Sfx.TAP); onClick() }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(if (ok) kindColor(k) else Color(0xFFB0B7C3)).border(2.dp, Palette.Ink, RoundedCornerShape(7.dp)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(kindName(k), color = if (ok) textColor() else subColor(), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                when {
                    !open -> tr(R.string.locked)
                    !ok -> kindNeed(k)
                    special -> tr(R.string.floors_cap, Modes.cityCap(k)) + " · " + tr(R.string.special_roof, roofName(k))
                    else -> tr(R.string.floors_cap, Modes.cityCap(k))
                },
                color = subColor(), fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DistrictTabs(current: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        for (d in 0 until Modes.DISTRICTS) {
            val open = Store.districtOpen(d)
            val on = d == current
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) Palette.Blue else if (open) panelColor() else Color(0x88808A9C))
                    .border(2.dp, Palette.Ink, RoundedCornerShape(14.dp))
                    .clickable(enabled = open) { Audio.play(Sfx.TAP); onSelect(d) }
                    .padding(vertical = 9.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (open) districtName(d) else tr(R.string.locked), maxLines = 1,
                    color = if (on || !open) Color.White else textColor(), fontSize = 13.sp, fontWeight = FontWeight.Black,
                )
            }
        }
    }
}

/** Fortschritt bis zum letzten Meilenstein, darunter das naechste Ziel. */
@Composable
private fun MilestoneBar(district: Int, plots: Array<Plot?>) {
    val stones = Modes.milestones(district)
    val now = remember(district, plots) { Store.bestPopulation(district) }
    val next = stones.firstOrNull { now < it.population }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val r = size.height / 2
            val span = size.width - 2 * r
            // Gleich breite Abschnitte, damit auch die ersten Ziele sichtbar sind
            var filled = 0f
            var from = 0
            for (m in stones) {
                filled += ((now - from).toFloat() / (m.population - from)).coerceIn(0f, 1f)
                from = m.population
            }
            val corner = androidx.compose.ui.geometry.CornerRadius(r * 0.7f)
            val y = size.height * 0.2f
            val h = size.height * 0.6f
            drawRoundRect(Color.White.copy(alpha = 0.85f), Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h), corner)
            drawRoundRect(Color(0xFF6BDB5A), Offset(0f, y), androidx.compose.ui.geometry.Size(r + span * filled / stones.size, h), corner)
            drawRoundRect(Palette.Ink, Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h), corner, style = Stroke(4f))
            stones.forEachIndexed { i, m ->
                val c = Offset(r + span * (i + 1f) / stones.size, size.height / 2)
                drawCircle(if (now >= m.population) Color(0xFFFFC531) else Color.White, r * 0.85f, c)
                drawCircle(Palette.Ink, r * 0.85f, c, style = Stroke(4f))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (next == null) tr(R.string.district_complete)
            else tr(R.string.next_goal, NumberFormat.getIntegerInstance().format(next.population), unlockName(next.unlock)),
            color = textColor(), fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(panelColor()).padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

/** Isometrisches Raster. */
private class Geo(w: Float, h: Float) {
    val tw = minOf(w / (N + 0.6f), h / (N * 0.5f + 3.2f) * 2f)
    val th = tw / 2f
    private val ox = w / 2f
    private val oy = h - (N * th) - th * 0.3f

    fun center(i: Int): Offset {
        val r = i / N
        val c = i % N
        return Offset(ox + (c - r) * tw / 2f, oy + (c + r) * th / 2f + th / 2f)
    }

    fun hit(p: Offset): Int {
        val a = (p.x - ox) / (tw / 2f)
        val b = (p.y - oy - th / 2f) / (th / 2f)
        val c = ((a + b) / 2f).roundToInt()
        val r = ((b - a) / 2f).roundToInt()
        return if (r in 0 until N && c in 0 until N) r * N + c else -1
    }
}

private fun diamond(center: Offset, tw: Float, th: Float) = Path().apply {
    moveTo(center.x, center.y - th / 2); lineTo(center.x + tw / 2, center.y); lineTo(center.x, center.y + th / 2); lineTo(center.x - tw / 2, center.y); close()
}

private fun tile(d: DrawScope, center: Offset, tw: Float, th: Float, selected: Boolean, night: Boolean) {
    val p = diamond(center, tw * 0.96f, th * 0.96f)
    d.drawPath(p, if (night) Color(0xFF2E5A3A) else Color(0xFF7ED35A))
    val inner = diamond(center, tw * 0.62f, th * 0.62f)
    d.drawPath(inner, if (night) Color(0xFF4A4A55) else Color(0xFFC9C2B2))
    d.drawPath(p, if (selected) Color(0xFFFFE14D) else Palette.Ink.copy(alpha = 0.35f), style = Stroke(if (selected) 6f else 2f))
}

/** Unbebaubare Felder: Hafenbecken mit Wellen oder Park mit Baeumen. */
private fun scenery(d: DrawScope, center: Offset, tw: Float, th: Float, district: Int, night: Boolean) {
    val p = diamond(center, tw * 0.96f, th * 0.96f)
    if (district == 1) {
        d.drawPath(p, if (night) Color(0xFF1F4A78) else Color(0xFF4FB4EC))
        for (k in -1..1) {
            val o = Offset(center.x + k * tw * 0.14f, center.y + k * th * 0.12f)
            d.drawLine(Color.White.copy(alpha = 0.6f), Offset(o.x - tw * 0.09f, o.y), Offset(o.x + tw * 0.09f, o.y), 3f)
        }
    } else {
        d.drawPath(p, if (night) Color(0xFF24502E) else Color(0xFF5DBB48))
        for ((dx, dy) in listOf(0f to -0.2f, -0.2f to 0.02f, 0.2f to 0.02f, 0f to 0.2f)) {
            val o = Offset(center.x + dx * tw, center.y + dy * th)
            d.drawLine(Color(0xFF7A5230), o, Offset(o.x, o.y - th * 0.2f), 5f)
            d.drawCircle(if (night) Color(0xFF1E6B35) else Color(0xFF2F9A45), th * 0.17f, Offset(o.x, o.y - th * 0.3f))
            d.drawCircle(Palette.Ink.copy(alpha = 0.6f), th * 0.17f, Offset(o.x, o.y - th * 0.3f), style = Stroke(2f))
        }
    }
    d.drawPath(p, Palette.Ink.copy(alpha = 0.35f), style = Stroke(2f))
}

private fun building(d: DrawScope, center: Offset, tw: Float, th: Float, plot: Plot) {
    val c = kindColor(plot.kind)
    val w = tw * 0.31f
    val hgt = (plot.floors * th * 0.09f).coerceAtLeast(th * 0.25f)
    val base = Offset(center.x, center.y + th * 0.155f)
    // Linke Seite, rechte Seite, Dach
    val left = Path().apply {
        moveTo(base.x - w, base.y - w / 2); lineTo(base.x, base.y); lineTo(base.x, base.y - hgt); lineTo(base.x - w, base.y - w / 2 - hgt); close()
    }
    val right = Path().apply {
        moveTo(base.x, base.y); lineTo(base.x + w, base.y - w / 2); lineTo(base.x + w, base.y - w / 2 - hgt); lineTo(base.x, base.y - hgt); close()
    }
    val top = Path().apply {
        moveTo(base.x, base.y - hgt); lineTo(base.x + w, base.y - w / 2 - hgt); lineTo(base.x, base.y - w - hgt); lineTo(base.x - w, base.y - w / 2 - hgt); close()
    }
    d.drawPath(left, c)
    d.drawPath(right, c.darken(0.28f))
    d.drawPath(top, c.lighten(0.4f))
    // Fensterreihen
    val rows = (hgt / (th * 0.09f)).toInt().coerceAtMost(60)
    for (k in 0 until rows step 1) {
        val y = base.y - th * 0.045f - k * th * 0.09f
        if (y < base.y - hgt + th * 0.03f) break
        d.drawLine(Color.White.copy(alpha = 0.7f), Offset(base.x - w * 0.8f, y - w * 0.4f + w * 0.1f), Offset(base.x - w * 0.2f, y - w * 0.1f + w * 0.1f), 2.5f)
        d.drawLine(Color.White.copy(alpha = 0.45f), Offset(base.x + w * 0.2f, y - w * 0.1f + w * 0.1f), Offset(base.x + w * 0.8f, y - w * 0.4f + w * 0.1f), 2.5f)
    }
    d.drawPath(left, Palette.Ink, style = Stroke(2.5f))
    d.drawPath(right, Palette.Ink, style = Stroke(2.5f))
    d.drawPath(top, Palette.Ink, style = Stroke(2.5f))
    // Dach, wenn das Gebaeude fertig ist
    if (plot.roof == Roof.SPECIAL) {
        specialRoof(d, Offset(base.x, base.y - w / 2 - hgt), w, plot.kind)
    } else if (plot.roof == Roof.NORMAL) {
        val apex = Offset(base.x, base.y - hgt - w * 1.3f)
        val roofL = Path().apply { moveTo(base.x - w, base.y - w / 2 - hgt); lineTo(base.x, base.y - hgt); lineTo(apex.x, apex.y); close() }
        val roofR = Path().apply { moveTo(base.x, base.y - hgt); lineTo(base.x + w, base.y - w / 2 - hgt); lineTo(apex.x, apex.y); close() }
        d.drawPath(roofL, Color(0xFFD4553A))
        d.drawPath(roofR, Color(0xFF9C3A26))
        d.drawPath(roofL, Palette.Ink, style = Stroke(2.5f))
        d.drawPath(roofR, Palette.Ink, style = Stroke(2.5f))
    }
}

/** Kleine Fassung der Spezialdaecher aus dem Spiel; [o] ist die Mitte der Dachflaeche. */
private fun specialRoof(d: DrawScope, o: Offset, w: Float, kind: Kind) {
    val line = Stroke(2.5f)
    fun shape(c: Color, vararg pts: Pair<Float, Float>) {
        val p = Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(o.x + x * w, o.y + y * w) else p.lineTo(o.x + x * w, o.y + y * w) }
        p.close()
        d.drawPath(p, c)
        d.drawPath(p, Palette.Ink, style = line)
    }
    when (kind) {
        Kind.BLUE -> {
            d.drawCircle(Color(0xFF5AA8F0), w * 0.62f, Offset(o.x, o.y - w * 0.2f))
            d.drawCircle(Palette.Ink, w * 0.62f, Offset(o.x, o.y - w * 0.2f), style = line)
            d.drawLine(Palette.Ink, Offset(o.x, o.y - w * 0.35f), Offset(o.x + w * 0.75f, o.y - w * 1.15f), w * 0.3f)
            d.drawLine(Color.White, Offset(o.x, o.y - w * 0.35f), Offset(o.x + w * 0.72f, o.y - w * 1.12f), w * 0.2f)
        }
        Kind.RED -> {
            shape(Color(0xFFFFF2DC), -0.5f to 0.2f, 0.5f to 0.2f, 0.3f to -1f, -0.3f to -1f)
            shape(Color(0xFFD4553A), -0.4f to -0.95f, 0.4f to -0.95f, 0f to -1.45f)
            for (k in 0..3) {
                val a = 0.4 + k * Math.PI / 2
                val c = Offset(o.x, o.y - w * 0.95f)
                d.drawLine(Palette.Ink, c, Offset(c.x + (w * 0.85f * kotlin.math.cos(a)).toFloat(), c.y + (w * 0.85f * kotlin.math.sin(a)).toFloat()), w * 0.12f)
            }
        }
        Kind.GREEN -> {
            shape(Color(0xFFC8F4FF), -0.6f to 0.1f, 0.3f to 0.1f, 0.3f to -0.5f, -0.15f to -0.85f, -0.6f to -0.5f)
            d.drawCircle(Color(0xFF2F9A45), w * 0.3f, Offset(o.x + w * 0.5f, o.y - w * 0.35f))
            d.drawCircle(Palette.Ink, w * 0.3f, Offset(o.x + w * 0.5f, o.y - w * 0.35f), style = line)
        }
        Kind.YELLOW -> shape(
            Color(0xFFFFC531), -0.7f to 0.15f, 0.7f to 0.15f, 0.85f to -0.9f, 0.4f to -0.4f, 0f to -1.15f, -0.4f to -0.4f, -0.85f to -0.9f,
        )
    }
}
