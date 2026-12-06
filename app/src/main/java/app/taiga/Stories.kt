package app.taiga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PAGE_MS = 6000

/**
 * Full-screen stories. The bars along the top are the pages. Tap the right side for the next page,
 * the left side for the previous one, and hold anywhere to pause.
 */
@Composable
fun StoryViewer(story: Story, onClose: () -> Unit) {
    var idx by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val last = story.pages.lastIndex
    val progress = remember(idx) { Animatable(0f) }

    BackHandler(onBack = onClose)

    LaunchedEffect(idx, paused) {
        if (!paused) {
            progress.animateTo(1f, tween(((1f - progress.value) * PAGE_MS).toInt().coerceAtLeast(1), easing = LinearEasing))
            if (idx < last) idx += 1 else onClose()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Black)
            .pointerInput(story.id) {
                detectTapGestures(
                    onPress = {
                        paused = true
                        tryAwaitRelease()
                        paused = false
                    },
                    onTap = { o ->
                        if (o.x < size.width * 0.35f) {
                            if (idx > 0) idx -= 1
                        } else if (idx < last) idx += 1 else onClose()
                    },
                )
            },
    ) {
        AnimatedContent(
            targetState = idx,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { it / 8 * dir }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { -it / 8 * dir })
            },
            label = "page",
        ) { i -> PageView(story.pages[i]) }

        Column(Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().height(3.dp)) {
                story.pages.forEachIndexed { i, _ ->
                    Canvas(Modifier.weight(1f).height(3.dp).padding(horizontal = 2.dp)) {
                        drawRect(Paper.copy(alpha = 0.25f))
                        val f = when {
                            i < idx -> 1f
                            i == idx -> progress.value
                            else -> 0f
                        }
                        drawRect(Paper, size = Size(size.width * f, size.height))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText("${story.day} ${story.month}", style = sans(700, 13.sp, Paper, tracking = 1.2.sp))
                Box(Modifier.weight(1f))
                BasicText(
                    "CLOSE",
                    Modifier.padding(8.dp).pointerInput(Unit) { detectTapGestures { onClose() } },
                    style = sans(600, 12.sp, Paper, tracking = 1.2.sp),
                )
            }
        }
    }
}

@Composable
private fun PageView(p: Page) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 84.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom,
    ) {
        when (p) {
            is Page.Title -> {
                Kicker(p.kicker)
                Spacer(Modifier.height(14.dp))
                BasicText(p.title, style = sans(800, 54.sp, Paper, tracking = (-2.4).sp, line = 46.sp))
                Spacer(Modifier.height(18.dp))
                BasicText(p.line, style = sans(400, 15.sp, Paper.copy(alpha = 0.7f), line = 20.sp))
            }
            is Page.Note -> {
                Kicker(p.kicker)
                Spacer(Modifier.height(14.dp))
                BasicText(p.title, style = sans(800, 44.sp, Paper, tracking = (-2.0).sp, line = 38.sp))
                Spacer(Modifier.height(18.dp))
                Article(noteBlocks(p.body), Paper, inset = 0.dp)
            }
            is Page.Tally -> {
                Kicker(p.kicker)
                Spacer(Modifier.height(14.dp))
                BasicText(p.title, style = sans(800, 40.sp, Paper, tracking = (-1.8).sp, line = 35.sp))
                Spacer(Modifier.height(26.dp))
                val max = (p.rows.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                p.rows.forEachIndexed { n, (who, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(who, Modifier.width(64.dp), style = sans(700, 13.sp, Paper, tracking = 1.sp))
                        Canvas(Modifier.weight(1f).height(26.dp)) {
                            drawRect(Paper.copy(alpha = 0.12f))
                            drawRect(if (n == 0) Orange else Paper, size = Size(size.width * v / max, size.height))
                        }
                        BasicText(v.toString(), Modifier.width(40.dp).padding(start = 10.dp), style = sans(800, 20.sp, Paper))
                    }
                }
                Spacer(Modifier.height(18.dp))
                BasicText(p.note, style = sans(400, 14.sp, Paper.copy(alpha = 0.7f), line = 19.sp))
            }
        }
    }
}

@Composable
private fun Kicker(t: String) =
    BasicText(t.uppercase(), style = sans(600, 12.sp, Orange, tracking = 1.4.sp))

private val SAID = Regex("^(“.*”)\\s+([A-Z]{4})$")

/** Note bodies are paragraphs; a paragraph made only of `“line”  WHO` lines is set as speech in the label column. */
private fun noteBlocks(body: String): List<Block> {
    val paras = body.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
    return paras.flatMap { para ->
        val lines = para.lines().map { SAID.matchEntire(it.trim()) }
        if (lines.all { it != null }) lines.map { Block.QA("${it!!.groupValues[2]}:", it.groupValues[1]) }
        else if (paras.size == 1 && para.length <= 110) listOf(Block.Lead(para))
        else listOf(Block.Para(para))
    }
}
