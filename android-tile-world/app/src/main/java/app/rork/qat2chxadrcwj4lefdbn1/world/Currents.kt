package app.rork.qat2chxadrcwj4lefdbn1.world

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Water currents, modelled on the forces that drive the real ocean's.
 *
 * Every moving water surface gets one:
 * - **Oceans and seas** run the seed's solved wind-driven gyres ([OceanGyre],
 *   Stommel 1948): closed basins hugging the real coastlines, fast western
 *   boundary jets, a slow interior drift, equatorial counter-currents and
 *   the Antarctic Circumpolar Current where the southern ocean is open.
 *   A little live wind drift rides on top (surface layer deflected 30°
 *   across the wind, Ekman), and the tide swings the water back and forth
 *   twice a lunar day, strongest over the shallow shelf and weakest in
 *   the deep.
 * - **Lakes** drift a few percent of the wind, with a slow standing swirl.
 * - **Rivers and streams** flow downhill by Manning's rule: the more water
 *   a gully carries, the larger its hydraulic radius and the faster its
 *   bed lets it run, so steep trickles race while the flat giants near
 *   the sea keep a real pace; the thalweg outruns the drag of the rim.
 * - **Winter** stills the fresh water: the surface temperature swings
 *   three quarters of the air's and lags it three weeks, so rivers and
 *   lakes freeze weeks after the first frost and hold their ice well
 *   into spring.
 * - **Sea ice** is not fastened down: pack ice rides the wind at about
 *   two percent of its speed, Nansen's rule from Fram's 1893 drift.
 * - Genuinely still water — thaw pools, seasonal flood pools — gets none.
 *
 * Everything is a pure function of position and world time, so currents
 * respond to the clock: pause and the tide stops turning; race time and
 * the tides sweep visibly. The gyre pattern is fixed per seed, as the
 * real ocean's is.
 */
object Currents {

    // M2 tide: two high waters per lunar day, the moon's own period
    private const val TIDE_PERIOD = 12.4206 * 3600.0
    private const val TROPICAL_YEAR = 365.2422 * 86400.0
    private const val D2R = Math.PI / 180.0

    private val COMPASS = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    /**
     * What a tile's biome code asks of the current model: 1 river or stream
     * (downhill flow stored in the chunk), 2 sea water (gyre and tide),
     * 3 living lake (wind drift), 4 sea ice (pack ice drifts with the
     * wind), 0 still water — thaw pools and seasonal flood pools have no
     * current at all.
     */
    fun kind(bi: Int): Int = when (bi) {
        255 -> 1
        0, 1, 15, 16, 24, 27 -> 2 // ocean, open sea, shelf, trench, estuary, reef
        18, 251, 252, 254 -> 3 // lake, depression, glacial, floodplain
        2 -> 4 // sea ice: pack ice rides the wind
        else -> 0 // thaw lakes, seasonal flood pools
    }

    /** 8-point compass name of a flow heading east `u` and north `v`. */
    fun compass(u: Double, v: Double): String {
        var a = Math.toDegrees(atan2(u, v))
        if (a < 0) a += 360.0
        return COMPASS[((a + 22.5) / 45.0).toInt() % 8]
    }

    /** smooth deterministic 0..1 field over the globe */
    private fun field(lat: Double, lon: Double, s1: Double, s2: Double): Double {
        val a = sin(lon * D2R * s1 + s2) * cos(lat * D2R * s1 * 0.7 + s1)
        val b = sin(lat * D2R * s2 * 1.3 + s1 * 2.0) * cos(lon * D2R * s2 * 0.9)
        return (a * b + 1.0) / 2.0
    }

    /**
     * Prevailing surface wind for a place and time, in m/s: the three
     * latitudes bands of the real general circulation, riding the seasons.
     */
    fun windUV(lat: Double, lon: Double, sec: Double): DoubleArray {
        val season = sin(2.0 * Math.PI * (sec % TROPICAL_YEAR) / TROPICAL_YEAR)
        val la = lat - 6.0 * season
        val wob = 0.7 + 0.6 * field(lat, lon, 0.013, 0.021)
        return doubleArrayOf(
            -sin(2.0 * Math.PI * la / 60.0) * 8.0 * wob,
            1.6 * cos(2.0 * Math.PI * la / 60.0) * wob,
        )
    }

