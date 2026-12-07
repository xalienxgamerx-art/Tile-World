package app.rork.qat2chxadrcwj4lefdbn1.world

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Port of the prototype's `core` script (Earth-Scale Tile World).
 * Every formula, constant and iteration order matches the original so a given
 * seed produces the same planet as the HTML prototype.
 */
class Rng(private var s: Int) {
    /** mulberry32, bit-identical to the prototype's rng(). */
    fun next(): Double {
        s += 0x6D2B79F5 // Int addition wraps like JS (s = s+0x6D2B79F5|0)
        var t = (s xor (s ushr 15)) * (1 or s)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0
    }
}

class Plate(val c: DoubleArray, val w: DoubleArray, val k: Double)

class RiverHit(val d: Double, val f: Double)

class Sample(
    val e: Double,
    val T: Double,
    val Th: Double,
    val Tc: Double,
    val M: Double,
    val n: Int,
    val G: Double,
    val lk: Int,
    val dep: Double,
    val sv: Int,
    val gv: Double,
    val rk: Int,
    val rv: Double,
)

class DrainResult(val down: IntArray, val order: IntArray, val fill: FloatArray)

class Planet private constructor(val seed: Int) {
    lateinit var perm: IntArray
    lateinit var plates: List<Plate>
    var sea = 0.0
    var cut = 0.0
    lateinit var gT: FloatArray
    lateinit var gTh: FloatArray
    lateinit var gTc: FloatArray
    lateinit var gM: FloatArray
    lateinit var gPa: FloatArray
    lateinit var gPs: FloatArray
    lateinit var gPw: FloatArray
    lateinit var gAn: FloatArray
    lateinit var gSs: FloatArray
    lateinit var gSea: FloatArray
    lateinit var gG: FloatArray
    lateinit var gD: FloatArray
    lateinit var gLk: FloatArray
    lateinit var gFl: FloatArray
    lateinit var gFx: FloatArray
    lateinit var gFy: FloatArray
    lateinit var rp: FloatArray
    // per river segment, the channel taper factor at each end (1 = full
    // width): sources fade in, closed-basin ends fade out, sea mouths keep
    // their width to the coast
    lateinit var rpe: FloatArray
    lateinit var gR: FloatArray // rock type 0..3: sediment, granite, limestone, volcanic
    var vcs: List<DoubleArray> = emptyList() // volcano cones: lon, lat, rKm, hM, salt
    var rfs: List<DoubleArray> = emptyList() // rift axes: lon1, lat1, lon2, lat2, wKm, dM
    /** Solved ocean gyres for this seed; set right after build. */
    var gyre: OceanGyre? = null
    private var rb: Map<Int, IntArray>? = null

    companion object {
        const val D2R = Math.PI / 180.0
        const val KM = 40075.0
        const val GW = 540
        const val GH = 270

        fun build(seed: Int): Planet {
            val p = Planet(seed)
            p.buildNow()
            return p
        }
    }

    // ------------------------------------------------------------------ noise

    /** Integer hash ih(a,b,s); JS arguments are truncated with |0. */
    fun ih(a: Double, b: Double, s: Double): Double {
        var h = a.toInt() * 374761393 + b.toInt() * 668265263 + s.toInt() * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0
    }

    private fun hsh(x: Int, y: Int, z: Int): Double =
        perm[(perm[(perm[x and 255] + y) and 255] + z) and 255].toDouble() / 127.5 - 1.0

    fun vn(x: Double, y: Double): Double {
        val X = floor(x)
        val Y = floor(y)
        val u = x - X
        val v = y - Y
        val s = u * u * (3 - 2 * u)
        val t = v * v * (3 - 2 * v)
        val a = ih(X, Y, 1.0)
        val b = ih(X + 1, Y, 1.0)
        val c = ih(X, Y + 1, 1.0)
        val d = ih(X + 1, Y + 1, 1.0)
        return (a + (b - a) * s) * (1 - t) + (c + (d - c) * s) * t
    }

    private fun noise(x: Double, y: Double, z: Double): Double {
        val X = floor(x)
        val Y = floor(y)
        val Z = floor(z)
        val xf = x - X
        val yf = y - Y
        val zf = z - Z
        val u = xf * xf * (3 - 2 * xf)
        val v = yf * yf * (3 - 2 * yf)
        val w = zf * zf * (3 - 2 * zf)
        val Xi = X.toInt()
        val Yi = Y.toInt()
        val Zi = Z.toInt()
        fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
        return lerp(
            lerp(
                lerp(hsh(Xi, Yi, Zi), hsh(Xi + 1, Yi, Zi), u),
                lerp(hsh(Xi, Yi + 1, Zi), hsh(Xi + 1, Yi + 1, Zi), u),
                v,
            ),
            lerp(
                lerp(hsh(Xi, Yi, Zi + 1), hsh(Xi + 1, Yi, Zi + 1), u),
                lerp(hsh(Xi, Yi + 1, Zi + 1), hsh(Xi + 1, Yi + 1, Zi + 1), u),
                v,
            ),
            w,
        )
    }

    fun fbm(p: DoubleArray, f0: Double, n: Int, o: Double = 0.0): Double {
        var s = 0.0
        var a = 0.5
        var f = f0
        for (i in 0 until n) {
            s += a * noise(p[0] * f + o, p[1] * f + o * 1.7, p[2] * f + o * 2.3)
            f *= 2.03
            a *= 0.5
        }
        return s
    }

    fun xyz(lon: Double, lat: Double): DoubleArray {
        val c = cos(lat * D2R)
        return doubleArrayOf(c * cos(lon * D2R), c * sin(lon * D2R), sin(lat * D2R))
    }

    fun sm(a: Double, b: Double, x: Double): Double {
        val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    private fun cross(a: DoubleArray, b: DoubleArray): DoubleArray = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )

    private fun contAt(q: DoubleArray, A: Plate, B: Plate, d: Double): Double =
        fbm(q, 1.35, 7, 5.0) * 2.7 + (A.k + (B.k - A.k) * 0.5 * (1 - sm(0.0, 0.3, d))) * 0.2

    // -------------------------------------------------------------- elevation

    fun rawElev(p: DoubleArray, oct: Int): Double {
        val q = rawParts(p)
        return q[0] + detailSum(q[1], p, oct, 1.0)
    }

    // plate terrain without the fractal detail, plus the mountain energy that
    // scales the detail amplitude — so erosion can damp or sharpen the detail
    fun rawParts(p: DoubleArray): DoubleArray {
        val q = doubleArrayOf(
            p[0] + 0.22 * fbm(p, 2.1, 5, 11.0),
            p[1] + 0.22 * fbm(p, 2.1, 5, 37.0),
            p[2] + 0.22 * fbm(p, 2.1, 5, 71.0),
        )
        var a = 9.0
        var b = 9.0
        var A: Plate? = null
        var B: Plate? = null
        for (P in plates) {
            val d0 = q[0] - P.c[0]
            val d1 = q[1] - P.c[1]
            val d2 = q[2] - P.c[2]
            val dd = sqrt(d0 * d0 + d1 * d1 + d2 * d2)
            if (dd < a) {
                b = a; B = A; a = dd; A = P
            } else if (dd < b) {
                b = dd; B = P
            }
        }
        val AA = A!!
        val BB = B!!
        val cont = contAt(q, AA, BB, b - a) - cut
        val land = sm(-0.04, 0.14, cont)
        var e = -4300.0 + land * 4550.0 + cont * 700.0
        val n = doubleArrayOf(BB.c[0] - AA.c[0], BB.c[1] - AA.c[1], BB.c[2] - AA.c[2])
        val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        val va = cross(AA.w, p)
        val vb = cross(BB.w, p)
        val conv = ((va[0] - vb[0]) * n[0] + (va[1] - vb[1]) * n[1] + (va[2] - vb[2]) * n[2]) / l
        val edge = b - a
        val near = exp(-edge * edge / 0.0045)
        val wide = exp(-edge * edge / 0.025)
        val ridge = 1 - abs(fbm(p, 14.0, 5, 91.0)) * 2.2
        var mt = 0.0
        if (conv > 0) {
            val c = min(1.0, conv)
            mt = c * land * (near * 3300 + wide * 700) * (0.35 + 0.65 * max(0.0, ridge))
            if (land < 0.5) {
                e += c * (1 - land) * (if (AA.k < BB.k) -3200.0 * near else 2300.0 * near * max(0.0, fbm(p, 30.0, 4, 8.0) * 3))
            }
        } else {
            val c = min(1.0, -conv)
            e += c * near * ((1 - land) * 1900 - land * 700)
        }
        // old eroded ranges
        mt += land * max(0.0, fbm(q, 3.3, 4, 130.0)) * 1800.0 * max(0.0, ridge)
        e += mt
        return doubleArrayOf(e, mt)
    }

