package app.taiga

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A pull quote: a big headline quote that changes only in weight, a rule, a small English gloss,
 * and a right-aligned caps attribution with one line of context.
 */
@Composable
fun PullQuote(q: Quote, ink: Color, rule: Color = ink, size: Int = 32, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.fillMaxWidth().height(2.dp).background(rule))
        Spacer(Modifier.height(26.dp))
        val text = buildAnnotatedString {
            q.parts.forEach { (t, bold) ->
                withStyle(SpanStyle(fontWeight = FontWeight(if (bold) 800 else 300))) { append(t) }
            }
        }
        BasicText(text, style = sans(300, size.sp, ink, tracking = (-0.9).sp, line = (size * 1.06f).sp))
        Spacer(Modifier.height(14.dp))
        BasicText(q.gloss, style = sans(400, 13.sp, ink.copy(alpha = 0.6f), line = 17.sp))
        Spacer(Modifier.height(20.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.35f)))
        Spacer(Modifier.height(12.dp))
        BasicText(
            q.who,
            Modifier.fillMaxWidth(),
            style = sans(700, 12.sp, ink, tracking = 1.4.sp).copy(textAlign = TextAlign.End),
        )
        BasicText(
            q.context,
            Modifier.fillMaxWidth().padding(top = 3.dp, start = 60.dp),
            style = sans(300, 12.sp, ink.copy(alpha = 0.75f), line = 15.sp).copy(textAlign = TextAlign.End),
        )
        Spacer(Modifier.height(28.dp))
    }
}
