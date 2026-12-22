package app.focusproject.ui

import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.focusproject.data.LinkPreview
import app.focusproject.notes.LinkPreviews
import app.focusproject.notes.Markdown
import app.focusproject.notes.Attachments
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Fullscreen

/**
 * Renders Markdown. Checkboxes can be ticked in place ([onToggle] gets the source line),
 * [[note links]] call [onNoteLink], #tags call [onTag], and links get a preview card.
 */
@Composable
fun MarkdownView(
    text: String,
    modifier: Modifier = Modifier,
    previews: LinkPreviews? = null,
    onToggle: ((Int) -> Unit)? = null,
    onNoteLink: (String) -> Unit = {},
    onTag: (String) -> Unit = {},
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val blocks = remember(text) { Markdown.parse(text) }
    val scheme = MaterialTheme.colorScheme
    val people = if ('@' in text) rememberPeople() else emptyList()
    val openPerson = LocalOpenPerson.current
    val uri = LocalUriHandler.current
    val linkStyles = TextLinkStyles(SpanStyle(color = scheme.primary, textDecoration = TextDecoration.Underline))

    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val baseStyle = textStyle

    fun AnnotatedString.Builder.spans(spans: List<Markdown.Span>, inline: MutableMap<String, InlineTextContent>, style: TextStyle, maxPx: Int) {
        spans.forEach { s ->
            when (s) {
                is Markdown.Math -> {
                    val size = (if (style.fontSize.isSpecified) style.fontSize else baseStyle.fontSize.takeIf { it.isSpecified } ?: 16.sp)
                    val sizePx = with(density) { size.toPx() } * (if (s.display) 1.15f else 1.08f)
                    val color = (if (style.color.isSpecified) style.color else scheme.onSurface).toArgb()
                    // A formula wider than its line is drawn smaller to fit (down to about half size).
                    val d = MathRender.drawable(context, s.tex, sizePx, color, s.display)?.let { full ->
                        if (maxPx <= 0 || full.intrinsicWidth <= maxPx) full
                        else MathRender.drawable(context, s.tex, sizePx * (maxPx.toFloat() / full.intrinsicWidth).coerceAtLeast(0.55f), color, s.display)
                    }
                    if (d == null) withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = scheme.error)) { append(s.tex) }
                    else {
                        val id = "math${inline.size}"
                        appendInlineContent(id, s.tex)
                        inline[id] = InlineTextContent(Placeholder(with(density) { d.intrinsicWidth.toSp() }, with(density) { d.intrinsicHeight.toSp() },
                            PlaceholderVerticalAlign.TextCenter)) { MathImage(d) }
                    }
                }
                is Markdown.Plain -> if ('@' in s.text) appendMentions(s.text, people, scheme.primary, openPerson) else append(s.text)
                is Markdown.InlineCode -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = scheme.surfaceVariant)) { append(" ${s.text} ") }
                is Markdown.Styled -> withStyle(
                    when (s.style) {
                        Markdown.Style.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        Markdown.Style.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                        Markdown.Style.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                        Markdown.Style.HIGHLIGHT -> SpanStyle(background = scheme.tertiaryContainer, color = scheme.onTertiaryContainer)
                    }
                ) { spans(s.children, inline, style, maxPx) }
                is Markdown.Link -> withLink(LinkAnnotation.Clickable("url", linkStyles) {
                    if (s.url.startsWith(Attachments.SCHEME)) openAttachment(context, s.url, s.label) else runCatching { uri.openUri(s.url) }
                }) { append(s.label) }
                is Markdown.NoteLink -> withLink(LinkAnnotation.Clickable("note", TextLinkStyles(SpanStyle(color = scheme.tertiary, fontWeight = FontWeight.Medium)))
                    { onNoteLink(s.title) }) { append(s.title) }
                is Markdown.Tag -> withLink(LinkAnnotation.Clickable("tag", TextLinkStyles(SpanStyle(color = scheme.secondary, background = scheme.secondaryContainer)))
                    { onTag(s.name) }) { append("#${s.name}") }
            }
        }
    }
    var widthPx = 0
    fun rich(src: String, style: TextStyle = textStyle, maxPx: Int = widthPx): Rich {
        val inline = HashMap<String, InlineTextContent>()
        return Rich(buildAnnotatedString { spans(Markdown.inline(src), inline, style, maxPx) }, inline)
    }

    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    widthPx = constraints.maxWidth.takeIf { constraints.hasBoundedWidth } ?: 0
    Column {
        blocks.forEach { b ->
            when (b) {
                is Markdown.Heading -> {
                    val hs = when (b.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    RichText(rich(b.text, hs), hs, Modifier.padding(top = if (b.level <= 2) 12.dp else 8.dp, bottom = 4.dp))
                }
                is Markdown.Paragraph -> {
                    val page = htmlLink.matchEntire(b.text.trim())
                    if (page != null) HtmlPageCard(page.groupValues[1], page.groupValues[2])
                    else RichText(rich(b.text), textStyle, Modifier.padding(vertical = 2.dp))
                }
                is Markdown.MathBlock -> MathBlockView(b.tex, textStyle)
                is Markdown.Bullet -> Row(Modifier.padding(start = (b.indent * 16).dp, top = 2.dp, bottom = 2.dp)) {
                    Text(if (b.number != null) "${b.number}." else "•", style = textStyle, modifier = Modifier.width(24.dp))
                    RichText(rich(b.text), textStyle)
                }
                is Markdown.Check -> Row(Modifier.padding(start = (b.indent * 16).dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(b.checked, onCheckedChange = onToggle?.let { t -> { _: Boolean -> t(b.line) } }, modifier = Modifier.size(36.dp))
                    val cs = textStyle.copy(
                        textDecoration = if (b.checked) TextDecoration.LineThrough else null,
                        color = if (b.checked) scheme.onSurfaceVariant else textStyle.color)
                    RichText(rich(b.text, cs), cs)
                }
                is Markdown.Quote -> Row(Modifier.padding(vertical = 4.dp).height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(scheme.primary))
                    val qs = textStyle.copy(fontStyle = FontStyle.Italic, color = scheme.onSurfaceVariant)
                    RichText(rich(b.text, qs), qs, Modifier.padding(start = 12.dp))
                }
                is Markdown.Code -> Text(b.text, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(8.dp)).background(scheme.surfaceVariant)
                        .horizontalScroll(rememberScrollState()).padding(12.dp))
                is Markdown.Table -> Column(Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState())
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(6.dp))) {
                    val cols = maxOf(b.header.size, b.rows.maxOfOrNull { it.size } ?: 0)
                    // Each column as wide as its longest cell needs (within limits), so formulas are not cut off.
                    val all = listOf(b.header) + b.rows
                    val colWidths = fitColumns((0 until cols).map { c -> all.maxOf { cellWidth(it.getOrElse(c) { "" }) } },
                        (0 until cols).map { c -> all.maxOf { mathWidth(it.getOrElse(c) { "" }) } },
                        with(density) { widthPx.toDp().value.toInt() } - 2)
                    (listOf(b.header) + b.rows).forEachIndexed { r, row ->
                        Row(if (r == 0) Modifier.background(scheme.surfaceVariant) else Modifier) {
                            (0 until cols).forEach { c ->
                                val ts = if (r == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
                                val cw = colWidths[c]
                                RichText(rich(row.getOrElse(c) { "" }, ts, with(density) { (cw - 16).dp.roundToPx() }), ts, Modifier.width(cw.dp).padding(8.dp),
                                    textAlign = when (b.aligns.getOrNull(c)) { "center" -> androidx.compose.ui.text.style.TextAlign.Center
                                        "right" -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Start })
                            }
                        }
                        if (r < b.rows.size) HorizontalDivider(color = scheme.outlineVariant)
                    }
                }
                is Markdown.Rule -> HorizontalDivider(Modifier.padding(vertical = 12.dp))
                is Markdown.Image -> NoteImage(b.src, b.alt)
                is Markdown.Blank -> Box(Modifier.height(6.dp))
            }
            if (previews != null) {
                val src = when (b) { is Markdown.Paragraph -> b.text; is Markdown.Bullet -> b.text; is Markdown.Check -> b.text; else -> null }
                src?.let { Markdown.urls(it) }?.take(3)?.forEach { LinkPreviewCard(it, previews) }
            }
        }
    }
    }
}

