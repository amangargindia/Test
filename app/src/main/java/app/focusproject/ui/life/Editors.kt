package app.focusproject.ui.life

import app.focusproject.data.Repository
import app.focusproject.data.MoneyTx
import app.focusproject.data.LifeItem
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Star
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focusproject.ui.FullPage
import app.focusproject.ui.Sheet
import app.focusproject.ui.TextField

/*
 * Where things are written. Something with a life of its own (an event, a payment, a person, a book, a password) has a
 * full-screen editor built for it on [Editor]; a quick note of one or two values comes up from the bottom as a
 * [FormDialog]. Neither can be lost by touching beside it: with changes made, leaving asks first.
 */

/*
 * What is open in an editor, and what has been typed in it so far (its fields are rememberSaveable), outlives the
 * window: Android may take the app out of memory while the camera or another app is in front, and builds it again from
 * this. The vault is the exception: its words are never written down anywhere but in the vault.
 */
private fun <T : Any> kept(of: kotlinx.serialization.KSerializer<T>) = androidx.compose.runtime.saveable.Saver<T?, String>({ v -> v?.let { Repository.json.encodeToString(of, it) } }, { runCatching { Repository.json.decodeFromString(of, it) }.getOrNull() })
private val item = kept(LifeItem.serializer())
private val payment = kept(MoneyTx.serializer())
@Composable internal fun rememberOpen(): MutableState<LifeItem?> = rememberSaveable(stateSaver = item) { mutableStateOf(null) }
@Composable internal fun rememberOpenTx(): MutableState<MoneyTx?> = rememberSaveable(stateSaver = payment) { mutableStateOf(null) }

/** A full-screen editor: a cross, a name, and Save. [state] is everything that can be changed in it; when it differs from how it began, leaving asks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Editor(title: String, onDismiss: () -> Unit, onSave: () -> Unit, canSave: Boolean = true, confirm: String = "Save", state: Any? = null, tint: Color = MaterialTheme.colorScheme.primary, ground: Color = MaterialTheme.colorScheme.surface,
           scroll: Boolean = true, actions: @Composable RowScope.() -> Unit = {}, bottom: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val first = rememberSaveable { state.hashCode() }
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (state.hashCode() != first) leaving = true else onDismiss() }
    FullPage(leave) {
        BackHandler { leave() }
        Scaffold(containerColor = ground, topBar = {
            TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = ground),
                navigationIcon = { IconButton(onClick = leave) { Icon(Icons.Outlined.Close, "Cancel") } },
                actions = { actions(); Button(onSave, Modifier.padding(end = 12.dp), enabled = canSave, colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = inkOn(tint)), contentPadding = PaddingValues(horizontal = 18.dp)) { Text(confirm) } })
        }, bottomBar = { Box(Modifier.imePadding()) { bottom() } }) { pad ->
            Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier), content = content)
        }
    }
    if (leaving) Sheet({ leaving = false }) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Leave without saving?", style = MaterialTheme.typography.titleLarge); Text("What you changed here will be lost.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = { leaving = false; onDismiss() }) { Text("Leave", color = MaterialTheme.colorScheme.error) }
                Button(onClick = { leaving = false }) { Text("Keep editing") }
            }
        }
    }
}

/** A short form in a sheet from the bottom. [onSave] runs when Save is tapped and the form can be saved. */
@Composable
fun FormDialog(title: String, canSave: Boolean = true, confirm: String = "Save", onDismiss: () -> Unit, extra: @Composable (() -> Unit)? = null, onSave: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Sheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(title, Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                extra?.invoke(); Spacer(Modifier.weight(1f)); TextButton(onClick = onDismiss) { Text("Cancel") }; Spacer(Modifier.width(6.dp)); Button(onClick = { onSave() }, enabled = canSave) { Text(confirm) }
            }
        }
    }
}

private val clear @Composable get() = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent, errorContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent)

/** Writing without a box around it, for titles and long texts on an editor. */
@Composable
fun Writing(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge, singleLine: Boolean = false, minLines: Int = 1, voice: Boolean = true, keyboard: KeyboardOptions = KeyboardOptions.Default, icon: ImageVector? = null) {
    TextField(value, onChange, modifier.fillMaxWidth(), textStyle = style, placeholder = { Text(hint, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)) }, singleLine = singleLine, minLines = minLines, colors = clear, voice = voice, keyboardOptions = keyboard, leadingIcon = icon?.let { { Icon(it, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } })
}
@Composable
fun Writing(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, hint: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge, minLines: Int = 1, voice: Boolean = true, look: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None) {
    TextField(value, onChange, modifier.fillMaxWidth(), textStyle = style, placeholder = { Text(hint, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)) }, minLines = minLines, colors = clear, voice = voice, visualTransformation = look)
}

