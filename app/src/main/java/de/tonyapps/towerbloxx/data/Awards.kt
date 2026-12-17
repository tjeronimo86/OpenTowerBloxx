package de.tonyapps.towerbloxx.data

import de.tonyapps.towerbloxx.R
import de.tonyapps.towerbloxx.game.GameStats
import de.tonyapps.towerbloxx.game.Kind
import de.tonyapps.towerbloxx.game.Mode
import de.tonyapps.towerbloxx.game.Modes
import de.tonyapps.towerbloxx.game.Roof

/** Auszeichnungen; [n] ist die Zahl im Beschreibungstext. */
enum class Award(val title: Int, val desc: Int, val n: Int, private val test: (GameStats?) -> Boolean) {
    PERFECT1(R.string.aw_perfect1, R.string.aw_d_first, 1, { it != null && it.bestCombo >= 1 }),
    COMBO3(R.string.aw_combo3, R.string.aw_d_combo, 3, { it != null && it.bestCombo >= 3 }),
    COMBO5(R.string.aw_combo5, R.string.aw_d_combo, 5, { it != null && it.bestCombo >= 5 }),
    COMBO10(R.string.aw_combo10, R.string.aw_d_combo, 10, { it != null && it.bestCombo >= 10 }),
    COMBO15(R.string.aw_combo15, R.string.aw_d_combo, 15, { it != null && it.bestCombo >= 15 }),
    COMBO20(R.string.aw_combo20, R.string.aw_d_combo, 20, { it != null && it.bestCombo >= 20 }),
    BALCONY(R.string.aw_balcony, R.string.aw_d_balcony, 5, { it != null && it.balconyStreak >= 5 }),
    SPRINT(R.string.aw_sprint, R.string.aw_d_sprint, 18, { it != null && it.bestSegment > 0f && it.bestSegment <= 18f }),
    FLOORS50(R.string.aw_floors50, R.string.aw_d_floors, 50, { high(it, 50) }),
    FLOORS100(R.string.aw_floors100, R.string.aw_d_floors, 100, { high(it, 100) }),
    FLOORS150(R.string.aw_floors150, R.string.aw_d_floors, 150, { high(it, 150) }),
    FLOORS200(R.string.aw_floors200, R.string.aw_d_floors, 200, { high(it, 200) }),
    FLOORS250(R.string.aw_floors250, R.string.aw_d_floors, 250, { high(it, 250) }),
    FLOORS300(R.string.aw_floors300, R.string.aw_d_floors, 300, { high(it, 300) }),
    ROOFS(R.string.aw_roofs, R.string.aw_d_roofs, 4, { Store.roofs().size >= Kind.entries.size }),
    STARS(R.string.aw_stars, R.string.aw_d_stars, Store.LEVELS * 3, { Store.stars().sum() >= Store.LEVELS * 3 }),
    DISTRICTS(R.string.aw_districts, R.string.aw_d_districts, Modes.DISTRICTS, {
        (0 until Modes.DISTRICTS).all { d -> Modes.Unlock.COMPLETE in Store.unlocked(d) }
    }),
    HOUR1(R.string.aw_hour1, R.string.aw_d_hours, 1, { Store.seconds >= 3600f }),
    HOUR5(R.string.aw_hour5, R.string.aw_d_hours, 5, { Store.seconds >= 5 * 3600f }),
    HOUR10(R.string.aw_hour10, R.string.aw_d_hours, 10, { Store.seconds >= 10 * 3600f });

    companion object {
        private fun high(s: GameStats?, n: Int) = s != null && s.floors >= n && s.config.mode != Mode.PARTY

        /** Nach jedem Spiel, auch nach einem Abbruch; liefert die neu verdienten. */
        fun evaluate(stats: List<GameStats>): List<Award> {
            Store.seconds += stats.maxOfOrNull { it.seconds } ?: 0f
            stats.filter { it.roof == Roof.SPECIAL && it.won }.forEach { Store.addRoof(it.config.kind) }
            val have = Store.awards()
            val fresh = entries.filter { a -> a.name !in have && (stats.any { a.test(it) } || a.test(null)) }
            Store.addAwards(fresh.map { it.name })
            return fresh
        }
    }
}
