package app.focusproject.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Colours of the link dots: sources, mistakes, notes. */
object LinkColors {
    @Composable fun source() = MaterialTheme.colorScheme.primary
    @Composable fun mistake() = MaterialTheme.colorScheme.error
    @Composable fun note() = MaterialTheme.colorScheme.tertiary
}

/**
 * Small dots that say something else is linked: one per kind (sources, mistakes, notes) that has any.
 * Shown on list cards and on the Linked tab.
 */
@Composable
fun LinkDots(sources: Int = 0, mistakes: Int = 0, notes: Int = 0, modifier: Modifier = Modifier) {
    if (sources + mistakes + notes == 0) return
    val what = listOfNotNull(sources.takeIf { it > 0 }?.let { "$it source" + if (it == 1) "" else "s" },
        mistakes.takeIf { it > 0 }?.let { "$it mistake" + if (it == 1) "" else "s" },
        notes.takeIf { it > 0 }?.let { "$it note" + if (it == 1) "" else "s" }).joinToString(", ")
    Row(modifier.semantics { contentDescription = "Linked: $what" }, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (sources > 0) Dot(LinkColors.source())
        if (mistakes > 0) Dot(LinkColors.mistake())
        if (notes > 0) Dot(LinkColors.note())
    }
}

@Composable private fun Dot(c: Color) = Box(Modifier.size(7.dp).background(c, CircleShape))

/** The two tabs over a swipeable item page: the item itself, and what is linked to it (with its dots). */
@Composable
fun LinkedTabs(pager: PagerState, first: String, sources: Int = 0, mistakes: Int = 0, notes: Int = 0, practice: Int? = null) {
    val scope = rememberCoroutineScope()
    val n = sources + mistakes + notes
    SecondaryTabRow(pager.currentPage, Modifier.height(36.dp)) {
        Tab(pager.currentPage == 0, { scope.launch { pager.animateScrollToPage(0) } }, Modifier.height(36.dp)) { Text(first, style = MaterialTheme.typography.labelLarge) }
        Tab(pager.currentPage == 1, { scope.launch { pager.animateScrollToPage(1) } }, Modifier.height(36.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (n > 0) "Linked ($n)" else "Linked", style = MaterialTheme.typography.labelLarge)
                LinkDots(sources, mistakes, notes, Modifier.padding(start = 6.dp))
            }
        }
        // A third page, only on notes: practice questions that stay off the note itself.
        if (practice != null) Tab(pager.currentPage == 2, { scope.launch { pager.animateScrollToPage(2) } }, Modifier.height(36.dp)) {
            Text(if (practice > 0) "Practice ($practice)" else "Practice", style = MaterialTheme.typography.labelLarge)
        }
    }
}
