package app.focusproject.ui.life

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.focusproject.data.LifeItem
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeText
import app.focusproject.life.MoneyLook
import app.focusproject.life.MoneyMath
import app.focusproject.ui.grown

/*
 * What every Money page is built from. The colours mean one thing each: green is money coming in, plain ink is money
 * going out, red is only for trouble (over a budget, overdue), and a category's own colour is on its icon and its part
 * of a chart, never on words.
 */

/** True while amounts are hidden (the eye on the Money page), for looking at the app where others can see it. */
val LocalHideMoney = compositionLocalOf { false }

/** An amount for the screen: with the user's sign, or dots while amounts are hidden. */
@Composable fun cash(v: Double): String = if (LocalHideMoney.current) "\u2022\u2022\u2022\u2022" else LifeLogic.cash(v)

private val light @Composable get() = MaterialTheme.colorScheme.surface.luminance() > 0.5f
val moneyIn: Color @Composable get() = if (light) Color(0xFF087F5B) else Color(0xFF5CCB9A)
/** The two sides of money in a chart; told apart by colour-blind eyes too. */
val chartIn: Color @Composable get() = if (light) Color(0xFF00A37A) else Color(0xFF2FA866)
val chartOut: Color @Composable get() = if (light) Color(0xFFF47230) else Color(0xFFE76624)
val amber: Color @Composable get() = if (light) Color(0xFF9A6700) else Color(0xFFF0B72F)

val lookIcons: Map<String, ImageVector> = mapOf(
    "grocery" to Icons.Outlined.ShoppingBasket, "cafe" to Icons.Outlined.LocalCafe, "food" to Icons.Outlined.Restaurant, "fuel" to Icons.Outlined.LocalGasStation, "taxi" to Icons.Outlined.LocalTaxi, "train" to Icons.Outlined.Train, "bus" to Icons.Outlined.DirectionsBus,
    "car" to Icons.Outlined.DirectionsCar, "home" to Icons.Outlined.Home, "power" to Icons.Outlined.Bolt, "water" to Icons.Outlined.WaterDrop, "internet" to Icons.Outlined.Wifi, "phone" to Icons.Outlined.Smartphone, "bills" to Icons.Outlined.Receipt,
    "clothes" to Icons.Outlined.Checkroom, "devices" to Icons.Outlined.Devices, "household" to Icons.Outlined.Chair, "shopping" to Icons.Outlined.ShoppingBag, "medicine" to Icons.Outlined.Medication, "doctor" to Icons.Outlined.MedicalServices,
    "fitness" to Icons.Outlined.FitnessCenter, "health" to Icons.Outlined.FavoriteBorder, "books" to Icons.Outlined.MenuBook, "course" to Icons.Outlined.CastForEducation, "fees" to Icons.Outlined.HistoryEdu, "education" to Icons.Outlined.School,
    "games" to Icons.Outlined.SportsEsports, "subscriptions" to Icons.Outlined.Subscriptions, "music" to Icons.Outlined.MusicNote, "fun" to Icons.Outlined.Theaters, "ticket" to Icons.Outlined.Flight, "hotel" to Icons.Outlined.Hotel, "travel" to Icons.Outlined.Luggage,
    "gift" to Icons.Outlined.CardGiftcard, "donation" to Icons.Outlined.VolunteerActivism, "pets" to Icons.Outlined.Pets, "family" to Icons.Outlined.FamilyRestroom, "beauty" to Icons.Outlined.Spa, "repair" to Icons.Outlined.Build, "insurance" to Icons.Outlined.Shield,
    "tax" to Icons.Outlined.Gavel, "salary" to Icons.Outlined.Payments, "business" to Icons.Outlined.WorkOutline, "interest" to Icons.Outlined.TrendingUp, "refund" to Icons.Outlined.Replay, "loan" to Icons.Outlined.Handshake, "savings" to Icons.Outlined.Savings, "other" to Icons.Outlined.Category,
)

