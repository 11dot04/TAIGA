package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.abs
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * A profile: the halftone portrait assembles itself out of scattered dots when it opens (tap the
 * portrait to run it again), then the trophy cabinet, the signature pen and the numbers.
 */
@Composable
fun ProfileScreen(name: String, art: Art, from: Offset, matches: List<LoggedMatch> = emptyList(), me: String? = null,
    arrivedBySwipe: Boolean = false, arrival: Float = 0f, onSwipe: (Float) -> Unit = { }, onThemes: () -> Unit = { }, onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val p0 = PROFILES.getValue(name)
    val votes = LocalVotes.current
    val themes = LocalThemes.current
    val personTheme = if (name == me) ThemeState.own else (themes[name] ?: defaultMemberTheme(name))
    val personPalette = personTheme.resolvedPalette()
    val ctx0 = androidx.compose.ui.platform.LocalContext.current
    // the cabinet follows the data: built-in titles, plus any season the group has ended in the app
    val shelves = remember(name, matches, votes.proposals) {
        val earned = mutableMapOf<Int, List<String>>()
        mapOf("ludo" to 1, "pool" to 4).forEach { (key, g) ->
            val won = seasonsOf(key, record(ctx0, key, matches), votes.proposals)
                .filter { it.closed && !(key == "ludo" && it.n == 1) && name in championsOf(it) }
                .map { "S${it.n}" }
            if (won.isNotEmpty()) earned[g] = won
        }
        withEarned(p0.shelves, earned)
    }
    val p = remember(p0, shelves) { p0.copy(title = cabinetTitle(p0.title, shelves), shelves = shelves) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val win = LocalWindowInfo.current.containerSize
    val topInset = WindowInsets.statusBars.getTop(density).toFloat()
    val navInset = WindowInsets.navigationBars.getBottom(density).toFloat()
    val g = remember(win, topInset, navInset, density) {
        heroGeo(density, win.width.toFloat(), win.height.toFloat(), topInset, navInset)
    }
    // Dark status-bar icons while the orange hero is under them, white once the black page scrolls up
    val reveal = remember { Animatable(if (arrivedBySwipe) 1f else 0f) }
    LaunchedEffect(Unit) { if (!arrivedBySwipe) reveal.animateTo(1f, tween(260)) }
    // On a swipe the portrait's dots scatter outward, then the next person's gather in the same place
    val leave = remember { Animatable(0f) }
    var kick by remember { mutableFloatStateOf(0f) }   // signed: which way, and how hard the flick was
    val swipeScope = rememberCoroutineScope()
    // the look picker has a strip you drag sideways; that must not be read as a swipe to the next person
    var looking by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }.background(Black)
            .pointerInput(Unit) { detectTapGestures { } }
            // A long, mostly sideways drag moves to the next or previous person. It only watches,
            // so the portrait's own drag and the page scroll carry on as before.
            .pointerInput(name) {
                val need = 56.dp.toPx()
                val quick = 700f   // px per second: a short, fast flick counts too
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed } ?: continue
                        var dx = 0f
                        var dy = 0f
                        var last = down.position
                        var lastT = down.uptimeMillis
                        var vx = 0f   // px per second, smoothed over the last few moves
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val c = e.changes.firstOrNull() ?: break
                            val dt = (c.uptimeMillis - lastT).coerceAtLeast(1L) / 1000f
                            vx = vx * 0.6f + ((c.position.x - last.x) / dt) * 0.4f
                            lastT = c.uptimeMillis
                            dx += c.position.x - last.x
                            dy += c.position.y - last.y
                            last = c.position
                            if (!c.pressed) {
                                val far = abs(dx) > need * 1.8f || (abs(dx) > need * 0.7f && abs(vx) > quick)
                                if (!looking && far && abs(dx) > abs(dy) * 1.4f) {
                                    if (leave.value == 0f) {
                                        // a harder flick sends the dots further
                                        val power = (abs(vx) / 2600f).coerceIn(0.4f, 1.5f)
                                        val signed = if (dx < 0) -power else power
                                        kick = signed
                                        swipeScope.launch {
                                            leave.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                                            onSwipe(signed)
                                        }
                                    }
                                }
                                break
                            }
                        }
                    }
                }
            },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Hero(name, p, art, from, g, personPalette, arrival, { leave.value }) { kick }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val days = remember(name, matches) { daysOf(ctx, name, matches) }
            Cabinet(shelves)
            Chapter("02", "Form") { FormBlocks(days) }
            Chapter("03", "Numbers") { LiveNumbers(name, days) }
            val intelligence = remember(name, matches) { analyzeMember(name, memberArchive(ctx, matches)) }
            Chapter("04", "Intelligence") { MemberIntelligencePanel(intelligence) }
            Chapter("05", "Rivals") { Rivals(name, days) }
            Chapter("06", "Their days") { TheirDays(days) }
            PenSection(name, p.pen)
            Spacer(Modifier.height(110.dp).navigationBarsPadding())
        }
        if (!looking) {
            BackPill(onBack, Modifier.align(Alignment.BottomStart), tag = "profile:$name")
            // On your own profile: Theme Studio + Look. On a friend's: try their theme live.
            Row(
                Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = FloatBottom),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (me != null && me == name) {
                    FloatPill("THEME", tag = "profile:$name") { onThemes() }
                    FloatPill("LOOK", accent = true, tag = "profile:$name") { looking = true }
                } else {
                    val previewing = ThemeState.preview?.first == name
                    FloatPill(
                        if (previewing) "EXIT LOOK" else "WEAR ${personTheme.resolvedPreset().label}",
                        accent = previewing,
                        tag = "profile:$name",
                    ) {
                        if (previewing) ThemeState.clearPreview()
                        else ThemeState.startPreview(name, personTheme)
                    }
                }
            }
        }
        if (looking) LookSheet(name, LocalAvatars.current[name]) { looking = false }
    }
}

