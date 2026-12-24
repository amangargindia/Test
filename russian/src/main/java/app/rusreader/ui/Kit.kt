package app.rusreader.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rusreader.R
import app.rusreader.core.Status

/*
 * The look of the Russian project: blue and white, after the painted porcelain of Gzhel. Cobalt on a white ground, one warm
 * colour (gold) for what is being learned. Letters by ParaType, who drew PT Sans and PT Serif for the languages of Russia,
 * and Oranienbaum for titles. Nothing here uses Focus's theme.
 */
class Tones(
    val ground: Color, val sheet: Color, val ink: Color, val soft: Color, val line: Color, val blue: Color, val wash: Color, val onBlue: Color,
    val gold: Color, val goldWash: Color, val red: Color, val redWash: Color, val green: Color, val greenWash: Color, val tile: Color, val dark: Boolean,
    /** Gold for filled shapes; [gold] is for letters. */
    val amber: Color = if (dark) gold else Color(0xFFDB8E08),
)

val Day = Tones(
    ground = Color(0xFFF4F7FC), sheet = Color(0xFFFFFFFF), ink = Color(0xFF0F1A3A), soft = Color(0xFF51608A), line = Color(0xFFD8E0F0), blue = Color(0xFF1D3FB0), wash = Color(0xFFE2E9FB), onBlue = Color.White,
    gold = Color(0xFF9A6206), goldWash = Color(0xFFFBEED2), red = Color(0xFFB4283A), redWash = Color(0xFFFCE6E7), green = Color(0xFF17714F), greenWash = Color(0xFFDDF3E9), tile = Color(0xFF1B3796), dark = false)
val Night = Tones(
    ground = Color(0xFF0A1022), sheet = Color(0xFF131B34), ink = Color(0xFFE6ECFB), soft = Color(0xFF9DABD2), line = Color(0xFF27335A), blue = Color(0xFF9DB4FF), wash = Color(0xFF1E2C5C), onBlue = Color(0xFF0A1022),
    gold = Color(0xFFF2BC5C), goldWash = Color(0xFF3B2D12), red = Color(0xFFFF9C9F), redWash = Color(0xFF47202A), green = Color(0xFF7ED9B2), greenWash = Color(0xFF153A30), tile = Color(0xFF1A2E78), dark = true)

val LocalTones = compositionLocalOf { Day }
/** How long movements last, from Focus's settings; 0 for none. */
val LocalPace = staticCompositionLocalOf { 0.5f }

object Letters {
    val sans = FontFamily(Font(R.font.rr_sans), Font(R.font.rr_sans_bold, FontWeight.Bold))
    val serif = FontFamily(Font(R.font.rr_serif), Font(R.font.rr_serif_bold, FontWeight.Bold), Font(R.font.rr_serif_italic, FontWeight.Normal, FontStyle.Italic))
    val display = FontFamily(Font(R.font.rr_display))

