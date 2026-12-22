package app.focusproject.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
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
 */

private fun wantsVoice(voice: Boolean, enabled: Boolean, readOnly: Boolean, keyboard: KeyboardOptions, transform: VisualTransformation) =
    voice && enabled && !readOnly && transform == VisualTransformation.None &&
        keyboard.keyboardType !in setOf(KeyboardType.Number, KeyboardType.Decimal, KeyboardType.Phone, KeyboardType.Password,
            KeyboardType.NumberPassword, KeyboardType.Uri, KeyboardType.Email)

/** The microphone: costs nothing until tapped; the first tap starts listening at once. */
@Composable
private fun FieldMic(onPhrase: (String) -> Unit) {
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
private fun withMic(show: Boolean, trailing: (@Composable () -> Unit)?, value: TextFieldValue, onPick: (TextFieldValue) -> Unit, onPhrase: (String) -> Unit): (@Composable () -> Unit)? =
    if (!show) trailing else ({ Row(verticalAlignment = Alignment.CenterVertically) {
        // Typing @ in any text box offers the people you know.
        MentionPopup(value.text, value.selection.end) { t, c -> onPick(TextFieldValue(t, TextRange(c))) }
        FieldMic(onPhrase); trailing?.invoke()
    } })

/** Keeps the cursor for a text box whose text is a plain string, so a name or a phrase can be put in where it stands. */
@Composable
private fun rememberField(value: String, onValueChange: (String) -> Unit): Pair<TextFieldValue, (TextFieldValue) -> Unit> {
    var held by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val shown = if (held.text == value) held else held.copy(text = value, selection = TextRange(held.selection.start.coerceAtMost(value.length), held.selection.end.coerceAtMost(value.length)), composition = null)
    return shown to { v -> held = v; if (v.text != current) change(v.text) }
}

private fun withPhrase(v: TextFieldValue, p: String): TextFieldValue = insertPhrase(v.text, v.selection.end.coerceIn(0, v.text.length), p).let { (t, c) -> TextFieldValue(t, TextRange(c)) }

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
    val (field, change) = rememberField(value, onValueChange)
    val now by rememberUpdatedState(field)
    androidx.compose.material3.OutlinedTextField(field, change, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon, field, change) { p -> change(withPhrase(now, p)) },
        prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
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
    val change by rememberUpdatedState(onValueChange)
    androidx.compose.material3.OutlinedTextField(value, onValueChange, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon, value, { change(it) }) { p -> change(withPhrase(current, p)) },
        prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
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
    val (field, change) = rememberField(value, onValueChange)
    val now by rememberUpdatedState(field)
    androidx.compose.material3.TextField(field, change, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon, field, change) { p -> change(withPhrase(now, p)) },
        prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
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
    val change by rememberUpdatedState(onValueChange)
    androidx.compose.material3.TextField(value, onValueChange, modifier, enabled, readOnly, textStyle, label, placeholder, leadingIcon,
        withMic(wantsVoice(voice, enabled, readOnly, keyboardOptions, visualTransformation), trailingIcon, value, { change(it) }) { p -> change(withPhrase(current, p)) },
        prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, interactionSource, shape, colors)
}
