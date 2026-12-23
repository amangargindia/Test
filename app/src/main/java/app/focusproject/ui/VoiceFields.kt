package app.focusproject.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.text.style.TextOverflow
import app.focusproject.life.LifeLinks
import androidx.compose.ui.unit.dp
import app.focusproject.FocusApp
import app.focusproject.data.LifeItem
import app.focusproject.life.LifePeople
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import android.widget.Toast
import app.focusproject.notes.DictationState
import app.focusproject.notes.MicButton
import app.focusproject.notes.insertPhrase

/*
 * Every text box in the app comes from here: the Material text fields with a microphone added, so anything can be
 * dictated (Whisper on the phone, or Android's speech service, as set in Voice settings). Fields for numbers,
 * passwords and keys get no microphone; pass voice = false where a screen has its own.
 *
 * They also know the people in Life: type @ and names are offered under the box, and a name that belongs to someone is
 * drawn in colour, so it is plain that it tags them.
 */

private fun wantsVoice(voice: Boolean, enabled: Boolean, readOnly: Boolean, keyboard: KeyboardOptions, transform: VisualTransformation) =
    voice && enabled && !readOnly && transform == VisualTransformation.None &&
        keyboard.keyboardType !in setOf(KeyboardType.Number, KeyboardType.Decimal, KeyboardType.Phone, KeyboardType.Password,
            KeyboardType.NumberPassword, KeyboardType.Uri, KeyboardType.Email)

/** The microphone: costs nothing until tapped; the first tap starts listening at once. */
@Composable
fun FieldMic(onPhrase: (String) -> Unit) {
    var active by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val phrase by rememberUpdatedState(onPhrase)
    if (!active) IconButton(onClick = { active = true }) { Icon(Icons.Outlined.Mic, "Dictate") }
    else {
        val state = remember { DictationState() }
        MicButton(state, { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }, autoStart = true) { phrase(it) }
    }
}

@Composable
private fun withMic(show: Boolean, trailing: (@Composable () -> Unit)?, onPhrase: (String) -> Unit): (@Composable () -> Unit)? =
    if (!show) trailing else ({ Row(verticalAlignment = Alignment.CenterVertically) { FieldMic(onPhrase); trailing?.invoke() } })

/** What a text box needs to offer and colour @people. */
private class Mentions(val transform: VisualTransformation, val supporting: (@Composable () -> Unit)?)

