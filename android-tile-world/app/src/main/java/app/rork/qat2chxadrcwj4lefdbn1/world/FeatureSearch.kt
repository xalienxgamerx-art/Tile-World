package app.rork.qat2chxadrcwj4lefdbn1.world

import kotlin.math.cos
import kotlin.math.sqrt

/**
 * A searchable feature kind: either a set of chunk biome ids (matched on a
 * coarse full-planet scan through the real chunk pipeline, so a found tile
 * renders as that biome when the user flies there) or an exact list the
 * planet already stores (volcano cones, rift axes, the river network).
 */
class FeatureKind(
    val id: String,
    val label: String,
    val biomes: IntArray = IntArray(0),
    /** 0 = match biomes, 1 = volcano cones, 2 = rift valleys, 3 = river network. */
    val exact: Int = 0,
    /** How wide an area the view should span when flying to a hit, in km. */
    val spanKm: Double,
)

val FEATURE_KINDS: List<FeatureKind> = listOf(
    FeatureKind("river", "River", exact = 3, spanKm = 2.0),
    FeatureKind("lake", "Lake", intArrayOf(251, 252, 253, 254), spanKm = 5.0),
    FeatureKind("reef", "Coral reef", intArrayOf(27), spanKm = 5.0),
    FeatureKind("estuary", "Estuary", intArrayOf(24), spanKm = 3.0),
    FeatureKind("delta", "Delta marsh", intArrayOf(23), spanKm = 10.0),
    FeatureKind("floodplain", "Floodplain", intArrayOf(28), spanKm = 10.0),
    FeatureKind("beach", "Beach", intArrayOf(13), spanKm = 2.0),
    FeatureKind("cliff", "Cliff coast", intArrayOf(22), spanKm = 2.0),
    FeatureKind("tidalflat", "Tidal flat", intArrayOf(25), spanKm = 3.0),
    FeatureKind("mangrove", "Mangrove", intArrayOf(26), spanKm = 3.0),
    FeatureKind("ice", "Ice sheet", intArrayOf(3), spanKm = 400.0),
    FeatureKind("seaice", "Sea ice", intArrayOf(2), spanKm = 200.0),
    FeatureKind("tundra", "Tundra", intArrayOf(4), spanKm = 300.0),
    FeatureKind("taiga", "Taiga", intArrayOf(5), spanKm = 300.0),
    FeatureKind("forest", "Temperate forest", intArrayOf(6, 7, 14), spanKm = 300.0),
    FeatureKind("rainforest", "Tropical rainforest", intArrayOf(17, 8, 20), spanKm = 300.0),
    FeatureKind("steppe", "Steppe", intArrayOf(9), spanKm = 300.0),
    FeatureKind("desert", "Desert", intArrayOf(10, 21), spanKm = 300.0),
    FeatureKind("savanna", "Savanna", intArrayOf(11), spanKm = 300.0),
    FeatureKind("medit", "Mediterranean", intArrayOf(19), spanKm = 200.0),
    FeatureKind("mountain", "Mountain", intArrayOf(12), spanKm = 60.0),
    FeatureKind("volcano", "Volcano", exact = 1, spanKm = 30.0),
    FeatureKind("rift", "Rift valley", exact = 2, spanKm = 120.0),
)

class FeatureHit(val kind: FeatureKind, val lon: Double, val lat: Double, val distKm: Double)

/**
 * Full-planet feature scan. Biome kinds are matched on the z=0 chunk grid
 * (0.703° tiles — the same tiles the world view renders), so every hit is a
 * tile that really shows the biome.
 */
object FeatureSearch {

    private const val BUCKET = 4.0

    /** Collects matching tiles of one z=0 chunk into [out]. */
    fun collect(bi: ByteArray, kind: FeatureKind, cx: Int, cy: Int, out: MutableList<FeatureHit>) {
        if (kind.exact != 0) return
        val d = 360.0 / 512.0
        val n = 64
        val set = kind.biomes
        for (y in 0 until n) {
            for (x in 0 until n) {
                val b = bi[y * n + x].toInt() and 0xFF
                if (set.contains(b)) {
                    val lon = -180.0 + cx * 45.0 + (x + 0.5) * d
                    val lat = 90.0 - cy * 45.0 - (y + 0.5) * d
                    out.add(FeatureHit(kind, lon, lat, 0.0))
                }
            }
        }
    }

    /** Volcano cones, rift axes and river segments come straight off the planet's own lists. */
    fun exactHits(p: Planet, kind: FeatureKind, out: MutableList<FeatureHit>) {
        if (kind.exact == 1) {
            for (c in p.vcs) out.add(FeatureHit(kind, c[0], c[1], 0.0))
        } else if (kind.exact == 2) {
            for (r in p.rfs) {
                out.add(FeatureHit(kind, (r[0] + r[2]) / 2.0, (r[1] + r[3]) / 2.0, 0.0))
            }
        } else if (kind.exact == 3) {
            // every trunk-river segment is a hit: the chunk-paint scan at world
            // zoom only caught tiles whose centre landed in the water, which
            // missed most rivers entirely. The drawn channel meanders away
            // from the straight segment, so aim at a point on the meandered
            // curve itself — one Chunk.seg split, which the curve passes through
            var k = 0
            val rp = p.rp
            while (k + 4 < rp.size) {
                val ax = rp[k].toDouble()
                val ay = rp[k + 1].toDouble()
                val dx = rp[k + 2].toDouble() - ax
                val dy = rp[k + 3].toDouble() - ay
                val kk = (p.ih(ax * 1e5, ay * 1e5, 3.0) - 0.5) * 0.45
                out.add(FeatureHit(kind, ax + dx / 2.0 - dy * kk, ay + dy / 2.0 + dx * kk, 0.0))
                k += 5
            }
        }
    }

    /** Keeps one hit per 4° cell, sorts nearest to the view first, caps the list. */
    fun thin(all: List<FeatureHit>, kind: FeatureKind, lon: Double, lat: Double, cap: Int = 12): List<FeatureHit> {
        val seen = HashSet<Long>()
        val out = ArrayList<FeatureHit>()
        val cosLat = cos(lat * Planet.D2R)
        for (h in all) {
            val bx = ((h.lon + 180.0) / BUCKET).toInt()
            val by = ((h.lat + 90.0) / BUCKET).toInt()
            if (!seen.add(bx.toLong() * 10000 + by)) continue
            val dLon = ((h.lon - lon + 540.0) % 360.0) - 180.0
            val dLat = h.lat - lat
            val km = sqrt((dLon * cosLat) * (dLon * cosLat) + dLat * dLat) * Planet.KM / 360.0
            out.add(FeatureHit(kind, h.lon, h.lat, km))
        }
        out.sortBy { it.distKm }
        return out.take(cap)
    }
}
