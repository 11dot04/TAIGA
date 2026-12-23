package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A pull quote. The words are set big and tight, changing only in weight; the opening quote mark
 * sits inline, so the first line is indented by it. Under it, one plain line: the speaker, then what it
 * was about. The words are never translated.
 */
@Composable
fun PullQuote(q: Quote, ink: Color, rule: Color = ink, size: Int = 32, modifier: Modifier = Modifier) {
    val parts = q.parts
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.fillMaxWidth().height(2.dp).background(rule))
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth()) {
            val starColor = if (rule == Orange || ink == Orange) ink else Orange
            val text = buildAnnotatedString {
                parts.forEach { (t, bold) ->
                    val w = FontWeight(if (bold) 800 else 300)
                    t.forEach { ch ->
                        if (ch == '*') withStyle(SpanStyle(fontWeight = w, color = starColor)) { append(ch) }
                        else withStyle(SpanStyle(fontWeight = w)) { append(ch) }
                    }
                }
            }
            BasicText(text, style = sans(300, size.sp, ink, tracking = (-0.03f * size).sp, line = (size * 0.94f).sp))
        }
        Spacer(Modifier.height(18.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.3f)))
        Spacer(Modifier.height(12.dp))
        BasicText("${q.who}, ${q.context.replaceFirstChar { c -> if (q.context.length > 1 && q.context[1].isLowerCase()) c.lowercase() else c.toString() }}", style = sans(400, 14.sp, ink, line = 19.sp))
        Spacer(Modifier.height(28.dp))
    }
}