@Composable
private fun mentions(value: TextFieldValue, active: Boolean, transform: VisualTransformation, supporting: (@Composable () -> Unit)?, onChange: (TextFieldValue) -> Unit): Mentions {
    if (!active || ('@' !in value.text && "](focus:" !in value.text)) return Mentions(transform, supporting)
    val app = LocalContext.current.applicationContext as? FocusApp ?: return Mentions(transform, supporting)
    val items by app.life.items.collectAsState()
    val people = remember(items) { LifePeople.people(items) }
    val colours = WritingLook(people, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
    val offer = mentionOffer(value, people, items, onChange) ?: return Mentions(colours, supporting)
    return Mentions(colours) { Column { offer(); supporting?.invoke() } }
}

/**
 * The names offered while "@..." is being typed: people first, then projects, habits, tasks and what is kept in Life,
 * which go in as links. Null when nothing is being typed after an @, or nothing fits.
 */
@Composable
fun mentionOffer(value: TextFieldValue, people: List<LifeItem>, items: List<LifeItem>, onChange: (TextFieldValue) -> Unit): (@Composable () -> Unit)? {
    val app = LocalContext.current.applicationContext as? FocusApp ?: return null
    // Tasks have long names, so an unknown name may go on over a space.
    val typing = if (value.selection.collapsed) LifePeople.typing(value.text, value.selection.end, people) ?: LifePeople.typingLong(value.text, value.selection.end) else null
    val q = typing?.query?.trim().orEmpty()
    val things by androidx.compose.runtime.produceState(emptyList<LifeLinks.Target>(), q, typing == null) { this.value = if (typing == null || q.isEmpty()) emptyList() else LifeLinks.find(app, q, items) }
    if (typing == null) return null
    val done = q.isNotBlank() && people.any { it.title.trim().equals(q, true) } && people.none { it.title.length > typing.query.length && it.title.startsWith(typing.query, true) }
    if (done) return null
    val found = LifePeople.suggest(typing, people)
    val fresh = q.takeIf { it.length >= 2 && ' ' !in it && people.none { p -> p.title.equals(it, true) } }
    if (found.isEmpty() && fresh == null && things.isEmpty()) return null
    fun pick(name: String) { val (t, c) = LifePeople.complete(value.text, typing, value.selection.end, name); onChange(TextFieldValue(t, TextRange(c))) }
    return {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            found.forEach { p -> SuggestionChip(onClick = { pick(p.title) }, label = { Text(p.title) }, icon = { Icon(Icons.Outlined.Person, null, Modifier.size(16.dp)) }) }
            things.forEach { t -> SuggestionChip(onClick = { onChange(putLink(value, typing, t)) }, label = { Text(t.name, Modifier.widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) }, icon = { Icon(linkIcon(t.kind), LifeLinks.KINDS[t.kind], Modifier.size(16.dp)) }) }
            fresh?.let { f ->
                val name = f.replaceFirstChar { it.uppercase() }
                SuggestionChip(onClick = { pick(name); app.appScope.launch { runCatching { app.life.personNamed(name) } } }, label = { Text("New person: $name") }, icon = { Icon(Icons.Outlined.PersonAdd, null, Modifier.size(16.dp)) })
            }
        }
    }
}

fun linkIcon(kind: String) = when (kind) {
    "task", "todo" -> Icons.Outlined.TaskAlt; "habit" -> Icons.Outlined.Repeat; "project" -> Icons.Outlined.Folder; "event" -> Icons.Outlined.Event; "book" -> Icons.Outlined.MenuBook
    "goal" -> Icons.Outlined.Flag; "tracker" -> Icons.Outlined.Timer; "list" -> Icons.Outlined.Checklist; "person" -> Icons.Outlined.Person; "note" -> Icons.Outlined.Description; "lifenote" -> Icons.Outlined.StickyNote2; "notebook" -> Icons.Outlined.Book; "day" -> Icons.Outlined.AutoStories; else -> Icons.Outlined.Bookmark
}

private fun wantsPeople(enabled: Boolean, readOnly: Boolean, keyboard: KeyboardOptions, transform: VisualTransformation) =
    enabled && !readOnly && transform == VisualTransformation.None && keyboard.keyboardType !in setOf(KeyboardType.Number, KeyboardType.Decimal,
        KeyboardType.Phone, KeyboardType.Password, KeyboardType.NumberPassword, KeyboardType.Uri, KeyboardType.Email)

/** Tells the sheet this box is in whether it still holds what it began with: a sheet that was written in asks before it goes. */
@Composable
internal fun notes(value: String): (String) -> Unit {
    val typed = LocalTyped.current ?: return {}
    val first = androidx.compose.runtime.saveable.rememberSaveable { value }
    val box = remember { Any().also { if (value != first) typed.note(it, true) } } // back with its window, with what was typed before
    return { typed.note(box, it != first) }
}

/** Keeps the cursor for a box whose value is a plain String, the way Material's own String version does. */
@Composable
private fun cursorFor(value: String, onValueChange: (String) -> Unit): Pair<TextFieldValue, (TextFieldValue) -> Unit> {
    var state by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // Text put in from outside (a template, dictation) leaves the cursor at its end.
    val shown = if (state.text == value) state else TextFieldValue(value, TextRange(value.length))
    val note = notes(value)
    return shown to { x -> val v = wholeLinks(shown, x); val changed = v.text != value; state = v; if (changed) { note(v.text); onValueChange(v.text) } }
}

