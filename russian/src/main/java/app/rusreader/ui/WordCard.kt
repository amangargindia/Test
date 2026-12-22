package app.rusreader.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.rusreader.core.*

/** Hands a word or sentence to another app, when you ask for it. */
object Out {
    fun dictionary(c: Context, word: String) = open(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://en.wiktionary.org/wiki/" + Uri.encode(word) + "#Russian")))
    fun translate(c: Context, text: String) {
        val i = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        open(c, Intent.createChooser(i, "Translate with"))
    }
    fun copy(c: Context, text: String) = c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Russian", text))
    fun share(c: Context, text: String, title: String) = open(c, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, title), title))
    private fun open(c: Context, i: Intent) { runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/** The card of a tapped word. [onOther]: the word was read as another dictionary word. */
@Composable
fun WordCard(story: Story, p: Picked, tick: Long, onOther: (String) -> Unit, onClose: () -> Unit) {
    val rus = LocalRus.current; val nav = LocalNav.current; val t = LocalTones.current; val c = LocalContext.current; val core = rus.core; val look = rus.look
    look.changes.collectAsState().value
    val s = remember(tick, p) { core.status(p.lemma, story, p.form) }; val sen = story.sentences[p.sentence]; val row = core.row(p.lemma)
    val meaning = remember(tick, p) { core.meaning(p.lemma, story) }
    val tok = story.tokens[p.n]
    val notes = remember(p) { sen.notes.filter { n -> Practice.place(sen, n)?.let { it.first < tok.end && it.last >= tok.start } == true } }
    val others = remember(tick, p) { core.readings(story, p.form).filter { it != p.lemma } }
    var more by remember(p.n) { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp).let { if (p.top) it else it.navigationBarsPadding() }.widthIn(max = 620.dp).fillMaxWidth().shadow(18.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(t.sheet).border(1.dp, t.line, RoundedCornerShape(24.dp))
        .pointerInput(Unit) { detectTapGestures {} }.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).animateContentSize(tween(ms(160))).padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(row?.word ?: p.lemma, style = Letters.title, lines = 2)
                if (Ru.norm(p.form) != p.lemma) T("here: ${p.form}", style = Letters.small, color = t.soft)
            }
            Round(Icons.AutoMirrored.Outlined.VolumeUp, "Say it") { rus.voice.say(p.form) }
            Round(Icons.Outlined.Close, "Close", onClick = onClose)
        }
        T(meaning.ifEmpty { if (core.isName(story, p.form)) "A name" else "No meaning in the word list" }, Modifier.padding(end = 10.dp), color = if (meaning.isEmpty()) t.soft else t.ink)
        Gap(12)
        Choice(Status.entries.map { it to it.label }, s, Modifier.padding(end = 10.dp), { it.fill }) { to -> rus.change { setStatus(p.lemma, to, story, p.form) } }
        if (s == Status.LEARNING) T(if (core.raw(p.lemma) == Status.QUEUED) "Waiting for a learning place: all ${core.int("learningCap")} are taken." else core.card(p.lemma).let { k -> "${k.reps} of ${core.needed} days recalled" + (if (k.next.isNotEmpty()) ", next card ${Days.relative(k.next, rus.today())}" else "") }, Modifier.padding(top = 8.dp), Letters.small, t.soft)
        if (look.translate && sen.en.isNotEmpty()) T(sen.en, Modifier.padding(top = 12.dp, end = 10.dp), color = t.ink)
        notes.forEach { n -> Row(Modifier.padding(top = 10.dp, end = 10.dp)) { Box(Modifier.width(3.dp).height(20.dp).clip(CircleShape).background(t.blue)); Wide(10)
            Column { T(n.phrases.joinToString(" · "), style = Letters.word.copy(fontSize = Letters.text.fontSize)); T(n.text, style = Letters.small, color = t.soft)
                Topic.all.firstOrNull { it.fits(n) }?.let { tp -> T("Lesson: ${tp.title}", Modifier.clip(CircleShape).clickable(role = Role.Button) { nav.go("topic/${tp.id}") }.padding(vertical = 6.dp), Letters.small.copy(fontWeight = FontWeight.Bold), t.blue) } } } }
        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            if (sen.en.isNotEmpty()) Pill(if (look.translate) "Hide translation" else "Translation", look.translate) { look.translate = !look.translate }
            else Pill("Translate") { Out.translate(c, sen.ru) }
            if (others.isNotEmpty()) Pill("Not this word", more) { more = !more }
            Pill("Word page") { nav.go("word/${p.lemma}") }
            Pill("Dictionary") { Out.dictionary(c, row?.word ?: p.lemma) }
            Pill("Say the sentence") { rus.voice.say(sen.ru) }
            Pill("Copy") { Out.copy(c, sen.ru); rus.tell("The sentence is copied.") }
        }
        if (more) others.forEach { o -> Row(Modifier.fillMaxWidth().padding(end = 10.dp).clip(RoundedCornerShape(12.dp)).clickable { rus.change { setFix(p.form, o) }; more = false; onOther(o) }.padding(vertical = 10.dp, horizontal = 4.dp)) { T(core.row(o)?.word ?: o, style = Letters.word); Wide(10); T(core.meaning(o, story), Modifier.weight(1f).align(Alignment.CenterVertically), Letters.small, t.soft, 2) } }
    }
}

@Composable
fun Pill(text: String, on: Boolean = false, onClick: () -> Unit) {
    val t = LocalTones.current
    Box(Modifier.heightIn(min = 42.dp).clip(CircleShape).background(if (on) t.blue else t.wash).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp), Alignment.Center) { T(text, style = Letters.small.copy(fontWeight = FontWeight.Bold), color = if (on) t.onBlue else if (t.dark) t.blue else t.ink, lines = 1) }
}

/** [text] with the part [at] made bold in [color]. */
@Composable
fun marked(text: String, at: IntRange?, color: androidx.compose.ui.graphics.Color = LocalTones.current.blue) = buildAnnotatedString {
    if (at == null || at.isEmpty() || at.last >= text.length) append(text) else { append(text.substring(0, at.first)); withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(text.substring(at)) }; append(text.substring(at.last + 1)) }
}