private val FULL = mapOf(
    "ARYR" to ("Aryan" to "Raj"),
    "ARYK" to ("Aryan" to "Ojha"),
    "NIKK" to ("Nikhil" to "Kumar"),
    "AYUR" to ("Ayush" to "Raj"),
)

private const val NAME_SP = 88f

/**
 * Where things sit in the hero, in px. The orange runs the full screen height (or more), so the
 * dots flung out of the Home wordmark are on orange from their very first frame. The portrait is
 * centred in the room between the caption and the name; the name sits below it, never over it.
 */
private class HeroGeo(val heroH: Float, val portraitTop: Float, val bottomReserve: Float)

private fun heroGeo(d: Density, w: Float, h: Float, topInset: Float, navInset: Float): HeroGeo {
    val dp = d.density
    val portraitH = w * (Art.PH / Art.PW)
    val stackH = with(d) { NAME_SP.sp.toPx() } * (0.12f + 0.727f + 0.82f + 0.2f)
    val capTop = topInset + 56f * dp          // below the caption line
    val reserve = 96f * dp + navInset         // clear of the back button
    val gap = 16f * dp
    val heroH = max(h, capTop + portraitH + gap + stackH + reserve)
    val nameTop = heroH - reserve - stackH
    val free = nameTop - capTop - gap - portraitH
    return HeroGeo(heroH, capTop + free / 2f, reserve)
}

/**
 * The portrait is made of dots. They all leave from the spot that was tapped (the silhouette on
 * Home, or wherever you tap the portrait to run it again), ripple outward so the nearest dots land
 * first, and swing in on a small arc instead of a straight line. A drag pushes them aside and they
 * spring back. The whole sheet carries a halftone and grain field, and the name is set tight and
 * very slightly worn, after the robin halftone poster.
 */
/** Where a dot sits in the loose cloud the portrait breaks into, as an offset in portrait units. */
private fun cloudX(n: Float, kick: Float) = (n - 0.5f) * 2f * 120f + kick * 150f
private fun cloudY(n: Float) = (n - 0.5f) * 2f * 135f - 30f

