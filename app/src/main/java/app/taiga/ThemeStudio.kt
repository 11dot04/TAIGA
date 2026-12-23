package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Theme Studio: pick a Swiss preset, spot ink, polarity, grain strength, home background and motion
 * feel, or inspect and wear any of the other three members' looks.
 */
@Composable
fun ThemeStudioScreen(
    who: String?,
    verified: Boolean,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val themes = LocalThemes.current
    val active = ThemeState.active
    val pal = active.resolvedPalette()
    val bg = SheetBg
    val fg = SheetInk
    val hair = fg.copy(alpha = 0.2f)
    var hexInput by remember(active.accent, active.preset) {
        mutableStateOf(pal.accent.hex6())
    }
    var status by remember { mutableStateOf<String?>(null) }
    var hexErr by remember { mutableStateOf(false) }
    var heroTouch by remember { mutableStateOf<Offset?>(null) }

    fun commit(next: ThemeChoice, flash: Boolean = true) {
        ThemeState.applyOwn(ctx, next, flash = flash)
        status = if (verified && who != null) "Syncing…" else "Saved on this phone."
        if (verified && who != null) {
            Cloud.setTheme(who, next) { err ->
                status = if (err == null) "Synced for all four." else "Saved locally. Cloud rules not live yet."
            }
        }
    }

    Box(Modifier.fillMaxSize().background(bg).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 120.dp),
        ) {
            // ── Swiss Grid Poster Header ──────────────────────────────────────────
            Box(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            heroTouch = down.position
                            do {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull()
                                heroTouch = if (c?.pressed == true) c.position else null
                            } while (ev.changes.any { it.pressed })
                            heroTouch = null
                        }
                    },
            ) {
                DotMatrixField(
                    Modifier.matchParentSize(),
                    color = fg,
                    alpha = 0.16f,
                    spacing = 18.dp,
                    dotRadius = 1.4.dp,
                    touchPoint = { heroTouch },
                    ignoreSetting = true,
                )
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            BasicText("INTERNATIONAL", style = geo(700, 9.sp, fg.copy(alpha = 0.7f), tracking = 0.9.sp))
                            BasicText("SWISS GRID", style = geo(700, 9.sp, fg.copy(alpha = 0.7f), tracking = 0.9.sp))
                            BasicText("EDITION 02", style = geo(700, 9.sp, fg.copy(alpha = 0.45f), tracking = 0.9.sp))
                        }
                        RollingIndex(
                            value = (ThemePreset.entries.indexOf(active.resolvedPreset()) + 1).toString().padStart(2, '0'),
                            style = sansNum(800, 44.sp, Orange, tracking = (-2).sp, line = 42.sp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            BaselineReveal(key = "title1") {
                                BasicText("Theme", style = sans(800, 58.sp, fg, tracking = (-2.6).sp, line = 46.sp))
                            }
                            BaselineReveal(key = "title2", delayMs = 60, modifier = Modifier.offset(y = (-8).dp)) {
                                BasicText("studio", style = serifItalic(58.sp, fg, tracking = (-1.6).sp, line = 46.sp))
                            }
                        }
                        Box(
                            Modifier
                                .width(88.dp)
                                .height(104.dp)
                                .background(Orange)
                                .padding(10.dp),
                        ) {
                            RegCross(16.dp, OnAccent, active = false, interactive = true, modifier = Modifier.align(Alignment.TopEnd))
                            Column(Modifier.align(Alignment.BottomStart)) {
                                BasicText(active.resolvedPreset().label, style = geo(700, 9.sp, OnAccent, tracking = 0.8.sp))
                                BasicText(pal.accent.hex6(), style = sansNum(800, 11.sp, OnAccent, tracking = 0.2.sp))
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(hair))
                    Spacer(Modifier.height(10.dp))
                    SwissMetaRow(
                        listOf(
                            "ACTIVE" to active.summary(),
                            "HOME" to active.resolvedHomeBg().label,
                            "SYNC" to if (verified && who != null) who else "LOCAL",
                        ),
                        ink = fg,
                        ruleColor = hair,
                    )
                }
            }

            Spacer(Modifier.fillMaxWidth().height(1.dp).background(hair))

            // ── 4-Column Member Theme Board ───────────────────────────────────────
            SectionHeader("01", "THE FOUR", "Tap any member to preview live across TAIGA", fg)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).border(1.dp, hair),
            ) {
                PLAYERS.forEachIndexed { idx, name ->
                    if (idx > 0) Box(Modifier.width(1.dp).height(132.dp).background(hair))
                    val choice = if (name == who) ThemeState.own else (themes[name] ?: defaultMemberTheme(name))
                    val p = choice.resolvedPalette()
                    val onAcc = p.onAccent
                    val isPreview = ThemeState.preview?.first == name
                    val isMe = name == who
                    val tileBg = if (isPreview) fg else bg
                    val tileFg = if (isPreview) bg else fg
                    Box(
                        Modifier
                            .weight(1f)
                            .height(136.dp)
                            .background(tileBg)
                            .pointerInput(name, choice) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.tick)
                                    if (isMe) ThemeState.clearPreview()
                                    else ThemeState.startPreview(name, choice)
                                }
                            },
                    ) {
                        if (isPreview || isMe) {
                            CropCorners(p.accent, length = 8.dp, stroke = 1.6.dp, modifier = Modifier.fillMaxSize().padding(3.dp))
                        }
                        Column(
                            Modifier.fillMaxSize().padding(9.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(Modifier.fillMaxWidth().height(54.dp).background(p.accent).padding(6.dp)) {
                                if (isPreview) {
                                    BasicText("LIVE", Modifier.align(Alignment.TopEnd), style = geo(700, 8.sp, onAcc, tracking = 0.8.sp))
                                } else if (isMe) {
                                    BasicText("YOU", Modifier.align(Alignment.TopEnd), style = geo(700, 8.sp, onAcc, tracking = 0.8.sp))
                                }
                                BasicText("0${idx + 1}", Modifier.align(Alignment.BottomStart), style = sansNum(800, 11.sp, onAcc))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText(name, style = sans(800, 13.sp, tileFg, tracking = (-0.4).sp), maxLines = 1)
                                BasicText(choice.resolvedPreset().label, style = geo(600, 8.sp, tileFg.copy(alpha = 0.65f), tracking = 0.7.sp), maxLines = 1)
                                BasicText(choice.resolvedPolarity().label, style = geo(600, 8.sp, tileFg.copy(alpha = 0.45f), tracking = 0.7.sp), maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (ThemeState.preview != null) {
                val (pvName, pvChoice) = ThemeState.preview!!
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .background(Orange)
                            .pointerInput(pvChoice) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.open)
                                    commit(pvChoice)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("COPY $pvName’S TO MINE", style = geo(700, 10.sp, OnAccent, tracking = 1.sp))
                    }
                    Box(
                        Modifier
                            .height(44.dp)
                            .border(1.dp, fg)
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.tick)
                                    ThemeState.clearPreview()
                                }
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("BACK", style = geo(700, 10.sp, fg, tracking = 1.sp))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── Preset Grid (2 × 3) ───────────────────────────────────────────────
            SectionHeader("02", "PRESETS", "Six palettes tuned for contrast on paper and ink", fg)
            val presetRows = remember { ThemePreset.entries.chunked(2) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                presetRows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { preset ->
                            val selected = active.preset == preset.id && active.accent == null
                            val cardBg = if (selected) fg else bg
                            val cardFg = if (selected) bg else fg
                            Column(
                                Modifier
                                    .weight(1f)
                                    .border(if (selected) 2.dp else 1.dp, if (selected) fg else hair)
                                    .background(cardBg)
                                    .pointerInput(preset.id) {
                                        detectTapGestures {
                                            haptic.performHapticFeedback(Hx.tick)
                                            hexErr = false
                                            commit(ThemeState.own.copy(preset = preset.id, accent = null))
                                        }
                                    }
                                    .padding(10.dp),
                            ) {
                                Row(Modifier.fillMaxWidth().height(42.dp)) {
                                    Box(Modifier.weight(1.3f).fillMaxHeight().background(preset.palette.accent))
                                    Box(Modifier.weight(0.6f).fillMaxHeight().background(preset.palette.black))
                                    Box(Modifier.weight(0.6f).fillMaxHeight().background(preset.palette.paper).border(0.5.dp, hair))
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    BasicText(preset.label, style = sans(800, 14.sp, cardFg, tracking = (-0.2).sp))
                                    if (selected) PlusMark(10.dp, Orange)
                                }
                                BasicText(
                                    "${preset.city} · ${preset.palette.accent.hex6()}",
                                    style = geo(500, 8.sp, cardFg.copy(alpha = 0.6f), tracking = 0.6.sp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── Spot Ink + Custom Hex ─────────────────────────────────────────────
            SectionHeader("03", "ACCENT INK", "Pick a spot colour or type any 6-digit hex", fg)
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SPOT_INKS.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { inkColor ->
                            val argb = inkColor.toArgb()
                            val selected = pal.accent.toArgb() == argb
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .background(inkColor)
                                    .border(if (selected) 2.5.dp else 1.dp, if (selected) fg else fg.copy(alpha = 0.14f))
                                    .pointerInput(argb) {
                                        detectTapGestures {
                                            haptic.performHapticFeedback(Hx.tick)
                                            hexErr = false
                                            hexInput = inkColor.hex6()
                                            commit(ThemeState.own.copy(accent = argb))
                                        }
                                    },
                                contentAlignment = Alignment.BottomStart,
                            ) {
                                if (selected) {
                                    PlusMark(9.dp, inkFor(inkColor, pal.black, pal.paper), modifier = Modifier.padding(5.dp))
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().height(48.dp).border(1.dp, if (hexErr) Orange else hair).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(22.dp).background(pal.accent).border(1.dp, hair))
                    Spacer(Modifier.width(12.dp))
                    BasicTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            hexInput = raw.uppercase().take(7)
                            hexErr = false
                        },
                        singleLine = true,
                        textStyle = sansNum(700, 15.sp, fg, tracking = 0.8.sp),
                        cursorBrush = SolidColor(Orange),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            val parsed = parseHexColor(hexInput)
                            if (parsed != null) {
                                hexErr = false
                                commit(ThemeState.own.copy(accent = parsed))
                            } else hexErr = true
                        }),
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .height(32.dp)
                            .background(fg)
                            .pointerInput(hexInput) {
                                detectTapGestures {
                                    val parsed = parseHexColor(hexInput)
                                    if (parsed != null) {
                                        haptic.performHapticFeedback(Hx.open)
                                        hexErr = false
                                        commit(ThemeState.own.copy(accent = parsed))
                                    } else {
                                        haptic.performHapticFeedback(Hx.deny)
                                        hexErr = true
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("APPLY", style = geo(700, 9.sp, bg, tracking = 1.sp))
                    }
                }
                if (hexErr) {
                    BasicText("Use a 6-digit hex like #D61F1F.", style = sans(500, 11.sp, Orange))
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── Surface, Texture & Motion ─────────────────────────────────────────
            SectionHeader("04", "SURFACE & MOTION", "SPLIT alternates, PAPER goes light, INK goes dark", fg)
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionStrip(
                    label = "POLARITY",
                    items = ThemePolarity.entries.map { it.id to it.label },
                    selected = active.polarity,
                    bg = bg,
                    fg = fg,
                    onSelect = { id ->
                        haptic.performHapticFeedback(Hx.tick)
                        commit(ThemeState.own.copy(polarity = id))
                    },
                )
                OptionStrip(
                    label = "TEXTURE",
                    items = TextureLevel.entries.map { it.id to it.label },
                    selected = active.texture,
                    bg = bg,
                    fg = fg,
                    onSelect = { id ->
                        haptic.performHapticFeedback(Hx.tick)
                        commit(ThemeState.own.copy(texture = id), flash = false)
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ToggleTile(
                        title = "GRID MARKS",
                        sub = if (active.gridMarks) "DOTS + CROSSES ON" else "CLEAN SHEET",
                        on = active.gridMarks,
                        bg = bg,
                        fg = fg,
                        modifier = Modifier.weight(1f),
                    ) {
                        haptic.performHapticFeedback(Hx.tick)
                        commit(ThemeState.own.copy(gridMarks = !ThemeState.own.gridMarks), flash = false)
                    }
                    ToggleTile(
                        title = "MOTION",
                        sub = if (active.reducedMotion) "REDUCED · INSTANT" else "FULL PRESS WIPE",
                        on = !active.reducedMotion,
                        bg = bg,
                        fg = fg,
                        modifier = Modifier.weight(1f),
                    ) {
                        haptic.performHapticFeedback(Hx.tick)
                        commit(ThemeState.own.copy(reducedMotion = !ThemeState.own.reducedMotion), flash = false)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── Home Background Picker ────────────────────────────────────────────
            SectionHeader("05", "HOME BACKGROUND", "Behind the silhouettes on the opening screen", fg)
            ToggleTile(
                title = "HOME WIDGETS",
                sub = if (active.homeWidgets) "FROSTED GLASS · LONG-PRESS ON HOME TO EDIT" else "CLEAN HERO · NO WIDGETS",
                on = active.homeWidgets,
                bg = bg,
                fg = fg,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 8.dp),
            ) {
                haptic.performHapticFeedback(Hx.tick)
                commit(ThemeState.own.copy(homeWidgets = !ThemeState.own.homeWidgets), flash = false)
            }
            if (active.homeWidgets) {
                LaunchedEffect(Unit) { HomeWidgetState.load(ctx) }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HomeWidgetState.items.forEach { w ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .background(if (w.enabled) fg else bg)
                                .border(1.dp, if (w.enabled) fg else hair)
                                .pointerInput(w.id) {
                                    detectTapGestures {
                                        haptic.performHapticFeedback(Hx.tick)
                                        HomeWidgetState.toggle(ctx, w.id)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                w.id.label,
                                style = geo(700, 8.5.sp, if (w.enabled) bg else fg.copy(alpha = 0.72f), tracking = 0.6.sp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).border(1.dp, hair)) {
                HomeBg.entries.forEachIndexed { i, opt ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(hair))
                    val selected = active.resolvedHomeBg() == opt
                    val rowBg = if (selected) fg else bg
                    val rowFg = if (selected) bg else fg
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .background(rowBg)
                            .pointerInput(opt.id) {
                                detectTapGestures {
                                    haptic.performHapticFeedback(Hx.tick)
                                    commit(ThemeState.own.copy(homeBg = opt.id), flash = false)
                                }
                            }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText("0${i + 1}", Modifier.width(28.dp), style = sansNum(800, 11.sp, if (selected) Orange else rowFg.copy(alpha = 0.45f)))
                        Column(Modifier.weight(1f)) {
                            BasicText(opt.label, style = sans(800, 13.sp, rowFg, tracking = 0.4.sp))
                            BasicText(opt.note, style = sans(400, 11.sp, rowFg.copy(alpha = 0.65f)))
                        }
                        if (selected) PlusMark(10.dp, Orange)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Spacer(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(hair))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    status ?: if (verified && who != null) "Changes sync to $who’s card." else "Sign in with your code to share yours.",
                    Modifier.weight(1f),
                    style = sans(500, 12.sp, fg.copy(alpha = 0.65f), line = 16.sp),
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier
                        .height(36.dp)
                        .border(1.dp, hair)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                haptic.performHapticFeedback(Hx.tick)
                                hexInput = BrandOrange.hex6()
                                commit(ThemeChoice())
                            }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("RESET", style = geo(700, 9.sp, fg, tracking = 1.sp))
                }
            }
        }
        BackPill(onBack, Modifier.align(Alignment.BottomStart))
    }
}

/** Sensible built-in default look for each friend before they pick their own in the cloud. */
fun defaultMemberTheme(name: String): ThemeChoice = when (name) {
    "ARYR" -> ThemeChoice(preset = ThemePreset.ALPINE.id, polarity = ThemePolarity.SPLIT.id)
    "NIKK" -> ThemeChoice(preset = ThemePreset.ZURICH.id, polarity = ThemePolarity.BLACK.id)
    "ARYK" -> ThemeChoice(preset = ThemePreset.OXBLOOD.id, polarity = ThemePolarity.SPLIT.id)
    "AYUR" -> ThemeChoice(preset = ThemePreset.KLEIN.id, polarity = ThemePolarity.PAPER.id)
    else -> ThemeChoice()
}

@Composable
private fun SectionHeader(index: String, title: String, subtitle: String, fg: androidx.compose.ui.graphics.Color) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(index, style = sansNum(800, 12.sp, Orange, tracking = 0.6.sp))
            Spacer(Modifier.width(10.dp))
            BasicText(title, style = sans(800, 16.sp, fg, tracking = (-0.2).sp))
            Spacer(Modifier.weight(1f))
            RegCross(10.dp, fg.copy(alpha = 0.35f))
        }
        Spacer(Modifier.height(3.dp))
        BasicText(subtitle, style = sans(400, 12.sp, fg.copy(alpha = 0.6f)))
    }
}

@Composable
private fun OptionStrip(
    label: String,
    items: List<Pair<String, String>>,
    selected: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    onSelect: (String) -> Unit,
) {
    val hair = fg.copy(alpha = 0.2f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(label, style = geo(700, 9.sp, fg.copy(alpha = 0.6f), tracking = 1.sp))
        Row(Modifier.fillMaxWidth().border(1.dp, hair)) {
            items.forEachIndexed { idx, (id, text) ->
                if (idx > 0) Box(Modifier.width(1.dp).height(44.dp).background(hair))
                val active = selected == id
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .background(if (active) fg else bg)
                        .pointerInput(id) { detectTapGestures { onSelect(id) } },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(text, style = geo(700, 10.sp, if (active) bg else fg, tracking = 1.sp))
                }
            }
        }
    }
}

@Composable
private fun ToggleTile(
    title: String,
    sub: String,
    on: Boolean,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val hair = fg.copy(alpha = 0.2f)
    Column(
        modifier
            .height(62.dp)
            .border(1.dp, if (on) fg else hair)
            .background(if (on) fg else bg)
            .pointerInput(Unit) { detectTapGestures { onToggle() } }
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        val tFg = if (on) bg else fg
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, style = geo(700, 9.sp, tFg, tracking = 0.9.sp))
            if (on) PlusMark(9.dp, Orange) else CrossMark(8.dp, fg.copy(alpha = 0.35f))
        }
        BasicText(sub, style = sans(600, 11.sp, tFg.copy(alpha = 0.72f)))
    }
}
