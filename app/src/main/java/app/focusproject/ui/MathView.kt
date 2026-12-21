package app.focusproject.ui

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.sp
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable

/** LaTeX maths drawn on the phone (no web view, works offline). */
object MathRender {
    @Volatile private var ready = false
    private val cache = LruCache<String, JLatexMathDrawable>(300)
    private val failed = LruCache<String, Boolean>(100)

    /** Loads the maths fonts; cheap after the first time. Safe to call from any thread. */
    fun init(context: Context) {
        if (ready) return
        synchronized(this) { if (!ready) { JLatexMathAndroid.init(context.applicationContext); ready = true } }
    }

    /** The formula drawn at [sizePx] in [color], or null when the LaTeX cannot be read. */
    fun drawable(context: Context, tex: String, sizePx: Float, color: Int, display: Boolean): JLatexMathDrawable? {
        val key = "$display|$sizePx|$color|$tex"
        cache.get(key)?.let { return it }
        if (failed.get(key) != null) return null
        return runCatching {
            init(context)
            val src = if (display) "\\displaystyle $tex" else tex
            JLatexMathDrawable.builder(src).textSize(sizePx).color(color).padding(if (display) 4 else 1)
                .align(JLatexMathDrawable.ALIGN_LEFT).build()
                .also { it.setBounds(0, 0, it.intrinsicWidth, it.intrinsicHeight); cache.put(key, it) }
        }.onFailure { failed.put(key, true) }.getOrNull()
    }
}

/** Draws an already built formula at its own size. */
@Composable
fun MathImage(d: JLatexMathDrawable, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    Canvas(modifier.size(with(density) { d.intrinsicWidth.toDp() }, with(density) { d.intrinsicHeight.toDp() })) {
        drawIntoCanvas { d.draw(it.nativeCanvas) }
    }
}

/** A display formula on its own line, scrolling sideways when it is wider than the screen. */
@Composable
fun MathBlockView(tex: String, style: TextStyle) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val color = (if (style.color.isSpecified) style.color else MaterialTheme.colorScheme.onSurface).toArgb()
    val sizePx = with(density) { (if (style.fontSize.isSpecified) style.fontSize else 16.sp).toPx() } * 1.15f
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        val maxPx = constraints.maxWidth
        // Wider than the screen: drawn smaller to fit (down to 60 per cent), then it scrolls sideways.
        val d = remember(tex, sizePx, color, maxPx) {
            MathRender.drawable(context, tex, sizePx, color, display = true)?.let { full ->
                if (full.intrinsicWidth <= maxPx) full
                else MathRender.drawable(context, tex, sizePx * (maxPx.toFloat() / full.intrinsicWidth).coerceAtLeast(0.6f), color, display = true)
            }
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            if (d != null) MathImage(d) else MathError(tex)
        }
    }
}

/** LaTeX that could not be read is shown as written, so nothing is lost. */
@Composable
fun MathError(tex: String) {
    Text(tex, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.error))
}