@Composable
private fun Hero(
    name: String, p: Profile, art: Art, from: Offset, g: HeroGeo,
    personPalette: TaigaPalette,
    arrival: Float = 0f, leave: () -> Float = { 0f }, kick: () -> Float = { 0f },
) {
    val heroBg = personPalette.accent
    val heroInk = personPalette.onAccent
    val lightOnDark = heroInk.red * 0.299f + heroInk.green * 0.587f + heroInk.blue * 0.114f > 0.5f
    // A person who has uploaded a photo gets their own look; everyone else keeps the stock portrait.
    // On dark accents, invert dot luminance so highlights stay bright and shadows open up (no negative look).
    val av = LocalAvatars.current[name]
    val avStyle = av?.style
    val look = if (av != null && avStyle != null && avStyle != PhotoStyle.HALFTONE) rememberLook(av, avStyle) else null
    val rawStock = art.portraits.getValue(name)
    val dots = remember(name, av, avStyle, lightOnDark) {
        if (av != null && avStyle == PhotoStyle.HALFTONE) {
            if (lightOnDark) av.heroDotsLight else av.heroDots
        } else if (lightOnDark) {
            // Invert stock portrait radii around the max dot radius so hair/eyes drop to dark accent.
            val radii = FloatArray(rawStock.size / 3) { rawStock[it * 3 + 2] }.apply { sort() }
            val maxR = radii.getOrElse((radii.size * 96) / 100) { 2.6f }.coerceAtLeast(1.8f)
            FloatArray(rawStock.size).also { out ->
                var i = 0
                while (i < rawStock.size) {
                    out[i] = rawStock[i]
                    out[i + 1] = rawStock[i + 1]
                    out[i + 2] = (maxR - rawStock[i + 2] * 0.90f).coerceAtLeast(0.15f)
                    i += 3
                }
            }
        } else rawStock
    }
    val n = dots.size / 3
    val density = LocalDensity.current
    var origin by remember(name) { mutableStateOf(from) }   // px, hero coordinates (hero starts at the screen top)
    var replay by remember { mutableIntStateOf(0) }
    val t = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    var finger by remember { mutableStateOf<Offset?>(null) }   // px, hero coordinates, while a finger is down
    var tick by remember { mutableLongStateOf(0L) }
    val off = remember(name, dots) { FloatArray(n * 2) }
    val vel = remember(name, dots) { FloatArray(n * 2) }

    // per dot: arc sideways offset, jitter at the start, small timing noise
    val noise = remember(name, dots) {
        val r = Random(name.hashCode())
        FloatArray(n * 4).also { a -> for (i in a.indices) a[i] = r.nextFloat() }
    }
    LaunchedEffect(name, replay, dots, look != null) {
        t.snapTo(0f)
        haptic.performHapticFeedback(Hx.tick)                      // the dots leave
        coroutineScope {
            launch {
                snapshotFlow { t.value }.first { it >= 0.9f }
                haptic.performHapticFeedback(Hx.land)              // and land
            }
            t.animateTo(1f, tween(if (arrival != 0f) 1300 else 1800, easing = LinearEasing))
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().height(with(density) { g.heroH.toDp() }).background(heroBg).pointerInput(name) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                finger = down.position
                var moved = false
                do {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull() ?: break
                    if (c.pressed) {
                        finger = c.position
                        if ((c.position - down.position).getDistance() > 14f) moved = true
                    }
                } while (ev.changes.any { it.pressed })
                finger = null
                if (!moved) {
                    origin = down.position
                    replay += 1
                }
            }
        },
    ) {
        val wPx = with(density) { maxWidth.toPx() }
        val wNow by rememberUpdatedState(wPx)
        val topPx = g.portraitTop

        // The push-aside physics runs only while a finger is down or the dots are still springing back
        LaunchedEffect(name, dots) {
            while (true) {
                snapshotFlow { finger }.first { it != null }
                var last = 0L
                var settled = false
                while (!settled) {
                    withFrameNanos { now ->
                        val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceAtMost(0.033f)
                        last = now
                        val f = finger
                        val k = wNow / Art.PW
                        val fx = (f?.x ?: 0f) / k
                        val fy = ((f?.y ?: 0f) - topPx) / k
                        val reach = 58f
                        var energy = 0f
                        for (i in 0 until n) {
                            val ix = i * 2; val iy = ix + 1
                            var ax = -off[ix] * 70f - vel[ix] * 8f
                            var ay = -off[iy] * 70f - vel[iy] * 8f
                            if (f != null) {
                                val dx = dots[i * 3] + off[ix] - fx
                                val dy = dots[i * 3 + 1] + off[iy] - fy
                                val d2 = dx * dx + dy * dy
                                if (d2 < reach * reach) {
                                    val d = kotlin.math.sqrt(d2) + 0.01f
                                    val s0 = 1f - d / reach
                                    val push = s0 * s0 * 2600f
                                    ax += dx / d * push; ay += dy / d * push
                                }
                            }
                            vel[ix] += ax * dt; vel[iy] += ay * dt
                            off[ix] += vel[ix] * dt; off[iy] += vel[iy] * dt
                            energy += kotlin.math.abs(off[ix]) + kotlin.math.abs(off[iy]) + kotlin.math.abs(vel[ix]) + kotlin.math.abs(vel[iy])
                        }
                        tick = now
                        settled = f == null && energy / n < 0.03f
                    }
                }
                off.fill(0f); vel.fill(0f); tick += 1
            }
        }

        // Delay and start position depend on where the flight begins
        val start = remember(name, dots, origin, wPx, topPx, arrival) {
            val k = wPx / Art.PW
            val ox = origin.x / k
            val oy = (origin.y - topPx) / k
            var far = 1f
            for (i in 0 until n) {
                val dx = dots[i * 3] - ox; val dy = dots[i * 3 + 1] - oy
                far = maxOf(far, kotlin.math.sqrt(dx * dx + dy * dy))
            }
            FloatArray(n * 3).also { s ->
                for (i in 0 until n) {
                    val dx = dots[i * 3] - ox; val dy = dots[i * 3 + 1] - oy
                    val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                    if (arrival != 0f) {
                        // came in by a swipe: start in the same cloud the last person's dots broke into, and gather from
                        // there, the top of the head first
                        s[i * 3] = dots[i * 3] + cloudX(noise[i * 4], arrival)
                        s[i * 3 + 1] = dots[i * 3 + 1] + cloudY(noise[i * 4 + 1])
                        s[i * 3 + 2] = (dots[i * 3 + 1] / Art.PH) * 0.45f + noise[i * 4 + 2] * 0.12f
                    } else {
                        s[i * 3] = ox + (noise[i * 4] - 0.5f) * 26f
                        s[i * 3 + 1] = oy + (noise[i * 4 + 1] - 0.5f) * 26f
                        s[i * 3 + 2] = (dist / far) * 0.42f + noise[i * 4 + 2] * 0.1f
                    }
                }
            }
        }

        // The sheet: halftone screen and paper grain across the whole hero, plus crisp Swiss dots
        GrainField(Modifier.fillMaxSize(), seed = name.hashCode(), ink = heroInk, strength = ThemeState.textureStrength)
        DotMatrixField(
            Modifier.fillMaxSize(),
            color = heroInk,
            alpha = 0.14f,
            spacing = 24.dp,
            dotRadius = 1.3.dp,
            withCross = true,
            crossAt = Offset(0.84f, 0.24f),
            crossColor = heroInk.copy(alpha = 0.5f),
            touchPoint = { finger },
        )

        // The portrait: a finished look fades in; the stock dots (or halftone dots) assemble
        if (look != null) Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val iw = size.width
            val ih = iw * (Art.PH / Art.PW)
            drawImage(
                look,
                dstOffset = IntOffset(0, topPx.roundToInt()),
                dstSize = IntSize(iw.roundToInt(), ih.roundToInt()),
                alpha = (t.value * 1.8f).coerceIn(0f, 1f),
                filterQuality = FilterQuality.Low,
            )
            // the sides bleed off the screen; the top and bottom do not, so they fade instead of ending in a line
            val top = ih * 0.05f
            val bot = ih * 0.14f
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = topPx, endY = topPx + top),
                topLeft = Offset(0f, topPx), size = Size(iw, top), blendMode = BlendMode.DstIn,
            )
            drawRect(
                Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = topPx + ih - bot, endY = topPx + ih),
                topLeft = Offset(0f, topPx + ih - bot), size = Size(iw, bot), blendMode = BlendMode.DstIn,
            )
        } else Canvas(Modifier.fillMaxSize()) {
            val k = size.width / Art.PW
            val tt = t.value
            val lv = leave()
            @Suppress("UNUSED_VARIABLE") val redraw = tick
            translate(0f, topPx) {
                for (i in 0 until n) {
                    val u = ((tt - start[i * 3 + 2]) / 0.5f).coerceIn(0f, 1f)
                    val e = 1f - (1f - u) * (1f - u) * (1f - u)
                    val tx = dots[i * 3]; val ty = dots[i * 3 + 1]
                    val sx = start[i * 3]; val sy = start[i * 3 + 1]
                    // sideways swing, zero at both ends
                    val dx = tx - sx; val dy = ty - sy
                    val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                    val swing = kotlin.math.sin(Math.PI.toFloat() * e) * (noise[i * 4 + 3] - 0.5f) * 0.35f * len
                    val x = (sx + dx * e + (-dy / len) * swing + off[i * 2]) * k
                    val y = (sy + dy * e + (dx / len) * swing + off[i * 2 + 1]) * k
                    val r = dots[i * 3 + 2] * k * (if (arrival != 0f) 0.7f + 0.3f * e else 0.25f + 0.75f * e)
                    if (lv > 0f) {
                        // leaving: the dots break into a loose cloud where they are, leaning the way the swipe went
                        val kk = kick()
                        val cx = cloudX(noise[i * 4], kk) * lv * k
                        val cy = cloudY(noise[i * 4 + 1]) * lv * k
                        drawCircle(heroInk.copy(alpha = (0.2f + 0.8f * e) * (1f - 0.25f * lv)), r * (1f - 0.3f * lv), Offset(x + cx, y + cy))
                    } else drawCircle(heroInk.copy(alpha = if (arrival != 0f) 0.75f + 0.25f * e else 0.2f + 0.8f * e), r, Offset(x, y))
                }
            }
        }

        // Caption, top right: the short name heavy, the title light, and the mark (as on the halftone poster)
        Row(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(horizontalAlignment = Alignment.End) {
                BasicText(name, style = sans(800, 12.sp, heroInk, tracking = 0.4.sp))
                BasicText(p.title, style = sans(300, 12.sp, heroInk, tracking = 0.2.sp))
            }
            Spacer(Modifier.width(10.dp))
            ArrowsMark(30.dp, heroInk)
        }

        // The full name, tight, below the portrait, very slightly worn
        val (first, last) = FULL.getValue(name)
        TightStack(
            listOf(first, last), NAME_SP.sp, heroInk,
            Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = with(density) { g.bottomReserve.toDp() }),
            weights = listOf(800), tracking = -0.045f, pitch = 0.82f, distress = 0.6f, seed = name.hashCode(),
        )

        // their signature, if they have drawn one: it writes itself in the space beside the surname once the
        // portrait has gathered, and again each time the portrait is tapped
        LocalSignatures.current[name]?.let { sign ->
            SignatureInk(
                sign, BrandBlack,
                Modifier.align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = with(density) { g.bottomReserve.toDp() } + 14.dp)
                    .width(maxWidth * 0.34f)
                    .graphicsLayer { rotationZ = -6f },
                replay = replay, delayMs = 1900,
            )
        }
    }
}

