package app.rork.qat2chxadrcwj4lefdbn1.world

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * The wind-driven ocean circulation, solved for one planet.
 *
 * The real great currents are not a local function of latitude: they are a
 * single connected system. The trades and westerlies stir the surface, the
 * Earth's rotation (beta effect) piles that motion against the **western**
 * boundary of every basin — the Gulf Stream, the Kuroshio, the Agulhas —
 * and the flow closes into gyres that hug the coastlines. South of the
 * continents nothing blocks the westerlies, so the water circles the
 * planet once: the Antarctic Circumpolar Current.
 *
 * This is Stommel's 1948 model, on a coarse global grid:
 *
 *     r · ∇²ψ + β · ∂ψ/∂x = wind-stress curl
 *
 * ψ is the transport streamfunction — water flows along lines of constant
 * ψ, so the solution's contours are the currents themselves. ψ is held at
 * zero on land, which is what makes the gyres close around the actual
 * continents of this seed instead of ignoring them. Solving it is what
 * produces the physics the old latitude-only field could not have: fast
 * western boundary jets, sluggish interior drift, eastward equatorial
 * counter-currents and a circumpolar ring wherever the southern ocean is
 * open all the way round.
 *
 * Solved once per seed on a background thread (a few hundred thousand
 * SOR sweeps over a 192×96 grid, well under a second), then sampled
 * bilinearly at draw time. The tide and the seasonal wind drift stay
 * time-varying in [Currents]; the gyre itself is quasi-steady, as the
 * real one is.
 */