/** One line of an editor: an icon, what it is, and what it is set to. */
@Composable
fun EditRow(icon: ImageVector?, label: String, modifier: Modifier = Modifier, value: String = "", tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 54.dp).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(40.dp)) { icon?.let { Icon(it, null, tint = tint) } }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value.isNotBlank()) Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}
@Composable fun EditLine() = HorizontalDivider(Modifier.padding(start = 60.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

/** Something to choose in a [ChoiceSheet]. */
data class Choice(val id: String, val label: String, val sub: String = "", val icon: ImageVector? = null, val tint: Color? = null)

/** A list to choose one thing from, from the bottom of the screen. */
@Composable
fun ChoiceSheet(title: String, options: List<Choice>, selected: String?, onDismiss: () -> Unit, footer: @Composable ColumnScope.() -> Unit = {}, onPick: (String) -> Unit) {
    Sheet(onDismiss) {
        Column(Modifier.padding(bottom = 12.dp)) {
            Text(title, Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                options.forEach { o ->
                    val on = o.id == selected; val tint = o.tint ?: MaterialTheme.colorScheme.primary
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).background(if (on) tint.copy(alpha = 0.14f) else Color.Transparent).clickable { onDismiss(); onPick(o.id) }.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (o.icon != null) { AreaDot(o.icon, tint, 36); Spacer(Modifier.width(14.dp)) } else if (o.tint != null) { Box(Modifier.size(18.dp).background(o.tint, CircleShape)); Spacer(Modifier.width(14.dp)) }
                        Column(Modifier.weight(1f)) { Text(o.label, style = MaterialTheme.typography.bodyLarge); if (o.sub.isNotBlank()) Text(o.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        if (on) Icon(Icons.Outlined.Check, "Chosen", tint = tint)
                    }
                }
                footer()
            }
        }
    }
}

/** Two to four views of a page, side by side, always all in sight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Segments(names: List<String>, at: Int, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary, onSelect: (Int) -> Unit) {
    val ms = (app.focusproject.ui.LocalMotion.current * 480).toInt()
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(42.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)) {
        val w = maxWidth / names.size
        val x by androidx.compose.animation.core.animateDpAsState(w * at, androidx.compose.animation.core.tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "segment")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().padding(4.dp).background(tint, CircleShape))
        Row(Modifier.fillMaxSize()) { names.forEachIndexed { i, n ->
            Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable { onSelect(i) }, contentAlignment = Alignment.Center) { Text(n, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (i == at) inkOn(tint) else MaterialTheme.colorScheme.onSurfaceVariant) }
        } }
    }
}

/** The way into a page of its own: an icon, a name, a word about what is in it. */
@Composable
fun DoorRow(icon: ImageVector, label: String, sub: String = "", tint: Color, value: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AreaDot(icon, tint, 38); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(label, style = MaterialTheme.typography.titleSmall); if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        if (value.isNotBlank()) Text(value, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Chooses one short name out of the ones used before, or takes a new one. "" is none. */
@Composable
fun NameSheet(title: String, hint: String, known: List<String>, value: String, onDismiss: () -> Unit, none: String? = "None", onPick: (String) -> Unit) = Sheet(onDismiss) {
    var t by remember { mutableStateOf("") }; val fits = known.filter { it.isNotBlank() && it.contains(t.trim(), true) }; fun pick(n: String) { onDismiss(); onPick(n) }
    Column(Modifier.padding(bottom = 12.dp)) {
        Text(title, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), singleLine = true, label = { Text(hint) })
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            if (t.isNotBlank() && known.none { it.equals(t.trim(), true) }) EditRow(Icons.Outlined.Add, "Use \"${t.trim()}\"", onClick = { pick(t.trim()) })
            fits.forEach { n -> EditRow(if (n == value) Icons.Outlined.Check else null, n, onClick = { pick(n) }) }
            if (none != null && value.isNotBlank() && t.isBlank()) EditRow(Icons.Outlined.Close, none, onClick = { pick("") })
        }
    }
}

/** Notes on an editor, where @ offers people and links as it does in the journal. The offer is a row right above the words. */
@Composable
fun Noting(value: androidx.compose.ui.text.input.TextFieldValue, onChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit, hint: String, people: List<app.focusproject.data.LifeItem>, items: List<app.focusproject.data.LifeItem>, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge, minLines: Int = 3) = Column(modifier) {
    app.focusproject.ui.mentionOffer(value, people, items, onChange)?.let { Box(Modifier.padding(horizontal = 16.dp)) { it() } }
    Writing(value, { onChange(app.focusproject.ui.wholeLinks(value, it)) }, hint, style = style, minLines = minLines, look = app.focusproject.ui.WritingLook(people, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
}

/** One to five stars; the chosen one tapped again takes them off. */
@Composable
fun Stars(value: Int, modifier: Modifier = Modifier, size: Int = 30, onPick: ((Int) -> Unit)? = null) = Row(modifier) {
    (1..5).forEach { n -> Icon(if (n <= value) Icons.Outlined.Star else Icons.Outlined.StarBorder, if (n == value) "$n of 5 stars" else if (onPick != null) "Give $n stars" else null, Modifier.size(size.dp).then(if (onPick != null) Modifier.clip(CircleShape).clickable { onPick(if (n == value) 0 else n) } else Modifier).padding(2.dp), tint = if (n <= value) Color(0xFFF4A100) else MaterialTheme.colorScheme.outlineVariant) }
}
