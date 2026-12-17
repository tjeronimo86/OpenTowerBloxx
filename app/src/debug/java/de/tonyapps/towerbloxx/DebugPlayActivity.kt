package de.tonyapps.towerbloxx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.tonyapps.towerbloxx.data.Plot
import de.tonyapps.towerbloxx.data.Store
import de.tonyapps.towerbloxx.data.ThemeMode
import de.tonyapps.towerbloxx.game.Kind
import de.tonyapps.towerbloxx.game.Modes
import de.tonyapps.towerbloxx.game.Roof
import de.tonyapps.towerbloxx.ui.Screen
import de.tonyapps.towerbloxx.ui.TowerApp
import de.tonyapps.towerbloxx.ui.TowerTheme

/**
 * Nur fuer die automatische Pruefung in tools/ci/verify.sh:
 * startet einen Modus direkt, der Computer spielt selbst.
 */
class DebugPlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val mode = intent.getStringExtra("mode") ?: "quick"
        de.tonyapps.towerbloxx.gl.DebugFlags.simSteps = intent.getIntExtra("steps", 4)
        when (intent.getStringExtra("theme")) {
            "night" -> Store.changeTheme(ThemeMode.DARK)
            "day" -> Store.changeTheme(ThemeMode.LIGHT)
        }
        val start = when (mode) {
            "time" -> Screen.Play(listOf(Modes.time().copy(seed = 7)))
            "challenge" -> Screen.Play(listOf(Modes.challenge(intent.getIntExtra("level", 0)).copy(seed = 7, startFloors = intent.getIntExtra("floors", 0))))
            "city" -> Screen.Play(listOf(Modes.city(Kind.entries[intent.getIntExtra("kind", 0)], 12, 0, !intent.getBooleanExtra("plain", false)).copy(seed = 7, startFloors = intent.getIntExtra("floors", 0))))
            "party" -> Screen.Play(listOf(Modes.party().copy(seed = 7, startFloors = intent.getIntExtra("floors", 0)), Modes.party().copy(seed = 8, startFloors = intent.getIntExtra("floors", 0))))
            "citymap" -> {
                // Beispielstadt: alle Haustypen, normale und Spezialdaecher
                if (intent.getBooleanExtra("demo", false)) for (d in 0..1) for (i in 0 until 25) {
                    if (i in Modes.blocked(d) || i % 7 == 6) continue
                    val k = Kind.entries[(i * 3 + i / 5) % 4]
                    Store.setPlot(d, i, Plot(k, Modes.cityCap(k) - i % 3, 260 + i * 12, Roof.entries[if (i % 3 > 0) 0 else 1 + i % 2]))
                }
                Screen.City(intent.getIntExtra("district", 0))
            }
            "partymenu" -> Screen.Party
            "hall" -> Screen.Hall
            "settings" -> Screen.Settings
            "challenges" -> Screen.Challenge
            "menu" -> Screen.Menu
            else -> Screen.Play(listOf(Modes.quick().copy(seed = 7, startFloors = intent.getIntExtra("floors", 0))))
        }
        setContent { TowerTheme { TowerApp(start, autoplay = true) } }
    }
}
