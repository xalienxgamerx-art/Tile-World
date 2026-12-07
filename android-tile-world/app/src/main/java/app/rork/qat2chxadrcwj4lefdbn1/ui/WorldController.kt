package app.rork.qat2chxadrcwj4lefdbn1.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.rork.qat2chxadrcwj4lefdbn1.world.ChunkGen
import app.rork.qat2chxadrcwj4lefdbn1.world.Currents
import app.rork.qat2chxadrcwj4lefdbn1.world.OceanGyre
import app.rork.qat2chxadrcwj4lefdbn1.world.Planet
import app.rork.qat2chxadrcwj4lefdbn1.world.WorldClock
import app.rork.qat2chxadrcwj4lefdbn1.world.biomeName
import app.rork.qat2chxadrcwj4lefdbn1.world.FEAT_NAMES
import app.rork.qat2chxadrcwj4lefdbn1.world.FEATURE_KINDS
import app.rork.qat2chxadrcwj4lefdbn1.world.FeatureHit
import app.rork.qat2chxadrcwj4lefdbn1.world.FeatureKind
import app.rork.qat2chxadrcwj4lefdbn1.world.FeatureSearch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** A generated 64x64 chunk ready to draw. */
class ChunkData(
    val image: ImageBitmap,
    val el: FloatArray,
    val bi: ByteArray,
    val fe: ByteArray,
    val cuX: FloatArray,
    val cuY: FloatArray,
    val tHot: ByteArray,
    val tCold: ByteArray,
)

/** One visible chunk cell in the current view. */
class CellDraw(
    val key: Long,
    val z: Int,
    val cx: Int,
    val cy: Int,
    val sx: Double,
    val sy: Double,
    val cw: Double,
    val ch: Double,
    val span: Double,
    val d: Double,
)

private class Want(val key: Long, val z: Int, val cx: Int, val cy: Int, val r: Double)

/**
 * View state and orchestration — the port of the prototype's main script.
 * All view units are dp, so 1 dp equals one CSS pixel of the prototype.
 */
class WorldController {
    var lon: Double by mutableStateOf(0.0)
        private set
    var lat: Double by mutableStateOf(0.0)
        private set
    var ppd: Double by mutableStateOf(1.0)
        private set
    var tileDp: Int by mutableIntStateOf(4)
    var ready: Boolean by mutableStateOf(false)
        private set
    var building: Boolean by mutableStateOf(true)
        private set
    var pick: Pair<Double, Double>? by mutableStateOf(null)
        private set
    var cacheVersion: Int by mutableIntStateOf(0)
        private set
    var frame: Int by mutableIntStateOf(0)
        private set
    var seedText: String by mutableStateOf("7")

    /** debug overlay: arrows showing every water current's direction */
    var showCurrents: Boolean by mutableStateOf(false)

    // ---- feature search state (the Find panel) ----
    var searchOpen: Boolean by mutableStateOf(false)
    var searchKind: FeatureKind by mutableStateOf(FEATURE_KINDS[0])
    var searching: Boolean by mutableStateOf(false)
        private set
    var searchProgress: Float by mutableStateOf(0f)
        private set
    var searchResults: List<FeatureHit> by mutableStateOf(emptyList())
        private set
    var searchDone: Boolean by mutableStateOf(false)
        private set

    /** Viewport size in dp, kept in sync from the screen. */
    var W: Double = 0.0
    var H: Double = 0.0

    /** Gesture slop counter in dp, port of the prototype's `moved`. */
    var moved: Float = 0f

    private var planet: Planet? = null