@Composable
private fun SectionTitle(light: String, bold: String, serifLead: Boolean = false) {
    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.Bottom) {
        if (light.isNotEmpty()) {
            BasicText(light, style = sans(300, 30.sp, Paper, tracking = (-0.9).sp))
            Spacer(Modifier.width(8.dp))
        }
        BasicText(bold, style = sans(800, 30.sp, Paper, tracking = (-0.9).sp))
    }
}

@Composable
private fun Cabinet(shelves: List<Shelf>) {
    val total = shelves.sumOf { it.seasons.size }
    Column(Modifier.padding(top = 40.dp)) {
        BasicText("01", Modifier.padding(horizontal = 18.dp), style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
        SectionTitle("The", "CABINET", serifLead = true)
        Spacer(Modifier.height(6.dp))
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight(800))) { append("$total") }
                append(if (total == 1) " title" else " titles")
            },
            Modifier.padding(horizontal = 18.dp),
            style = sans(300, 15.sp, Paper.copy(alpha = 0.7f)),
        )
        Spacer(Modifier.height(22.dp))
        shelves.forEach { ShelfRow(it) }
    }
}

@Composable
private fun ShelfRow(s: Shelf) {
    val art = LocalArt.current
    val cup = art.cups[s.cup]
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(s.game.uppercase(), style = sans(700, 13.sp, Paper, tracking = 0.8.sp))
            if (s.seasons.isNotEmpty()) BasicText("×${s.seasons.size}", style = sans(800, 13.sp, Orange))
        }
        Spacer(Modifier.height(14.dp))
        run {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                s.seasons.forEach { season ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(40.dp, 60.dp)) {
                            scale(size.width / 40f, pivot = Offset.Zero) { drawPath(cup, Paper) }
                        }
                        Spacer(Modifier.height(8.dp))
                        BasicText(season, style = geo(500, 10.sp, Paper.copy(alpha = 0.7f), tracking = 0.8.sp))
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun PenSection(name: String, pen: PenInfo) {
    Column(Modifier.padding(top = 28.dp)) {
        BasicText("07", Modifier.padding(horizontal = 18.dp), style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
        SectionTitle("Signature", "PEN")
        Spacer(Modifier.height(14.dp))
        assetBitmap("pens/${name.lowercase()}.webp")?.let {
            androidx.compose.foundation.Image(
                it.asImageBitmap(), null,
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 16.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.FillWidth,
            )
        }
        Row(Modifier.padding(horizontal = 18.dp)) {
            BasicText(pen.brand.uppercase() + " ", style = sans(300, 22.sp, Paper, tracking = (-0.6).sp))
            BasicText(pen.model.uppercase(), style = sans(800, 22.sp, Paper, tracking = (-0.6).sp))
        }
        Spacer(Modifier.height(10.dp))
        BasicText(pen.note, Modifier.padding(horizontal = 18.dp), style = sans(400, 15.sp, Paper.copy(alpha = 0.8f), line = 21.sp))
        if (pen.others.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            BasicText("ALSO IN THE CASE", Modifier.padding(horizontal = 18.dp), style = sans(600, 11.sp, Orange, tracking = 1.4.sp))
            pen.others.forEach { (a, b) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText(a, style = sans(700, 14.sp, Paper))
                    BasicText(b, Modifier.padding(start = 20.dp), style = sans(300, 14.sp, Paper.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

@Composable
private fun Numbers(p: Profile) {
    Column(Modifier.padding(top = 36.dp)) {
        SectionTitle("By the", "NUMBERS")
        Spacer(Modifier.height(14.dp))
        NumRow("Ludo, Season 01", "Points over fifteen matchdays", p.ludoPoints)
        NumRow("Cutthroat Pool", "Frames won since 8 November", p.poolFrames)
    }
}

@Composable
private fun NumRow(title: String, note: String, value: Int) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(title.uppercase(), style = sans(700, 13.sp, Paper, tracking = 0.8.sp))
                Spacer(Modifier.height(4.dp))
                BasicText(note, style = sans(400, 13.sp, Paper.copy(alpha = 0.65f), line = 17.sp))
            }
            BasicText("$value", style = sans(300, 52.sp, Paper, tracking = (-2).sp))
        }
    }
}


// ---- Chapters drawn from the log -------------------------------------------------------------

/** One logged day this person played in, oldest first: the day, whether they took it, and the scores. */
private class PDay(val game: String, val m: LoggedMatch, val won: Boolean)

private fun daysOf(ctx: android.content.Context, name: String, matches: List<LoggedMatch>): List<PDay> =
    listOf("ludo", "pool").flatMap { g ->
        record(ctx, g, matches).filter { name in it.scores.keys || name in it.order }
            .map { PDay(g, it, name in winnersOf(it)) }
    }.sortedBy { it.m.at }

@Composable
private fun Chapter(number: String, title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 36.dp)) {
        BasicText(number, Modifier.padding(horizontal = 18.dp), style = sans(800, 11.sp, Orange, tracking = 1.4.sp))
        SectionTitle("", title.uppercase())
        Spacer(Modifier.height(16.dp))
        content()
    }
}

/** The last ten days as blocks, orange where they took it, and how many in a row they are on. */
@Composable
private fun FormBlocks(days: List<PDay>) {
    val last = days.takeLast(10)
    val streak = days.reversed().takeWhile { it.won }.size
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(10 - last.size) {
                Spacer(Modifier.weight(1f).height(34.dp).border(1.dp, Paper.copy(alpha = 0.15f)))
            }
            last.forEach { d ->
                Box(
                    Modifier.weight(1f).height(34.dp)
                        .then(if (d.won) Modifier.background(Orange) else Modifier.border(1.5.dp, Paper.copy(alpha = 0.5f))),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText("$streak", style = sans(300, 52.sp, Paper, tracking = (-2).sp))
            Spacer(Modifier.width(10.dp))
            BasicText(
                if (streak == 1) "DAY RUNNING AS MAN OF THE DAY" else "DAYS RUNNING AS MAN OF THE DAY",
                Modifier.padding(bottom = 10.dp), style = sans(700, 10.sp, Paper.copy(alpha = 0.65f), tracking = 1.sp),
            )
        }
    }
}

/** Giant figures in bands, worked out from the log. */
@Composable
private fun LiveNumbers(name: String, days: List<PDay>) {
    val ludo = days.filter { it.game == "ludo" }
    val pool = days.filter { it.game == "pool" }
    val bands = listOf(
        Triple(days.count { it.won }, "Days as man of the day", "of ${days.size} played"),
        Triple(ludo.sumOf { it.m.scores[name] ?: 0 }, "Ludo points", "over ${ludo.size} matchdays"),
        Triple(pool.sumOf { it.m.scores[name] ?: 0 }, "Pool frames", "over ${pool.size} sessions"),
    )
    bands.forEachIndexed { i, (value, label, note) ->
        val ground = if (i % 2 == 0) Orange else Paper
        Column(Modifier.fillMaxWidth().background(ground).padding(horizontal = 18.dp, vertical = 22.dp)) {
            BasicText("$value", style = sans(900, 96.sp, Black, tracking = (-4).sp, line = 92.sp))
            BasicText(label.uppercase(), style = sans(800, 12.sp, Black, tracking = 1.sp))
            BasicText(note, style = sans(500, 13.sp, Black.copy(alpha = 0.7f)))
        }
    }
}

/** Who they are ahead of and who is ahead of them, over every day they shared. */
@Composable
private fun Rivals(name: String, days: List<PDay>) {
    val rows = ORDER.filter { it != name }.map { r ->
        var ahead = 0
        var behind = 0
        days.forEach { d ->
            val a = d.m.scores[name]
            val b = d.m.scores[r]
            if (a != null && b != null) { if (a > b) ahead++ else if (a < b) behind++ }
        }
        Triple(r, ahead, behind)
    }
    val up = rows.filter { it.second >= it.third }.sortedByDescending { it.second - it.third }
    val down = rows.filter { it.second < it.third }.sortedBy { it.second - it.third }
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        listOf("AHEAD OF" to up, "BEHIND" to down).forEach { (title, list) ->
            Column(Modifier.weight(1f)) {
                BasicText(title, style = sans(800, 10.sp, Orange, tracking = 1.4.sp))
                Spacer(Modifier.height(6.dp))
                if (list.isEmpty()) BasicText("Nobody", style = sans(300, 22.sp, Paper.copy(alpha = 0.4f)))
                list.forEach { (r, a, b) ->
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
                    Column(Modifier.padding(vertical = 10.dp)) {
                        BasicText(r, style = sans(800, 26.sp, Paper, tracking = (-1).sp))
                        BasicText("$a to $b on shared days", style = sans(400, 12.sp, Paper.copy(alpha = 0.65f)))
                    }
                }
            }
        }
    }
}

/** The days they took, newest first. */
@Composable
private fun TheirDays(days: List<PDay>) {
    val won = days.filter { it.won }.reversed().take(8)
    if (won.isEmpty()) {
        BasicText("None yet.", Modifier.padding(horizontal = 18.dp), style = sans(300, 22.sp, Paper.copy(alpha = 0.5f)))
        return
    }
    won.forEach { d ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Paper.copy(alpha = 0.25f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        d.m.title.ifBlank { (GAMES.firstOrNull { it.key == d.game }?.name ?: d.game) },
                        style = sans(700, 15.sp, Paper, line = 18.sp),
                    )
                    BasicText(
                        (GAMES.firstOrNull { it.key == d.game }?.name ?: d.game).uppercase(),
                        style = sans(600, 10.sp, Paper.copy(alpha = 0.55f), tracking = 1.sp),
                    )
                }
                BasicText(
                    if (d.m.date.isBlank()) d.m.whenLabel else labelForDate(d.m.date),
                    style = geo(500, 11.sp, Paper.copy(alpha = 0.7f), tracking = 0.4.sp),
                )
            }
        }
    }
}