@Composable
fun OutlinedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current, label: @Composable (() -> Unit)? = null, placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null, prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null, supportingText: @Composable (() -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default, singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1, interactionSource: MutableInteractionSource? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape, colors: TextFieldColors = OutlinedTextFieldDefaults.colors(), voice: Boolean = true,
) {
    val (field, onField) = cursorFor(value, onValueChange)
    val current by rememberUpdatedState(field)
    val change by rememberUpdatedState(onField)
    val m = mentions(field, wantsPeople(enabled, readOnly, keyboardOptions, visualTransformation), visualTransformation, supportingText, onField)
    androidx.compose.material3.OutlinedTextField(field, onField, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon) { p ->
            val (t, c) = insertPhrase(current.text, current.selection.end.coerceIn(0, current.text.length), p); change(TextFieldValue(t, TextRange(c)))
        },
        prefix, suffix, m.supporting, isError, m.transform, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
}

@Composable
fun OutlinedTextField(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current, label: @Composable (() -> Unit)? = null, placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null, prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null, supportingText: @Composable (() -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default, singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1, interactionSource: MutableInteractionSource? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape, colors: TextFieldColors = OutlinedTextFieldDefaults.colors(), voice: Boolean = true,
) {
    val current by rememberUpdatedState(value)
    val note = notes(value.text); val onField = { v: TextFieldValue -> note(v.text); onValueChange(v) }
    val change by rememberUpdatedState(onField)
    val m = mentions(value, wantsPeople(enabled, readOnly, keyboardOptions, visualTransformation), visualTransformation, supportingText, onField)
    androidx.compose.material3.OutlinedTextField(value, { onField(wholeLinks(value, it)) }, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon) { p ->
            val (t, c) = insertPhrase(current.text, current.selection.end.coerceIn(0, current.text.length), p); change(TextFieldValue(t, TextRange(c)))
        },
        prefix, suffix, m.supporting, isError, m.transform, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
}

@Composable
fun TextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current, label: @Composable (() -> Unit)? = null, placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null, prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null, supportingText: @Composable (() -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default, singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1, interactionSource: MutableInteractionSource? = null,
    shape: Shape = TextFieldDefaults.shape, colors: TextFieldColors = TextFieldDefaults.colors(), voice: Boolean = true,
) {
    val (field, onField) = cursorFor(value, onValueChange)
    val current by rememberUpdatedState(field)
    val change by rememberUpdatedState(onField)
    val m = mentions(field, wantsPeople(enabled, readOnly, keyboardOptions, visualTransformation), visualTransformation, supportingText, onField)
    androidx.compose.material3.TextField(field, onField, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon) { p ->
            val (t, c) = insertPhrase(current.text, current.selection.end.coerceIn(0, current.text.length), p); change(TextFieldValue(t, TextRange(c)))
        },
        prefix, suffix, m.supporting, isError, m.transform, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
}

@Composable
fun TextField(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current, label: @Composable (() -> Unit)? = null, placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null, prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null, supportingText: @Composable (() -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default, singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1, interactionSource: MutableInteractionSource? = null,
    shape: Shape = TextFieldDefaults.shape, colors: TextFieldColors = TextFieldDefaults.colors(), voice: Boolean = true,
) {
    val current by rememberUpdatedState(value)
    val note = notes(value.text); val onField = { v: TextFieldValue -> note(v.text); onValueChange(v) }
    val change by rememberUpdatedState(onField)
    val m = mentions(value, wantsPeople(enabled, readOnly, keyboardOptions, visualTransformation), visualTransformation, supportingText, onField)
    androidx.compose.material3.TextField(value, { onField(wholeLinks(value, it)) }, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon) { p ->
            val (t, c) = insertPhrase(current.text, current.selection.end.coerceIn(0, current.text.length), p); change(TextFieldValue(t, TextRange(c)))
        },
        prefix, suffix, m.supporting, isError, m.transform, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
}
