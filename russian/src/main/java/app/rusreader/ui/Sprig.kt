package app.rusreader.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** A Gzhel flower painted with single strokes. The same [seed] always paints the same one, so a story keeps its picture. */
@Composable
fun Sprig(modifier: Modifier = Modifier, seed: Int = 7, onTile: Boolean = false) {
    val t = LocalTones.current
    val deep = if (onTile) Color.White else if (t.dark) Color(0xFFB4C5FF) else Color(0xFF16308A)
    val pale = if (onTile) Color(0xFF7F9BEE) else if (t.dark) Color(0xFF3A53A8) else Color(0xFF9DB6F2)
    val ground = if (onTile) t.tile else if (t.dark) t.ground else Color.White
    Canvas(modifier) { sprig(seed, min(size.width, size.height) / 2f, center, deep, pale, ground) }
}

internal fun DrawScope.sprig(seed: Int, r: Float, at: Offset, deep: Color, pale: Color, ground: Color) {
    val rnd = Random(seed * 31 + 17)
    repeat(3) { rnd.nextInt() }
    val kind = rnd.nextInt(4); val petals = when (kind) { 0 -> 5; 1 -> 6; 2 -> 12; else -> 7 }; val small = r < 30.dp.toPx(); val f = if (small) 1.45f else 1f; val turn = rnd.nextFloat() * 360f; val leaves = 3 + rnd.nextInt(2); val curl = if (rnd.nextBoolean()) 1f else -1f
    translate(at.x, at.y) {
        // Tendrils first, under everything.
        // In a small picture they would only be noise: the flower itself is larger there.
        if (!small) repeat(leaves) { i -> rotate(turn + 25f + i * 360f / leaves, Offset.Zero) { tendril(r, curl, deep, pale) } }
        repeat(leaves) { i -> rotate(turn + 60f + i * 360f / leaves, Offset.Zero) { leaf(r * 0.34f, r * (0.86f + 0.1f * rnd.nextFloat()), r * 0.17f, curl * r * 0.16f, deep, pale) } }
        val w = r * 0.62f / petals * 3.1f
        when (kind) {
            // Notched like a wild rose; pointed; many narrow ones like a daisy; and a full one with a second ring.
            0 -> repeat(petals) { i -> rotate(turn + i * 360f / petals, Offset.Zero) { petal(r * 0.5f * f, w * f, deep, pale, ground, 0.8f) } }
            1 -> repeat(petals) { i -> rotate(turn + i * 360f / petals, Offset.Zero) { petal(r * 0.58f * f, w * 0.72f * f, deep, pale, ground, 1.3f) } }
            2 -> repeat(petals) { i -> rotate(turn + i * 360f / petals, Offset.Zero) { petal(r * 0.52f * f, w * 1.05f * f, pale, deep, ground, 1.03f) } }
            else -> { repeat(petals) { i -> rotate(turn + i * 360f / petals, Offset.Zero) { petal(r * 0.54f * f, w * f, pale, deep, ground) } }; repeat(petals) { i -> rotate(turn + (i + 0.5f) * 360f / petals, Offset.Zero) { petal(r * 0.34f * f, w * 0.7f * f, deep, pale, ground) } } }
        }
        // The heart: a light middle with a ring of dots.
        drawCircle(ground, r * 0.135f, Offset.Zero); drawCircle(deep, r * 0.135f, Offset.Zero, style = Stroke(r * 0.028f)); drawCircle(deep, r * 0.045f, Offset.Zero)
        repeat(8) { i -> val a = i * PI.toFloat() / 4; drawCircle(deep, r * 0.014f, Offset(cos(a) * r * 0.09f, sin(a) * r * 0.09f)) }
    }
}

/** One petal, loaded with paint at its root and running out towards the rim. */
/** [tip]: how far the middle of the rim reaches; under 1 it is notched, over 1 pointed. */
private fun DrawScope.petal(len: Float, w: Float, deep: Color, pale: Color, ground: Color, tip: Float = 0.88f) {
    val p = Path().apply { moveTo(0f, 0f); cubicTo(-w * 0.75f, -len * 0.35f, -w * 0.72f, -len * 0.98f, -w * 0.16f, -len); quadraticTo(0f, -len * tip, w * 0.16f, -len); cubicTo(w * 0.72f, -len * 0.98f, w * 0.75f, -len * 0.35f, 0f, 0f); close() }
    drawPath(p, Brush.radialGradient(0f to deep, 0.45f to deep, 1f to pale, center = Offset(0f, -len * 0.08f), radius = len * 1.02f))
    drawPath(p, ground, style = Stroke(len * 0.035f))
    val vein = Stroke(len * 0.028f, cap = StrokeCap.Round)
    listOf(-0.24f, 0f, 0.24f).forEach { x -> drawPath(Path().apply { moveTo(x * w * 0.4f, -len * 0.34f); quadraticTo(x * w * 1.1f, -len * 0.58f, x * w * 1.05f, -len * (0.84f - kotlin.math.abs(x) * 0.25f)) }, ground.copy(alpha = 0.75f), style = vein) }
}

/** A leaf in one stroke: thin, thick, thin. */
private fun DrawScope.leaf(from: Float, to: Float, w: Float, bend: Float, deep: Color, pale: Color) {
    val mid = (from + to) / 2
    drawPath(Path().apply { moveTo(0f, -from); quadraticTo(bend - w, -mid, bend, -to); quadraticTo(bend + w, -mid, 0f, -from); close() }, Brush.linearGradient(listOf(deep, pale), Offset(-w, -from), Offset(w + bend, -to)))
    drawPath(Path().apply { moveTo(0f, -from); quadraticTo(bend * 0.9f, -mid, bend, -to) }, deep, style = Stroke(w * 0.08f, cap = StrokeCap.Round))
}

private fun DrawScope.tendril(r: Float, dir: Float, deep: Color, pale: Color) {
    val s = Stroke(r * 0.022f, cap = StrokeCap.Round)
    drawPath(Path().apply {
        moveTo(0f, -r * 0.3f); cubicTo(dir * r * 0.05f, -r * 0.6f, dir * r * 0.32f, -r * 0.72f, dir * r * 0.34f, -r * 0.88f)
        cubicTo(dir * r * 0.35f, -r * 1.02f, dir * r * 0.16f, -r * 1.02f, dir * r * 0.17f, -r * 0.9f); quadraticTo(dir * r * 0.19f, -r * 0.83f, dir * r * 0.26f, -r * 0.88f)
    }, deep, style = s)
    drawCircle(pale, r * 0.032f, Offset(dir * r * 0.13f, -r * 0.72f)); drawCircle(deep, r * 0.024f, Offset(dir * r * 0.06f, -r * 0.78f)); drawCircle(pale, r * 0.02f, Offset(dir * r * 0.02f, -r * 0.86f))
}
