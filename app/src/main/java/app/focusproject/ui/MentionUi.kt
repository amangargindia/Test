package app.focusproject.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import app.focusproject.FocusApp
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.life.Mentions
import app.focusproject.ui.life.Avatar
import kotlinx.coroutines.launch

/** Opens a person's page from wherever their name is tapped. */
val LocalOpenPerson = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Everyone in People. Costs nothing until asked for. */
@Composable
fun rememberPeople(): List<LifeItem> {
    val app = LocalContext.current.applicationContext as? FocusApp ?: return emptyList()
    val items by app.life.items.collectAsState()
    return remember(items) { items.filter { it.kind == LifeKind.PERSON } }
}

/** Adds [text] with the people named in it as tappable names in the accent colour. */
fun AnnotatedString.Builder.appendMentions(text: String, people: List<LifeItem>, color: Color, onOpen: (String) -> Unit) {
    var at = 0
    Mentions.find(text, people).forEach { h ->
        append(text.substring(at, h.start)); val name = "@" + h.name; val p = h.person
        if (p != null) withLink(LinkAnnotation.Clickable("person", TextLinkStyles(SpanStyle(color = color, fontWeight = FontWeight.SemiBold))) { onOpen(p.id) }) { append(name) }
        else withStyle(SpanStyle(color = color)) { append(name) }
        at = h.end
    }
    append(text.substring(at))
}

/** Plain text in which @Name is a person: coloured, and a tap opens their page. */
@Composable
fun MentionText(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = LocalContentColor.current, maxLines: Int = Int.MAX_VALUE) {
    if ('@' !in text) { Text(text, modifier, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis); return }
    val people = rememberPeople(); val open = LocalOpenPerson.current; val c = MaterialTheme.colorScheme.primary
    Text(remember(text, people, c) { buildAnnotatedString { appendMentions(text, people, c, open) } }, modifier, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** The people who match what is being typed after an @, in a row; the last one adds a new person. */
@Composable
fun MentionBar(text: String, cursor: Int, modifier: Modifier = Modifier, onPick: (String, Int) -> Unit) {
    val (_, q) = Mentions.typing(text, cursor) ?: return
    val people = rememberPeople()
    val hits = Mentions.suggest(q, people).take(12)
    val new = q.trim().takeIf { it.length >= 2 && people.none { p -> p.title.equals(it, true) } && ' ' !in it }
    if (hits.isEmpty() && new == null) return
    Row(modifier.horizontalScroll(rememberScrollState()).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        hits.forEach { p ->
            Row(Modifier.clip(CircleShape).clickable { Mentions.complete(text, cursor, p.title).let { (t, c) -> onPick(t, c) } }.padding(6.dp, 6.dp, 12.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.title, p.ref, 28.dp); Text(p.title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        val app = LocalContext.current.applicationContext as? FocusApp
        if (new != null) Row(Modifier.clip(CircleShape).clickable { app?.appScope?.launch { app.life.meet("@$new") }; Mentions.complete(text, cursor, new).let { (t, c) -> onPick(t, c) } }.padding(10.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.PersonAdd, null); Text("Add $new", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The same, floating above the text box it is placed in. It never takes the keyboard away. */
@Composable
fun MentionPopup(text: String, cursor: Int, onPick: (String, Int) -> Unit) {
    if (Mentions.typing(text, cursor) == null) return
    val place = remember { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
            val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
            val above = anchorBounds.top - popupContentSize.height - 24
            return IntOffset(x, if (above >= 0) above else anchorBounds.bottom + 24)
        }
    } }
    Popup(place) { Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) { MentionBar(text, cursor, Modifier.widthIn(max = 320.dp), onPick) } }
}
