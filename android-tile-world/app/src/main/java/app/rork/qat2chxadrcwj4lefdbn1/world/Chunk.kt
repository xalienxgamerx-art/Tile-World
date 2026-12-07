package app.rork.qat2chxadrcwj4lefdbn1.world

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Names and colours of the 29 biomes; water ids 0,1,2,15,16,18,24,27 and river/lake markers 250+. */
val BIOME_NAMES = arrayOf(
    "Ocean", "Open sea", "Sea ice", "Ice sheet", "Tundra", "Taiga",
    "Temperate forest", "Temperate rainforest", "Humid subtropical forest", "Steppe",
    "Desert", "Savanna", "Mountain rock", "Beach / coast",
    "Humid continental forest", "Shallow shelf", "Deep trench", "Tropical rainforest", "Lake",
    "Mediterranean woodland", "Monsoon forest", "Fog desert",
    "Cliff coast", "Delta marsh", "Estuary", "Tidal flat", "Mangrove", "Coral reef",
    "Floodplain marsh",
)

val BIOME_RGB = intArrayOf(
    rgb(30, 66, 112), rgb(42, 88, 136), rgb(205, 220, 230), rgb(240, 244, 248),
    rgb(147, 148, 125), rgb(62, 94, 72), rgb(76, 118, 62), rgb(48, 100, 70),
    rgb(58, 112, 54), rgb(164, 158, 104), rgb(216, 191, 134), rgb(170, 166, 80),
    rgb(128, 116, 105), rgb(210, 198, 152), rgb(72, 110, 60), rgb(74, 132, 170),
    rgb(18, 42, 80), rgb(32, 92, 40), rgb(70, 134, 176),
    rgb(124, 140, 84), rgb(66, 118, 50), rgb(152, 150, 134),
    rgb(134, 126, 116), rgb(100, 124, 72), rgb(96, 140, 150), rgb(152, 144, 118),
    rgb(52, 94, 58), rgb(64, 178, 178), rgb(104, 126, 70),
)

private fun rgb(r: Int, g: Int, b: Int) = (r shl 16) or (g shl 8) or b

fun biomeName(code: Int): String = when (code) {
    251 -> "Depression lake"
    252 -> "Glacial lake"
    253 -> "Thaw lake"
    254 -> "Floodplain lake"
    255 -> "River"
    else -> BIOME_NAMES[code]
}

val FEAT_NAMES = arrayOf(
    "", "Broadleaf tree", "Conifer", "Palm", "Acacia", "Shrub", "Boulder", "Wildflowers", "Reeds", "Muddy bank",
    "Cave entrance",
)

class ChunkArrays(
    val img: IntArray,
    val el: FloatArray,
    val bi: ByteArray,
    val fe: ByteArray,
    val cuX: FloatArray,
    val cuY: FloatArray,
    val tHot: ByteArray,
    val tCold: ByteArray,
)

private fun clamp8(v: Double): Int = Math.rint(v).toInt().coerceIn(0, 255)

/**
 * Port of the prototype's worker `chunk()` — renders one 64x64 chunk of tiles
 * at zoom level z for chunk coordinates (cx, cy).
 */
object ChunkGen {

    // biome -> ground colour used at fine zoom (Köppen classes)
    private val GROUND = IntArray(29).apply {
        this[4] = rgb(140, 138, 108); this[5] = rgb(60, 74, 52); this[6] = rgb(82, 96, 52)
        this[7] = rgb(54, 82, 56); this[8] = rgb(72, 100, 48); this[9] = rgb(170, 156, 116)
        this[10] = rgb(218, 192, 136); this[11] = rgb(180, 168, 92); this[13] = rgb(214, 200, 156)
        this[14] = rgb(76, 102, 54); this[17] = rgb(46, 78, 40); this[19] = rgb(146, 148, 100)
        this[20] = rgb(80, 108, 48); this[21] = rgb(160, 156, 140)
        this[22] = rgb(120, 114, 106); this[23] = rgb(88, 110, 64); this[25] = rgb(148, 140, 110)
        this[26] = rgb(66, 88, 52); this[28] = rgb(96, 118, 62)
    }

    // biome -> [tree probability per 5 m cell, crown radius m, kind(0 broadleaf,1 conifer,2 palm,3 acacia), crown r,g,b]
    private val TREE = HashMap<Int, FloatArray>().apply {
        put(17, floatArrayOf(0.85f, 4.2f, 0f, 26f, 86f, 36f))
        put(7, floatArrayOf(0.8f, 4f, 0f, 40f, 98f, 56f))
        put(8, floatArrayOf(0.5f, 3.6f, 0f, 44f, 104f, 44f))
        put(20, floatArrayOf(0.45f, 3.4f, 0f, 74f, 118f, 44f))
        put(14, floatArrayOf(0.5f, 3.2f, 0f, 58f, 108f, 48f))
        put(6, floatArrayOf(0.55f, 3.3f, 0f, 58f, 116f, 46f))
        put(5, floatArrayOf(0.55f, 2.3f, 1f, 30f, 70f, 50f))
        put(19, floatArrayOf(0.12f, 2.4f, 0f, 84f, 112f, 60f))
        put(11, floatArrayOf(0.07f, 3.6f, 3f, 104f, 124f, 50f))
        put(13, floatArrayOf(0.02f, 2.8f, 2f, 76f, 134f, 56f))
        put(26, floatArrayOf(0.7f, 2.6f, 0f, 36f, 88f, 52f))
        put(28, floatArrayOf(0.25f, 3.0f, 0f, 58f, 102f, 48f))
    }