/** A rough width in dp for a table cell: words by their length, formulas by their LaTeX without commands. */
internal fun cellWidth(cell: String): Int {
    val words = Markdown.plainText(cell.replace(Regex("""\$\$?[^$]*\$\$?"""), "")).length
    return (words * 8 + 24 + mathWidth(cell)).coerceIn(80, 280)
}

/** The width in dp the formulas of a cell need; formulas do not wrap, so a column never gets narrower. */
internal fun mathWidth(cell: String): Int = Markdown.inline(cell).filterIsInstance<Markdown.Math>()
    .sumOf { m -> m.tex.replace(Regex("""\\[a-zA-Z]+"""), "x").replace(Regex("[{}\\s]"), "").length * 10 + 24 }

/**
 * Column widths that fit [available] dp when they can: wordy columns give up room (they wrap, down to
 * 90 dp) while columns with formulas keep what their formulas need. When it cannot fit, the table scrolls.
 */
internal fun fitColumns(wanted: List<Int>, mathNeed: List<Int>, available: Int): List<Int> {
    if (available <= 0 || wanted.sum() <= available) return wanted
    val floor = wanted.indices.map { maxOf(minOf(wanted[it], 90), mathNeed[it] + 16) }
    val spare = available - floor.sum()
    if (spare <= 0) return floor
    val extra = wanted.indices.sumOf { wanted[it] - floor[it] }.coerceAtLeast(1)
    return wanted.indices.map { floor[it] + (wanted[it] - floor[it]) * spare / extra }
}