    /** Solved ocean gyres of the live planet; null while a seed builds. */
    val gyre: OceanGyre? get() = planet?.gyre
    private var gen = 0
    private var initialized = false
    private val cache = LinkedHashMap<Long, ChunkData>()
    private val pending = HashSet<Long>()
    private var inflight = 0
    private val workers = max(1, min(8, Runtime.getRuntime().availableProcessors() - 1))
    private val executor = ThreadPoolExecutor(workers, workers, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
    private val handler = Handler(Looper.getMainLooper())

    fun dispose() {
        gen++
        executor.shutdownNow()
    }

    // ------------------------------------------------------------ view math

    fun minP(): Double = min(W / 360.0, H / 180.0)

    fun maxP(): Double = 16.0 / (360.0 / (512.0 * Math.pow(2.0, 17.0)))

    fun clampView() {
        ppd = max(minP(), min(maxP(), ppd))
        lon = ((lon + 180) % 360 + 360) % 360 - 180
        lat = max(-90.0, min(90.0, lat))
    }

    fun level(): Int = max(-3, min(17, Math.round(log2(360.0 / 512.0 * ppd / tileDp)).toInt()))

    fun chunkKey(z: Int, cx: Int, cy: Int): Long =
        ((z + 3L) shl 50) or (cx.toLong() shl 25) or cy.toLong()

    fun get(key: Long): ChunkData? = cache[key]

    fun setSize(w: Double, h: Double) {
        val first = !initialized
        W = w
        H = h
        if (first) {
            initialized = true
            ppd = max(minP(), h / 220.0)
            start(7)
        } else {
            clampView()
            frame++
        }
    }

    // ------------------------------------------------------------ generation

    fun start(seed: Int) {
        gen++
        ready = false
        building = true
        cache.clear()
        pending.clear()
        inflight = 0
        // results belonged to the previous planet
        searching = false
        searchProgress = 0f
        searchResults = emptyList()
        searchDone = false
        val myGen = gen
        executor.execute {
            // a newer seed was requested meanwhile: skip the stale build
            if (myGen != gen) return@execute
            val p = Planet.build(seed)
            // the ocean gyres solve from the finished planet, still on this
            // background thread, so the world opens with its currents ready
            if (myGen == gen) p.gyre = OceanGyre.of(p)
            handler.post {
                if (myGen != gen) return@post
                planet = p
                ready = true
                building = false
                frame++
            }
        }
        frame++
    }

    /** Visible chunk cells for the current view, in draw order; margin adds
     *  that many chunk rings around the view for prefetching. */
    fun visibleCells(margin: Int = 0): List<CellDraw> {
        if (W <= 0 || H <= 0) return emptyList()
        val z = level()
        val d = 360.0 / (512.0 * Math.pow(2.0, z.toDouble()))
        val span = 64 * d
        val nx = ceil(360.0 / span - 1e-9).toInt()
        val ny = ceil(180.0 / span - 1e-9).toInt()
        val out = ArrayList<CellDraw>()
        val l0 = lon - W / 2 / ppd
        val t0 = lat + H / 2 / ppd
        for (wrap in -1..1) {
            val base = wrap * 360.0
            val a = max(0.0, floor((l0 - base + 180) / span) - margin).toInt()
            val b = min((nx - 1).toDouble(), floor((l0 + W / ppd - base + 180) / span) + margin).toInt()
            val c = max(0.0, floor((90 - t0) / span) - margin).toInt()
            val e = min((ny - 1).toDouble(), floor((90 - t0 + H / ppd) / span) + margin).toInt()
            for (cy in c..e) {
                for (cx in a..b) {
                    val L = -180.0 + cx * span
                    val T = 90.0 - cy * span
                    val sx = (L + base - l0) * ppd
                    val sy = (t0 - T) * ppd
                    val cw = min(span, 180 - L)
                    val ch = min(span, T + 90)
                    out.add(CellDraw(chunkKey(z, cx, cy), z, cx, cy, sx, sy, cw, ch, span, d))
                }
            }
        }
        return out
    }

    /** Dispatches the nearest not-yet-cached visible chunks, nearest first. */
    fun pump() {
        if (!ready || W <= 0) return
        // the feature scan floods the worker queue; hold view dispatch meanwhile
        if (searching) return
        val want = ArrayList<Want>()
        // one ring beyond the view: by the time a slow pan reaches it, the
        // chunk is ready and the coarse stand-in never shows
        for (c in visibleCells(1)) {
            if (cache.containsKey(c.key)) continue
            val mx = c.sx + c.span * ppd / 2 - W / 2
            val my = c.sy + c.span * ppd / 2 - H / 2
            want.add(Want(c.key, c.z, c.cx, c.cy, sqrt(mx * mx + my * my)))
        }
        want.sortBy { it.r }
        for (j in want) {
            if (inflight >= workers) break
            if (!pending.add(j.key)) continue
            inflight++
            val myGen = gen
            executor.execute {
                if (myGen != gen) return@execute
                val p = planet ?: return@execute
                val arrays = try {
                    ChunkGen.generate(p, j.z, j.cx, j.cy)
                } catch (t: Throwable) {
                    Log.w("TileWorld", "chunk gen failed at z=" + j.z + " (" + j.cx + "," + j.cy + ")", t)
                    handler.post {
                        if (myGen == gen) {
                            inflight--
                            pending.remove(j.key)
                            frame++
                        }
                    }
                    return@execute
                }
                val bmp = Bitmap.createBitmap(arrays.img, 64, 64, Bitmap.Config.ARGB_8888)
                val data = ChunkData(
                    bmp.asImageBitmap(), arrays.el, arrays.bi, arrays.fe,
                    arrays.cuX, arrays.cuY, arrays.tHot, arrays.tCold,
                )
                handler.post {
                    if (myGen == gen) {
                        inflight--
                        cache[j.key] = data
                        if (cache.size > 900) {
                            val it = cache.entries.iterator()
                            it.next()
                            it.remove()
                        }
                        cacheVersion++
                    }
                    frame++
                }
            }
        }
    }

    // ------------------------------------------------------------- gestures

    fun zoom(f: Double, x: Double, y: Double) {
        if (W <= 0) return
        val a = lon + (x - W / 2) / ppd
        val b = lat - (y - H / 2) / ppd
        ppd *= f
        clampView()
        lon = a - (x - W / 2) / ppd
        lat = b + (y - H / 2) / ppd
        clampView()
        frame++
    }

    fun pan(dx: Double, dy: Double) {
        if (W <= 0) return
        lon -= dx / ppd
        lat += dy / ppd
        clampView()
        frame++
    }

    fun onTransform(zf: Double, x: Double, y: Double, panX: Double, panY: Double) {
        if (zf != 1.0) {
            moved = 99f
            zoom(zf, x, y)
        }
        if (panX != 0.0 || panY != 0.0) {
            moved += abs(panX.toFloat()) + abs(panY.toFloat())
            pan(panX, panY)
        }
    }

    fun tap(xDp: Double, yDp: Double) {
        if (W <= 0) return
        val x = lon + (xDp - W / 2) / ppd
        val y = lat - (yDp - H / 2) / ppd
        if (abs(y) < 90) pick = (((x + 540) % 360) - 180) to y
        frame++
    }

    fun home() {
        lon = 0.0
        lat = 0.0
        ppd = minP()
        frame++
    }

    /** Centers the view on a point so its width spans spanKm, and inspects it. */
    fun flyTo(hLon: Double, hLat: Double, spanKm: Double) {
        if (W <= 0) return
        ppd = (W * Planet.KM / 360.0) / max(0.01, spanKm)
        lon = hLon
        lat = hLat
        clampView()
        pick = hLon to hLat
        frame++
    }

    /**
     * Full-planet scan for the selected feature kind. Reuses cached world-view
     * chunks when present; the rest are generated on the worker pool, one task
     * per chunk so progress ticks up live.
     */
    fun searchFeature() {
        val p = planet ?: return
        if (searching) return
        val kind = searchKind
        val myGen = gen
        searching = true
        searchProgress = 0f
        searchResults = emptyList()
        searchDone = false
        val found = Collections.synchronizedList(ArrayList<FeatureHit>())
        if (kind.exact != 0) {
            executor.execute {
                if (myGen != gen) return@execute
                FeatureSearch.exactHits(p, kind, found)
                handler.post {
                    if (myGen == gen) {
                        searching = false
                        searchResults = FeatureSearch.thin(found, kind, lon, lat)
                        searchDone = true
                    }
                }
            }
            return
        }
        val total = 32
        val done = AtomicInteger()
        for (cy in 0..3) {
            for (cx in 0..7) {
                executor.execute {
                    if (myGen != gen) return@execute
                    try {
                        val cached = cache[chunkKey(0, cx, cy)]
                        if (cached != null) {
                            FeatureSearch.collect(cached.bi, kind, cx, cy, found)
                        } else {
                            val arr = ChunkGen.generate(p, 0, cx, cy)
                            FeatureSearch.collect(arr.bi, kind, cx, cy, found)
                        }
                    } catch (t: Throwable) {
                        Log.w("TileWorld", "feature scan chunk (" + cx + "," + cy + ") failed", t)
                    }
                    val d = done.incrementAndGet()
                    handler.post {
                        if (myGen == gen) {
                            searchProgress = d.toFloat() / total
                            if (d == total) {
                                searching = false
                                searchResults = FeatureSearch.thin(found, kind, lon, lat)
                                searchDone = true
                            }
                        }
                    }
                }
            }
        }
    }

    fun generate() {
        pick = null
        val s = seedText.trim().ifEmpty { "0" }.toDoubleOrNull()?.toInt() ?: 0
        seedText = s.toString()
        start(s)
    }

    fun random() {
        seedText = Random.nextInt(99999).toString()
        generate()
    }

    // ----------------------------------------------------------------- info

    fun fixed(v: Double, places: Int): String =
        BigDecimal(v).setScale(places, RoundingMode.HALF_UP).toPlainString()

    fun fmt(v: Double): String =
        if (v >= 1) fixed(v, if (v < 10) 1 else 0) + " km"
        else fixed(v * 1000, if (v < 0.01) 1 else 0) + " m"

    fun infoLine(clock: WorldClock): String {
        if (building) return "Forming plates, climate and rivers… (a few seconds)"
        if (!ready) return ""
        @Suppress("UNUSED_EXPRESSION")
        cacheVersion // read so the info line refreshes as chunks land

        val d = 360.0 / (512.0 * Math.pow(2.0, level().toDouble()))
        val km = d * Planet.KM / 360.0
        val missing = visibleCells().any { !cache.containsKey(it.key) }
        var s = "Tile: " + fmt(km) + (if (missing) " · loading…" else "")
        val pk = pick
        if (pk != null) {
            val x = pk.first
            val y = pk.second
            val span = 64 * d
            val cx = floor((x + 180) / span).toInt()
            val cy = floor((90 - y) / span).toInt()
            val k = cache[chunkKey(level(), cx, cy)]
            if (k != null) {
                val ix = min(63.0, floor((90 - y) / d - cy * 64)).toInt()
                val iy = min(63.0, floor((x + 180) / d - cx * 64)).toInt()
                val i = ix * 64 + iy
                val biV = k.bi[i].toInt() and 0xFF
                val feat = FEAT_NAMES.getOrNull(k.fe[i].toInt()) ?: ""
                s += " · " + (if (feat.isNotEmpty()) "$feat on " else "") +
                    biomeName(biV) + " · elev " + Math.round(k.el[i].toDouble()) + " m · " +
                    fixed(abs(y), 3) + "°" + (if (y < 0) "S" else "N") + " " +
                    fixed(abs(x), 3) + "°" + (if (x < 0) "W" else "E")
                // water reads its current: rivers flow downhill out of the
                // chunk, seas and lakes live on the clock's gyres and
                // tides, and fresh water stands still under its winter ice
                val hot = (k.tHot[i].toInt() and 0xFF) / 2.0 - 50.0
                val cold = (k.tCold[i].toInt() and 0xFF) / 2.0 - 50.0
                val kd = Currents.kind(biV)
                val cur = Currents.tileUV(
                    kd, y, x, clock.simSeconds, k.el[i].toDouble(),
                    planet?.gyre, biV == 24, hot, cold,
                    k.cuX[i].toDouble(), k.cuY[i].toDouble(),
                )
                if (cur == null && (kd == 1 || kd == 3)) s += " · ice-covered"
                else if (cur != null) {
                    val sp = sqrt(cur[0] * cur[0] + cur[1] * cur[1])
                    s += if (sp < 0.02) " · still water"
                    else " · current " + fixed(sp, 2) + " m/s " + Currents.compass(cur[0], cur[1])
                }
            }
        } else {
            s += " · tap a tile to inspect"
        }
        return s
    }
}
