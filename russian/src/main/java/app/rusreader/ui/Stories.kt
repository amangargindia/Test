package app.rusreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.rusreader.core.*
import kotlinx.coroutines.launch

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, lines: Int = 1, style: TextStyle = Letters.text, action: ImeAction = ImeAction.Default, keyboard: KeyboardOptions? = null, secret: Boolean = false, onDone: () -> Unit = {}) {
    val t = LocalTones.current
    OutlinedTextField(value, onChange, modifier.fillMaxWidth(), textStyle = style, placeholder = { T(label, color = t.soft, lines = 1) }, leadingIcon = icon?.let { { Icon(it, null, tint = t.soft) } },
        trailingIcon = if (value.isNotEmpty() && icon != null) ({ Round(Icons.Outlined.Close, "Clear") { onChange("") } }) else null, singleLine = lines == 1, minLines = lines, shape = RoundedCornerShape(16.dp),
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = keyboard ?: KeyboardOptions(imeAction = action), keyboardActions = KeyboardActions { defaultKeyboardAction(action); onDone() },
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = t.blue, unfocusedBorderColor = t.line, focusedContainerColor = t.sheet, unfocusedContainerColor = t.sheet, cursorColor = t.blue, focusedTextColor = t.ink, unfocusedTextColor = t.ink))
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun StoriesTab() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val core = rus.core
    val tick by rus.tick.collectAsState(); val shelf by rus.shelf.collectAsState(); val making by rus.making.collectAsState(); val locked by rus.locked.collectAsState()
    var show by rememberSaveable { mutableStateOf(Shelf.Show.ALL) }; var tag by rememberSaveable { mutableStateOf<String?>(null) }; var oldest by rememberSaveable { mutableStateOf(false) }; var query by rememberSaveable { mutableStateOf("") }
    var held by remember { mutableStateOf<String?>(null) }; var fetching by remember { mutableStateOf(false) }
    val tags = remember(tick, shelf) { Shelf.allTags(core, shelf.values) }
    val list = remember(tick, shelf, show, tag, oldest, query) { Shelf.list(core, shelf.values, show, tag, oldest, query) }
    val unread = remember(tick, shelf) { shelf.values.count { !Shelf.isDone(core, it) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("top") { Column(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Solid("Make a story", Modifier.weight(1f).fillMaxHeight(), Icons.Outlined.AutoAwesome, enabled = !locked) { rus.makeStory(); nav.go("making") }
                Quiet("Add a text", Modifier.weight(1f).fillMaxHeight(), Icons.Outlined.ContentPaste) { nav.go("addtext") }
            }
            making?.let { if (!it.quiet || it.over) MakingCard(it) }
            Field(query, { query = it }, "Find a story or tag", icon = Icons.Outlined.Search, action = ImeAction.Search)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Tab("All", show == Shelf.Show.ALL, shelf.size) { show = Shelf.Show.ALL }; Tab("Unread", show == Shelf.Show.UNREAD, unread) { show = Shelf.Show.UNREAD }; Tab("Read", show == Shelf.Show.READ, shelf.size - unread) { show = Shelf.Show.READ }
                tags.forEach { (n, c) -> Tab(n, tag == n, c) { tag = if (tag == n) null else n } }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T(many(list.size, "story", "stories"), Modifier.weight(1f), Letters.small, t.soft); Row(Modifier.clip(CircleShape).clickable { oldest = !oldest }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.SwapVert, null, Modifier.size(18.dp), tint = t.blue); Wide(5); T(if (oldest) "Oldest first" else "Newest first", style = Letters.small, color = t.blue) } }
        } }
        if (list.isEmpty()) item("none") { Empty(if (shelf.isEmpty()) "The shelf is empty" else "Nothing here", if (shelf.isEmpty()) "Make a story, or paste a Russian text you want to read." else "No story fits these choices.") }
        items(list, { it.id }) { i -> val done = Shelf.isDone(core, i); val own = Shelf.tags(core, i)
            Row(Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(t.sheet).combinedClickable(onLongClickLabel = "Tags and more", onLongClick = { held = i.id }) { nav.go("read/${i.id}") }.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(if (done) t.ground else t.wash), Alignment.Center) { Sprig(Modifier.size(46.dp), i.id.hashCode()) }
                Wide(14)
                Column(Modifier.weight(1f)) {
                    T(i.title, style = Letters.word.copy(fontSize = Letters.head.fontSize * 0.86f), color = if (done) t.soft else t.ink, lines = 2)
                    T(listOfNotNull(Days.short(i.created, rus.today()), "${i.words} words", if (i.id.startsWith(Story.OWN)) "your text" else null, if (done) "read" else if (i.pos > 0) "${(i.part * 100).toInt()}% read" else null).joinToString("  ·  "), style = Letters.small, color = t.soft)
                    if (own.isNotEmpty()) T(own.joinToString(", "), style = Letters.small, color = t.blue, lines = 1)
                    if (!done && i.pos > 0) { Gap(7); Line(i.part, height = 3.dp) }
                }
                Round(Icons.Outlined.MoreVert, "Tags and more for ${i.title}") { held = i.id }
            }
        }
        if (!locked) item("past") { Quiet(if (fetching) "Looking for earlier stories" else "Bring earlier stories from the cloud", Modifier.fillMaxWidth().padding(top = 6.dp), Icons.Outlined.History, !fetching) {
            fetching = true; rus.scope.launch { try { val n = rus.pastStories(); rus.tell(if (n == 0) "Nothing new: every earlier story is here." else many(n, "earlier story", "earlier stories") + " added.") } catch (e: Exception) { rus.tell(RrError.of(e).message) } finally { fetching = false } }
        } }
    }
    held?.let { id -> shelf[id]?.let { TagSheet(it) { held = null } } }
}