    // biome -> [shrub probability, radius m]
    private val SHR = HashMap<Int, FloatArray>().apply {
        put(9, floatArrayOf(0.22f, 0.9f)); put(10, floatArrayOf(0.06f, 0.8f))
        put(21, floatArrayOf(0.03f, 0.6f)); put(11, floatArrayOf(0.14f, 1f))
        put(4, floatArrayOf(0.3f, 0.7f)); put(19, floatArrayOf(0.28f, 0.9f))
        put(6, floatArrayOf(0.12f, 0.8f)); put(8, floatArrayOf(0.12f, 1f))
        put(14, floatArrayOf(0.1f, 0.9f)); put(5, floatArrayOf(0.05f, 0.8f))
        put(7, floatArrayOf(0.08f, 1f)); put(17, floatArrayOf(0.1f, 0.9f))
        put(20, floatArrayOf(0.1f, 0.9f))
        put(23, floatArrayOf(0.25f, 0.9f)); put(25, floatArrayOf(0.04f, 0.5f))
        put(26, floatArrayOf(0.08f, 0.8f)); put(28, floatArrayOf(0.18f, 0.9f))
    }

    // biome -> rock probability
    private val ROCK = FloatArray(29).apply {
        this[12] = 0.3f; this[10] = 0.04f; this[9] = 0.04f; this[21] = 0.08f
        this[4] = 0.05f; this[19] = 0.02f; this[11] = 0.01f; this[13] = 0.03f
        this[22] = 0.25f; this[25] = 0.02f
    }

    private val FID = intArrayOf(1, 2, 3, 4)