class OceanGyre private constructor(
    private val p: Planet,
    private val NW: Int,
    private val NH: Int,
) {
    // transport streamfunction and its velocities, per grid cell
    private lateinit var psi: DoubleArray
    private lateinit var ug: DoubleArray
    private lateinit var vg: DoubleArray
    private lateinit var land: BooleanArray
    private var scale = 1.0
    private val built = AtomicBoolean(false)

    companion object {
        const val COLS = 192
        const val ROWS = 96
        private const val ITER = 2600

        /** Builds and solves for a planet. Call off the UI thread. */
        fun of(p: Planet): OceanGyre {
            val g = OceanGyre(p, COLS, ROWS)
            g.solve()
            return g
        }
    }

    // ------------------------------------------------------------- the solve

    private fun solve() {
        val N = NW * NH
        land = BooleanArray(N)
        // --- bathymetry: sample the planet's real elevation on the grid
        for (j in 0 until NH) {
            val lat = 90.0 - (j + 0.5) * 180.0 / NH
            for (i in 0 until NW) {
                val lon = -180.0 + (i + 0.5) * 360.0 / NW
                land[j * NW + i] = p.sample(lon, lat, 1, 222.0).e > 0.0
            }
        }

        // --- cell metric in metres, latitude-honest
        val dLon = 360.0 / NW
        val dLat = 180.0 / NH
        val dx = DoubleArray(NH) { j ->
            val lat = 90.0 - (j + 0.5) * dLat
            dLon * 111320.0 * max(cos(lat * Planet.D2R), 0.30)
        }
        val dy = dLat * 111320.0

        // --- wind stress (annual mean of the prevailing bands, quadratic drag)
        // and its curl, the vorticity the gyres spin on
        val W = DoubleArray(N)
        fun stress(lat: Double, lon: Double): DoubleArray {
            val w = Currents.windUV(lat, lon, 0.0)
            return doubleArrayOf(w[0] * abs(w[0]), w[1] * abs(w[1]))
        }
        var wmax = 1e-12
        for (j in 0 until NH) {
            val lat = 90.0 - (j + 0.5) * dLat
            for (i in 0 until NW) {
                val k = j * NW + i
                if (land[k]) continue
                val iE = (i + 1) % NW
                val iW = (i - 1 + NW) % NW
                val jN = max(0, j - 1)
                val jS = min(NH - 1, j + 1)
                val txE = if (land[j * NW + iE]) 0.0 else stress(lat, -180.0 + (iE + 0.5) * dLon)[0]
                val txW = if (land[j * NW + iW]) 0.0 else stress(lat, -180.0 + (iW + 0.5) * dLon)[0]
                val tyN = if (land[jN * NW + i] || jN == j) 0.0 else stress(90.0 - (jN + 0.5) * dLat, -180.0 + (i + 0.5) * dLon)[1]
                val tyS = if (land[jS * NW + i] || jS == j) 0.0 else stress(90.0 - (jS + 0.5) * dLat, -180.0 + (i + 0.5) * dLon)[1]
                val c = (tyN - tyS) / (2.0 * dy) - (txE - txW) / (2.0 * dx[j])
                W[k] = c
                if (abs(c) > wmax) wmax = abs(c)
            }
        }
        // scale-free solver: normalise the forcing
        for (k in 0 until N) W[k] /= wmax

        // --- Stommel coefficients per row. r sets the frictional western
        // boundary layer, r/β; 450 km is ~2 cells on this grid — a touch
        // wider than the real Gulf Stream so the jet survives the coarse
        // sample grid it is drawn from.
        val beta = DoubleArray(NH) { j ->
            val lat = 90.0 - (j + 0.5) * dLat
            2.29e-11 * max(cos(lat * Planet.D2R), 0.30)
        }
        val r = DoubleArray(NH) { j -> beta[j] * 450000.0 }
        val aC = DoubleArray(NH)
        val aX = DoubleArray(NH) // r/dx²  (times dx² -> r)
        val aY = DoubleArray(NH) // r/dy²
        val bX = DoubleArray(NH) // β·dx/2
        for (j in 0 until NH) {
            val x2 = dx[j] * dx[j]
            aX[j] = r[j]
            aY[j] = r[j] * x2 / (dy * dy)
            bX[j] = beta[j] * dx[j] / 2.0
            aC[j] = 2.0 * aX[j] + 2.0 * aY[j]
        }
        // rows where β collapses (the caps) keep a diffusion-only solve
        for (j in 0 until NH) if (aC[j] < 1e-12) aC[j] = 1e-12

        // --- SOR relaxation, ψ = 0 on land and at the grid edges
        psi = DoubleArray(N)
        val wCells = IntArray(N)
        var nw = 0
        for (k in 0 until N) if (!land[k]) wCells[nw++] = k
        val omega = 1.85
        for (it in 0 until ITER) {
            var err = 0.0
            for (n in 0 until nw) {
                val k = wCells[n]
                val j = k / NW
                val i = k % NW
                val iE = (i + 1) % NW
                val iW = (i - 1 + NW) % NW
                val jN = max(0, j - 1)
                val jS = min(NH - 1, j + 1)
                val pE = if (land[j * NW + iE]) 0.0 else psi[j * NW + iE]
                val pW = if (land[j * NW + iW]) 0.0 else psi[j * NW + iW]
                val pN = if (jN == j && !land[jN * NW + i]) psi[jN * NW + i] else 0.0
                val pS = if (jS == j && !land[jS * NW + i]) psi[jS * NW + i] else 0.0
                val rhs = aX[j] * (pE + pW) + bX[j] * (pE - pW) + aY[j] * (pN + pS) - W[k] * dx[j] * dx[j]
                val nu = (rhs / aC[j] - psi[k]) * omega + psi[k]
                val d = abs(nu - psi[k])
                if (d > err) err = d
                psi[k] = nu
            }
            if (it > 200 && err < 1e-9) break
        }

        // --- transport -> velocity, then speed calibration
        ug = DoubleArray(N)
        vg = DoubleArray(N)
        var smax = 1e-9
        var kmax = 0
        for (j in 0 until NH) {
            val lat = 90.0 - (j + 0.5) * dLat
            // polar metric rows turn grid noise into fake jets: damp
            // everything past 65° toward a third speed at the poles, and
            // calibrate only on the physical gyre domain
            val taper = if (abs(lat) > 65.0) 1.0 - (abs(lat) - 65.0) / 25.0 * 0.65 else 1.0
            val calibrate = abs(lat) <= 65.0
            for (i in 0 until NW) {
                val k = j * NW + i
                if (land[k]) continue
                val iE = (i + 1) % NW
                val iW = (i - 1 + NW) % NW
                val jN = max(0, j - 1)
                val jS = min(NH - 1, j + 1)
                val dpsiY = psi[jN * NW + i] - psi[jS * NW + i]
                val dpsiX = psi[j * NW + iE] - psi[j * NW + iW]
                ug[k] = -dpsiY / (2.0 * dy) * taper
                vg[k] = dpsiX / (2.0 * dx[j]) * taper
                if (calibrate) {
                    val sp = abs(ug[k]) + abs(vg[k])
                    if (sp > smax) {
                        smax = sp
                        kmax = k
                    }
                }
            }
        }
        // the fastest boundary jet sets the scale: Gulf-Stream-like 1.8 m/s
        scale = 1.8 / smax
        for (k in 0 until N) {
            ug[k] *= scale
            vg[k] *= scale
        }
        android.util.Log.d(
            "OceanGyre",
            "jet 1.80 m/s at lon %.1f lat %.1f".format(
                (kmax % NW).toDouble() / NW * 360.0 - 180.0,
                90.0 - (kmax / NW).toDouble() / NH * 180.0,
            ),
        )
        // hard cap: no rendered water moves faster than a real boundary jet
        for (k in 0 until N) {
            val sp = kotlin.math.sqrt(ug[k] * ug[k] + vg[k] * vg[k])
            if (sp > 2.0) {
                ug[k] *= 2.0 / sp
                vg[k] *= 2.0 / sp
            }
        }

        // a light blur keeps grid noise out of the jets
        val u2 = ug.copyOf()
        val v2 = vg.copyOf()
        for (j in 1 until NH - 1) {
            for (i in 0 until NW) {
                val k = j * NW + i
                if (land[k]) continue
                val iE = (i + 1) % NW
                val iW = (i - 1 + NW) % NW
                var us = 0.0
                var vs = 0.0
                var ws = 0.0
                for (jj in j - 1..j + 1) for (ii in intArrayOf(iW, i, iE)) {
                    val kk = jj * NW + ii
                    val w = if (land[kk]) 0.0 else 1.0
                    us += u2[kk] * w
                    vs += v2[kk] * w
                    ws += w
                }
                if (ws > 0) {
                    ug[k] = us / ws
                    vg[k] = vs / ws
                }
            }
        }

        // --- Antarctic Circumpolar Current: where a southern latitude band is
        // water all the way round, the westerlies drive a continuous eastward
        // ring that no closed-basin solver can produce
        for (j in 0 until NH) {
            val lat = 90.0 - (j + 0.5) * dLat
            if (lat > -35.0) continue
            var water = 0
            for (i in 0 until NW) if (!land[j * NW + i]) water++
            val openness = water.toDouble() / NW
            if (openness < 0.55) continue
            // peaked near 52°S, the band of strongest westerlies
            val prof = exp(-((lat + 52.0) / 13.0) * ((lat + 52.0) / 13.0))
            val acc = 0.42 * prof * min(1.0, (openness - 0.55) / 0.3 + 0.35)
            for (i in 0 until NW) {
                val k = j * NW + i
                if (land[k]) continue
                ug[k] += acc
            }
        }

        built.set(true)
    }

    /**
     * Gyre current, m/s, at a point. Returns the local bilinear sample of
     * the solved field; for a land-free lookup the nearest water cells
     * carry the value, so coasts read the jet along their edge.
     */
    fun uv(lat: Double, lon: Double): DoubleArray {
        var fx = (lon + 180.0) / 360.0 * NW - 0.5
        var fy = (90.0 - lat) / 180.0 * NH - 0.5
        fx = fx.coerceIn(0.0, (NW - 1).toDouble())
        fy = fy.coerceIn(0.0, (NH - 1).toDouble())
        val x0 = fx.toInt().coerceIn(0, NW - 2)
        val y0 = fy.toInt().coerceIn(0, NH - 2)
        val tx = fx - x0
        val ty = fy - y0
        var us = 0.0
        var vs = 0.0
        var ws = 0.0
        for (dyi in 0..1) for (dxi in 0..1) {
            val j = min(NH - 1, y0 + dyi)
            val i = (x0 + dxi) % NW
            val k = j * NW + i
            val w = if (land[k]) 0.0 else 1.0
            val bx = if (dxi == 0) 1.0 - tx else tx
            val by = if (dyi == 0) 1.0 - ty else ty
            us += ug[k] * w * bx * by
            vs += vg[k] * w * bx * by
            ws += w * bx * by
        }
        if (ws < 1e-6) return doubleArrayOf(0.0, 0.0)
        return doubleArrayOf(us / ws, vs / ws)
    }
}