@Composable fun lookColor(i: Int): Color = if (i < 0) OTHER_COLOR else seriesColors()[i % 8]

fun walletIcon(w: LifeItem?): ImageVector = when (w?.let { MoneyLook.walletKind(it) }) { "BANK" -> Icons.Outlined.AccountBalance; "CARD" -> Icons.Outlined.CreditCard; "SAVINGS" -> Icons.Outlined.Savings; "UPI" -> Icons.Outlined.PhoneAndroid; null -> Icons.Outlined.AccountBalanceWallet; else -> Icons.Outlined.Payments }
@Composable fun walletColor(w: LifeItem?): Color = when (w?.let { MoneyLook.walletKind(it) }) { "BANK" -> lookColor(0); "CARD" -> lookColor(6); "SAVINGS" -> lookColor(1); "UPI" -> lookColor(4); null -> OTHER_COLOR; else -> lookColor(2) }

/** A category's icon on its own colour. */
@Composable
fun CatIcon(c: LifeItem?, cats: Map<String, LifeItem>, size: Int = 42) { val l = MoneyLook.of(c, cats); AreaDot(lookIcons[l.icon] ?: Icons.Outlined.Category, lookColor(l.color), size) }

/** The icon of a payment: its category's, or arrows between two wallets. */
@Composable
fun TxIcon(t: MoneyTx, cats: Map<String, LifeItem>, size: Int = 42) = when {
    t.kind == Tx.TRANSFER -> AreaDot(Icons.Outlined.SwapHoriz, OTHER_COLOR, size)
    t.debtId != null && t.categoryId == null -> AreaDot(Icons.Outlined.Handshake, lookColor(7), size)
    else -> CatIcon(cats[t.categoryId], cats, size)
}