    fun generate(p: Planet, z: Int, cx: Int, cy: Int): ChunkArrays {
        val n = 64
        val d = 360.0 / (512.0 * Math.pow(2.0, z.toDouble()))
        val lon0 = -180.0 + cx * n * d
        val lat0 = 90.0 - cy * n * d
        val km = d * Planet.KM / 360.0
        val cm = d * 111320.0
        val oct = max(1.0, min(18.0, ceil(log2(160.0 / km)))).toInt()
        val ind = cm <= 7
        val stip = !ind && cm <= 80
        val fine = cm <= 80
        val WX0 = (lon0 + 180) * 111320.0
        val WY0 = (90 - lat0) * 111320.0

        val W = n + 2
        val S = arrayOfNulls<Sample>(W * W)
        for (y in 0 until W) {
            for (x in 0 until W) {
                S[y * W + x] = p.sample(lon0 + (x - 0.5) * d, max(-90.0, min(90.0, lat0 - (y - 0.5) * d)), oct, km)
            }
        }

        // ---------------------------------------------------- river wetness
        // the wet mask is computed over an overscanned grid: M tiles of
        // margin on every side, so a channel just outside the chunk still
        // seeds the bank ring passes inside it. Without the margin the sand
        // band is a function of the chunk edge too, and hard rectangular
        // cuts appear wherever the river runs along a border.
        val M = 4
        val PW = n + 2 * M
        val wet = ByteArray(PW * PW)
        val wetW = ByteArray(PW * PW)
        val wetD = FloatArray(PW * PW)
        // channel taper factor per tile (255 = full width): a fading tail
        // narrows and shallows until it dies into a wet bed
        val wetT = IntArray(PW * PW) { 255 }
        val lon1 = lon0 + n * d
        val lat1 = lat0 - n * d

        fun seg(a: DoubleArray, b: DoubleArray, w: Double, fa: Double, fb: Double) {
            val dx = b[0] - a[0]
            val dy = b[1] - a[1]
            val L = sqrt(dx * dx + dy * dy)
            // radius is needed before the clip test: the margin must cover
            // the bank reach, not just the centre line, or wide rivers can
            // lose tiles the bbox test wrongly rejects
            val r = max(w / Planet.KM * 180, d * 0.55)
            val m = L * 0.75 + r + d
            if (max(a[0], b[0]) + m < lon0 || min(a[0], b[0]) - m > lon1 ||
                max(a[1], b[1]) + m < lat1 || min(a[1], b[1]) - m > lat0
            ) return
            if (L > d * 3) {
                val k = (p.ih(a[0] * 1e5, a[1] * 1e5, 3.0) - 0.5) * 0.45
                val c = doubleArrayOf((a[0] + b[0]) / 2 - dy * k, (a[1] + b[1]) / 2 + dx * k)
                val fm = (fa + fb) / 2
                seg(a, c, w, fa, fm)
                seg(c, b, w, fm, fb)
                return
            }
            val x0 = max(-M.toDouble(), floor((min(a[0], b[0]) - r - lon0) / d)).toInt()
            val x1 = min((n - 1 + M).toDouble(), ceil((max(a[0], b[0]) + r - lon0) / d)).toInt()
            val y0 = max(-M.toDouble(), floor((lat0 - max(a[1], b[1]) - r) / d)).toInt()
            val y1 = min((n - 1 + M).toDouble(), ceil((lat0 - min(a[1], b[1]) + r) / d)).toInt()
            for (y in y0..y1) {
                for (x in x0..x1) {
                    val px = lon0 + (x + 0.5) * d - a[0]
                    val py = lat0 - (y + 0.5) * d - a[1]
                    val denom = if (L * L == 0.0) 1.0 else L * L
                    val t = ((px * dx + py * dy) / denom).coerceIn(0.0, 1.0)
                    val ddx = px - t * dx
                    val ddy = py - t * dy
                    val dist = sqrt(ddx * ddx + ddy * ddy)
                    // the taper narrows the mask along the segment: a fading
                    // tail thins toward its end instead of stopping at width
                    val tf = fa + (fb - fa) * t
                    val reff = r * tf
                    if (dist <= reff) {
                        val oi = (y + M) * PW + (x + M)
                        wet[oi] = 1
                        val tb = (tf * 255).toInt()
                        if (tb < wetT[oi]) wetT[oi] = tb
                        if (reff > 2.2 * d) {
                            // channel wider than a couple of tiles: remember how
                            // close each water tile sits to the centre line, so
                            // the fill can grade rim-to-thalweg at deep zoom
                            wetW[oi] = 1
                            val q = (dist / reff).toFloat()
                            if (wetD[oi] == 0f || q < wetD[oi]) wetD[oi] = q
                        }
                    }
                }
            }
        }

        val rp = p.rp
        var k = 0
        while (k < rp.size) {
            val f = rp[k + 4].toDouble()
            if (km < 25 || f > km / 2) {
                // true channel width (~sqrt of flow): 20 m headwaters up to a
                // few hundred metres for the giants. The old 0.06 factor drew
                // 150-900 m bands that read as flooded valleys at 1 px tiles
                val wj = sqrt(f) * 0.008 *
                    (0.8 + 0.4 * p.ih(rp[k].toDouble() * 1e3, rp[k + 1].toDouble() * 1e3, 11.0))
                val ei = k / 5 * 2
                seg(
                    doubleArrayOf(rp[k].toDouble(), rp[k + 1].toDouble()),
                    doubleArrayOf(rp[k + 2].toDouble(), rp[k + 3].toDouble()),
                    wj,
                    p.rpe[ei].toDouble(),
                    p.rpe[ei + 1].toDouble(),
                )
            }
            k += 5
        }

        // ------------------------------------------------------- tile pixels
        val img = IntArray(n * n)
        val el = FloatArray(n * n)
        val bi = ByteArray(n * n)
        val fe = ByteArray(n * n)
        // river and stream current, m/s east and north — water flows
        // downhill, so the flow is read straight off the carved bed
        val cuX = FloatArray(n * n)
        val cuY = FloatArray(n * n)
        // the tile's climate: hottest and coldest month air temperature,
        // °C in half degrees at offset 50 — the fresh water freezes by it
        val tHot = ByteArray(n * n)
        val tCold = ByteArray(n * n)
        val wat = ByteArray(n * n)
        val bb = ByteArray(n * n)
        val bk = ByteArray(n * n)
        val mud = ByteArray(n * n)
        val sl = FloatArray(n * n)
        val na = FloatArray(n * n)
        val sd = ByteArray(n * n)

        val OX = cx * n
        val OY = cy * n

        fun put(i: Int, c0: Double, c1: Double, c2: Double, l: Double = 1.0) {
            img[i] = 0xFF000000.toInt() or
                (clamp8(c0 * l) shl 16) or
                (clamp8(c1 * l) shl 8) or
                clamp8(c2 * l)
        }

        fun shade(i: Int, mul: Double) {
            val px = img[i]
            val r = clamp8(((px shr 16) and 255) * mul)
            val g = clamp8(((px shr 8) and 255) * mul)
            val b = clamp8((px and 255) * mul)
            img[i] = 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
        }

        for (y in 0 until n) {
            for (x in 0 until n) {
                val j = (y + 1) * W + x + 1
                val s = S[j]!!
                val i = y * n + x
                val lon = lon0 + (x + 0.5) * d
                val lat = lat0 - (y + 0.5) * d
                val wx = WX0 + (x + 0.5) * cm
                val wy = WY0 + (y + 0.5) * cm

                val gx = (S[j + 1]!!.e - S[j - 1]!!.e) / (2 * cm)
                val gy = (S[j + W]!!.e - S[j - W]!!.e) / (2 * cm)
                sl[i] = sqrt(gx * gx + gy * gy).toFloat()
                na[i] = if (sl[i] > 1e-6f) (gy / sl[i]).toFloat() else 0f

                var b = s.n
                // coastal detail: cliffs where the shore is steep, tidal flats on
                // gentle low shores under a large tide, mangroves in the frost-free
                // tropics — decided from the sampled slope and the climate.
                // No zoom gate: the slope thresholds are in m/m (scale-free),
                // and the old cm <= 400 gate made cliff, tidal-flat and
                // mangrove invisible to the world view AND to every Find
                // search, which scans at world zoom
                if (b == 13) {
                    // cliff at fine zoom is a true 42° tile slope; at coarse
                    // zoom the tile gradient dilutes to nothing, so a low shore
                    // against deep shelf-less water stands in for it
                    val deepShore = cm > 400 &&
                        (S[j - 1]!!.e < -50 || S[j + 1]!!.e < -50 ||
                            S[j - W]!!.e < -50 || S[j + W]!!.e < -50)
                    if (sl[i] > 0.9 || deepShore) {
                        b = 22
                    } else if (sl[i] < 0.07 && s.e < 6.0 &&
                        p.fbm(
                            doubleArrayOf(cos(lat * Planet.D2R) * cos(lon * Planet.D2R), cos(lat * Planet.D2R) * sin(lon * Planet.D2R), sin(lat * Planet.D2R)),
                            4.0, 3, 640.0,
                        ) > 0.2
                    ) {
                        b = if (s.Tc > 16.0 && abs(lat) < 35.0) 26 else 25
                    }
                }
                // streams are the crest of the gully band, not the band itself:
                // water paints only where gv is the local ridge line (the carved
                // thalweg). Painting every gv > 0.7 tile flooded whole chunks at
                // deep zoom, since the band is hundreds of metres wide while a
                // tile there is under a metre
                val gvRidge = s.gv > 0.7 &&
                    ((s.gv >= S[j - 1]!!.gv && s.gv >= S[j + 1]!!.gv) ||
                        (s.gv >= S[j - W]!!.gv && s.gv >= S[j + W]!!.gv))
                var wt = 0
                var depth = 0.0
                val lkThr = if (cm > 300) 9.0 else if (s.lk == 2) 0.35 else 0.12
                if (wet[(y + M) * PW + (x + M)].toInt() != 0 && s.e >= 0 && b != 3) {
                    // the channel wins over lake, estuary and marsh fills: a
                    // shallow lake or floodplain cell sitting on the segment
                    // painted sand over the water and the bend stopped dead
                    wt = 1
                    depth = if (wetW[(y + M) * PW + (x + M)].toInt() != 0) {
                        // grade across the channel: sandy rim shallows, the
                        // dark thalweg down the middle — a flat fill read as
                        // a flooded plain at 1 px tiles
                        val wq = 1.0 - wetD[(y + M) * PW + (x + M)].toDouble()
                        if (wq < 0.3) 0.0 else 0.4 + 4.6 * (wq - 0.3) / 0.7
                    } else 1.6
                    // a fading tail shallows with its width, so it dies into
                    // a wet sand bed rather than a deep thin slot
                    depth *= wetT[(y + M) * PW + (x + M)] / 255.0
                } else if (b == 24) {
                    wt = 2
                    depth = max(1.0, -s.e)
                } else if (s.lk != 0 && (s.lk == 1 || sl[i].toDouble() < lkThr)) {
                    wt = 2
                    depth = s.dep
                    b = if (s.n == 18) (if (s.T < -8) 3 else 6) else b
                } else if (gvRidge && s.e >= 0 && b != 3) {
                    wt = 1
                    depth = 0.5 + 2.5 * s.gv
                } else if (s.gv > 0.45 && !gvRidge && s.e >= 0 && b != 3 && b != 22) {
                    // wet margin: damp mud either side of the channel instead
                    // of a hard water edge that shears the land and foliage
                    mud[i] = 1
                } else if (b == 28 && s.M > 0.3 &&
                    p.ih(((OX + x) * 7).toDouble(), ((OY + y) * 7).toDouble(), 3.0) < (s.M - 0.3) * 1.4
                ) {
                    // seasonal flood pools in the wet-season floodplain
                    wt = 2
                    depth = 2.0
                }
                wat[i] = wt.toByte()
                bb[i] = b.toByte()
                if (wt == 1) {
                    val g = sqrt(gx * gx + gy * gy)
                    if (g > 1e-9) {
                        // Manning's rule with the water the gully carries:
                        // the hydraulic radius grows with the river's size,
                        // so steep trickles run fast while the flat giants
                        // near the sea keep a real pace; the deep thalweg
                        // outruns the drag of the shallow rim
                        val rh = 0.3 + 1.7 * s.gv.coerceIn(0.6, 2.0)
                        val v0 = (24.0 * rh.pow(2.0 / 3.0) * sqrt(g))
                            .coerceIn(0.12, 3.0)
                        val grade = 0.55 + 0.45 * min(1.0, depth / 2.5)
                        cuX[i] = (-gx / g * v0 * grade).toFloat()
                        cuY[i] = (-gy / g * v0 * grade).toFloat()
                    } else {
                        // a flat bed: a lazy drift on the noise compass
                        val th = 2.0 * Math.PI *
                            p.ih((OX + x).toDouble(), (OY + y).toDouble(), 13.0)
                        cuX[i] = (0.15 * cos(th)).toFloat()
                        cuY[i] = (0.15 * sin(th)).toFloat()
                    }
                }
                el[i] = s.e.toFloat()
                bi[i] = (if (wt == 1) 255 else if (wt == 2) (if (b == 24 || b == 28) b else 250 + (if (s.lk == 0) 4 else s.lk)) else b).toByte()
                tHot[i] = ((s.Th + 50.0) * 2.0).toInt().coerceIn(0, 255).toByte()
                tCold[i] = ((s.Tc + 50.0) * 2.0).toInt().coerceIn(0, 255).toByte()

                val rp8 = 0.96 + 0.08 * p.ih((OX + x).toDouble(), (OY + y).toDouble(), 9.0)
                if (wt == 1) {
                    val rip = 0.9 + 0.16 * p.vn(wx / 7.0, wy / 7.0)
                    if (depth < 0.05) {
                        // rim shallows: sandy bottom under a film of water
                        put(i, 138.0, 132.0, 104.0, rp8 * rip)
                    } else {
                        // depth-graded water with a ripple, not a flat fill
                        val t = min(0.7, depth / 12.0)
                        put(i, 62.0 - 34 * t, 122.0 - 44 * t, 168.0 - 34 * t, rp8 * rip)
                    }
                    continue
                }
                if (wt == 2) {
                    val t = min(0.7, depth / 60.0)
                    if (b == 24) put(i, 88.0 - 40 * t, 142.0 - 50 * t, 146.0 - 30 * t, rp8)
                    else if (b == 28) put(i, 84.0, 118.0, 112.0, rp8)
                    else if (s.lk == 4) {
                        // a river-lake widening IS the river pooling on its
                        // floodplain: its depth is 3 + w*8, under the 4 m rim
                        // below for every small river, so it painted a sand
                        // sheet across the course and the bend stopped dead.
                        // Grade it on the channel palette so the water reads
                        // as one course from the thalweg into the widening
                        val rip = 0.9 + 0.16 * p.vn(wx / 7.0, wy / 7.0)
                        val tr = min(0.7, depth / 12.0)
                        put(i, 62.0 - 34 * tr, 122.0 - 44 * tr, 168.0 - 34 * tr, rp8 * rip)
                    }
                    // soft mud fringe; glacial lakes bottom out at 3 m, thaw
                    // lakes at 2, so the rim of every lake type is caught
                    else if (depth < 4.0) put(i, 138.0, 128.0, 100.0, rp8)
                    else put(i, 100.0 - 56 * t, 160.0 - 64 * t, 186.0 - 46 * t, rp8)
                    continue
                }
                if (b == 27) {
                    // shallow reef flat: turquoise over pale sand, rippled
                    put(i, 66.0, 178.0, 172.0, rp8 * (0.95 + 0.1 * p.vn(wx / 13.0, wy / 13.0)))
                    continue
                }
                if (b == 15) {
                    // nearshore water: depth-graded shelf with a wave ripple
                    val t2 = min(1.0, -s.e / 60.0)
                    put(i, 148.0 - 84 * t2, 196.0 - 84 * t2, 208.0 - 56 * t2, rp8 * (0.93 + 0.1 * p.vn(wx / 9.0, wy / 9.0)))
                    continue
                }

                val gp = GROUND[b]
                var c0: Double
                var c1: Double
                var c2: Double
                if (fine && gp != 0) {
                    c0 = ((gp shr 16) and 255).toDouble()
                    c1 = ((gp shr 8) and 255).toDouble()
                    c2 = (gp and 255).toDouble()
                } else {
                    val bc = BIOME_RGB[b]
                    c0 = ((bc shr 16) and 255).toDouble()
                    c1 = ((bc shr 8) and 255).toDouble()
                    c2 = (bc and 255).toDouble()
                }
                if (fine && s.e >= 0) {
                    val v = p.vn(wx / 7.0, wy / 7.0)
                    val f2 = 0.9 + 0.2 * v
                    c0 *= f2; c1 *= f2; c2 *= f2
                    if (b == 10 && cm <= 20) {
                        val r2 = 1 + 0.05 * sin((wx * 0.8 + wy * 0.5) / (if (cm < 2) 1.6 else 5.0) + v * 5)
                        c0 *= r2; c1 *= r2; c2 *= r2
                    }
                    if (s.G > 0.15 && b > 3 && b != 13) {
                        val t2 = min(0.6, s.G * 0.45 * (0.4 + p.vn(wx / 18.0, wy / 18.0) * 1.2))
                        c0 += (134.0 - c0) * t2; c1 += (130.0 - c1) * t2; c2 += (122.0 - c2) * t2
                    }
                    if (b > 3 && sl[i].toDouble() > 0.4) {
                        val t3 = min(1.0, (sl[i] - 0.4) * 3.0)
                        c0 += (112.0 - c0) * t3; c1 += (102.0 - c1) * t3; c2 += (94.0 - c2) * t3
                    }
                    // geology tints: granite pale pink-grey, limestone cream, volcanic dark
                    if (s.rk == 1) {
                        c0 += (186.0 - c0) * 0.18; c1 += (168.0 - c1) * 0.18; c2 += (160.0 - c2) * 0.18
                    } else if (s.rk == 2) {
                        c0 += (214.0 - c0) * 0.2; c1 += (204.0 - c1) * 0.2; c2 += (172.0 - c2) * 0.2
                    } else if (s.rk == 3) {
                        c0 += (98.0 - c0) * 0.22; c1 += (92.0 - c1) * 0.22; c2 += (90.0 - c2) * 0.22
                    }
                    // pole-facing slopes hold moisture: lusher green one side, dry tan the other
                    if (b > 3 && b != 13) {
                        val lf2 = 1.0 + 0.45 * (if (lat >= 0) 1.0 else -1.0) * na[i]
                        if (lf2 > 1.0) {
                            c0 += (58.0 - c0) * (lf2 - 1) * 0.8
                            c1 += (96.0 - c1) * (lf2 - 1) * 0.8
                            c2 += (44.0 - c2) * (lf2 - 1) * 0.8
                        } else if (lf2 < 1.0) {
                            c0 += (176.0 - c0) * (1 - lf2) * 0.7
                            c1 += (158.0 - c1) * (1 - lf2) * 0.7
                            c2 += (108.0 - c2) * (1 - lf2) * 0.7
                        }
                    }
                }
                val sh = max(0.62, min(1.35, 1.0 + atan((gx + gy) * (if (s.e < 0) 6.0 else 14.0)) * 0.33))
                put(i, c0, c1, c2, sh * rp8)
            }
        }

        // ------------------------------------------ damp stream margins
        // blended into the ground instead of painted over it: a flat tan
        // overwrite slashed bare sand through forests and erased the biome
        // underneath
        for (i2 in 0 until n * n) {
            if (mud[i2].toInt() != 0) {
                val h2 = p.ih((OX + i2 % n).toDouble(), (OY + (i2 / n)).toDouble(), 14.0)
                val px = img[i2]
                val g0 = ((px shr 16) and 255).toDouble()
                val g1 = ((px shr 8) and 255).toDouble()
                val g2 = (px and 255).toDouble()
                val t2 = 0.55
                put(
                    i2,
                    128.0 * t2 + g0 * (1 - t2),
                    116.0 * t2 + g1 * (1 - t2),
                    88.0 * t2 + g2 * (1 - t2),
                    0.86 + 0.2 * h2,
                )
                fe[i2] = 9
            }
        }

        // --------------------------------------- river and lake banks, reeds
        if (cm <= 60) {
            val passes = if (cm < 0.8) 3 else if (cm < 1.6) 2 else 1
            // overscanned water/bank working grids: the ring passes must see
            // water across the chunk border, so the sand band is a pure
            // function of world position instead of stopping dead at the
            // 64-tile edge. Inner tiles carry the full water decision
            // (river, lake, estuary, flood pool); the M-tile margin carries
            // the world-pure river mask, which is all a border-straddling
            // channel needs to keep its banks continuous.
            val bwat = ByteArray(PW * PW)
            val bbk = ByteArray(PW * PW)
            for (py2 in 0 until n) {
                for (px2 in 0 until n) bwat[(py2 + M) * PW + px2 + M] = wat[py2 * n + px2]
            }
            for (q2 in 0 until PW * PW) {
                if (wet[q2].toInt() != 0) bwat[q2] = 1
            }
            for (pass in 0 until passes) {
                val nb = ArrayList<Pair<Int, Int>>()
                for (py2 in 0 until PW) {
                    for (px2 in 0 until PW) {
                        val qi = py2 * PW + px2
                        val inner = px2 >= M && px2 < M + n && py2 >= M && py2 < M + n
                        if (inner) {
                            val i = (py2 - M) * n + (px2 - M)
                            if (wat[i].toInt() != 0 || bbk[qi].toInt() != 0 ||
                                bb[i] < 4 || bb[i].toInt() == 3 || el[i] < 0
                            ) continue
                        } else {
                            // margin tiles have no sampled biome: optimistic
                            // eligibility, their paint is cropped away anyway
                            if (bwat[qi].toInt() != 0 || bbk[qi].toInt() != 0) continue
                        }
                        // mud tiles right at the waterline become sand too: the
                        // damp-margin band hugs the channel, and refusing it
                        // here left the sandbar patchy and cut off
                        fun wq(k2: Int): Boolean = k2 >= 0 && k2 < PW * PW &&
                            (bwat[k2].toInt() != 0 || bbk[k2].toInt() != 0)
                        if ((px2 > 0 && wq(qi - 1)) || (px2 < PW - 1 && wq(qi + 1)) ||
                            (py2 > 0 && wq(qi - PW)) || (py2 < PW - 1 && wq(qi + PW))
                        ) nb.add(qi to pass)
                    }
                }
                for ((qi, q) in nb) {
                    bbk[qi] = 1
                    val px2 = qi % PW
                    val py2 = qi / PW
                    if (px2 < M || px2 >= M + n || py2 < M || py2 >= M + n) continue
                    val i = (py2 - M) * n + (px2 - M)
                    bk[i] = 1
                    val h = p.ih((OX + i % n).toDouble(), (OY + (i / n)).toDouble(), 12.0)
                    if (q == 0 && cm <= 3 && h < 0.3) {
                        put(i, 78.0, 102.0, 50.0, 0.9 + 0.2 * h)
                        fe[i] = 8
                    } else {
                        put(i, 172.0, 154.0, 108.0, 0.9 + 0.16 * h)
                        fe[i] = 9
                    }
                }
            }
        }

        // ------------------------------------------------------ shape helpers
        fun disc(px0: Double, py0: Double, r0: Double, c0: Double, c1: Double, c2: Double, fid: Int, kind: Int, ph: Double, over: Boolean = false) {
            val r = max(r0, 0.75)
            val x0 = max(0.0, floor(px0 - r)).toInt()
            val x1 = min((n - 1).toDouble(), ceil(px0 + r)).toInt()
            val y0 = max(0.0, floor(py0 - r)).toInt()
            val y1 = min((n - 1).toDouble(), ceil(py0 + r)).toInt()
            for (y in y0..y1) {
                for (x in x0..x1) {
                    val dx = x + 0.5 - px0
                    val dy = y + 0.5 - py0
                    var rr = r
                    val a = atan2(dy, dx)
                    if (kind == 1) rr = r * (0.7 + 0.3 * abs(cos(2 * a + ph)))
                    else if (kind == 2) rr = r * (0.4 + 0.6 * abs(cos(3 * a + ph)))
                    val dd = sqrt(dx * dx + dy * dy)
                    if (dd > rr) continue
                    val i = y * n + x
                    // canopies overhang the water: a hard clip here sliced
                    // crowns flat at the waterline, reading as the river
                    // stamped over the trees. Rocks, shrubs and caves still
                    // stay out of it.
                    if (wat[i].toInt() != 0 && !over) continue
                    val l = (1.12 - 0.34 * (dx + dy) / (1.41 * r)) *
                        (if (dd > rr * 0.86) 0.86 else 1.0) *
                        (0.9 + 0.2 * p.ih((OX + x).toDouble(), (OY + y).toDouble(), 5.0))
                    put(i, c0, c1, c2, l)
                    fe[i] = fid.toByte()
                }
            }
        }

        fun tree(px: Double, py: Double, r0: Double, c0: Double, c1: Double, c2: Double, fid: Int, kind: Int, ph: Double) {
            if (r0 <= 1.6 || kind == 1 || kind == 2) {
                disc(px, py, r0, c0, c1, c2, fid, kind, ph, true)
                return
            }
            val m = if (r0 > 3.5) 5 else 3
            disc(px, py, r0 * 0.72, c0, c1, c2, fid, 0, 0.0, true)
            val L = ArrayList<DoubleArray>()
            for (kk in 0 until m) {
                val a = ph + kk * 6.283 / m
                L.add(doubleArrayOf(px + cos(a) * r0 * 0.48, py + sin(a) * r0 * 0.48))
            }
            L.sortBy { it[1] }
            for (l in L) disc(l[0], l[1], r0 * 0.58, c0, c1, c2, fid, 0, 0.0, true)
            // a trunk dot once the canopy spans several tiles — it sells the
            // tree's scale at 1 px tiles
            if (r0 > 4) disc(px, py, 0.5 / cm, 74.0, 56.0, 40.0, fid, 0, 0.0, true)
        }

        fun scatter(sg: Double, salt: Int, f: (Double, Double, Int, Int, Int, Double, Sample) -> Unit) {
            val g0 = floor((WX0 - 9) / sg).toInt()
            val g1 = floor((WX0 + n * cm + 9) / sg).toInt()
            val h0 = floor((WY0 - 9) / sg).toInt()
            val h1 = floor((WY0 + n * cm + 9) / sg).toInt()
            for (gj in h0..h1) {
                for (gi in g0..g1) {
                    val px = ((gi + 0.15 + 0.7 * p.ih(gi.toDouble(), gj.toDouble(), (salt + 1).toDouble())) * sg - WX0) / cm
                    val py = ((gj + 0.15 + 0.7 * p.ih(gi.toDouble(), gj.toDouble(), (salt + 2).toDouble())) * sg - WY0) / cm
                    val ix = min(n - 1, max(0, floor(px).toInt()))
                    val iy = min(n - 1, max(0, floor(py).toInt()))
                    val i = iy * n + ix
                    // mud (damp stream margins) still grows trees and shrubs —
                    // a riparian strip, not a bare corridor. The sand bank does
                    // too, sparsely: crowns rooted on the bank drape over the
                    // water's edge, so the river threads through the forest
                    // instead of the canopy stopping dead at the sand
                    if (wat[i].toInt() != 0 || bb[i] < 4 || bb[i].toInt() == 3 || el[i] < 0) continue
                    if (bk[i].toInt() != 0 &&
                        p.ih(gi.toDouble(), gj.toDouble(), (salt + 3).toDouble()) > 0.4
                    ) continue
                    f(px, py, i, gi, gj, p.ih(gi.toDouble(), gj.toDouble(), salt.toDouble()), S[(iy + 1) * W + ix + 1]!!)
                }
            }
        }

        // -------------------------------------------------- shrubs and rocks
        if (cm <= 2.5) {
            scatter(2.5, 40) { px, py, i, gi, gj, h, s ->
                val b = bb[i].toInt()
                val q = SHR[b]
                if (q != null && h < q[0] && sl[i].toDouble() <= 0.5) {
                    val v = p.ih(gi.toDouble(), gj.toDouble(), 44.0)
                    var cc0: Double
                    var cc1: Double
                    var cc2: Double
                    when (b) {
                        10 -> { cc0 = 150.0; cc1 = 136.0; cc2 = 84.0 }
                        9 -> { cc0 = 128.0; cc1 = 120.0; cc2 = 82.0 }
                        4 -> { cc0 = 116.0; cc1 = 108.0; cc2 = 90.0 }
                        21 -> { cc0 = 138.0; cc1 = 134.0; cc2 = 120.0 }
                        19 -> { cc0 = 104.0; cc1 = 112.0; cc2 = 74.0 }
                        else -> { cc0 = 64.0; cc1 = 98.0; cc2 = 44.0 }
                    }
                    val t2 = 0.85 + 0.3 * p.ih(gi.toDouble(), gj.toDouble(), 45.0)
                    disc(px, py, q[1] * (0.7 + 0.6 * v) / cm, cc0 * t2, cc1 * t2, cc2 * t2, 5, 0, 0.0)
                }
            }
            scatter(2.5, 60) { px, py, i, gi, gj, h, s ->
                val b = bb[i].toInt()
                val prob = ROCK[b] + (if (sl[i].toDouble() > 0.2) sl[i] * 0.5 else 0.0) + s.G * 0.05
                if (h < prob) {
                    val v = p.ih(gi.toDouble(), gj.toDouble(), 62.0)
                    if (b == 10 || b == 9) disc(px, py, (0.4 + v * v) / cm, 158.0, 136.0, 108.0, 6, 0, 0.0)
                    else disc(px, py, (0.4 + v * v) / cm, 128.0, 122.0, 116.0, 6, 0, 0.0)
                }
            }
        }

        // --------------------------------------------- cave entrances (karst)
        if (cm <= 2.5) {
            scatter(24.0, 80) { px, py, i, gi, gj, h, s ->
                if (s.rk != 2 || s.M < 0.45 || s.e > 900 || sl[i].toDouble() > 0.35) return@scatter
                if (h > 0.16) return@scatter
                val t2 = 0.8 + 0.3 * p.ih(gi.toDouble(), gj.toDouble(), 82.0)
                disc(px, py, 1.6 / cm, 30.0 * t2, 26.0 * t2, 24.0 * t2, 10, 0, 0.0)
            }
        }

        // -------------------------------------------------- individual trees
        if (ind) {
            class Tr(val py: Double, val px: Double, val r: Double, val c0: Double, val c1: Double, val c2: Double, val kind: Int, val ph: Double)
            val trees = ArrayList<Tr>()
            scatter(5.0, 10) { px, py, i, gi, gj, h, s ->
                val b = bb[i].toInt()
                val T = TREE[b]
                // tree line from the hot-month temperature: nothing above it,
                // conifers in the last 300 m below it
                val eTl = (s.Th - 7.5) / 0.0062
                if (s.e > eTl) return@scatter
                var tp: Double
                var kind: Int
                if (T != null) {
                    tp = T[0].toDouble()
                    kind = T[2].toInt()
                } else {
                    // desert and steppe grow trees only in the riparian strip
                    if (s.rv <= 0.55) return@scatter
                    tp = 0.35
                    kind = 0
                }
                // soil moisture clusters forests; patch noise opens clearings
                val soil = (s.M / 0.4).coerceIn(0.0, 1.5)
                tp *= 0.5 + 0.7 * soil
                if (p.vn(gi * 5.0 / 420.0, gj * 5.0 / 420.0) < 0.3) tp *= 0.12
                // riparian corridors: trees crowd toward water
                tp *= 1.0 + 1.8 * s.rv
                // lush pole-facing slopes, sparse equator-facing ones
                val lt = lat0 - (i / n + 0.5) * d
                tp *= 1.0 + 0.45 * (if (lt >= 0) 1.0 else -1.0) * na[i]
                if (s.e > eTl - 300) kind = 1
                val v = p.ih(gi.toDouble(), gj.toDouble(), 23.0)
                if ((b == 7 && v > 0.5) || (b == 6 && s.T < 9 && v > 0.6) || (b == 14 && s.T < 5 && v > 0.5)) kind = 1
                if (s.e > 900 + 600 * s.G && kind == 0 && v > 0.25) kind = 1
                if (s.rk == 3) tp *= 1.25 // volcanic soils are fertile
                if (h >= tp * (1 - s.G * 0.5) || sl[i].toDouble() > 0.55 || (b == 13 && s.T < 18)) return@scatter
                var cc0: Double
                var cc1: Double
                var cc2: Double
                if (kind == 1) {
                    cc0 = 30.0; cc1 = 70.0; cc2 = 50.0
                } else if (T != null) {
                    cc0 = T[3].toDouble(); cc1 = T[4].toDouble(); cc2 = T[5].toDouble()
                } else {
                    cc0 = 70.0; cc1 = 110.0; cc2 = 52.0
                }
                if (b == 6 && kind == 0 && p.ih(gi.toDouble(), gj.toDouble(), 26.0) > 0.92) { cc0 = 196.0; cc1 = 132.0; cc2 = 44.0 }
                val rad = T?.get(1)?.toDouble() ?: 3.0
                val t2 = 0.85 + 0.3 * p.ih(gi.toDouble(), gj.toDouble(), 24.0)
                trees.add(
                    Tr(
                        py, px, rad * (0.7 + 0.6 * p.ih(gi.toDouble(), gj.toDouble(), 22.0)) / cm,
                        cc0 * t2, cc1 * t2, cc2 * t2, kind,
                        p.ih(gi.toDouble(), gj.toDouble(), 25.0) * 6.283,
                    ),
                )
            }
            trees.sortBy { it.py }
            for (t in trees) {
                val cxx = t.px + t.r * 0.5
                val cyy = t.py + t.r * 0.4
                val rr = t.r * 0.95
                val x0 = max(0.0, floor(cxx - rr)).toInt()
                val x1 = min((n - 1).toDouble(), ceil(cxx + rr)).toInt()
                val y0 = max(0.0, floor(cyy - rr)).toInt()
                val y1 = min((n - 1).toDouble(), ceil(cyy + rr)).toInt()
                for (y in y0..y1) {
                    for (x in x0..x1) {
                        val ddx = x + 0.5 - cxx
                        val ddy = y + 0.5 - cyy
                        if (sqrt(ddx * ddx + ddy * ddy) <= rr) sd[y * n + x] = 1
                    }
                }
            }
            for (i in 0 until n * n) {
                if (sd[i].toInt() != 0 && fe[i].toInt() == 0 && wat[i].toInt() == 0) shade(i, 0.78)
            }
            for (t in trees) tree(t.px, t.py, t.r, t.c0, t.c1, t.c2, FID[t.kind], t.kind, t.ph)
        }

        // ------------------------------ coarse canopy stipple, tiny flowers and grass tufts
        if (fine && (stip || cm <= 1.3)) {
            for (y in 0 until n) {
                for (x in 0 until n) {
                    val i = y * n + x
                    val b = bb[i].toInt()
                    if (wat[i].toInt() != 0 || bk[i].toInt() != 0 || fe[i].toInt() != 0 || el[i] < 0 || b < 4 || b == 3) continue
                    val gx = OX + x
                    val gy = OY + y
                    if (stip) {
                        val T = TREE[b]
                        val s2 = S[(y + 1) * W + x + 1]!!
                        if (T != null && s2.e <= (s2.Th - 7.5) / 0.0062 &&
                            !(b == 13 && s2.T < 18) && sl[i].toDouble() < 0.55
                        ) {
                            val soil = (s2.M / 0.4).coerceIn(0.0, 1.5)
                            val clear = if (p.vn((WX0 + (x + 0.5) * cm) / 420.0, (WY0 + (y + 0.5) * cm) / 420.0) < 0.3) 0.12 else 1.0
                            val cov = min(0.95, T[0] * Math.PI * T[1] * T[1] / 25 * (0.5 + 0.7 * soil) * clear)
                            val wx = WX0 + (x + 0.5) * cm
                            val wy = WY0 + (y + 0.5) * cm
                            if (p.ih(gx.toDouble(), gy.toDouble(), 30.0) < cov * (0.6 + 0.8 * p.vn(wx / 60.0, wy / 60.0))) {
                                val kk = if (b == 5) 1 else T[2].toInt()
                                if (kk == 1) put(i, 30.0, 70.0, 50.0, 0.8 + 0.35 * p.ih(gx.toDouble(), gy.toDouble(), 31.0))
                                else put(i, T[3].toDouble(), T[4].toDouble(), T[5].toDouble(), 0.8 + 0.35 * p.ih(gx.toDouble(), gy.toDouble(), 31.0))
                                fe[i] = FID[kk].toByte()
                            }
                        }
                    } else if (b == 4 || b == 6 || b == 8 || b == 9 || b == 11 || b == 14 || b == 19 || b == 10 || b == 21) {
                        val inClearing = p.vn((WX0 + (x + 0.5) * cm) / 420.0, (WY0 + (y + 0.5) * cm) / 420.0) < 0.3
                        val h = p.ih(gx.toDouble(), gy.toDouble(), 50.0)
                        if (h < (if (inClearing) 0.1 else 0.04)) {
                            val ci = (p.ih(gx.toDouble(), gy.toDouble(), 51.0) * 4).toInt()
                            when (ci) {
                                0 -> put(i, 240.0, 230.0, 90.0)
                                1 -> put(i, 245.0, 245.0, 245.0)
                                2 -> put(i, 190.0, 120.0, 200.0)
                                else -> put(i, 230.0, 120.0, 90.0)
                            }
                            fe[i] = 7
                        } else if (h > 0.8) {
                            shade(i, 0.85)
                        }
                    }
                }
            }
        }

        return ChunkArrays(img, el, bi, fe, cuX, cuY, tHot, tCold)
    }
}
