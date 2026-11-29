package com.athathin.gamedeck.bigpicture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** The PlayStation face buttons' marks, as ButtonLabels names them. */
private val psMarks = setOf("✕", "○", "□", "△")

fun isPsMark(label: String) = label in psMarks

/**
 * A button's name as printed on the controller. The PlayStation marks are drawn (the font's ○ and □ are much smaller than
 * its ✕ and letters), all four the same size; everything else is text.
 */
@Composable
fun ButtonGlyph(label: String, color: Color, fontSize: TextUnit, markSize: Dp = 12.dp, weight: FontWeight = FontWeight.Bold,
                modifier: Modifier = Modifier) {
    if (!isPsMark(label)) return Text(label, fontSize = fontSize, fontWeight = weight, color = color, maxLines = 1, modifier = modifier)
    Canvas(modifier.size(markSize)) {
        val w = size.minDimension
        val stroke = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val inset = stroke.width / 2
        when (label) {
            "✕" -> {
                val a = w * 0.12f; val b = w - a
                drawLine(color, Offset(a, a), Offset(b, b), stroke.width, StrokeCap.Round)
                drawLine(color, Offset(b, a), Offset(a, b), stroke.width, StrokeCap.Round)
            }
            "○" -> drawCircle(color, radius = w / 2 - inset, style = stroke)
            "□" -> { val s = w * 0.84f; val o = (w - s) / 2; drawRect(color, Offset(o, o), Size(s, s), style = stroke) }
            "△" -> {
                // an even triangle, its middle at the middle of the box
                val side = w - inset * 2; val h = side * sqrt(3f) / 2; val top = (w - h) / 2
                drawPath(Path().apply {
                    moveTo(w / 2, top); lineTo(w / 2 + side / 2, top + h); lineTo(w / 2 - side / 2, top + h); close()
                }, color, style = stroke)
            }
        }
    }
}