/** A card of the Money pages: a heading, a way to the whole of it, and rows that reach the edges. */
@Composable
fun MoneyCard(title: String? = null, modifier: Modifier = Modifier, more: String = "See all", onMore: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(vertical = 12.dp)) {
            if (title != null) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp).height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (onMore != null) TextButton(onClick = onMore) { Text(more) }
            }
            content()
        }
    }
}
@Composable fun CardLine(start: Dp = 70.dp) = HorizontalDivider(Modifier.padding(start = start), thickness = 0.7.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

/** One line of a Money card: an icon, a name with a word under it, and an amount with a word under it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MoneyRow(title: String, sub: String = "", amount: String = "", under: String = "", ink: Color = Color.Unspecified, underInk: Color = Color.Unspecified, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onLong: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}, icon: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().then(if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLong) else Modifier).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        icon(); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (amount.isNotBlank()) Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
            Text(amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
            if (under.isNotBlank()) Text(under, style = MaterialTheme.typography.labelSmall, color = if (underInk == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else underInk, maxLines = 1)
        }
        trailing()
    }
}

/** A payment as a line: what it was for, in whose company, from which wallet. */
@Composable
fun TxRow(t: MoneyTx, cats: Map<String, LifeItem>, wallets: Map<String, LifeItem>, modifier: Modifier = Modifier, day: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val note = remember(t.note) { LifeText.plain(t.note).replace('\n', ' ').trim() }
    val c = cats[t.categoryId]
    val title = when { t.kind == Tx.TRANSFER -> "Transfer"; c != null -> c.title; t.debtId != null -> "Repayment"; else -> "Uncategorised" }
    val sub = listOfNotNull(if (day) LifeLogic.dayLabel(t.day) else null, note.takeIf { it.isNotBlank() }, t.person.takeIf { it.isNotBlank() && !note.contains(it, true) }?.let { "with $it" }, t.eventTag.takeIf { it.isNotBlank() }?.let { "#$it" }).joinToString("  \u00B7  ")
    val flag = when { t.waste -> "waste"; t.avoidable -> "avoidable"; t.excluded -> "not counted"; else -> "" }
    MoneyRow(title, sub, (if (t.kind == Tx.INCOME) "+" else "") + cash(t.amount),
        flag.ifBlank { if (t.kind == Tx.TRANSFER) "${wallets[t.walletId]?.title ?: "?"} to ${wallets[t.toWalletId]?.title ?: "?"}" else if (wallets.size > 1) wallets[t.walletId]?.title.orEmpty() else "" },
        ink = when (t.kind) { Tx.INCOME -> moneyIn; Tx.TRANSFER -> MaterialTheme.colorScheme.onSurfaceVariant; else -> MaterialTheme.colorScheme.onSurface }, underInk = if (t.waste || t.avoidable) amber else Color.Unspecified, modifier = modifier, onClick = onClick, onLong = onLong) { TxIcon(t, cats) }
}

/** What has been used of a budget. The small mark shows how far through the week or month today is: a bar behind it is on course. */
@Composable
fun BudgetBar(b: MoneyMath.BudgetState, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val color = when { b.used >= 1f -> MaterialTheme.colorScheme.error; b.used >= 0.85f || b.used > b.pace + 0.15f -> lookColor(3); else -> chartIn }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest; val mark = MaterialTheme.colorScheme.onSurface; val g = grown()
    Canvas(modifier.fillMaxWidth().height(height + 6.dp).semantics { contentDescription = "${(b.used * 100).toInt()} percent used, ${(b.pace * 100).toInt()} percent of the time gone" }) {
        val h = height.toPx(); val y = (size.height - h) / 2; val r = androidx.compose.ui.geometry.CornerRadius(h / 2)
        drawRoundRect(track, Offset(0f, y), Size(size.width, h), r)
        val w = size.width * b.used.coerceIn(0f, 1f) * g
        if (w > 0f) drawRoundRect(color, Offset(0f, y), Size(w.coerceAtLeast(h), h), r)
        if (b.pace < 1f) drawLine(mark, Offset(size.width * b.pace, 0f), Offset(size.width * b.pace, size.height), 2.dp.toPx(), StrokeCap.Round)
    }
}

/** Half a ring that fills up as a budget is used, with what is left in the middle. */
@Composable
fun BudgetArc(b: MoneyMath.BudgetState, modifier: Modifier = Modifier) {
    val color = when { b.used >= 1f -> MaterialTheme.colorScheme.error; b.used >= 0.85f || b.used > b.pace + 0.15f -> lookColor(3); else -> chartIn }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest; val g = grown()
    Box(modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.width(260.dp).height(140.dp)) {
            val s = 16.dp.toPx(); val d = size.width - s; val box = Size(d, d); val o = Offset(s / 2, s / 2)
            drawArc(track, 180f, 180f, false, o, box, style = Stroke(s, cap = StrokeCap.Round))
            if (b.used > 0f) drawArc(color, 180f, (180f * b.used.coerceIn(0.01f, 1f) * g), false, o, box, style = Stroke(s, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (b.left >= 0) "Left to spend" else "Over by", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(cash(Math.abs(b.left)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = if (b.left < 0) MaterialTheme.colorScheme.error else Color.Unspecified)
        }
    }
}

/** A part of a whole in a chart. */
data class Part(val id: String?, val name: String, val value: Double, val color: Color, val icon: ImageVector? = null)

/** Spending by main category as parts of a chart: the biggest [n] in their own colours, the rest together in grey. */
@Composable
fun categoryParts(rows: List<Triple<String, String?, Double>>, cats: Map<String, LifeItem>, n: Int = 5): List<Part> {
    val used = HashSet<Color>(); val palette = seriesColors()
    val sorted = rows.filter { it.third > 0 }.sortedByDescending { it.third }; val keep = if (sorted.size <= n + 1) sorted else sorted.take(n)
    val parts = keep.map { (name, id, v) ->
        val l = MoneyLook.of(cats[id], cats); var c = lookColor(l.color)
        // Two big parts must not share a colour: the smaller one takes one that is free.
        if (c in used && c != OTHER_COLOR) c = palette.firstOrNull { it !in used } ?: c
        used += c; Part(id, name, v, c, lookIcons[l.icon])
    }
    return if (keep.size == sorted.size) parts else parts + Part("", "Everything else", sorted.drop(n).sumOf { it.third }, OTHER_COLOR, Icons.Outlined.MoreHoriz)
}

/** A ring of parts with something in the middle. */
@Composable
fun Donut(parts: List<Part>, modifier: Modifier = Modifier, size: Dp = 168.dp, stroke: Dp = 22.dp, center: @Composable ColumnScope.() -> Unit) {
    val total = parts.sumOf { it.value }.takeIf { it > 0 } ?: return; val g = grown()
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx(); val box = Size(this.size.width - s, this.size.height - s); var at = -90f
            // 2 dp of surface between the parts, as an angle.
            val gap = if (parts.size > 1) Math.toDegrees(2.dp.toPx() / (box.width / 2.0)).toFloat() else 0f
            clipRect { parts.forEach { p -> val sweep = (p.value / total * 360 * g).toFloat(); drawArc(p.color, at + gap / 2, (sweep - gap).coerceAtLeast(0.8f), false, Offset(s / 2, s / 2), box, style = Stroke(s)); at += sweep } }
        }
        Column(Modifier.padding(stroke + 6.dp), horizontalAlignment = Alignment.CenterHorizontally, content = center)
    }
}

/** The parts of a chart as rows: icon, name, share, and a thin bar as long as its share. */
@Composable
fun PartRows(parts: List<Part>, onClick: ((Part) -> Unit)? = null) {
    val total = parts.sumOf { it.value }.takeIf { it > 0 } ?: return; val g = grown()
    parts.forEachIndexed { i, p ->
        if (i > 0) CardLine()
        Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(p) } else Modifier).padding(horizontal = 16.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AreaDot(p.icon ?: Icons.Outlined.Category, p.color, 36); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row { Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(cash(p.value), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
                    Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) { Box(Modifier.fillMaxWidth((p.value / total).toFloat() * g).fillMaxHeight().background(p.color, CircleShape)) }
                        Text("${Math.round(p.value / total * 100)}%", Modifier.width(42.dp), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * Two months laid over each other as they add up day by day, so it shows at a glance whether this one runs ahead.
 * Tap or slide along it to read a day.
 */
@Composable
fun TrendChart(now: List<Double>, before: List<Double>, names: Pair<String, String>, tint: Color, modifier: Modifier = Modifier, height: Dp = 132.dp, dayName: (Int) -> String) {
    val days = maxOf(now.size, before.size, 28); val top = maxOf(now.maxOrNull() ?: 0.0, before.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    var at by remember(now.size, before.size) { mutableStateOf<Int?>(null) }
    val g = grown(); val old = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f); val line = MaterialTheme.colorScheme.outlineVariant; val ground = MaterialTheme.colorScheme.surfaceContainerLow; val small = MaterialTheme.typography.labelSmall; val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        val i = at
        Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (i != null) Text("${dayName(i)}:  " + listOfNotNull(now.getOrNull(i)?.let { cash(it) }, before.getOrNull(i)?.let { "${cash(it)} ${names.second.lowercase()}" }).joinToString("  \u00B7  "), style = MaterialTheme.typography.labelMedium)
            else { Box(Modifier.size(14.dp, 3.dp).background(tint, CircleShape)); Text(names.first, style = small, color = soft); Spacer(Modifier.width(8.dp)); Box(Modifier.size(14.dp, 3.dp).background(old, CircleShape)); Text(names.second, style = small, color = soft); Spacer(Modifier.weight(1f)); Text(cash(top), style = small, color = soft) }
        }
        fun index(x: Float, w: Int) = Math.round(x / w * (days - 1)).coerceIn(0, days - 1)
        Canvas(Modifier.fillMaxWidth().height(height).padding(top = 6.dp).pointerInput(days) { detectTapGestures { o -> index(o.x, size.width).let { at = if (at == it) null else it } } }
            .pointerInput(days) { detectHorizontalDragGestures(onDragEnd = { at = null }, onDragCancel = { at = null }) { c, _ -> c.consume(); at = index(c.position.x, size.width) } }) {
            val pad = 6.dp.toPx(); val h = size.height - pad
            fun p(d: Int, v: Double) = Offset(size.width * d / (days - 1), pad + h - (h * v / top).toFloat())
            drawLine(line.copy(alpha = 0.6f), Offset(0f, pad + h / 2), Offset(size.width, pad + h / 2), 1f); drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            fun path(l: List<Double>) = Path().apply { l.forEachIndexed { d, v -> p(d, v).let { if (d == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            clipRect(right = size.width * g + pad) {
                if (before.size > 1) drawPath(path(before), old, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                if (now.size > 1) {
                    val fill = path(now).apply { lineTo(p(now.size - 1, 0.0).x, size.height); lineTo(0f, size.height); close() }
                    drawPath(fill, Brush.verticalGradient(listOf(tint.copy(alpha = 0.28f), tint.copy(alpha = 0.02f))))
                    drawPath(path(now), tint, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            i?.let { d -> p(d, 0.0).x.let { x -> drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()) }; before.getOrNull(d)?.let { drawCircle(ground, 5.dp.toPx(), p(d, it)); drawCircle(old, 3.dp.toPx(), p(d, it)) } }
            (i?.let { d -> now.getOrNull(d)?.let { d } } ?: now.lastIndex.takeIf { it >= 0 && g > 0.97f && i == null })?.let { d -> drawCircle(ground, 6.5.dp.toPx(), p(d, now[d])); drawCircle(tint, 4.5.dp.toPx(), p(d, now[d])) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) { listOf(0, 7, 14, 21, days - 1).forEach { Text("${it + 1}", style = small, color = soft) } }
    }
}

/** What came in and went out, month by month, side by side. Tap a month to open it. */
@Composable
fun InOutBars(rows: List<Triple<String, Double, Double>>, selected: Int? = null, height: Dp = 130.dp, onTap: (Int) -> Unit = {}) {
    val top = rows.maxOf { maxOf(it.second, it.third) }.coerceAtLeast(1.0); val g = grown(rows.size); val a = chartIn; val b = chartOut; val base = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val soft = MaterialTheme.colorScheme.onSurfaceVariant; val small = MaterialTheme.typography.labelSmall
        Box(Modifier.size(9.dp).background(a, CircleShape)); Text("In", style = small, color = soft); Spacer(Modifier.width(8.dp)); Box(Modifier.size(9.dp).background(b, CircleShape)); Text("Out", style = small, color = soft); Spacer(Modifier.weight(1f)); Text(cash(top), style = small, color = soft)
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) { rows.forEachIndexed { i, (n, x, y) ->
        Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (i == selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent).clickable { onTap(i) }.semantics { contentDescription = "$n: in ${LifeLogic.money(x)}, out ${LifeLogic.money(y)}" }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.fillMaxWidth().height(height)) {
                val w = (size.width * 0.28f).coerceAtMost(14.dp.toPx()); val mid = size.width / 2; val r = 4.dp.toPx()
                fun bar(left: Float, v: Double, c: Color) { val h = (size.height * v / top * g).toFloat(); if (h > 0f) drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(left, size.height - h, left + w, size.height, topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(minOf(r, h)), topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(minOf(r, h)))) }, c) }
                drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                bar(mid - w - 1.dp.toPx(), x, a); bar(mid + 1.dp.toPx(), y, b)
            }
            Text(n, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    } }
}
