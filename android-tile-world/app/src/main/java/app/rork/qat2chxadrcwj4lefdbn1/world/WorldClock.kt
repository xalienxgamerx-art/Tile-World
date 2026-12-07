package app.rork.qat2chxadrcwj4lefdbn1.world

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A broken-down calendar reading of a sim second. */
class CivilTime(
    val year: Int,
    val month: Int, // 1..12
    val day: Int, // 1..31
    val hour: Int,
    val minute: Int,
    val second: Int,
    val doY: Int, // days elapsed in the year, 0-based
)

/**
 * The world's clock: a simulated calendar that runs on its own while the
 * player pauses it, slows it down or speeds it up. Seconds, minutes, hours,
 * days, months and years all turn from one number — seconds since the world
 * epoch, 1 Jan Year 1 00:00. Pure state and math, no Android dependencies.
 *
 * The clock is also the sun: [sunSin] turns the same number into a sun
 * elevation, so the map's day-night light is driven by the very time the
 * player controls.
 */
class WorldClock(
    initialSeconds: Double = 6.0 * 3600.0,
    initialPlaying: Boolean = true,
    initialSpeed: Double = 1.0,
) {

    companion object {
        val MONTHS = arrayOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
        )

        // sim seconds advanced per real second: the preset chips, from slow
        // motion up to one sim year per real second; the slider can pick any
        // speed in between
        val SPEEDS = arrayOf(
            "¼×" to 0.25,
            "1×" to 1.0,
            "1 min/s" to 60.0,
            "1 hr/s" to 3600.0,
            "1 day/s" to 86400.0,
            "1 mo/s" to 2629800.0, // a mean month, 365.25 d / 12
            "1 yr/s" to 31557600.0,
        )

        // slowest speed the slider reaches (a tenth of real time)
        const val MIN_SPEED = 0.1

        // the calendar stops at the end of Year 9999
        const val MAX_SECONDS = 86400.0 * 365.0 * 9999.0

        fun isLeap(y: Int): Boolean = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

        fun monthLens(y: Int): IntArray =
            intArrayOf(31, if (isLeap(y)) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)

        fun yearLen(y: Int): Int = if (isLeap(y)) 366 else 365

        /** calendar date and time for a sim second (proleptic Gregorian) */
        fun civil(sec0: Double): CivilTime {
            var s = floor(sec0).toLong()
            if (s < 0) s = 0
            val dayN = Math.floorDiv(s, 86400L)
            val sod = s - dayN * 86400
            var d = dayN
            var year = 1
            while (d >= yearLen(year)) {
                d -= yearLen(year)
                year++
            }
            val lens = monthLens(year)
            var month = 0
            var doY = 0
            while (month < 12 && d >= lens[month]) {
                d -= lens[month]
                doY += lens[month]
                month++
            }
            return CivilTime(
                year = year,
                month = month + 1,
                day = d.toInt() + 1,
                hour = (sod / 3600).toInt(),
                minute = (sod % 3600 / 60).toInt(),
                second = (sod % 60).toInt(),
                doY = doY + d.toInt(),
            )
        }

        /** compact clock line: Yr 1 · 20 Mar · 06:00:00 */
        fun fmt(sec: Double): String {
            val c = civil(sec)
            return "Yr %d · %d %s · %02d:%02d:%02d".format(
                c.year,
                c.day,
                MONTHS[c.month - 1],
                c.hour,
                c.minute,
                c.second,
            )
        }

        /**
         * short human label for a speed in sim seconds per real second,
         * e.g. "×0.3", "2.5 min/s", "1.4 yr/s"
         */
        fun speedLabel(s: Double): String = when {
            s < 60.0 -> "×" + trim1(s)
            s < 3600.0 -> trim1(s / 60.0) + " min/s"
            s < 86400.0 -> trim1(s / 3600.0) + " hr/s"
            s < 2629800.0 -> trim1(s / 86400.0) + " day/s"
            s < 31557600.0 -> trim1(s / 2629800.0) + " mo/s"
            else -> trim1(s / 31557600.0) + " yr/s"
        }

        private fun trim1(v: Double): String {
            val r = floor(v * 10.0 + 0.5) / 10.0
            return if (r == floor(r)) r.toLong().toString() else r.toString()
        }

        /**
         * sine of the sun's elevation (−1 deep night, +1 high noon) at a
         * latitude/longitude for a sim second: solar noon falls where the
         * view's longitude sits under the sun, and the declination swings
         * with the seasons.
         */
        fun sunSin(lat: Double, lon: Double, sec: Double): Double {
            val c = civil(sec)
            val yl = yearLen(c.year).toDouble()
            val decl = Math.toRadians(23.44) * sin(2.0 * Math.PI * c.doY / yl)
            val hour = c.hour + c.minute / 60.0 + c.second / 3600.0
            val H = Math.toRadians((hour + lon / 15.0 - 12.0) * 15.0)
            val la = Math.toRadians(lat)
            return sin(la) * sin(decl) + cos(la) * cos(decl) * cos(H)
        }
    }

    /** simulated seconds since Year 1 Jan 1 00:00 — starts at dawn */
    var simSeconds by mutableStateOf(
        initialSeconds.coerceIn(0.0, MAX_SECONDS),
    )
    var playing by mutableStateOf(initialPlaying)

    /** sim seconds advanced per real second — continuous, set by chips or slider */
    var speed by mutableStateOf(
        initialSpeed.coerceIn(MIN_SPEED, SPEEDS.last().second),
    )

    /** index of the preset chip this speed matches exactly, or null */
    fun presetIdx(): Int? =
        SPEEDS.indexOfFirst { it.second == speed }.takeIf { it >= 0 }

    fun advance(dt: Double) {
        if (!playing || dt <= 0.0) return
        simSeconds = (simSeconds + dt * speed).coerceAtMost(MAX_SECONDS)
    }

    fun toggle() {
        playing = !playing
    }
}