    // the fractal detail down to metres; scale damps it (sediment-filled
    // valleys, caprock rims) or leaves it untouched (scale 1, as built)
    fun detailSum(mt: Double, p: DoubleArray, oct: Int, scale: Double): Double {
        var f = 40.0
        var amp = 420.0 * (0.35 + min(1.0, mt / 1500.0)) * scale
        var s = 0.0
        for (i in 0 until oct) {
            s += amp * noise(p[0] * f + i * 19.1, p[1] * f + i * 7.7, p[2] * f + i * 3.3)
            f *= 2.0
            amp *= if (i < 8) 0.55 else 0.52
        }
        return s
    }

    fun grid(g: FloatArray, lon: Double, lat: Double): Double {
        var x = (lon + 180.0) / 360.0 * GW - 0.5
        val y = min(GH - 1.001, max(0.0, (90.0 - lat) / 180.0 * GH - 0.5))
        val X = floor(x).toInt()
        val Y = floor(y).toInt()
        x -= X
        val yf = y - Y
        fun at(a: Int, b: Int): Double = g[b * GW + ((a % GW) + GW) % GW].toDouble()
        return (at(X, Y) * (1 - x) + at(X + 1, Y) * x) * (1 - yf) +
            (at(X, Y + 1) * (1 - x) + at(X + 1, Y + 1) * x) * yf
    }

    // ------------------------------------------------------------------ build