    /**
     * Ocean or sea current, m/s, for a water tile at elevation `elevM`
     * (below 0): the seed's solved gyre plus a little live wind drift and
     * the tide. The gyre strengthens with depth of water — the great jets
     * run along the deep basins — while the tide is the other way round,
     * sweeping hard over the shallow shelf.
     */
    fun oceanUV(
        lat: Double,
        lon: Double,
        sec: Double,
        elevM: Double,
        gyre: OceanGyre?,
        estuary: Boolean = false,
    ): DoubleArray {
        val deep = ((-elevM - 20.0) / 480.0).coerceIn(0.0, 1.0)
        val varr = 0.5 + field(lat, lon, 0.037, 0.061)
        var cu: Double
        var cv: Double
        if (gyre != null) {
            // the steady, coastline-hugging circulation, calmed over the shelf
            val g = gyre.uv(lat, lon)
            val damp = 0.55 + 0.45 * deep
            cu = g[0] * damp
            cv = g[1] * damp
        } else {
            // the gyre has not solved yet: a plain latitude-band drift
            val wind = windUV(lat, lon, 0.0)
            val base = (0.012 + 0.03 * deep) * varr
            cu = wind[0] * base
            cv = wind[1] * base
        }
        // Ekman drift: a thin surface layer slides 30° across the wind,
        // riding the seasons
        val wind = windUV(lat, lon, sec)
        val a = 30.0 * D2R * (if (lat >= 0) 1.0 else -1.0)
        val ca = cos(a)
        val sa = sin(a)
        cu += (wind[0] * ca + wind[1] * sa) * 0.012 * varr
        cv += (-wind[0] * sa + wind[1] * ca) * 0.012 * varr
        // the tide: standing wave sweeping with the moon, its swing axis
        // fixed per place; an estuary or a narrowing bay squeezes the
        // same water into the strongest streams in the model
        val amp0 = 0.95 * (1.0 - deep) + 0.06
        val amp = if (estuary) amp0 * 1.5 else amp0
        val ph = 2.0 * Math.PI * (sec % TIDE_PERIOD) / TIDE_PERIOD - lon * D2R
        val th = 2.0 * Math.PI * field(lat, lon, 0.071, 0.043)
        val sw = cos(ph) * amp
        cu += sw * cos(th)
        cv += sw * sin(th)
        return doubleArrayOf(cu, cv)
    }

    // water's thermal inertia: its year swings a quarter smaller than
    // the air's and lags it by three weeks
    private const val WATER_LAG = 22.0 * 86400.0

    /**
     * Surface-water temperature, °C, for a tile whose chunk baked the
     * hottest (`thC`) and coldest (`tcC`) month air temperatures: the
     * water's year swings three quarters of the air's and lags it three
     * weeks, so ponds freeze weeks after the first frost and hold their
     * ice weeks into spring. An equable sea — annual range under half a
     * degree — just holds its mean.
     */
    fun waterTemp(thC: Double, tcC: Double, lat: Double, sec: Double): Double {
        val mean = (thC + tcC) / 2.0
        val amp = 0.75 * (thC - tcC) / 2.0
        if (amp < 0.25) return mean
        // the air's coldest stretch: late January in the north, late
        // July in the south; the water follows it three weeks behind
        val coldSec = (if (lat >= 0) 21.0 else 202.0) * 86400.0
        val ph = 2.0 * Math.PI * (sec - WATER_LAG) / TROPICAL_YEAR
        return mean - amp * cos(ph - 2.0 * Math.PI * coldSec / TROPICAL_YEAR)
    }

    /** Whether fresh water here stands under its ice now: surface below 0 °C. */
    fun frozen(thC: Double, tcC: Double, lat: Double, sec: Double): Boolean =
        waterTemp(thC, tcC, lat, sec) < 0.0

    /**
     * Sea-ice drift, m/s: pack ice rides the wind at about two percent
     * of its speed — Nansen's rule, read off Fram's 1893 drift — so the
     * polar seas still move, slowly, with the weather.
     */
    fun packIceUV(lat: Double, lon: Double, sec: Double): DoubleArray {
        val wind = windUV(lat, lon, sec)
        return doubleArrayOf(wind[0] * 0.02, wind[1] * 0.02)
    }

    /**
     * The current, m/s, for one water tile — the single dispatcher the
     * arrow overlay and the tap readout share. `thC`/`tcC` are the tile's
     * baked hottest and coldest month air temperatures; fresh water below
     * freezing stands still under its ice. Returns null for still water,
     * ice-covered water and everything that is not water.
     */
    fun tileUV(
        kind: Int,
        lat: Double,
        lon: Double,
        sec: Double,
        elevM: Double,
        gyre: OceanGyre?,
        estuary: Boolean,
        thC: Double,
        tcC: Double,
        riverU: Double,
        riverV: Double,
    ): DoubleArray? = when (kind) {
        1 -> if (frozen(thC, tcC, lat, sec)) null else doubleArrayOf(riverU, riverV)
        2 -> oceanUV(lat, lon, sec, elevM, gyre, estuary)
        3 -> if (frozen(thC, tcC, lat, sec)) null else lakeUV(lat, lon, sec)
        4 -> packIceUV(lat, lon, sec)
        else -> null
    }

    /** Lake current, m/s: a faint wind drift with a slow standing swirl. */
    fun lakeUV(lat: Double, lon: Double, sec: Double): DoubleArray {
        val wind = windUV(lat, lon, sec)
        val ph = 2.0 * Math.PI * (sec % (27.3 * 86400.0)) / (27.3 * 86400.0)
        val th = 2.0 * Math.PI * field(lat, lon, 0.083, 0.029)
        val sw = 0.05 * cos(ph)
        return doubleArrayOf(
            wind[0] * 0.03 + sw * cos(th),
            wind[1] * 0.03 + sw * sin(th),
        )
    }
}
