package de.tonyapps.towerbloxx.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.tonyapps.towerbloxx.game.Kind
import de.tonyapps.towerbloxx.game.Modes
import de.tonyapps.towerbloxx.game.Roof
import org.json.JSONArray
import org.json.JSONObject

/** Texte ohne Compose-Kontext; folgt der Sprache des Geraets. */
object AppContext {
    lateinit var app: Context
}

fun tr(id: Int, vararg args: Any): String = AppContext.app.getString(id, *args)

data class Score(val population: Int, val floors: Int, val date: Long)

data class Plot(val kind: Kind, val floors: Int, val population: Int, val roof: Roof = Roof.NONE)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Einstellungen und Spielstaende in den SharedPreferences. */
object Store {
    private lateinit var prefs: SharedPreferences

    var sound by mutableStateOf(true); private set
    var music by mutableStateOf(true); private set
    var vibration by mutableStateOf(true); private set
    var theme by mutableStateOf(ThemeMode.SYSTEM); private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("tower", Context.MODE_PRIVATE)
        sound = prefs.getBoolean("sound", true)
        music = prefs.getBoolean("music", true)
        vibration = prefs.getBoolean("vibration", true)
        theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", "SYSTEM")!!) }.getOrDefault(ThemeMode.SYSTEM)
    }

    fun changeSound(v: Boolean) { sound = v; prefs.edit().putBoolean("sound", v).apply() }
    fun changeMusic(v: Boolean) { music = v; prefs.edit().putBoolean("music", v).apply() }
    fun changeVibration(v: Boolean) { vibration = v; prefs.edit().putBoolean("vibration", v).apply() }
    fun changeTheme(v: ThemeMode) { theme = v; prefs.edit().putString("theme", v.name).apply() }

    // ------------------------------------------------------------ Ruhmeshalle

    fun quickScores(): List<Score> = readScores("quick")
    fun timeScores(): List<Score> = readScores(TIME)

    /** Eigene Liste seit 1.3: mit Kontrollpunkten sind die alten Zwei-Minuten-Ergebnisse nicht vergleichbar. */
    const val TIME = "time2"

    private fun readScores(key: String): List<Score> {
        val arr = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrDefault(JSONArray())
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            Score(o.getInt("p"), o.getInt("f"), o.getLong("d"))
        }
    }

    /** Traegt ein Ergebnis ein; liefert den Platz (0 = Rekord) oder -1. */
    fun addScore(key: String, s: Score, byFloors: Boolean = false): Int {
        val list = (readScores(key) + s).sortedWith(
            if (byFloors) compareByDescending<Score> { it.floors }.thenByDescending { it.population }
            else compareByDescending<Score> { it.population }.thenByDescending { it.floors },
        ).take(10)
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("p", it.population).put("f", it.floors).put("d", it.date)) }
        prefs.edit().putString(key, arr.toString()).apply()
        return list.indexOf(s)
    }

    fun clearScores() {
        prefs.edit().remove("quick").remove("time").remove(TIME).remove("stars").remove("awards").remove("seconds").remove("roofs").apply()
        for (d in 0 until Modes.DISTRICTS) resetCity(d)
    }

    // ------------------------------------------------------------ Herausforderung

    fun stars(): IntArray {
        val s = prefs.getString("stars", "") ?: ""
        return IntArray(LEVELS) { i -> s.getOrNull(i)?.digitToIntOrNull() ?: 0 }
    }

    fun setStars(level: Int, stars: Int) {
        val all = stars()
        if (stars <= all[level]) return
        all[level] = stars
        prefs.edit().putString("stars", all.joinToString("")).apply()
    }

    /** Level i ist offen, wenn i == 0 oder das vorige geschafft ist. */
    fun unlocked(level: Int): Boolean = level == 0 || stars()[level - 1] > 0

    const val LEVELS = 15

    // ------------------------------------------------------------ Stadt

    const val CITY = Modes.GRID

    /** Der erste Bezirk ist die Stadt aus den frueheren Versionen. */
    private fun cityKey(d: Int) = if (d == 0) "city" else "city$d"

    fun city(district: Int = 0): Array<Plot?> {
        val arr = runCatching { JSONArray(prefs.getString(cityKey(district), "[]")) }.getOrDefault(JSONArray())
        val plots = arrayOfNulls<Plot>(CITY * CITY)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val idx = o.getInt("i")
            val roof = runCatching { Roof.valueOf(o.getString("r")) }.getOrNull()
            if (idx in plots.indices) {
                val kind = Kind.valueOf(o.getString("k"))
                val floors = o.getInt("f")
                plots[idx] = Plot(kind, floors, o.getInt("p"), roof ?: if (floors >= Modes.cityCap(kind)) Roof.NORMAL else Roof.NONE)
            }
        }
        return plots
    }

    fun population(district: Int) = city(district).filterNotNull().sumOf { it.population }

    /** Hoechste je erreichte Einwohnerzahl: Freischaltungen gehen nie verloren. */
    fun bestPopulation(district: Int) = maxOf(prefs.getInt(cityKey(district) + "-max", 0), population(district))

    fun unlocked(district: Int): Set<Modes.Unlock> = Modes.unlocked(district, bestPopulation(district)) +
        // Schon gebaute Haustypen aus alten Spielstaenden bleiben erlaubt
        city(district).filterNotNull().mapNotNull { Modes.kindUnlock(it.kind) }

    fun districtOpen(district: Int): Boolean = district == 0 || Modes.Unlock.DISTRICT in unlocked(district - 1)

    fun setPlot(district: Int, index: Int, plot: Plot?) {
        val plots = city(district)
        val best = bestPopulation(district)
        plots[index] = plot
        val arr = JSONArray()
        plots.forEachIndexed { i, p ->
            if (p != null) {
                arr.put(JSONObject().put("i", i).put("k", p.kind.name).put("f", p.floors).put("p", p.population).put("r", p.roof.name))
            }
        }
        val now = plots.filterNotNull().sumOf { it.population }
        prefs.edit().putString(cityKey(district), arr.toString()).putInt(cityKey(district) + "-max", maxOf(best, now)).apply()
    }

    fun resetCity(district: Int) = prefs.edit().remove(cityKey(district)).remove(cityKey(district) + "-max").apply()

    // ------------------------------------------------------------ Auszeichnungen

    fun awards(): Set<String> = prefs.getStringSet("awards", emptySet())!!.toSet()

    fun addAwards(names: Collection<String>) {
        if (names.isNotEmpty()) prefs.edit().putStringSet("awards", awards() + names).apply()
    }

    var seconds: Float
        get() = prefs.getFloat("seconds", 0f)
        set(v) = prefs.edit().putFloat("seconds", v).apply()

    /** Haustypen, auf denen schon ein Spezialdach sass. */
    fun roofs(): Set<String> = prefs.getStringSet("roofs", emptySet())!!.toSet()

    fun addRoof(k: Kind) = prefs.edit().putStringSet("roofs", roofs() + k.name).apply()
}