/** Formatted text with its formulas. */
class Rich(val text: AnnotatedString, val inline: Map<String, InlineTextContent>)

@Composable
private fun RichText(r: Rich, style: TextStyle, modifier: Modifier = Modifier, textAlign: androidx.compose.ui.text.style.TextAlign? = null) {
    Text(r.text, modifier, style = style, inlineContent = r.inline, textAlign = textAlign)
}

/** A paragraph that is only a link to a file attached to the note. */
private val htmlLink = Regex("""\[([^\]]*)]\((att:[^)\s]+\.[A-Za-z0-9]+)\)""")

/** Opens a file attached to a note: HTML pages run in the app's viewer, other files in an app that can open them. */
fun openAttachment(context: android.content.Context, src: String, title: String?, fullscreen: Boolean = false): Boolean {
    val name = src.removePrefix(Attachments.SCHEME).substringAfterLast('/')
    if (HtmlViewerActivity.isHtml(name)) return HtmlViewerActivity.open(context, "attachments/$name", title, fullscreen)
    return runCatching {
        val f = Attachments.file(context, src) ?: return false
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", f)
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        val view = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(android.content.Intent.createChooser(view, title).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}

/**
 * A card for a file attached to a note. An HTML page runs in the app (tap, or the full-screen button);
 * other files open in an app that can show them.
 */
@Composable
fun HtmlPageCard(label: String, src: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val page = HtmlViewerActivity.isHtml(src)
    val ext = src.substringAfterLast('.', "").uppercase()
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable {
        if (!openAttachment(context, src, label)) android.widget.Toast.makeText(context, "No app here can open it", android.widget.Toast.LENGTH_SHORT).show()
    }) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(when {
                page -> androidx.compose.material.icons.Icons.Outlined.Code
                ext == "PDF" -> androidx.compose.material.icons.Icons.Outlined.PictureAsPdf
                else -> androidx.compose.material.icons.Icons.AutoMirrored.Outlined.InsertDriveFile
            }, null, tint = MaterialTheme.colorScheme.primary)
            HGap(12)
            Column(Modifier.weight(1f)) {
                Text(label.ifBlank { if (page) "HTML page" else "File" }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (page) "HTML page, runs in the app. Tap to open" else "$ext file", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (page) androidx.compose.material3.IconButton(onClick = { openAttachment(context, src, label, fullscreen = true) }) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Fullscreen, "Open full screen")
            } else HGap(12)
        }
        // The page itself, running, so it can be seen without opening it.
        if (page) HtmlPreview("attachments/" + src.removePrefix(Attachments.SCHEME).substringAfterLast('/'),
            onOpen = { openAttachment(context, src, label) }, Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
    }
}

@Composable
fun LinkPreviewCard(url: String, previews: LinkPreviews) {
    val uri = LocalUriHandler.current
    val preview by produceState<LinkPreview?>(null, url) { value = previews.preview(url) }
    val p = preview ?: return
    val image by produceState<android.graphics.Bitmap?>(null, p.imageUrl) { value = p.imageUrl?.let { previews.image(it) } }
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { runCatching { uri.openUri(url) } }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            image?.let {
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)))
                HGap(12)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Link, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    HGap(4)
                    Text(p.siteName ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                p.title?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                p.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(max = 600.dp)) }
            }
        }
    }
}

/** A picture stored with the note (see [app.focusproject.notes.Attachments]); tap to see it full screen. */
@Composable
fun NoteImage(src: String, alt: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var bitmap by androidx.compose.runtime.remember(src) { androidx.compose.runtime.mutableStateOf<android.graphics.Bitmap?>(null) }
    var full by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(src) {
        bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.focusproject.notes.Attachments.load(context, src) }
    }
    val b = bitmap
    if (b == null) {
        Text(if (src.startsWith(app.focusproject.notes.Attachments.SCHEME)) "Picture: ${alt.ifBlank { "loading" }}" else "Picture: $src",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
        return
    }
    androidx.compose.foundation.Image(b.asImageBitmap(), alt.ifBlank { "Picture" },
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { full = true },
        contentScale = androidx.compose.ui.layout.ContentScale.FillWidth)
    if (full) androidx.compose.ui.window.Dialog(onDismissRequest = { full = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).clickable { full = false }, contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(b.asImageBitmap(), alt.ifBlank { "Picture" }, Modifier.fillMaxWidth(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        }
    }
}
