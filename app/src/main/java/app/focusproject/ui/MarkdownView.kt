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
    val uri = LocalUriHandler.current
    val linkStyles = TextLinkStyles(SpanStyle(color = scheme.primary, textDecoration = TextDecoration.Underline))

    fun AnnotatedString.Builder.spans(spans: List<Markdown.Span>) {
        spans.forEach { s ->
            when (s) {
                is Markdown.Plain -> append(s.text)
                is Markdown.InlineCode -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = scheme.surfaceVariant)) { append(" ${s.text} ") }
                is Markdown.Styled -> withStyle(
                    when (s.style) {
                        Markdown.Style.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        Markdown.Style.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                        Markdown.Style.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                        Markdown.Style.HIGHLIGHT -> SpanStyle(background = scheme.tertiaryContainer, color = scheme.onTertiaryContainer)
                    }
                ) { spans(s.children) }
                is Markdown.Link -> withLink(LinkAnnotation.Clickable("url", linkStyles) { runCatching { uri.openUri(s.url) } }) { append(s.label) }
                is Markdown.NoteLink -> withLink(LinkAnnotation.Clickable("note", TextLinkStyles(SpanStyle(color = scheme.tertiary, fontWeight = FontWeight.Medium)))
                    { onNoteLink(s.title) }) { append(s.title) }
                is Markdown.Tag -> withLink(LinkAnnotation.Clickable("tag", TextLinkStyles(SpanStyle(color = scheme.secondary, background = scheme.secondaryContainer)))
                    { onTag(s.name) }) { append("#${s.name}") }
            }
        }
    }
    fun rich(src: String) = buildAnnotatedString { spans(Markdown.inline(src)) }

    Column(modifier) {
        blocks.forEach { b ->
            when (b) {
                is Markdown.Heading -> Text(rich(b.text), style = when (b.level) {
                    1 -> MaterialTheme.typography.headlineSmall
                    2 -> MaterialTheme.typography.titleLarge
                    3 -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.titleSmall
                }, modifier = Modifier.padding(top = if (b.level <= 2) 12.dp else 8.dp, bottom = 4.dp))
                is Markdown.Paragraph -> Text(rich(b.text), style = textStyle, modifier = Modifier.padding(vertical = 2.dp))
                is Markdown.Bullet -> Row(Modifier.padding(start = (b.indent * 16).dp, top = 2.dp, bottom = 2.dp)) {
                    Text(if (b.number != null) "${b.number}." else "•", style = textStyle, modifier = Modifier.width(24.dp))
                    Text(rich(b.text), style = textStyle)
                }
                is Markdown.Check -> Row(Modifier.padding(start = (b.indent * 16).dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(b.checked, onCheckedChange = onToggle?.let { t -> { _: Boolean -> t(b.line) } }, modifier = Modifier.size(36.dp))
                    Text(rich(b.text), style = textStyle.copy(
                        textDecoration = if (b.checked) TextDecoration.LineThrough else null,
                        color = if (b.checked) scheme.onSurfaceVariant else textStyle.color))
                }
                is Markdown.Quote -> Row(Modifier.padding(vertical = 4.dp).height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(scheme.primary))
                    Text(rich(b.text), style = textStyle.copy(fontStyle = FontStyle.Italic, color = scheme.onSurfaceVariant), modifier = Modifier.padding(start = 12.dp))
                }
                is Markdown.Code -> Text(b.text, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(8.dp)).background(scheme.surfaceVariant)
                        .horizontalScroll(rememberScrollState()).padding(12.dp))
                is Markdown.Table -> Column(Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState())
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(6.dp))) {
                    val cols = maxOf(b.header.size, b.rows.maxOfOrNull { it.size } ?: 0)
                    (listOf(b.header) + b.rows).forEachIndexed { r, row ->
                        Row(if (r == 0) Modifier.background(scheme.surfaceVariant) else Modifier) {
                            (0 until cols).forEach { c ->
                                Text(rich(row.getOrElse(c) { "" }), style = if (r == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                                    textAlign = when (b.aligns.getOrNull(c)) { "center" -> androidx.compose.ui.text.style.TextAlign.Center
                                        "right" -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Start },
                                    modifier = Modifier.width(140.dp).padding(8.dp))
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