    private fun buildNow() {
        val R = Rng(seed)
        val t = IntArray(256) { it }
        for (i in 255 downTo 1) {
            val j = (R.next() * (i + 1)).toInt()
            val tmp = t[i]; t[i] = t[j]; t[j] = tmp
        }
        perm = t

        val pls = ArrayList<Plate>(22)
        for (i in 0 until 22) {
            val c = xyz(R.next() * 360 - 180, asin(R.next() * 2 - 1) / D2R)
            val w0 = xyz(R.next() * 360 - 180, asin(R.next() * 2 - 1) / D2R)
            val sp = 0.6 + R.next() * 1.4
            val w = doubleArrayOf(w0[0] * sp, w0[1] * sp, w0[2] * sp)
            val k = if (R.next() < 0.42) 0.55 + R.next() * 0.4 else -0.55 - R.next() * 0.3
            pls.add(Plate(c, w, k))
        }
        plates = pls

        // continent cut: 63rd percentile of 6000 samples
        val C = DoubleArray(6000)
        for (i in 0 until 6000) {
            val p = xyz(R.next() * 360 - 180, asin(R.next() * 2 - 1) / D2R)
            val q = doubleArrayOf(
                p[0] + 0.22 * fbm(p, 2.1, 5, 11.0),
                p[1] + 0.22 * fbm(p, 2.1, 5, 37.0),
                p[2] + 0.22 * fbm(p, 2.1, 5, 71.0),
            )
            val dists = DoubleArray(pls.size)
            for (k in pls.indices) {
                val d0 = q[0] - pls[k].c[0]
                val d1 = q[1] - pls[k].c[1]
                val d2 = q[2] - pls[k].c[2]
                dists[k] = sqrt(d0 * d0 + d1 * d1 + d2 * d2)
            }
            val order = pls.indices.sortedBy { dists[it] } // stable, ties keep plate order
            C[i] = contAt(q, pls[order[0]], pls[order[1]], dists[order[1]] - dists[order[0]])
        }
        C.sort()
        cut = C[(C.size * 0.63).toInt()]

        val E = FloatArray(GW * GH)
        for (y in 0 until GH) {
            for (x in 0 until GW) {
                E[y * GW + x] = rawElev(xyz((x + 0.5) / GW * 360 - 180, 90 - (y + 0.5) / GH * 180), 3).toFloat()
            }
        }

        // sea level at 69% ocean area, weighted by latitude
        val srt = ArrayList<Pair<Double, Double>>()
        for (y in 0 until GH) {
            val w = cos((90 - (y + 0.5) / GH * 180) * D2R)
            for (x in 0 until GW step 2) srt.add(E[y * GW + x].toDouble() to w)
        }
        srt.sortBy { it.first }
        var tot = 0.0
        for (v in srt) tot += v.second
        var acc = 0.0
        for (v in srt) {
            acc += v.second
            if (acc >= tot * 0.69) {
                sea = v.first
                break
            }
        }
        for (i in E.indices) E[i] = (E[i] - sea).toFloat()

        // ----------------- geology: hot-spot volcano chains and rift valleys -----------------
        // added to the coarse grid before climate and drainage so rivers, lakes and
        // weather see them; the lists are kept so sample() can rebuild the relief
        run {
            val gr = Rng(seed xor 0x59ED1)
            val cones = ArrayList<DoubleArray>()
            val nHot = 7 + (gr.next() * 6).toInt()
            repeat(nHot) {
                var lon = gr.next() * 360 - 180
                var lat = (gr.next() * 2 - 1) * 62
                val brg = gr.next() * 2 * Math.PI
                val nC = 4 + (gr.next() * 6).toInt()
                repeat(nC) {
                    val rKm = 20 + gr.next() * 40
                    val hM = if (grid(E, lon, lat) < 0) 2200 + gr.next() * 2400 else 800 + gr.next() * 2800
                    val cone = doubleArrayOf(lon, lat, rKm, hM, gr.next() * 1000)
                    cones.add(cone)
                    for (dy in -2..2) for (dx in -2..2) {
                        val gx = (Math.round((lon + 180) / 360.0 * GW).toInt() + dx + GW) % GW
                        val gy = Math.round((90 - lat) / 180.0 * GH).toInt() + dy
                        if (gy in 0 until GH) {
                            val clon = (gx + 0.5) / GW * 360 - 180
                            val clat = 90 - (gy + 0.5) / GH * 180
                            val i = gy * GW + gx
                            E[i] = (E[i] + coneKm(clon, clat, cone)).toFloat()
                        }
                    }
                    val step = 110 + gr.next() * 170
                    lon += step * sin(brg) / max(0.15, cos(lat * D2R)) / 111.0
                    lat = (lat + step * cos(brg) / 111.0).coerceIn(-84.0, 84.0)
                }
            }
            vcs = cones

            val rifts = ArrayList<DoubleArray>()
            val nR = 2 + (gr.next() * 2).toInt()
            repeat(nR) {
                val lon1 = gr.next() * 360 - 180
                val lat1 = (gr.next() * 2 - 1) * 55
                val brg = gr.next() * 2 * Math.PI
                val len = 1800 + gr.next() * 2600
                val wKm = 35 + gr.next() * 35
                val dM = 700 + gr.next() * 900
                val lon2 = lon1 + len * sin(brg) / max(0.2, cos(lat1 * D2R)) / 111.0
                val lat2 = (lat1 + len * cos(brg) / 111.0).coerceIn(-80.0, 80.0)
                val rf = doubleArrayOf(lon1, lat1, lon2, lat2, wKm, dM)
                rifts.add(rf)
                for (y in 0 until GH) for (x in 0 until GW) {
                    val clon = (x + 0.5) / GW * 360 - 180
                    val clat = 90 - (y + 0.5) / GH * 180
                    val d = riftKm(clon, clat, rf)
                    if (d < rf[4] * 3) {
                        val w = d / rf[4]
                        val i = y * GW + x
                        E[i] = (E[i] - sm(w * 3, w * 0.6, w) * rf[5] +
                            420.0 * exp(-((w - 1.8) * (w - 1.8)))).toFloat()
                    }
                }
            }
            rfs = rifts
        }

        // ----------------- climate v2: currents, continentality, seasons, monsoons -----------------
        val N = GW * GH
        val isLand = ByteArray(N) { if (E[it] >= 0) 1 else 0 }

        fun latOf(y: Int) = 90 - (y + 0.5) / GH * 180
        fun alOf(y: Int) = abs(latOf(y))
        fun dirOf(y: Int): Double {
            val al = alOf(y)
            return if (al < 30 || al > 60) -1.0 else 1.0
        }

        // distance from the open sea (km), BFS inward from every ocean cell
        gSea = FloatArray(N)
        run {
            val dist = IntArray(N) { -1 }
            val q = IntArray(N)
            var qh = 0
            var qt = 0
            for (i in 0 until N) if (isLand[i].toInt() == 0) { dist[i] = 0; q[qt++] = i }
            while (qh < qt) {
                val i = q[qh++]
                val x = i % GW
                val y = i / GW
                val dm = dist[i] + 1
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val Y = y + dy
                        if (Y < 0 || Y >= GH) continue
                        val j = Y * GW + (x + dx + GW) % GW
                        if (dist[j] == -1 && isLand[j].toInt() == 1) {
                            dist[j] = dm
                            gSea[j] = (dm * 74.2 * cos(latOf(Y) * D2R)).toFloat()
                            q[qt++] = j
                        }
                    }
                }
            }
        }

        // baseline air temperature by latitude (reused as the ocean's restoring target)
        val Tgt = FloatArray(N)
        for (y in 0 until GH) {
            val lat = latOf(y)
            val al = alOf(y)
            for (x in 0 until GW) {
                val p = xyz((x + 0.5) / GW * 360 - 180, lat)
                Tgt[y * GW + x] = (29 - 46 * Math.pow(al / 90, 1.7) + fbm(p, 4.0, 4, 200.0) * 2.5).toFloat()
            }
        }

        // ocean currents: zonal wind drift, warm gyre poleward along a continent's
        // east coast, cold tongue equatorward along its west coast, trade upwelling
        val SSTa = FloatArray(N) { Tgt[it] }
        val SSTb = FloatArray(N)
        val cu = FloatArray(N)
        val cv = FloatArray(N)
        fun landAt(x: Int, y: Int): Boolean {
            val Y = y.coerceIn(0, GH - 1)
            return isLand[Y * GW + ((x % GW) + GW) % GW].toInt() == 1
        }
        for (y in 0 until GH) {
            val lat = latOf(y)
            val al = alOf(y)
            val dir = dirOf(y)
            val sg = if (lat >= 0) 1.0 else -1.0
            for (x in 0 until GW) {
                val i = y * GW + x
                if (isLand[i].toInt() != 0) continue
                cu[i] = (0.65 * dir).toFloat()
                val east = landAt(x + 1, y) || landAt(x + 2, y)
                val west = landAt(x - 1, y) || landAt(x - 2, y)
                if (al < 62) {
                    if (east) cv[i] = (-sg * 0.9).toFloat()
                    if (west) cv[i] = (sg * 0.9).toFloat()
                }
                if (east && dir < 0 && al < 35) SSTa[i] -= 3.5f
            }
        }

        // advect the sea surface temperature along the currents, relaxing to the norm
        fun smpS(a: FloatArray, fx: Double, fy: Double): Double {
            val x0 = floor(fx)
            val y0 = fy.coerceIn(0.0, (GH - 1).toDouble())
            val Y = floor(y0).toInt().coerceIn(0, GH - 2)
            val yf = y0 - Y
            val X = ((x0.toInt() % GW) + GW) % GW
            val X1 = (X + 1) % GW
            val xf = x0 - floor(x0)
            return (a[Y * GW + X] * (1 - xf) + a[Y * GW + X1] * xf) * (1 - yf) +
                (a[(Y + 1) * GW + X] * (1 - xf) + a[(Y + 1) * GW + X1] * xf) * yf
        }
        repeat(48) {
            for (y in 0 until GH) {
                for (x in 0 until GW) {
                    val i = y * GW + x
                    if (isLand[i].toInt() != 0) {
                        SSTb[i] = SSTa[i]
                        continue
                    }
                    val src = smpS(SSTa, x - cu[i].toDouble(), y - cv[i].toDouble())
                    SSTb[i] = (src + (Tgt[i] - src) * 0.022).toFloat()
                }
            }
            val tmp = SSTa
            for (i in 0 until N) SSTa[i] = SSTb[i]
            for (i in 0 until N) SSTb[i] = tmp[i]
        }
        // sea-surface anomaly: milds the windward coasts, chills fog-desert
        // coasts and damps evaporation off cold currents
        val anR = FloatArray(N) { (SSTa[it] - Tgt[it]).toFloat() }
        gAn = blur(anR, 3)
        // sea surface temperature itself: coral reefs and coastal climates read it
        gSs = blur(SSTa, 2)

        // temperature: annual mean, hottest and coldest month; range grows inland
        gT = FloatArray(N)
        gTh = FloatArray(N)
        gTc = FloatArray(N)
        for (i in 0 until N) {
            val y = i / GW
            val al = alOf(y)
            if (isLand[i].toInt() == 0) {
                val t = SSTa[i]
                gT[i] = t
                gTh[i] = t + 1.2f
                gTc[i] = t - 1.6f
            } else {
                val w = exp(-gSea[i] / 550.0)
                val t = (Tgt[i] + gAn[i] * (0.5 + 0.8 * w)).toFloat()
                val rng = 1.5 + (17 * (1 - w) + 3.5) * min(1.0, 0.35 + al / 55.0)
                gT[i] = t
                gTh[i] = (t + rng * 0.45).toFloat()
                gTc[i] = (t - rng * 0.55).toFloat()
            }
        }

        // land fraction in the tropics per column: the ITCZ's monsoon jump and
        // belt width read it
        val lfT = DoubleArray(GW)
        for (x in 0 until GW) {
            var lf = 0
            var tot = 0
            for (y in 0 until GH) {
                if (alOf(y) < 28) {
                    tot++
                    if (isLand[y * GW + x].toInt() != 0) lf++
                }
            }
            lfT[x] = if (tot == 0) 0.0 else lf.toDouble() / tot
        }

        // zonal moisture sweep: the trades and westerlies pick up moisture over
        // the sea (cold currents evaporate less) and lose it climbing over land;
        // the raw final moisture per cell is what the seasonal rain falls from
        val mz = DoubleArray(N)
        for (y in 0 until GH) {
            val al = alOf(y)
            val dir = dirOf(y)
            var m = 0.5
            var prev = 0.0
            for (k in 0 until GW * 2) {
                val x = if (dir > 0) k % GW else GW - 1 - k % GW
                val i = y * GW + x
                val e = E[i].toDouble()
                if (e < 0) {
                    m += (1 - m) * 0.08 *
                        (0.55 + 0.45 * max(0.0, min(1.0, 1.0 + anR[i] / 5.0)))
                    prev = 0.0
                } else {
                    val rise = max(0.0, e - prev)
                    val m2 = m * 0.988 * exp(-rise / 2600.0)
                    mz[i] = m2 + if (al < 12) 0.006 else 0.0012
                    m = m2 + if (al < 12) 0.006 else 0.0012
                    prev = e
                }
            }
        }

        // the tropical rain belt (ITCZ) swings with the seasons and jumps into
        // the summer hemisphere over big tropical landmasses
        fun itczOf(s: Int): DoubleArray {
            val iz = DoubleArray(GW)
            for (x in 0 until GW) {
                val lon = (x + 0.5) / GW * 360 - 180
                iz[x] = (s * (3 + 9 * lfT[x] + fbm(xyz(lon, 0.0), 3.0, 3, 800.0) * 3)).coerceIn(-16.0, 16.0)
            }
            repeat(3) {
                val nz = DoubleArray(GW) { (iz[(it + GW - 1) % GW] + 2 * iz[it] + iz[(it + 1) % GW]) / 4.0 }
                for (x in 0 until GW) iz[x] = nz[x]
            }
            return iz
        }

        // seasonal rainfall: the storm-track profile rides poleward with the
        // summer sun, the belt drenches the land it crosses (monsoon-style, the
        // farther in it reaches over big continents), and summer-heated land
        // rains more than winter land
        fun season(s: Int, iz: DoubleArray): FloatArray {
            val rain = FloatArray(N)
            for (y in 0 until GH) {
                val lat = latOf(y)
                val sg = if (lat >= 0) 1.0 else -1.0
                val heat = if (s == (if (lat >= 0) 1 else -1)) 1.25 else 0.9
                val az = alOf(y) - s * 5 * sg
                val bandS = 0.25 + 0.9 * exp(-((az / 11) * (az / 11))) +
                    0.55 * exp(-(((az - 50) / 15) * ((az - 50) / 15))) -
                    0.22 * exp(-(((az - 25) / 9) * ((az - 25) / 9)))
                for (x in 0 until GW) {
                    val i = y * GW + x
                    if (E[i] < 0) continue
                    val d = lat - iz[x]
                    val hw = if (d * sg > 0) 4.0 + 7.0 * lfT[x] else 4.5
                    val belt = exp(-((d / hw) * (d / hw)))
                    val amp = bandS * (1 - 0.9 * belt) + 1.5 * belt * (0.4 + 0.6 * lfT[x])
                    rain[i] = (mz[i] * amp * 1.1 * heat).toFloat()
                }
            }
            return rain
        }
        val Rs = season(1, itczOf(1))
        val Rw = season(-1, itczOf(-1))
        gPs = FloatArray(N) { (if (latOf(it / GW) > 0) Rs[it] else Rw[it]) }
        gPw = FloatArray(N) { (if (latOf(it / GW) > 0) Rw[it] else Rs[it]) }
        gPa = blur(FloatArray(N) { gPs[it] + gPw[it] }, 2)

        // ambient moisture for rivers, lakes and glaciers (unchanged behaviour)
        var M = FloatArray(GW * GH)
        for (y in 0 until GH) {
            val lat = latOf(y)
            val al = alOf(y)
            val dir = dirOf(y)
            val band = 0.25 + 0.9 * exp(-((al / 11) * (al / 11))) +
                0.55 * exp(-(((al - 50) / 15) * ((al - 50) / 15))) -
                0.22 * exp(-(((al - 25) / 9) * ((al - 25) / 9)))
            var m = 0.5
            var prev = 0.0
            for (k in 0 until GW * 2) {
                val x = if (dir > 0) k % GW else GW - 1 - k % GW
                val i = y * GW + x
                val e = E[i].toDouble()
                if (e < 0) {
                    m += (1 - m) * 0.08
                    prev = 0.0
                } else {
                    val rise = max(0.0, e - prev)
                    m *= 0.988 * exp(-rise / 2600.0)
                    m += if (al < 12) 0.006 else 0.0012
                    prev = e
                }
                M[i] = (m * band * 1.35).toFloat()
            }
        }
        M = blur(M, 8)
        gM = M

        // rock type: volcanic around cones and rifts, granite in high craton cores,
        // limestone in warm, wet lowlands, sediment everywhere else
        val gR0 = FloatArray(N)
        for (y in 0 until GH) {
            val lat = latOf(y)
            for (x in 0 until GW) {
                val i = y * GW + x
                val lon = (x + 0.5) / GW * 360 - 180
                val el = E[i].toDouble()
                var r = 0.0
                for (c in vcs) {
                    if (coneDistKm(lon, lat, c[0], c[1]) < c[2] * 1.15) {
                        r = 3.0
                        break
                    }
                }
                if (r == 0.0) for (rf in rfs) {
                    if (riftKm(lon, lat, rf) < rf[4] * 1.4) {
                        r = 3.0
                        break
                    }
                }
                if (r == 0.0 && el > 250 && fbm(xyz(lon, lat), 1.8, 3, 555.0) > 0.32) r = 1.0
                if (r == 0.0 && gTh[i] > 14 && el < 900 && gPa[i] > 0.29 &&
                    fbm(xyz(lon, lat), 4.0, 3, 888.0) > 0.28
                ) r = 2.0
                gR0[i] = r.toFloat()
            }
        }
        gR = blur(gR0, 2)
        erode(E)
    }

    fun blur(M0: FloatArray, it: Int): FloatArray {
        var m = M0
        repeat(it) {
            val N = FloatArray(m.size)
            for (y in 0 until GH) {
                for (x in 0 until GW) {
                    val i = y * GW + x
                    N[i] = ((m[i] * 2 + m[y * GW + (x + 1) % GW] + m[y * GW + (x + GW - 1) % GW] +
                        m[max(0, y - 1) * GW + x] + m[min(GH - 1, y + 1) * GW + x]) / 6.0).toFloat()
                }
            }
            m = N
        }
        return m
    }

    // priority-flood: drainage directions plus the level every depression fills to
    private fun drain(E: FloatArray): DrainResult {
        val N = GW * GH
        val down = IntArray(N) { -1 }
        val fill = FloatArray(N)
        val seen = ByteArray(N)
        val order = IntArray(N)
        var oi = 0
        var hk = DoubleArray(1024)
        var hi = IntArray(1024)
        var hn = 0
        var popKey = 0.0

        fun push(k: Double, i: Int) {
            if (hn == hk.size) {
                hk = hk.copyOf(hn * 2)
                hi = hi.copyOf(hn * 2)
            }
            hk[hn] = k
            hi[hn] = i
            var c = hn
            hn++
            while (c > 0) {
                val p = (c - 1) shr 1
                if (hk[p] <= hk[c]) break
                var tk = hk[p]; hk[p] = hk[c]; hk[c] = tk
                var ti = hi[p]; hi[p] = hi[c]; hi[c] = ti
                c = p
            }
        }

        fun pop(): Int {
            val r = hi[0]
            popKey = hk[0]
            hn--
            if (hn > 0) {
                hk[0] = hk[hn]
                hi[0] = hi[hn]
                var p = 0
                while (true) {
                    var c = 2 * p + 1
                    if (c >= hn) break
                    if (c + 1 < hn && hk[c + 1] < hk[c]) c++
                    if (hk[p] <= hk[c]) break
                    var tk = hk[p]; hk[p] = hk[c]; hk[c] = tk
                    var ti = hi[p]; hi[p] = hi[c]; hi[c] = ti
                    p = c
                }
            }
            return r
        }

        for (i in 0 until N) {
            if (E[i] < 0) {
                seen[i] = 1
                fill[i] = E[i]
                push(0.0, i)
            }
        }
        while (hn > 0) {
            val i = pop()
            val k = popKey
            order[oi++] = i
            val x = i % GW
            val y = i / GW
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val Y = y + dy
                    if (Y < 0 || Y >= GH) continue
                    val j = Y * GW + (x + dx + GW) % GW
                    if (seen[j].toInt() == 0) {
                        seen[j] = 1
                        down[j] = i
                        fill[j] = max(E[j].toDouble(), k + 0.01).toFloat()
                        push(fill[j].toDouble(), j)
                    }
                }
            }
        }
        return DrainResult(down, order.copyOf(oi), fill)
    }

    // ice ages carve overdeepened basins and troughs; rivers then cut valleys into whatever is left
    private fun erode(E: FloatArray) {
        val N = GW * GH
        gG = FloatArray(N)
        for (i in 0 until N) {
            val e = E[i].toDouble()
            if (e < -250) continue
            val Tia = gTh[i] - 3.0 - 0.0062 * max(0.0, e)
            gG[i] = (sm(-1.0, -10.0, Tia) * (0.45 + 0.55 * sm(0.1, 0.35, gM[i].toDouble()))).toFloat()
        }
        gG = blur(gG, 2)

        val r1 = drain(E)
        val ice = FloatArray(N)
        for (o in r1.order.indices.reversed()) {
            val i = r1.order[o]
            if (E[i] < -150) continue
            ice[i] = (ice[i] + gG[i] * (0.2 + min(1.0, gM[i].toDouble()))).toFloat()
            val d = r1.down[i]
            if (d >= 0 && gG[i] > 0.12) ice[d] = (ice[d] + ice[i] * 0.97).toFloat()
        }
        var sg = FloatArray(N)
        for (i in 0 until N) {
            if (gG[i] > 0.08 && E[i] > -250) {
                sg[i] = (-gG[i] * min(850.0, 60.0 * sqrt(ice[i].toDouble()))).toFloat()
            }
        }
        sg = blur(sg, 1)

        val E2 = FloatArray(N) { i -> (E[i] + sg[i]).toFloat() }
        val r2 = drain(E2)
        val down = r2.down
        val order = r2.order
        val fill = r2.fill
        val flow = FloatArray(N)
        for (o in order.indices.reversed()) {
            val i = order[o]
            if (E2[i] < 0) continue
            flow[i] = (flow[i] + max(0.0, gM[i] - 0.12)).toFloat()
            if (down[i] >= 0) flow[down[i]] = (flow[down[i]] + flow[i]).toFloat()
        }

        val Hn = FloatArray(N)
        val inc = FloatArray(N)
        val lvl = FloatArray(N)
        gLk = FloatArray(N)
        for (o in order.indices) {
            val i = order[o]
            if (E2[i] < 0) {
                Hn[i] = E2[i]
                continue
            }
            val d = down[i]
            val dp = fill[i] - E2[i]
            if (dp > 30) {
                val fr = ((gM[i] - 0.12) * 2.6).coerceIn(0.0, 1.0)
                if (dp * fr > 25) {
                    gLk[i] = (dp * fr).toFloat()
                    lvl[i] = (E2[i] + dp * fr).toFloat()
                }
            }
            if (dp > 1 || d < 0) {
                Hn[i] = fill[i]
                continue
            }
            val c = 0.015 * sqrt(flow[i].toDouble())
            val H = (fill[i] + c * Hn[d]) / (1 + c)
            val hr = max(min(E2[i].toDouble(), H), min(E2[i].toDouble(), 0.5))
            Hn[i] = hr.toFloat()
            inc[i] = E2[i] - Hn[i]
        }
        val ib = blur(inc, 2)
        gD = FloatArray(N) { i -> sg[i] - ib[i] }
        gFl = FloatArray(N) { i -> if (gLk[i] > 0) lvl[i] else fill[i] }

        val fx = FloatArray(N)
        val fy = FloatArray(N)
        for (y in 0 until GH) {
            for (x in 0 until GW) {
                val i = y * GW + x
                fx[i] = E2[y * GW + (x + GW - 1) % GW] - E2[y * GW + (x + 1) % GW]
                fy[i] = E2[min(GH - 1, y + 1) * GW + x] - E2[max(0, y - 1) * GW + x]
            }
        }
        gFx = blur(fx, 2)
        gFy = blur(fy, 2)
        makeRivers(E2, r2, flow)
    }

    private fun makeRivers(E: FloatArray, r: DrainResult, flow: FloatArray) {
        val down = r.down
        val N = GW * GH
        val out = ArrayList<Float>()
        val outE = ArrayList<Float>()

        fun node(i: Int): DoubleArray {
            val x = i % GW
            val y = i / GW
            val R = Rng(i xor seed)
            val a = R.next()
            val b = R.next()
            return doubleArrayOf((x + 0.2 + a * 0.6) / GW * 360 - 180, 90 - (y + 0.2 + b * 0.6) / GH * 180)
        }

        // the taper rides along the recursion as a ramp over the hop's own
        // parameter, clamped to the last FAD degrees instead of the whole hop,
        // so a river runs full-bodied until a short final fade
        fun tap(t: Double, sa: Double, sb: Double, L: Double, fad: Double): Double {
            var v = 1.0
            if (sa < 1.0) v = min(v, (t * L / fad).coerceIn(0.0, 1.0))
            if (sb < 1.0) v = min(v, ((1.0 - t) * L / fad).coerceIn(0.0, 1.0))
            return v
        }

        fun sub(a: DoubleArray, b: DoubleArray, f: Double, dp: Int, sa: Double, sb: Double, L: Double, fad: Double, t0: Double, t1: Double) {
            if (dp == 0) {
                out.add(a[0].toFloat()); out.add(a[1].toFloat())
                out.add(b[0].toFloat()); out.add(b[1].toFloat())
                out.add(f.toFloat())
                outE.add(tap(t0, sa, sb, L, fad).toFloat()); outE.add(tap(t1, sa, sb, L, fad).toFloat())
                return
            }
            val dx = b[0] - a[0]
            val dy = b[1] - a[1]
            val k = (ih(Math.rint(a[0] * 1e3), Math.rint(a[1] * 1e3), Math.rint((b[0] + b[1]) * 1e3)) - 0.5) * 0.45
            val c = doubleArrayOf((a[0] + b[0]) / 2 - dy * k, (a[1] + b[1]) / 2 + dx * k)
            val tm = (t0 + t1) / 2
            sub(a, c, f, dp - 1, sa, sb, L, fad, t0, tm)
            sub(c, b, f, dp - 1, sa, sb, L, fad, tm, t1)
        }

        // how many rendered hops drain into each cell: a node nothing flows
        // into is a source, a node nothing flows out of is the river's end
        val into = IntArray(N)
        for (i in 0 until N) {
            if (E[i] >= 0 && flow[i] > 6 && down[i] >= 0) into[down[i]]++
        }
        for (i in 0 until N) {
            if (E[i] >= 0 && flow[i] > 6 && down[i] >= 0) {
                val j = down[i]
                val a = node(i)
                val b = node(j)
                if (abs(a[0] - b[0]) < 180) {
                    // a sea mouth keeps its width to the coast; a headwater
                    // fades in, and a closed-basin end or a dried-out tail
                    // fades to nothing over a few km instead of stopping at a
                    // full-width cap
                    val sa = if (into[i] > 0) 1.0 else 0.0
                    val sb = if (into[j] > 0 || E[j] < 0) 1.0 else 0.0
                    val L = sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]))
                    val fad = max(5.0, sqrt(flow[i].toDouble()) * 0.008 * 75.0) / 111.0
                    sub(a, b, flow[i].toDouble(), 5, sa, sb, max(L, 1e-9), fad, 0.0, 1.0)
                }
            }
        }
        rp = FloatArray(out.size) { out[it] }
        rpe = FloatArray(outE.size) { outE[it] }
        bucketize()
    }

    private fun bkey(lo: Double, la: Double): Int =
        (((floor(lo + 180).toInt() % 360) + 360) % 360) * 200 + floor(la + 90).toInt()

    fun bucketize() {
        val map = HashMap<Int, MutableList<Int>>()
        var k = 0
        while (k < rp.size) {
            for (q in intArrayOf(0, 2)) {
                val key = bkey(rp[k + q].toDouble(), rp[k + q + 1].toDouble())
                var l = map[key]
                if (l == null) {
                    l = ArrayList()
                    map[key] = l
                }
                if (l.isEmpty() || l[l.size - 1] != k) l.add(k)
            }
            k += 5
        }
        rb = map.mapValues { it.value.toIntArray() }
    }

    fun rdist(lon: Double, lat: Double): RiverHit? {
        val map = rb ?: return null
        val cl = cos(lat * D2R) * 111.32
        val bx = floor(lon + 180).toInt()
        val by = floor(lat + 90).toInt()
        var bd = 1e9
        var bf = 0f
        for (dx in -1..1) {
            for (dy in -1..1) {
                val y = by + dy
                if (y < 0 || y > 179) continue
                val l = map[(((bx + dx) % 360 + 360) % 360) * 200 + y] ?: continue
                for (k in l) {
                    var u = rp[k].toDouble() - lon
                    var v = rp[k + 2].toDouble() - lon
                    if (u > 180) u -= 360 else if (u < -180) u += 360
                    if (v > 180) v -= 360 else if (v < -180) v += 360
                    val ax = u * cl
                    val ay = (rp[k + 1].toDouble() - lat) * 111.32
                    val ex = v * cl - ax
                    val ey = (rp[k + 3].toDouble() - lat) * 111.32 - ay
                    val L = ex * ex + ey * ey
                    val t = if (L != 0.0) (-(ax * ex + ay * ey) / L).coerceIn(0.0, 1.0) else 0.0
                    val qx = ax + t * ex
                    val qy = ay + t * ey
                    val dd = qx * qx + qy * qy
                    if (dd < bd) {
                        bd = dd
                        bf = rp[k + 4]
                    }
                }
            }
        }
        return if (bd < 1e8) RiverHit(sqrt(bd), bf.toDouble()) else null
    }

    fun aniso(p: DoubleArray, u: DoubleArray, f: Double, o: Int, so: Double, len: Double): Double {
        var s = 0.0
        for (k in -2..2) {
            val t = k * len / f
            s += fbm(doubleArrayOf(p[0] + u[0] * t, p[1] + u[1] * t, p[2] + u[2] * t), f, o, so)
        }
        return s * 0.6
    }

    private val LK0 = 0.45
    private val LK1 = 0.23

    fun sample(lon: Double, lat: Double, oct: Int, km: Double = 1.0): Sample {
        val p = xyz(lon, lat)
        val al = abs(lat)
        val Gl = grid(gG, lon, lat)
        val parts = rawParts(p)
        var e = parts[0] - sea + grid(gD, lon, lat)
        val mtn = parts[1]

        // geology at sample scale: cones and rift floors rebuilt from the stored
        // lists (rawElev cannot see the coarse-grid bumps), plus granite domes
        // and karst sinkholes on their rock types
        val rkf = grid(gR, lon, lat)
        // gR stores 0 sediment / 1 granite / 2 limestone / 3 volcanic and is
        // blurred, so a pure zone reads its own value: granite cores sit at 1.0,
        // limestone at 2.0, volcanic at 3.0 — the thresholds must follow
        val rk = if (rkf > 2.3) 3 else if (rkf > 1.5) 2 else if (rkf > 0.65) 1 else 0
        if (e > -300) {
            for (c in vcs) {
                val d = coneKm(lon, lat, c)
                if (d > 0) e += d
            }
            var rifted = false
            for (rf in rfs) {
                val d = riftKm(lon, lat, rf)
                if (d < rf[4] * 3) {
                    val w = d / rf[4]
                    e -= sm(w * 3, w * 0.6, w) * rf[5]
                    e += 420.0 * exp(-((w - 1.8) * (w - 1.8)))
                    rifted = true
                }
            }
            // rift floors stay land so the axial lakes come from the lake model
            if (rifted && e < 60) e = 60 - (60 - e) * 0.15
            if (rk == 1 && e > 120) {
                val d = fbm(p, 0.7, 2, 333.0) + 0.15
                if (d > 0) e += 220.0 * d * d * d
            }
            if (rk == 2 && e in 1.0..900.0 && grid(gPa, lon, lat) > 0.33) {
                val sk = fbm(p, 46.0, 3, 777.0)
                if (sk > 0.5) e -= (sk - 0.5) * 60.0
            }
        }

        // coarse slope from the gradient grids, and the annual rainfall there —
        // both set how hard erosion works on this spot
        val gfx = grid(gFx, lon, lat)
        val gfy = grid(gFy, lon, lat)
        val slp = sqrt(gfx * gfx + gfy * gfy) / (148000.0 * max(0.2, cos(lat * D2R)))
        val pa2 = grid(gPa, lon, lat)

        // river valleys: V-shaped when fluvial, flat-floored U-shaped under
        // ice, and steep-walled box canyons where a big river cuts a dry plateau
        var rd: RiverHit? = null
        var carve = 0.0
        var dScale = 1.0
        if (e > -40) {
            rd = rdist(lon, lat)
            if (rd != null) {
                val Wv = (1.5 + 0.9 * sqrt(rd.f)) * (1 + 1.2 * Gl)
                val Dv = min(700.0, 22.0 * sqrt(rd.f)) * (1 + 0.9 * Gl)
                val t = rd.d / Wv
                val cany = pa2 < 0.55 && Gl < 0.35 && e > 150 && rd.f > 25
                if (t < 1) {
                    carve = if (cany) min(1400.0, Dv * 2.4) * (1 - sm(0.4, 0.85, t))
                    else Dv * (if (Gl > 0.35) 1 - sm(0.5, 1.0, t) else (1 - t) * (1 - t))
                } else if (cany && t < 6) {
                    // caprock: the plateau beside a canyon keeps its level
                    dScale *= 1.0 - 0.6 * sm(6.0, 1.5, t)
                }
            }
        }

        // fine erosion: gully networks carved by the same band-limited
        // potentials that draw the streams, so the wet polylines sit inside
        // real valleys; rock type sets the resistance
        val svI: Int
        var gv = 0.0
        var gully = 0.0
        if (km < 12 && e > 0.5 && e < 3600 && rd != null && Gl < 0.9) {
            val er = ero(lon, lat, p, km, rd, Gl, slp, rk, pa2)
            svI = er[0].toInt()
            gv = er[1]
            gully = er[2]
        } else {
            svI = 0
        }

        // sediment: gentle low ground fills with alluvium — the fractal detail
        // is damped there into smooth valley and basin floors
        if (e > 0.5) {
            val flat = sm(0.035, 0.008, slp)
            dScale *= 1.0 - (0.55 + 0.25 * min(1.0, pa2 / 1.2)) * flat * sm(4500.0, 300.0, e)
            // alluvial fans: lumpy sediment at the foot of dry mountain fronts
            if (pa2 < 0.9 && rk != 3) {
                val fan = sm(0.012, 0.03, slp) * sm(0.09, 0.045, slp) *
                    sm(150.0, 500.0, e) * sm(2600.0, 1500.0, e)
                if (fan > 0) {
                    e += fan * (50.0 + 90.0 * max(0.0, fbm(p, 5.0, 3, 620.0))) *
                        (0.7 + 0.6 * fbm(p, 30.0, 2, 631.0))
                    dScale *= 1.0 - 0.5 * fan
                }
            }
        }
        e += detailSum(mtn, p, oct, dScale)
        e -= gully + carve

        val T = grid(gT, lon, lat) - max(0.0, e) * 0.0062 + fbm(p, 60.0, 3, 300.0) * 4
        val nf = 1 + fbm(p, 25.0, 5, 400.0) * 0.8
        val M = grid(gM, lon, lat) * nf
        val Th2 = grid(gTh, lon, lat) - max(0.0, e) * 0.0062 + fbm(p, 60.0, 3, 310.0) * 2
        val Tc2 = grid(gTc, lon, lat) - max(0.0, e) * 0.0062 + fbm(p, 60.0, 3, 321.0) * 2
        val Pa = grid(gPa, lon, lat) * nf * 1200.0
        val Ps = grid(gPs, lon, lat) * nf * 1200.0
        val Pw = grid(gPw, lon, lat) * nf * 1200.0

        // delta: a heavy river reaching the sea over a soft coastal plain pushes
        // the coast out with sediment; wet climates fan wide, arid ones stay narrow
        val seaD = grid(gSea, lon, lat)
        var dW = 0.0
        if (rd != null && rd.f > 150 && rd.d < 30 && e > -60 && e < 150 &&
            grid(gFl, lon, lat) - e < 45
        ) {
            dW = 14.0 + 40.0 * min(1.0, Pa / 1400.0)
            e += min(34.0, rd.f * 0.1) * exp(-((seaD / dW) * (seaD / dW)))
        }

        var lk = 0
        var dep = 0.0
        if (e > 0 && grid(gLk, lon, lat) > 25) {
            val F = grid(gFl, lon, lat)
            if (e < F - 1) {
                lk = 1
                dep = F - e
            }
        }
        if (lk == 0 && e > 1 && e < 3500 && T > -8) {
            // one lake field for every zoom: octaves are added only while their features span >1.6 tiles
            fun oc(f: Double): Int = min(11.0, floor(log2(6371.0 / (1.6 * km * f))) + 1).toInt()
            val no = oc(100.0)
            if (Gl > 0.06 && no > 0) {
                var fx = grid(gFx, lon, lat)
                var fy = grid(gFy, lon, lat)
                val l = sqrt(fx * fx + fy * fy) + 1e-6
                fx /= l
                fy /= l
                val sl = sin(lon * D2R)
                val cl = cos(lon * D2R)
                val sp = sin(lat * D2R)
                val cp = cos(lat * D2R)
                val u = doubleArrayOf(-sl * fx - sp * cl * fy, cl * fx - sp * sl * fy, cp * fy)
                val v = aniso(p, u, 100.0, no, 500.0, 0.7)
                val thr = -(LK0 - 0.2 * min(1.0, Gl))
                if (v < thr) {
                    lk = 2
                    dep = (thr - v) * 700 + 3
                }
            }
            val nt = oc(300.0)
            if (lk == 0 && nt > 0 && Gl < 0.5 && T < 5 && T > -15 && M > 0.08) {
                val w = fbm(p, 300.0, nt, 700.0)
                if (w < -LK1) {
                    lk = 3
                    dep = (-LK1 - w) * 90 + 2
                }
            }
            if (lk == 0 && rd != null && rd.f > 25 && e < 500) {
                // matches the channel width in Chunk.seg (sqrt(f) * 0.008 km)
                val w = sqrt(rd.f) * 0.008
                val fo = 6371.0 / (w * 4)
                if (w * 4 > 1.6 * km && rd.d > w * 0.7 && rd.d < w * 4 + 1.2 && fbm(p, fo, 2, 950.0) < -0.02) {
                    lk = 4
                    dep = 3 + w * 8
                }
            }
        }

        // fine tributary streams and the corridors they feed
        val delta = dW > 0.0 && seaD < dW * 1.9 && e > 0.5 && e < 10
        val flood = rd != null && rd.f > 60 &&
            rd.d < (1.5 + 0.9 * sqrt(rd.f)) * (1 + 1.2 * Gl) * 2.2 &&
            grid(gFl, lon, lat) - e < 25
        val sv = if (lk == 0) svI else 0

        val n: Int
        if (e < 0) {
            // coral reef: shallow warm sea year-round, no cold current, no river mud
            val reef = e > -9 && e < -2 && grid(gSs, lon, lat) - 1.6 > 21.0 &&
                grid(gAn, lon, lat) > -0.6 && !(rd != null && rd.f > 150 && rd.d < 40)
            // drowned river mouth: brackish estuary water
            val est = rd != null && rd.f > 50 && rd.d < 8 && e > -25
            n = if (Tc2 < -11 + fbm(p, 40.0, 4, 5.0) * 8) 2
            else if (est) 24
            else if (reef) 27
            else if (e < -5500) 16
            else if (e < -3000) 0
            else if (e < -200) 1
            else 15
        } else if (lk > 0) {
            n = 18
        } else if (e > 5200 || Th2 < -2) {
            n = 3
        } else if (e > 3400 || (e > 2200 && T < 3)) {
            n = 12
        } else if (delta) {
            n = 23
        } else if (flood) {
            n = 28
        } else if (e < 12 && al < 65 && Th2 > 5) {
            n = 13
        } else {
            // Köppen-style classification; aridity overrides the thermal groups
            val sf = if (Pa > 0) Ps / Pa else 1.0
            val corr = if (sf > 0.7) 1.16 else if (sf < 0.3) 0.8 else 1.0
            val bThr = (20 * T + 280) * corr
            // local water: a big river greens a corridor through the desert, lake
            // basins shade greener, and the coast itself is a moisture source
            val seaB = 180.0 * exp(-grid(gSea, lon, lat) / 150.0)
            val lkB = 140.0 * ((grid(gLk, lon, lat) - 25.0) / 75.0).coerceIn(0.0, 1.0)
            val rivB = if (rd != null && rd.f > 4) {
                val W = (1.5 + 0.9 * sqrt(rd.f)) * (1 + 1.2 * Gl)
                val t = rd.d / (W * 2.5)
                420.0 * min(1.0, sqrt(rd.f) / 6.0) * exp(-t * t)
            } else 0.0
            val Pe = Pa + seaB + lkB + rivB
            n = when {
                Pe < bThr / 2 ->
                    // hyper-arid coast bathed in a cold current: fog desert
                    if (al < 38 && grid(gSea, lon, lat) < 60 && grid(gAn, lon, lat) < -1.2) 21 else 10
                Pe < bThr -> 9
                Th2 < 10 -> if (Th2 < 0) 3 else 4
                Tc2 < 0 -> if (Th2 >= 16) 14 else 5
                Tc2 < 18 -> when {
                    Ps < 320 && Ps * 1.8 < Pw -> 19
                    Pw * 3 < Ps -> 20
                    Pe > 1250 && Th2 < 22 -> 7
                    Th2 >= 22 -> 8
                    else -> 6
                }
                Pw >= 360 || Pw / 6.0 >= 100 - Pa / 25.0 -> 17
                else -> 11
            }
        }

        var rv = 0.0
        if (rd != null) {
            val Wc = (1.5 + 0.9 * sqrt(rd.f)) * (1 + 1.2 * Gl)
            val t = rd.d / (Wc * 3)
            rv = exp(-t * t)
        }
        if (sv > 0 && rv < 0.75) rv = 0.75

        return Sample(e, T, Th2, Tc2, M, n, Gl, lk, dep, sv, gv, rk, rv)
    }

    private fun coneDistKm(lon: Double, lat: Double, clon: Double, clat: Double): Double {
        var dl = abs(lon - clon)
        if (dl > 180) dl = 360 - dl
        val dx = dl * cos(lat * D2R) * 111.0
        val dy = (lat - clat) * 111.0
        return sqrt(dx * dx + dy * dy)
    }

    private fun coneKm(lon: Double, lat: Double, v: DoubleArray): Double {
        val d = coneDistKm(lon, lat, v[0], v[1])
        val r = v[2]
        if (d > r) return 0.0
        val h = v[3] * sm(r, r * 0.15, d) *
            (0.78 + 0.44 * fbm(xyz(lon, lat), 30.0, 3, 900.0 + v[4]))
        val cal = if (d < r * 0.14) (r * 0.14 - d) / (r * 0.14) * v[3] * 0.35 else 0.0
        return h - cal
    }

    private fun riftKm(lon: Double, lat: Double, rf: DoubleArray): Double {
        var dl = lon - rf[0]
        if (dl > 180) dl -= 360
        if (dl < -180) dl += 360
        var dseg = rf[2] - rf[0]
        if (dseg > 180) dseg -= 360
        if (dseg < -180) dseg += 360
        val my = (rf[1] + rf[3]) / 2
        val k = cos(my * D2R) * 111.0
        val px = dl * cos(lat * D2R) * 111.0
        val py = lat * 111.0
        val vx = dseg * k
        val vy = (rf[3] - rf[1]) * 111.0
        val len2 = vx * vx + vy * vy
        var t = if (len2 > 0) (px * vx + (py - rf[1] * 111.0) * vy) / len2 else 0.0
        t = t.coerceIn(0.0, 1.0)
        val cx = vx * t
        val cy = rf[1] * 111.0 + vy * t
        return sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy))
    }

    // fine erosion and tributary streams: band-limited drainage potentials,
    // one band per zoom range, that converge on the trunk network (the
    // threshold loosens toward a trunk river). Climate feeds them: rainfall in
    // the humid belts, glacier meltwater poleward, none in the dry interior
    // beyond the trunk corridors. Returns [stream marker, carve depth in m]:
    // the same potentials that draw the wet polylines also carve the gullies
    // they run in, and rock type sets the resistance — granite holds its
    // shape, limestone and soft sediment let go. Returns [coarsest band
    // crossed, stream intensity 0-1, carve depth in m]: the intensity is what
    // the renderer uses to place open water, so water and carve agree
    // pixel for pixel.
    private fun ero(
        lon: Double,
        lat: Double,
        p: DoubleArray,
        km: Double,
        rd: RiverHit,
        Gl: Double,
        slp: Double,
        rk: Int,
        pa2: Double,
    ): DoubleArray {
        val Wc = (1.5 + 0.9 * sqrt(rd.f)) * (1 + 1.2 * Gl)
        if (rd.d < Wc) return doubleArrayOf(0.0, 0.0, 0.0)
        val pa = grid(gPa, lon, lat)
        // water available to carve: rainfall plus glacier melt, bounded so the
        // threshold below never flips sign (an unfed stream carves nothing)
        val fed = (0.7 * min(1.0, pa / 1.2) + 0.6 * min(1.0, Gl * 2.5)).coerceIn(0.0, 1.3)
        if (fed < 0.05) return doubleArrayOf(0.0, 0.0, 0.0)
        // coarse drainage direction, downhill, as a 3D tangent vector
        val fx = grid(gFx, lon, lat)
        val fy = grid(gFy, lon, lat)
        val s0 = sin(lat * D2R)
        val c0 = cos(lat * D2R)
        val sn = sin(lon * D2R)
        val cn = cos(lon * D2R)
        var u0 = -fx * sn + fy * s0 * cn
        var u1 = fx * cn + fy * s0 * sn
        var u2 = -fy * c0
        val ul = sqrt(u0 * u0 + u1 * u1 + u2 * u2) + 1e-9
        u0 /= ul; u1 /= ul; u2 /= ul
        // perpendicular for the meander warp
        val w0 = u1 * p[2] - u2 * p[1]
        val w1 = u2 * p[0] - u0 * p[2]
        val w2 = u0 * p[1] - u1 * p[0]
        val bands = arrayOf(
            doubleArrayOf(2120.0, 9.0, 1.8, 90.0), // ~1.5 km ravines
            doubleArrayOf(7960.0, 2.4, 0.5, 40.0), // ~400 m gullies
            doubleArrayOf(31850.0, 0.6, 0.14, 14.0), // ~100 m gullies
        )
        val res = when (rk) {
            1 -> 0.35 // granite holds its shape
            2 -> 1.25 // limestone dissolves
            3 -> 0.7 // young volcanic rock
            else -> 1.0
        }
        val pull = exp(-((rd.d / (Wc * 2.2)) * (rd.d / (Wc * 2.2))))
        var sv = 0.0
        var gv = 0.0
        var carve = 0.0
        for (bi in bands.indices) {
            if (km > bands[bi][1]) continue
            val f0 = bands[bi][0]
            val wa = fbm(p, f0 / 6.0, 2, 777.0) * bands[bi][2]
            val pm = doubleArrayOf(
                p[0] + w0 * wa / 6371.0,
                p[1] + w1 * wa / 6371.0,
                p[2] + w2 * wa / 6371.0,
            )
            val v = aniso(pm, doubleArrayOf(u0, u1, u2), f0, 3, 500.0 + f0, 0.7)
            val thr = (0.30 - 0.13 * pull) * (1.7 - fed)
            val over = -v - thr
            if (over > 0) {
                if (sv == 0.0) sv = (bi + 1).toDouble()
                // gv stays unclamped so the field is strictly monotone in over:
                // the renderer finds the stream as this band's ridge line, which
                // a clamped (flat-topped) field would hide
                gv = max(gv, over / 0.3)
                // gully depth: how far past the threshold, the climate's power,
                // the rock's resistance, and a slope gate (no gullies on flats)
                carve = max(
                    carve,
                    min(0.3, over) / 0.3 * bands[bi][3] * fed * res * sm(0.004, 0.02, slp),
                )
            }
        }
        // badlands: dense short-wavelength dissection where soft rock, little
        // rain and a slope meet — gullies too small to hold a stream
        if (km < 2 && rk == 0 && pa2 < 0.6 && slp > 0.015) {
            val f0 = 30000.0
            val wa = fbm(p, f0 / 6.0, 2, 778.0) * 0.05
            val pm = doubleArrayOf(
                p[0] + w0 * wa / 6371.0,
                p[1] + w1 * wa / 6371.0,
                p[2] + w2 * wa / 6371.0,
            )
            val v = aniso(pm, doubleArrayOf(u0, u1, u2), f0, 3, 500.0 + f0, 0.7)
            val over = -v - 0.17
            if (over > 0) carve = max(carve, min(0.3, over) / 0.3 * 16.0 * sm(0.015, 0.05, slp))
        }
        return doubleArrayOf(sv, gv, carve)
    }
}