    val hero = TextStyle(fontFamily = display, fontSize = 34.sp, lineHeight = 38.sp, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
    val title = TextStyle(fontFamily = display, fontSize = 27.sp, lineHeight = 32.sp)
    val head = TextStyle(fontFamily = display, fontSize = 22.sp, lineHeight = 27.sp)
    val word = TextStyle(fontFamily = serif, fontSize = 19.sp, lineHeight = 25.sp)
    val text = TextStyle(fontFamily = sans, fontSize = 16.sp, lineHeight = 23.sp)
    val strong = text.copy(fontWeight = FontWeight.Bold)
    val small = TextStyle(fontFamily = sans, fontSize = 14.sp, lineHeight = 19.sp)
    val tiny = TextStyle(fontFamily = sans, fontSize = 12.5.sp, lineHeight = 16.sp)
}

@Composable
fun RusTheme(pace: Float = 0.5f, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val t = if (dark) Night else Day
    // Material's own parts (switches, menus, dialogs) in the same colours.
    val scheme = remember(dark) { (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = t.blue, onPrimary = t.onBlue, primaryContainer = t.wash, onPrimaryContainer = t.ink, secondary = t.blue, onSecondary = t.onBlue, secondaryContainer = t.wash, onSecondaryContainer = t.ink, tertiary = t.gold, onTertiary = t.sheet, tertiaryContainer = t.goldWash, onTertiaryContainer = t.ink, errorContainer = t.redWash, onErrorContainer = t.ink,
        background = t.ground, onBackground = t.ink, surface = t.ground, onSurface = t.ink, surfaceVariant = t.line, onSurfaceVariant = t.soft, outline = t.soft, outlineVariant = t.line, error = t.red,
        surfaceContainer = t.sheet, surfaceContainerLow = t.sheet, surfaceContainerLowest = t.sheet, surfaceContainerHigh = t.sheet, surfaceContainerHighest = t.line, inverseSurface = t.ink, inverseOnSurface = t.ground, inversePrimary = t.wash) }
    val type = remember { androidx.compose.material3.Typography().let { m -> m.copy(
        bodyLarge = m.bodyLarge.copy(fontFamily = Letters.sans), bodyMedium = m.bodyMedium.copy(fontFamily = Letters.sans), bodySmall = m.bodySmall.copy(fontFamily = Letters.sans), labelLarge = m.labelLarge.copy(fontFamily = Letters.sans, fontWeight = FontWeight.Bold, fontSize = 15.sp),
        labelMedium = m.labelMedium.copy(fontFamily = Letters.sans), labelSmall = m.labelSmall.copy(fontFamily = Letters.sans), titleMedium = m.titleMedium.copy(fontFamily = Letters.sans), titleLarge = Letters.head, headlineSmall = Letters.title) } }
    CompositionLocalProvider(LocalTones provides t, LocalPace provides pace) {
        MaterialTheme(scheme, typography = type) { CompositionLocalProvider(LocalContentColor provides t.ink) { content() } }
    }
}

val Status.ink: Color @Composable get() = LocalTones.current.let { t -> when (this) { Status.NEW -> t.blue; Status.LEARNING -> t.gold; Status.KNOWN -> t.green; Status.IGNORED -> t.soft } }
/** For filled shapes. */
val Status.fill: Color @Composable get() = if (this == Status.LEARNING) LocalTones.current.amber else ink
val Status.wash: Color @Composable get() = LocalTones.current.let { t -> when (this) { Status.NEW -> t.wash; Status.LEARNING -> t.goldWash; Status.KNOWN -> t.greenWash; Status.IGNORED -> t.line } }

/** Letters on a filled shape: white, or dark where white would be hard to read. */
fun over(fill: Color): Color = if (fill.luminance() > 0.3f) Color(0xFF14110A) else Color.White

@Composable fun Gap(h: Int) = Spacer(Modifier.height(h.dp))
@Composable fun Wide(w: Int) = Spacer(Modifier.width(w.dp))
@Composable fun ms(base: Int) = (LocalPace.current * 2 * base).toInt()
/** The same for places that are not composable themselves. */
@Composable fun msOf(): (Int) -> Int { val k = LocalPace.current; return { (k * 2 * it).toInt() } }

/** The words "1 story", "5 stories". */
fun many(n: Int, one: String, more: String = one + "s") = "$n ${if (n == 1) one else more}"

@Composable
fun T(text: String, modifier: Modifier = Modifier, style: TextStyle = Letters.text, color: Color = LocalTones.current.ink, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(text, modifier, color, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)

/** One line that gets smaller rather than breaking a word or losing its end: for labels in a narrow place. */
@Composable
fun Fit(text: String, modifier: Modifier = Modifier, style: TextStyle = Letters.text, color: Color = LocalTones.current.ink) =
    Text(text, modifier, color, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(style.fontSize * 0.5f, style.fontSize, 0.5.sp))

/** Gives a little under the finger. */
@Composable
fun Modifier.press(enabled: Boolean = true, label: String? = null, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val s = remember { MutableInteractionSource() }
    val down by s.collectIsPressedAsState()
    val k by animateFloatAsState(if (down && LocalPace.current > 0f) 0.97f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), label = "press")
    return graphicsLayer { scaleX = k; scaleY = k }.clickable(s, androidx.compose.material3.ripple(), enabled, label, role, onClick)
}

/** A white sheet on the porcelain ground. */
@Composable
fun Sheet(modifier: Modifier = Modifier, color: Color = LocalTones.current.sheet, pad: PaddingValues = PaddingValues(18.dp), onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTones.current; val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(color).border(1.dp, if (t.dark) t.line else t.line.copy(alpha = 0.7f), shape).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(pad), content = content)
}

@Composable
fun Head(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    T(text, Modifier.weight(1f).semantics { heading() }, Letters.head)
    if (action != null) T(action, Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 10.dp, vertical = 8.dp), Letters.small.copy(fontWeight = FontWeight.Bold), LocalTones.current.blue)
}

@Composable
fun Solid(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = LocalTones.current.blue, on: Color = over(color), onClick: () -> Unit) =
    Row(modifier.heightIn(min = 52.dp).graphicsLayer { alpha = if (enabled) 1f else 0.45f }.clip(RoundedCornerShape(16.dp)).background(color).press(enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = on); Wide(9) }
        T(text, style = Letters.strong, color = on, lines = 2, align = TextAlign.Center)
    }

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = LocalTones.current.blue, onClick: () -> Unit) =
    Row(modifier.heightIn(min = 52.dp).graphicsLayer { alpha = if (enabled) 1f else 0.45f }.clip(RoundedCornerShape(16.dp)).border(BorderStroke(1.5.dp, color.copy(alpha = 0.35f)), RoundedCornerShape(16.dp)).press(enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, Modifier.size(19.dp), tint = color); Wide(8) }
        T(text, style = Letters.strong.copy(fontSize = 15.sp), color = color, lines = 2, align = TextAlign.Center)
    }