/** The tags of a story, and what else can be done with it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TagSheet(item: ShelfItem, onClose: () -> Unit) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val c = LocalContext.current; val core = rus.core; val scope = rememberCoroutineScope()
    val tick by rus.tick.collectAsState(); val shelf by rus.shelf.collectAsState(); val i = shelf[item.id] ?: return
    val mine = remember(tick, shelf) { Shelf.tags(core, i) }; val all = remember(tick, shelf) { (Shelf.allTags(core, shelf.values).map { it.first } + mine).distinct().sorted() }
    var text by remember { mutableStateOf("") }; var sure by remember { mutableStateOf(false) }
    fun add() { Core.cleanTag(text)?.let { rus.setTags(i.id, mine + it) }; text = "" }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = t.sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding().imePadding(), Arrangement.spacedBy(12.dp)) {
            T(i.title, style = Letters.head)
            if (all.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { g -> Tab(g, g in mine) { rus.setTags(i.id, if (g in mine) mine - g else mine + g) } } }
            Row(verticalAlignment = Alignment.CenterVertically) { Field(text, { text = it }, "New tag", Modifier.weight(1f), Icons.AutoMirrored.Outlined.Label, action = ImeAction.Done, onDone = ::add); if (text.isNotBlank()) { Wide(8); Solid("Add", onClick = ::add) } }
            if (nav.top?.startsWith("read/") != true) {
                Quiet("Cards from this story", Modifier.fillMaxWidth(), Icons.Outlined.Style) { scope.launch { rus.story(i.id)?.let { s -> val d = core.storyDeck(s).limited(rus); onClose(); if (d.isEmpty()) rus.tell("No new or learning words in this story.") else { rus.kept["sitting"] = Sitting(rus, "Cards from the story", d, s); nav.go("sitting") } } } }
                if (!Shelf.isDone(core, i)) Quiet("Mark as read", Modifier.fillMaxWidth(), Icons.Outlined.Check) { rus.finished(i.id); onClose() }
            }
            Quiet("Share the text", Modifier.fillMaxWidth(), Icons.Outlined.Share) { scope.launch { rus.story(i.id)?.let { s -> Out.share(c, s.title + "\n\n" + s.paragraphs.joinToString("\n") { p -> p.joinToString(" ") { s.sentences[it].ru } }, s.title) } } }
            if (i.id.startsWith(Story.OWN)) Quiet(if (sure) "Tap again to delete your text" else "Delete this text", Modifier.fillMaxWidth(), Icons.Outlined.DeleteOutline, color = t.red) { if (sure) { onClose(); if (nav.top == "read/${i.id}") nav.back(); rus.removeText(i.id) } else sure = true }
        }
    }
}

@Composable
fun AddTextPage() {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val c = LocalContext.current; val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf("") }; var text by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val words = remember(text) { Ru.tokenize(text).size }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopLine("Add a text", nav::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            T("Paste anything in Russian: an article, a song, a chapter. Every word can be tapped, as in a story. It stays on this phone, and has no translation or grammar notes.", color = t.soft)
            Field(title, { title = it }, "Title (or leave it empty)", action = ImeAction.Next)
            Field(text, { text = it }, "The text", lines = 10, style = Letters.word)
            if (text.isEmpty()) Quiet("Paste", icon = Icons.Outlined.ContentPaste) { c.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString()?.let { text = it } }
        }
        Solid(if (words == 0) "Read it" else "Read it: ${many(words, "word")}", Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding(), enabled = words > 0 && !busy) { busy = true; scope.launch { val id = rus.addText(title, text.take(400_000)); nav.swap("read/$id") } }
    }
}
