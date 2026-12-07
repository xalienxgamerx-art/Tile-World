package app.rork.qat2chxadrcwj4lefdbn1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rork.qat2chxadrcwj4lefdbn1.world.Currents
import app.rork.qat2chxadrcwj4lefdbn1.world.Planet
import app.rork.qat2chxadrcwj4lefdbn1.world.FEATURE_KINDS
import app.rork.qat2chxadrcwj4lefdbn1.world.FeatureHit
import app.rork.qat2chxadrcwj4lefdbn1.world.FeatureKind
import app.rork.qat2chxadrcwj4lefdbn1.world.WorldClock
import android.content.Context
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

private val Bg = Color(0xFF0D1520)
private val PanelBg = Color(0xFF0D1520).copy(alpha = 0.851f) // #0d1520d9
private val ButtonBg = Color(0xFF22344A)
private val ChipSelected = Color(0xFF3E6FA8)
private val TextColor = Color(0xFFE8EDF2)
private val DimText = Color(0xFF9FB0C0)

@Composable
private fun PanelButton(text: String, highlight: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (highlight) ChipSelected else ButtonBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(text, color = TextColor, fontSize = 13.sp)
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(text, color = TextColor, fontSize = 13.sp)
}

@Composable
private fun TileDropdown(controller: WorldController) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        PanelButton("${controller.tileDp} px") { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf(1, 2, 4, 8, 16).forEach { t ->
                DropdownMenuItem(
                    text = { Text("$t px", color = TextColor, fontSize = 13.sp) },
                    onClick = {
                        controller.tileDp = t
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun coordTxt(lat: Double, lon: Double): String {
    val la = Math.abs(lat)
    val lo = Math.abs(lon)
    return "" + (if (lat < 0) "−" else "") + String.format("%.2f°", la) + (if (lat < 0) "S" else "N") + " " +
        (if (lon < 0) "−" else "") + String.format("%.2f°", lo) + (if (lon < 0) "W" else "E")
}

@Composable
private fun BoxScope.SearchPanel(controller: WorldController) {
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 58.dp, start = 10.dp, end = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PanelBg)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Find a feature", color = TextColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ButtonBg)
                    .clickable { controller.searchOpen = false }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("✕", color = TextColor, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            FEATURE_KINDS.forEach { k ->
                val sel = controller.searchKind.id == k.id
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (sel) ChipSelected else ButtonBg)
                        .clickable { controller.searchKind = k }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text(k.label, color = TextColor, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            PanelButton("Search planet") { controller.searchFeature() }
            Spacer(Modifier.width(10.dp))
            when {
                controller.searching -> Text(
                    "Scanning… " + (controller.searchProgress * 100).toInt() + "%",
                    color = DimText,
                    fontSize = 12.sp,
                )
                controller.searchDone && controller.searchResults.isEmpty() -> Text(
                    "None found — try another seed",
                    color = DimText,
                    fontSize = 12.sp,
                )
                controller.searchDone -> Text(
                    "" + controller.searchResults.size + " found, nearest first — tap to fly there",
                    color = DimText,
                    fontSize = 12.sp,
                )
                else -> Text("Pick a kind, then scan the whole planet", color = DimText, fontSize = 12.sp)
            }
        }

        if (controller.searching) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { controller.searchProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (controller.searchResults.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            LazyColumn(Modifier.heightIn(max = 250.dp)) {
                items(controller.searchResults) { h ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                controller.flyTo(h.lon, h.lat, h.kind.spanKm)
                                controller.searchOpen = false
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(h.kind.label, color = TextColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(coordTxt(h.lat, h.lon), color = DimText, fontSize = 11.sp)
                        }
                        Text(controller.fmt(h.distKm), color = DimText, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun BoxScope.BottomOverlay(controller: WorldController, clock: WorldClock) {
    var open by remember { mutableStateOf(false) }
    Column(
        // one bottom stack: expanded time panel on top, then a row with the
        // scale bar left and the clock pill right, then the inspect line —
        // so nothing here can cover the tile-inspection text
        Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(8.dp),
    ) {
        if (open) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                WorldClock.SPEEDS.forEachIndexed { idx, (label, rate) ->
                    val sel = clock.presetIdx() == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (sel) ChipSelected else ButtonBg)
                            .clickable {
                                clock.speed = rate
                                clock.playing = true
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(label, color = TextColor, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(5.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                // the fine-control slider: any speed from a tenth of real
                // time up to a sim year per real second, log-scaled so every
                // order of magnitude gets equal travel
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelBg)
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Speed", color = DimText, fontSize = 12.sp)
                Slider(
                    value = log10(clock.speed).toFloat(),
                    onValueChange = { clock.speed = 10.0.pow(it.toDouble()) },
                    valueRange = log10(WorldClock.MIN_SPEED).toFloat()
                        ..log10(WorldClock.SPEEDS.last().second).toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFFFD57E),
                        activeTrackColor = ChipSelected,
                        inactiveTrackColor = ButtonBg,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                )
                Text(
                    WorldClock.speedLabel(clock.speed),
                    color = TextColor,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Right,
                    modifier = Modifier.width(80.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            // scale bar
            Column(Modifier.padding(start = 4.dp, bottom = 2.dp)) {
                Text(
                    controller.fmt(100.0 / controller.ppd * Planet.KM / 360.0),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    Modifier
                        .size(width = 100.dp, height = 3.dp)
                        .background(Color.White),
                )
            }
            // clock pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelBg)
                    .clickable { open = !open }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (clock.playing) "❙❙" else "▶",
                    color = Color(0xFFFFD57E),
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { clock.toggle() }
                        .padding(end = 8.dp),
                )
                Text(
                    if (clock.playing) WorldClock.fmt(clock.simSeconds)
                    else WorldClock.fmt(clock.simSeconds) + "  ·  paused",
                    color = TextColor,
                    fontSize = 13.sp,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        // inspect line
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(PanelBg)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Text(
                controller.infoLine(clock),
                color = TextColor,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TileWorldScreen() {
    val controller = remember { WorldController() }
    val context = LocalContext.current
    val clockPrefs = remember { context.getSharedPreferences("world_clock", Context.MODE_PRIVATE) }
    val clock = remember {
        // the world keeps its time: restore where it left off
        WorldClock(
            initialSeconds = clockPrefs.getString("t", null)?.toDoubleOrNull()
                ?: (6.0 * 3600.0),
            initialPlaying = clockPrefs.getBoolean("playing", true),
            initialSpeed = clockPrefs.getString("speed", null)?.toDoubleOrNull() ?: 1.0,
        )
    }

    // save the clock whenever the player changes something, and every few
    // seconds while it runs — at most a few seconds of world time is lost
    // if the system kills the app from recents
    fun saveClock() {
        clockPrefs.edit()
            .putString("t", clock.simSeconds.toString())
            .putBoolean("playing", clock.playing)
            .putString("speed", clock.speed.toString())
            .apply()
    }
    LaunchedEffect(clock.playing, clock.speed) { saveClock() }
    LaunchedEffect(clock.playing) {
        if (clock.playing) {
            while (isActive) {
                delay(5000)
                saveClock()
            }
        }
    }
    val density = LocalDensity.current
    // restore the current-arrows debug overlay with the rest of the world
    LaunchedEffect(Unit) {
        controller.showCurrents = clockPrefs.getBoolean("currents", false)
    }
    DisposableEffect(Unit) {
        onDispose { controller.dispose() }
    }

    // the world clock ticks on the frame clock, applied at ~20 Hz so the
    // calendar and the map light move without recomposing every frame
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { t ->
                if (lastNanos == 0L) {
                    lastNanos = t
                } else {
                    val dt = (t - lastNanos) / 1e9
                    if (dt >= 0.05) {
                        lastNanos = t
                        clock.advance(dt)
                    }
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .onSizeChanged {
                controller.setSize(
                    it.width / density.density.toDouble(),
                    it.height / density.density.toDouble(),
                )
            },
    ) {
        // ---- the map ----
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        controller.onTransform(
                            zoom.toDouble(),
                            centroid.x / density.density.toDouble(),
                            centroid.y / density.density.toDouble(),
                            pan.x / density.density.toDouble(),
                            pan.y / density.density.toDouble(),
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { controller.moved = 0f },
                        onTap = { off ->
                            if (controller.moved < 8f) {
                                controller.tap(
                                    off.x / density.density.toDouble(),
                                    off.y / density.density.toDouble(),
                                )
                            }
                        },
                        onDoubleTap = { off ->
                            controller.moved = 99f
                            controller.zoom(
                                2.0,
                                off.x / density.density.toDouble(),
                                off.y / density.density.toDouble(),
                            )
                        },
                    )
                },
        ) {
            val den = density.density
            drawRect(Bg)
            @Suppress("UNUSED_EXPRESSION")
            controller.cacheVersion // redraw when chunks land
            if (!controller.ready) return@Canvas

            for (c in controller.visibleCells()) {
                val sxPx = floor(c.sx * den).toInt()
                val syPx = floor(c.sy * den).toInt()
                val dstW = (ceil((c.sx + c.cw * controller.ppd + 0.5) * den) - sxPx).toInt()
                val dstH = (ceil((c.sy + c.ch * controller.ppd + 0.5) * den) - syPx).toInt()
                val cached = controller.get(c.key)
                if (cached != null) {
                    drawImage(
                        cached.image,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(
                            (c.cw / c.d).toInt().coerceIn(1, 64),
                            (c.ch / c.d).toInt().coerceIn(1, 64),
                        ),
                        dstOffset = IntOffset(sxPx, syPx),
                        dstSize = IntSize(dstW, dstH),
                        filterQuality = FilterQuality.None,
                    )
                } else {
                    // draw from a parent level while this chunk loads, up to 8 levels up
                    var u = 1
                    while (u <= 8 && c.z - u >= -3) {
                        val f = 1 shl u
                        val parent = controller.get(controller.chunkKey(c.z - u, c.cx / f, c.cy / f))
                        if (parent != null) {
                            val q = 64.0 / f
                            drawImage(
                                parent.image,
                                srcOffset = IntOffset(
                                    ((c.cx % f) * q).toInt(),
                                    ((c.cy % f) * q).toInt(),
                                ),
                                srcSize = IntSize(
                                    (q * c.cw / c.span).toInt().coerceIn(1, 64),
                                    (q * c.ch / c.span).toInt().coerceIn(1, 64),
                                ),
                                dstOffset = IntOffset(sxPx, syPx),
                                dstSize = IntSize(dstW, dstH),
                                filterQuality = FilterQuality.None,
                            )
                            break
                        }
                        u++
                    }
                    // dim the coarse stand-in so a loading region reads as
                    // loading — not as a different biome cut in with a
                    // ruler-straight edge
                    drawRect(
                        color = Color.Black.copy(alpha = 0.18f),
                        topLeft = Offset(sxPx.toFloat(), syPx.toFloat()),
                        size = Size(dstW.toFloat(), dstH.toFloat()),
                    )
                }
            }

            // ring marking the inspected tile
            val pk = controller.pick
            if (pk != null) {
                val z = controller.level()
                val d = 360.0 / (512.0 * Math.pow(2.0, z.toDouble()))
                val span = 64 * d
                val cx = floor((pk.first + 180) / span)
                val cy = floor((90 - pk.second) / span)
                val iix = min(63.0, floor((pk.first + 180) / d - cx * 64)).toInt()
                val iiy = min(63.0, floor((90 - pk.second) / d - cy * 64)).toInt()
                val lonA = -180 + cx * span + iix * d
                val latTop = 90 - cy * span - iiy * d
                val l0 = controller.lon - controller.W / 2 / controller.ppd
                val t0 = controller.lat + controller.H / 2 / controller.ppd
                val sx = ((lonA - l0) * controller.ppd * den).toFloat()
                val sy = ((t0 - latTop) * controller.ppd * den).toFloat()
                val tw = (d * controller.ppd * den).toFloat()
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.9f),
                    topLeft = Offset(sx, sy),
                    size = Size(tw, tw),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            // day-night light: the world clock turns the sun over the view's
            // longitude, so pausing, slowing or racing time visibly bathes
            // the map in noon, dusk or night
            val sr = WorldClock.sunSin(controller.lat, controller.lon, clock.simSeconds)
            val night = Color(0.36f, 0.42f, 0.62f)
            val dusk = Color(1.0f, 0.84f, 0.68f)
            val light = when {
                sr > 0.12 -> Color.White
                sr > 0.0 -> lerp(dusk, Color.White, (sr / 0.12).toFloat())
                sr > -0.14 -> lerp(night, dusk, ((sr + 0.14) / 0.14).toFloat())
                else -> night
            }
            drawRect(color = light, blendMode = BlendMode.Multiply)

            // ---- current arrows (debug overlay) ----
            // drawn above the day-night light so they stay readable at
            // night; every arrow drifts with its own true speed through
            // world time, so the clock's pace is the arrows' pace
            if (controller.showCurrents) {
                for (c in controller.visibleCells()) {
                    val cd = controller.get(c.key) ?: continue
                    val tp = c.d * controller.ppd * den // tile size, px
                    val stride = max(
                        4,
                        ceil(26.0 * den / max(tp, 1e-6)).toInt(),
                    ).coerceAtMost(64)
                    val tilesAcross = min(64.0, c.cw / c.d).toInt()
                    val tilesDown = min(64.0, c.ch / c.d).toInt()
                    var ty = 0
                    while (ty < tilesDown) {
                        var tx = 0
                        while (tx < tilesAcross) {
                            val i = ty * 64 + tx
                            // one dispatcher for every kind of water: null
                            // means still water or ice under the snow, and
                            // draws no arrow
                            val biV = cd.bi[i].toInt() and 0xFF
                            val cur = Currents.tileUV(
                                Currents.kind(biV),
                                90 - (c.cy * 64 + ty + 0.5) * c.d,
                                -180 + (c.cx * 64 + tx + 0.5) * c.d,
                                clock.simSeconds,
                                cd.el[i].toDouble(),
                                controller.gyre,
                                biV == 24,
                                (cd.tHot[i].toInt() and 0xFF) / 2.0 - 50.0,
                                (cd.tCold[i].toInt() and 0xFF) / 2.0 - 50.0,
                                cd.cuX[i].toDouble(), cd.cuY[i].toDouble(),
                            )
                            val u = cur?.get(0) ?: 0.0
                            val v = cur?.get(1) ?: 0.0
                            val sp = sqrt(u * u + v * v)
                            if (sp > 0.02) {
                                val dxs = u / sp
                                val dys = -v / sp // north is up on screen
                                // drift: the arrow covers its true distance
                                // through world time, wrapping per stride
                                val adv = clock.simSeconds * sp /
                                    (c.d * 111320.0)
                                val drift = (adv % 1.0) * stride * tp
                                val bx = c.sx * den + (tx + 0.5) * tp
                                val by = c.sy * den + (ty + 0.5) * tp
                                val px = bx + dxs * drift
                                val py = by + dys * drift
                                val col = (if (sp > 0.7) Color(0xFFFFE08A) else Color(0xFF8FD8FF))
                                    .copy(alpha = 0.9f)
                                val nx = -dys
                                val ny = dxs
                                // the chevron keeps a readable floor: at world
                                // zoom a tile is under 2 px and a scaled
                                // arrow would vanish
                                val wing = (tp * 0.35).coerceIn(5.0, 16.0)
                                val tail = wing * 1.8
                                val tip = Offset(
                                    (px + dxs * wing).toFloat(),
                                    (py + dys * wing).toFloat(),
                                )
                                val back = Offset(
                                    (px - dxs * wing).toFloat(),
                                    (py - dys * wing).toFloat(),
                                )
                                drawLine(
                                    col,
                                    Offset((px - dxs * tail).toFloat(), (py - dys * tail).toFloat()),
                                    tip,
                                    strokeWidth = 2f,
                                )
                                drawLine(col, back, Offset((back.x + nx * wing * 0.7).toFloat(), (back.y + ny * wing * 0.7).toFloat()), strokeWidth = 2f)
                                drawLine(col, back, Offset((back.x - nx * wing * 0.7).toFloat(), (back.y - ny * wing * 0.7).toFloat()), strokeWidth = 2f)
                            }
                            tx += stride
                        }
                        ty += stride
                    }
                }
            }
        }

        // dispatch chunk jobs whenever the view or the cache changes
        LaunchedEffect(
            controller.frame,
            controller.ready,
            controller.cacheVersion,
            controller.lon,
            controller.lat,
            controller.ppd,
            controller.tileDp,
        ) {
            controller.pump()
        }

        // ---- top panel ----
        FlowRow(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PanelLabel("Seed")
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(
                        value = controller.seedText,
                        onValueChange = { v ->
                            controller.seedText = v.filter { it.isDigit() || it == '-' }.take(9)
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(color = TextColor, fontSize = 13.sp),
                        modifier = Modifier
                            .width(70.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(ButtonBg)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
                PanelButton("Generate") { controller.generate() }
                PanelButton("Random") { controller.random() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PanelLabel("Tile")
                    Spacer(Modifier.width(6.dp))
                    TileDropdown(controller)
                }
                PanelButton("＋") { controller.zoom(2.0, controller.W / 2, controller.H / 2) }
                PanelButton("−") { controller.zoom(0.5, controller.W / 2, controller.H / 2) }
                PanelButton("World") { controller.home() }
                PanelButton("Find") { controller.searchOpen = !controller.searchOpen }
                PanelButton(
                    "Currents",
                    highlight = controller.showCurrents,
                ) {
                    controller.showCurrents = !controller.showCurrents
                    clockPrefs.edit()
                        .putBoolean("currents", controller.showCurrents)
                        .apply()
                }
            },
        )

        // ---- find panel ----
        if (controller.searchOpen) {
            SearchPanel(controller)
        }

        // ---- bottom overlay: scale bar, world clock, inspect line ----
        BottomOverlay(controller, clock)
    }
}