@Composable
fun Tab(text: String, on: Boolean, count: Int? = null, onClick: () -> Unit) {
    val t = LocalTones.current
    val back by animateColorAsState(if (on) t.blue else t.sheet, tween(ms(180)), label = "tab")
    Row(Modifier.heightIn(min = 40.dp).clip(CircleShape).background(back).border(1.dp, if (on) Color.Transparent else t.line, CircleShape).clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        T(text, style = Letters.small.copy(fontWeight = FontWeight.Bold), color = if (on) t.onBlue else t.ink, lines = 1)
        if (count != null) { Wide(7); T("$count", style = Letters.tiny, color = if (on) t.onBlue.copy(alpha = 0.8f) else t.soft) }
    }
}

/** One of a few choices, side by side. */
@Composable
fun <V> Choice(options: List<Pair<V, String>>, value: V, modifier: Modifier = Modifier, ink: @Composable (V) -> Color = { LocalTones.current.blue }, onPick: (V) -> Unit) {
    val t = LocalTones.current
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (t.dark) t.ground else t.ground).border(1.dp, t.line, RoundedCornerShape(14.dp)).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        options.forEach { (v, label) ->
            val on = v == value; val c = ink(v)
            val back by animateColorAsState(if (on) c else Color.Transparent, tween(ms(180)), label = "choice")
            Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(11.dp)).background(back).clickable(role = Role.RadioButton) { onPick(v) }.semantics { selected = on }.padding(horizontal = 4.dp, vertical = 6.dp), Alignment.Center) {
                val style = Letters.small.copy(fontWeight = FontWeight.Bold); val color = if (on) over(c) else t.soft
                if (' ' in label) T(label, style = style, color = color, lines = 2, align = TextAlign.Center) else Fit(label, style = style, color = color)
            }
        }
    }
}

/** Days recalled of the days needed: ten small strokes for a word being learned. */
@Composable
fun Pips(have: Int, need: Int, modifier: Modifier = Modifier, color: Color = LocalTones.current.amber) {
    val off = LocalTones.current.line
    if (need > 12) { T("$have of $need", modifier, Letters.tiny, LocalTones.current.soft); return }
    Row(modifier.semantics { contentDescription = "$have of $need days recalled" }, Arrangement.spacedBy(3.dp)) { repeat(need) { i -> Box(Modifier.size(width = 7.dp, height = 12.dp).clip(RoundedCornerShape(3.dp)).background(if (i < have) color else off)) } }
}

@Composable
fun Ring(part: Float, size: Dp, color: Color = LocalTones.current.blue, width: Dp = 4.dp, content: @Composable () -> Unit = {}) {
    val p by animateFloatAsState(part, tween(ms(600), easing = FastOutSlowInEasing), label = "ring"); val off = LocalTones.current.line
    Box(Modifier.size(size), Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = width.toPx(); val s = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w); val o = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
            drawArc(off, 0f, 360f, false, o, s, style = Stroke(w)); if (p > 0f) drawArc(color, -90f, 360f * p, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
fun Line(part: Float, modifier: Modifier = Modifier, color: Color = LocalTones.current.blue, off: Color = LocalTones.current.line, height: Dp = 5.dp) {
    val p by animateFloatAsState(part.coerceIn(0f, 1f), tween(ms(500), easing = FastOutSlowInEasing), label = "line")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = size.height / 2
        drawLine(off, androidx.compose.ui.geometry.Offset(r, r), androidx.compose.ui.geometry.Offset(size.width - r, r), size.height, StrokeCap.Round)
        if (p > 0f) drawLine(color, androidx.compose.ui.geometry.Offset(r, r), androidx.compose.ui.geometry.Offset((size.width - r) * p + r * (1 - p), r), size.height, StrokeCap.Round)
    }
}

/** The bar of a page that is not one of the five main ones. */
@Composable
fun TopLine(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) =
    Row(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        T(title, Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, Letters.head, lines = 1)
        actions()
    }

/** What a page shows when there is nothing yet: a sprig, what it is for, and what to do. */
@Composable
fun Empty(title: String, body: String, modifier: Modifier = Modifier, button: String? = null, onButton: () -> Unit = {}) =
    Column(modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Sprig(Modifier.size(132.dp), seed = title.hashCode())
        Gap(10); T(title, style = Letters.title, align = TextAlign.Center); Gap(6)
        T(body, Modifier.widthIn(max = 420.dp), color = LocalTones.current.soft, align = TextAlign.Center)
        if (button != null) { Gap(18); Solid(button, onClick = onButton) }
    }

@Composable
fun Note(text: String, color: Color = LocalTones.current.gold, wash: Color = LocalTones.current.goldWash, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) =
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(wash).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        T(text, Modifier.weight(1f).padding(vertical = 8.dp), Letters.small, LocalTones.current.ink)
        if (action != null) T(action, Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 12.dp, vertical = 12.dp), Letters.small.copy(fontWeight = FontWeight.Bold), color)
    }
