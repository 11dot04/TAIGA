package app.taiga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Long-form text, after the dark phone mockups: one big light lead with an indented first line,
 * then dense, tightly led body copy, with a narrow label column for who is speaking
 * (`TF:` / `DE:` in the mockup) and a large light bracketed numeral to mark a section.
 *
 * Everything is one family and two or three weights. Nothing is decorated.
 */
sealed interface Block {
    /** The opening paragraph, set large and light. */
    data class Lead(val text: String) : Block

    /** Body copy. [runIn] is a bold opening phrase that runs into the text after an em dash. */
    data class Para(val text: String, val runIn: String? = null) : Block

    /** A question-and-answer line: [who] sits in the label column. [strong] sets the text bold (the question). */
    data class QA(val who: String, val text: String, val strong: Boolean = false) : Block

    /** A section marker: a big light `[2]`, with an optional bold title beside it. */
    data class Mark(val n: Int, val title: String? = null) : Block
}

private const val BODY_TRACK = -0.1f

@Composable
fun Article(blocks: List<Block>, ink: Color, modifier: Modifier = Modifier, inset: Dp = 18.dp) {
    Column(modifier.fillMaxWidth().padding(horizontal = inset), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        blocks.forEachIndexed { i, b ->
            val prev = blocks.getOrNull(i - 1)
            when (b) {
                is Block.Lead -> {
                    BasicText(
                        b.text,
                        style = sans(300, 30.sp, ink, tracking = (-0.9).sp, line = 31.sp)
                            .copy(textIndent = TextIndent(firstLine = 52.sp)),
                    )
                    Spacer(Modifier.height(22.dp))
                }
                is Block.Para -> {
                    if (prev is Block.Para) Spacer(Modifier.height(14.dp))
                    BasicText(
                        buildAnnotatedString {
                            if (b.runIn != null) {
                                withStyle(SpanStyle(fontWeight = FontWeight(700), color = ink)) { append(b.runIn) }
                                append(" — ")
                            }
                            append(b.text)
                        },
                        style = sans(400, 14.5.sp, ink.copy(alpha = 0.86f), tracking = BODY_TRACK.sp, line = 18.5.sp),
                    )
                }
                is Block.QA -> {
                    if (prev is Block.QA) Spacer(Modifier.height(14.dp))
                    LabelRow(b.who, b.text, ink, strong = b.strong)
                }
                is Block.Mark -> {
                    Spacer(Modifier.height(if (prev == null) 0.dp else 30.dp))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                        BasicText("[${b.n}]", style = sans(200, 60.sp, ink, tracking = (-2.2).sp, line = 56.sp))
                        if (b.title != null) {
                            Spacer(Modifier.width(14.dp))
                            BasicText(b.title, Modifier.padding(bottom = 8.dp), style = sans(700, 14.sp, ink, tracking = (-0.1).sp, line = 17.sp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

/**
 * A label column and a line of text beside it. The label is always bold; the text is regular
 * unless [strong]. Used for Q&A in articles and for the gloss and attribution under a quote.
 */
@Composable
fun LabelRow(
    label: String,
    text: String,
    ink: Color,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    labelWidth: Dp = 54.dp,
) {
    Row(modifier.fillMaxWidth()) {
        BasicText(label, Modifier.width(labelWidth), style = sans(700, 13.sp, ink, tracking = BODY_TRACK.sp, line = 17.sp))
        BasicText(
            text,
            Modifier.weight(1f),
            style = sans(if (strong) 700 else 400, 13.sp, ink.copy(alpha = if (strong) 1f else 0.78f), tracking = BODY_TRACK.sp, line = 17.sp),
        )
    }
}
