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
 * hangs in the margin so the text edge stays flush with everything else. Under it, the same label
 * column the articles use: `EN:` carries the gloss, and the speaker's name carries the context.
 */
@Composable
fun PullQuote(q: Quote, ink: Color, rule: Color = ink, size: Int = 32, modifier: Modifier = Modifier) {
    // The opening mark is drawn separately, hanging; everything else stays in the text.
    val parts = q.parts.mapIndexed { i, (t, bold) -> (if (i == 0) t.removePrefix("“") else t) to bold }
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.fillMaxWidth().height(2.dp).background(rule))
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth()) {
            BasicText(
                "“",
                Modifier.offset(x = (-size * 0.36f).dp),
                style = sans(800, size.sp, ink, tracking = (-0.03f * size).sp),
            )
            val text = buildAnnotatedString {
                parts.forEach { (t, bold) ->
                    withStyle(SpanStyle(fontWeight = FontWeight(if (bold) 800 else 300))) { append(t) }
                }
            }
            BasicText(text, style = sans(300, size.sp, ink, tracking = (-0.03f * size).sp, line = (size * 0.94f).sp))
        }
        Spacer(Modifier.height(18.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.3f)))
        Spacer(Modifier.height(12.dp))
        LabelRow("EN:", q.gloss, ink)
        Spacer(Modifier.height(8.dp))
        LabelRow("${q.who}:", q.context, ink, strong = true)
        Spacer(Modifier.height(28.dp))
    }
}
