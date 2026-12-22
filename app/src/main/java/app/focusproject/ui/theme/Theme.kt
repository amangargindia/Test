package app.focusproject.ui.theme

import androidx.compose.ui.graphics.compositeOver
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.focusproject.FocusApp
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme

private val LightFallback = lightColorScheme(
    primary = Color(0xFF3F51B5), secondary = Color(0xFF5C6BC0), tertiary = Color(0xFF0B8043),
)
private val DarkFallback = darkColorScheme(
    primary = Color(0xFFB8C3FF), secondary = Color(0xFFC1C5DD), tertiary = Color(0xFF7DD99A),
)

/**
 * The app takes the active project's colour: a red project gives a red app. "Fidelity" keeps the
 * primary colour close to the chosen one while Material works out readable tones around it.
 * Without a project (or with the option off) it uses the wallpaper colours on Android 12+.
 */
@Composable
fun FocusTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val app = ctx.applicationContext as? FocusApp
    val project by remember { app?.repo?.dao?.observeActiveProject() ?: kotlinx.coroutines.flow.flowOf(null) }.collectAsState(null)
    val prefsVersion by remember { app?.prefs?.changes ?: kotlinx.coroutines.flow.MutableStateFlow(0) }.collectAsState()
    val seed = project?.color?.takeIf { app?.prefs?.useProjectColor != false }
    val target = remember(seed, dark, prefsVersion) {
        when {
            seed != null -> dynamicColorScheme(Color(seed.toInt()), dark, style = PaletteStyle.Fidelity)
            Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            dark -> DarkFallback
            else -> LightFallback
        }
    }
    MaterialTheme(colorScheme = animated(target), content = content)
}

/**
 * What lies under marked words. The page's own ink is readable on it in every project colour; on a container colour it is
 * not, because a container can be as dark as the project's colour itself.
 */
val ColorScheme.marker: Color get() = tertiary.copy(alpha = 0.24f).compositeOver(surface)

/** Fades between schemes when the project (and so its colour) changes. */
@Composable
private fun animated(s: ColorScheme): ColorScheme {
    @Composable fun a(c: Color) = animateColorAsState(c, tween(600), label = "theme").value
    return s.copy(
        primary = a(s.primary), onPrimary = a(s.onPrimary), primaryContainer = a(s.primaryContainer), onPrimaryContainer = a(s.onPrimaryContainer),
        secondary = a(s.secondary), secondaryContainer = a(s.secondaryContainer), onSecondaryContainer = a(s.onSecondaryContainer),
        tertiary = a(s.tertiary), tertiaryContainer = a(s.tertiaryContainer), onTertiaryContainer = a(s.onTertiaryContainer),
        background = a(s.background), surface = a(s.surface), surfaceVariant = a(s.surfaceVariant),
        surfaceContainer = a(s.surfaceContainer), surfaceContainerHigh = a(s.surfaceContainerHigh),
        surfaceContainerHighest = a(s.surfaceContainerHighest), surfaceContainerLow = a(s.surfaceContainerLow),
    )
}
